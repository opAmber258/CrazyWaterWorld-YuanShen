# Pattern Index

Lookup table for all pattern files in this directory. Check here before starting any task — if a pattern exists, follow it.

<!-- This file is populated during setup (Pass 2) and updated whenever patterns are added.
     Each row maps a pattern file (or section) to its trigger — when should the agent load it?

     Format — simple (one task per file):
     | [filename.md](filename.md) | One-line description of when to use this pattern |

     Format — anchored (multi-section file, one row per task):
     | [filename.md#task-first-task](filename.md#task-first-task) | When doing the first task |
     | [filename.md#task-second-task](filename.md#task-second-task) | When doing the second task |

     Example (from a Flask API project):
     | [add-api-client.md](add-api-client.md) | Adding a new external service integration |
     | [debug-pipeline.md](debug-pipeline.md) | Diagnosing failures in the request pipeline |
     | [crud-operations.md#task-add-endpoint](crud-operations.md#task-add-endpoint) | Adding a new API route with validation |
     | [crud-operations.md#task-add-model](crud-operations.md#task-add-model) | Adding a new database model |

     Keep this table sorted alphabetically. One row per task (not per file).
     If you create a new pattern, add it here. If you delete one, remove it. -->

| Pattern | Use when |
|---------|----------|
| [add-ship-block.md](add-ship-block.md) | Adding a new submarine hull block, including registration, resources, and `isShipBlock` coverage |
| [blockbench-modeling.md](blockbench-modeling.md) | Building a `java_block`-format Java block model in Blockbench, or debugging one (purple-black textures, UV out of 0–16, item icon rendering as a block projection) — not for Bedrock geo.json assets |
| [build-submarine.md](build-submarine.md) | Designing, iterating, visually inspecting, or verifying built-in / procedural submarines via the semantic shipyard DSL, verifier, and multi-view blueprint renderer |
| [cthulhu-post-processing.md](cthulhu-post-processing.md) | Adding or tuning a Cthulhu-gaze visual preset, its shader mode, effect icon, or fade behavior |
| [debug-hull-damage.md](debug-hull-damage.md) | Diagnosing missing hull durability, damage bars, welding, or “block won’t break” |
| [debug-ship-water.md](debug-ship-water.md) | Diagnosing dry ships, missing flooding, or missing water visuals |
| [debug-lighting.md](debug-lighting.md) | Diagnosing flashlight aim lag, light-related world loading stalls, or fixture tint |
| [deliver-model-asset.md](deliver-model-asset.md) | Delivering a Bedrock-format model asset that ships a geo.json (prop / item / creature / GeckoLib block) — Java `java_block` models use blockbench-modeling.md |
| [developer-tools.md](developer-tools.md) | Adding a creative-tab debug item, its screen, or a server-validated edit packet |
| [original-fidelity.md](original-fidelity.md) | Restoring a gameplay rule from the original Barotrauma: pinning the reference version, reading original data/source, listing differences from the mod's player entry point, three-tier acceptance, or deciding whether a deviation needs approval |
| [psychosis.md](psychosis.md) | Tuning the Psychosis Editor, local hallucination director, eight client-only effects, or their lifecycle/render seams |
| [publish.md](publish.md) | Publishing changes (走流程 / `/publish`): art-only checks → direct main push; code/shared tools/policies → MEX bookkeeping and PR |
| [run-tests.md](run-tests.md) | Building and running the L1/L2/L3 verification layers |
| [ship-fluid-field.md](ship-fluid-field.md) | Changing in-ship flooding, water boxes, pump auto thresholds, or diagnosing dry-room-as-ocean / water-inside-walls / pump flapping |
| [training-dummy.md](training-dummy.md) | Building or fixing the training dummy / balloon inflation stations: spawn/respawn lifecycle, 6-direction balloon placement, advanced HP variants, or the right-click settings panel |
| [turret-aim-modes.md](turret-aim-modes.md) | Changing turret aiming (three prototypes), camera/input mixins, muzzle-based ballistics, underwater shot FX, ADS aim mode, hit-kind feedback, the three-part (base/turntable/barrel) model, the aiming station / turret binder remote takeover, or the impact reticle HUD |
| [vs2-physical-ship.md](vs2-physical-ship.md) | Launching, docking, controlling, or debugging a VS2 physical ship |
