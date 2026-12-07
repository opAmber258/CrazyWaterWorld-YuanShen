#!/usr/bin/env python3
"""
Static Optimization & Cache-Lifecycle Auditor for Barotrauma Minecraft Mod.

Usage:
    python tools/audit_optimizations.py
    python tools/audit_optimizations.py --json
"""
import argparse
import json
import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
SRC_ROOT = REPO_ROOT / "src" / "main" / "java" / "com" / "opamb" / "barotrauma"


def read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace")


def line_of(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


def audit() -> dict:
    files = sorted(SRC_ROOT.rglob("*.java"))
    findings = {
        "scanned_files": len(files),
        "long_min_overflow_throttles": [],
        "static_heavy_object_refs": [],
        "static_collections_unbounded": [],
        "global_packet_broadcasts": [],
        "gl_sync_stalls_in_render": [],
        "renderer_alloc_resource_location": [],
        "non_volatile_cross_thread_suspects": [],
    }

    # Patterns
    long_min_field_re = re.compile(r"\blong\s+(\w+)\s*=\s*Long\.MIN_VALUE\s*;")
    heavy_static_re = re.compile(
        r"static\s+(?:private|public|protected)?\s*(?:volatile\s+)?"
        r"(ClientLevel|ServerLevel|Level|Screen|AbstractContainerMenu|LocalPlayer|ServerPlayer|Entity|BlockEntity)\s+(\w+)\s*;"
    )
    static_coll_re = re.compile(
        r"^\s*(?:private|public|protected)?\s*static\s+(?:final\s+)?"
        r"(Map|HashMap|LinkedHashMap|ConcurrentHashMap|Set|HashSet|LinkedHashSet|List|ArrayList|Queue|Deque)\s*<[^>]*>\s+(\w+)\s*="
    )
    broadcast_re = re.compile(r"\bModNetwork\.sendToAll\s*\(|PacketDistributor\.ALL\.noArg\(\)")
    gl_stall_re = re.compile(r"\b(GlStateManager\._getInteger|GlStateManager\._getError|GL11\.glIsEnabled|GL11\.glGet\w+)\s*\(")
    res_loc_re = re.compile(r"\bnew\s+ResourceLocation\s*\(")

    for jf in files:
        rel = str(jf.relative_to(SRC_ROOT)).replace("\\", "/")
        text = read_text(jf)
        lines = text.splitlines()

        has_logout_or_stop = bool(
            re.search(
                r"ClientPlayerNetworkEvent\.LoggingOut|ServerStoppedEvent|LevelEvent\.Unload|PlayerLoggedOutEvent|resetForServerLifecycle",
                text,
            )
        )

        # 1. Long.MIN_VALUE subtraction throttle without Long.MIN_VALUE guard
        for m in long_min_field_re.finditer(text):
            field = m.group(1)
            sub_re = re.compile(rf"-\s*(?:\w+\.)?{re.escape(field)}\s*<")
            for sm in sub_re.finditer(text):
                ln = line_of(text, sm.start())
                ctx = "\n".join(lines[max(0, ln - 3) : min(len(lines), ln + 2)])
                if "Long.MIN_VALUE" not in ctx and "due(" not in ctx:
                    findings["long_min_overflow_throttles"].append(
                        {"file": rel, "line": ln, "field": field, "snippet": lines[ln - 1].strip()}
                    )

        # 2. Static strong refs to Level/Screen/Menu/Player without logout/unload clearing
        for m in heavy_static_re.finditer(text):
            typ, name = m.group(1), m.group(2)
            ln = line_of(text, m.start())
            nulled = bool(re.search(rf"\b{re.escape(name)}\s*=\s*null\b", text))
            if not nulled or not has_logout_or_stop:
                findings["static_heavy_object_refs"].append(
                    {
                        "file": rel,
                        "line": ln,
                        "type": typ,
                        "name": name,
                        "nulled_anywhere": nulled,
                        "has_lifecycle_hook": has_logout_or_stop,
                    }
                )

        # 3. Static mutable collections lacking clear() or lifecycle cleanup
        for idx, raw_line in enumerate(lines, 1):
            m = static_coll_re.match(raw_line)
            if not m:
                continue
            if re.search(r"\b(Map|List|Set)\.of\(|Map\.ofEntries|Collections\.unmodifiable|Arrays\.asList", raw_line):
                continue
            typ, name = m.group(1), m.group(2)
            if "WeakHashMap" in raw_line:
                continue
            cleared = bool(re.search(rf"\b{re.escape(name)}\.clear\s*\(", text))
            removed = bool(re.search(rf"\b{re.escape(name)}\.(remove|removeIf|poll)\s*\(", text))
            if not cleared and not has_logout_or_stop:
                findings["static_collections_unbounded"].append(
                    {
                        "file": rel,
                        "line": idx,
                        "type": typ,
                        "name": name,
                        "has_remove": removed,
                        "snippet": raw_line.strip()[:110],
                    }
                )

        # 4. Global PacketDistributor.ALL broadcasts
        for m in broadcast_re.finditer(text):
            if rel == "network/ModNetwork.java":
                continue
            ln = line_of(text, m.start())
            findings["global_packet_broadcasts"].append(
                {"file": rel, "line": ln, "snippet": lines[ln - 1].strip()[:110]}
            )

        # 5. OpenGL pipeline stalls in client renderers
        if rel.startswith("client/") or rel.startswith("mixin/"):
            for m in gl_stall_re.finditer(text):
                ln = line_of(text, m.start())
                findings["gl_sync_stalls_in_render"].append(
                    {"file": rel, "line": ln, "call": m.group(1), "snippet": lines[ln - 1].strip()[:110]}
                )

        # 6. Dynamic new ResourceLocation(...) inside Renderer methods (non-static-field)
        if rel.startswith("client/") and ("Renderer" in rel):
            for m in res_loc_re.finditer(text):
                ln = line_of(text, m.start())
                line_str = lines[ln - 1].strip()
                if "static final" not in line_str and "private static" not in line_str:
                    findings["renderer_alloc_resource_location"].append(
                        {"file": rel, "line": ln, "snippet": line_str[:110]}
                    )

        # 7. Cross-thread non-volatile suspects in ChunkGenerator / SliceMixin targets
        if rel in ("world/DeepSeaChunkGenerator.java", "client/ShipyardClient.java"):
            for idx, line_str in enumerate(lines, 1):
                if re.search(r"\b(cachedWorldSeed|sliceEnabled|editorOpen|sliceAxis|sliceAxisOffset|workPlaneOffset)\b", line_str):
                    if ("private " in line_str or "static " in line_str) and "volatile" not in line_str and "(" not in line_str.split("=")[0]:
                        findings["non_volatile_cross_thread_suspects"].append(
                            {"file": rel, "line": idx, "snippet": line_str.strip()[:110]}
                        )

    return findings


def main() -> int:
    parser = argparse.ArgumentParser(description="Static optimization auditor for Barotrauma MC Mod")
    parser.add_argument("--json", action="store_true", help="Output raw JSON")
    args = parser.parse_args()

    result = audit()
    if args.json:
        print(json.dumps(result, indent=2, ensure_ascii=False))
        return 0

    print(f"=== Barotrauma Mod Static Optimization Audit ({result['scanned_files']} Java files) ===")
    sections = [
        ("1. Long.MIN_VALUE Throttle Overflow Risks", "long_min_overflow_throttles"),
        ("2. Static Level/Screen/Menu/Entity Strong Refs Missing Cleanup", "static_heavy_object_refs"),
        ("3. Static Mutable Collections Without Clear / Lifecycle Hook", "static_collections_unbounded"),
        ("4. Global PacketDistributor.ALL Broadcasts", "global_packet_broadcasts"),
        ("5. Per-Frame OpenGL Pipeline-Sync Calls", "gl_sync_stalls_in_render"),
        ("6. Non-Constant ResourceLocation Allocations in Renderers", "renderer_alloc_resource_location"),
        ("7. Non-Volatile Cross-Thread Fields (ChunkGen / ChunkRender)", "non_volatile_cross_thread_suspects"),
    ]
    total = 0
    for title, key in sections:
        items = result[key]
        total += len(items)
        print(f"\n[{len(items)}] {title}")
        for it in items:
            detail = it.get("snippet") or f"{it.get('type', '')} {it.get('name', '')} nulled={it.get('nulled_anywhere')} hook={it.get('has_lifecycle_hook')}"
            print(f"  - {it['file']}:{it['line']}  {detail}")
    print(f"\nTotal static audit flags: {total}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
