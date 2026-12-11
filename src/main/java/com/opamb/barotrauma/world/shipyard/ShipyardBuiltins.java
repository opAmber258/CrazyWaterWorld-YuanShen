package com.opamb.barotrauma.world.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置 ≥3 艘可直接试航的整船模板（侦察艇 / 货运艇 / 炮艇），首次访问船库时写入并标记为 sample 只读模板。
 */
public final class ShipyardBuiltins {

    /** 内置模板结构版本号：调色板、方块 ID、旗舰模板或出厂预设更新时递增，自动覆盖旧盘面上的过期模板。 */
    public static final int BUILTIN_VERSION = 7;

    private static volatile boolean ensured;

    private ShipyardBuiltins() {
    }

    public static void ensureInstalled() {
        if (ensured) {
            return;
        }
        boolean allOk = installDefaultFlagship();
        allOk &= installOne("sample_scout_minnow", "侦察艇 · 鲦鱼", "侦察", 13, 6, 7);
        allOk &= installOne("sample_cargo_mule", "货运艇 · 骡子", "货运", 19, 7, 9);
        allOk &= installOne("sample_gunboat_orca", "炮艇 · 虎鲸", "战斗", 23, 8, 9);
        if (allOk) {
            ensured = true;
        }
    }

    private static boolean installDefaultFlagship() {
        String id = ShipyardDefaultSubmarineBuilder.ID;
        Path dir = ShipLibrary.directory(id);
        Path structureFile = dir.resolve(ShipLibrary.STRUCTURE_FILE);
        Path metaFile = dir.resolve(ShipLibrary.META_FILE);
        Path presetFile = dir.resolve(ShipyardShipPreset.FILE_NAME);
        if (Files.isRegularFile(structureFile) && Files.isRegularFile(metaFile)
                && Files.isRegularFile(presetFile)
                && isUpToDateBuiltin(structureFile)) {
            return true;
        }
        try {
            Files.createDirectories(dir);
            CompoundTag nbt = ShipyardDefaultSubmarineBuilder.buildTag();
            nbt.putInt("BaroBuiltinVersion", BUILTIN_VERSION);
            ShipyardShipPreset preset = ShipyardShipPreset.tritonCruiser();
            ShipyardShipPresetService.applyToStructureTag(nbt, null, preset, false);
            if (!ShipyardShipPreset.writeToDir(dir, preset)) {
                return false;
            }
            int blocks = nbt.getList("blocks", 10).size();
            ShipLibrary.Entry entry = new ShipLibrary.Entry(
                    id,
                    ShipyardDefaultSubmarineBuilder.NAME,
                    ShipyardDefaultSubmarineBuilder.SIZE_X,
                    ShipyardDefaultSubmarineBuilder.SIZE_Y,
                    ShipyardDefaultSubmarineBuilder.SIZE_Z,
                    blocks,
                    ShipyardDefaultSubmarineBuilder.deviceSummary(),
                    System.currentTimeMillis() + 10_000L,
                    dir, "", "系统默认", true, ShipyardDefaultSubmarineBuilder.TAG, true, -1, "");
            if (!ShipLibrary.writeMeta(dir, entry)) {
                return false;
            }
            // 结构文件（含新版本号）最后落盘：仅当预设与元数据均提交成功后才升级版本号，失败时下次可重试。
            Path tmp = dir.resolve(ShipLibrary.STRUCTURE_FILE + ".tmp");
            NbtIo.writeCompressed(nbt, tmp.toFile());
            ShipLibrary.moveReplace(tmp, structureFile);
            return Files.isRegularFile(structureFile)
                    && Files.isRegularFile(metaFile)
                    && Files.isRegularFile(presetFile);
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    public static void resetForTests() {
        ensured = false;
    }

    private static boolean installOne(String id, String name, String tag, int sx, int sy, int sz) {
        Path dir = ShipLibrary.directory(id);
        Path structureFile = dir.resolve(ShipLibrary.STRUCTURE_FILE);
        Path metaFile = dir.resolve(ShipLibrary.META_FILE);
        Path presetFile = dir.resolve(ShipyardShipPreset.FILE_NAME);
        if (Files.isRegularFile(structureFile) && Files.isRegularFile(metaFile)
                && Files.isRegularFile(presetFile)
                && isUpToDateBuiltin(structureFile)) {
            return true;
        }
        try {
            Files.createDirectories(dir);
            CompoundTag nbt = buildSubmarineTag(sx, sy, sz);
            Map<String, Integer> devices = new LinkedHashMap<>();
            devices.put("sonar", 1);
            devices.put("reactor", 1);
            devices.put("engine", 1);
            devices.put("junction_box", 1);
            devices.put("ballast_pump", 1);
            devices.put("drain_pump", 1);
            devices.put("bulkhead_door", 1);
            ShipyardShipPreset preset = ShipyardShipPreset.defaultForShip(id, tag, devices);
            ShipyardShipPresetService.applyToStructureTag(nbt, null, preset, false);
            if (!ShipyardShipPreset.writeToDir(dir, preset)) {
                return false;
            }
            int blocks = nbt.getList("blocks", 10).size();
            ShipLibrary.Entry entry = new ShipLibrary.Entry(
                    id, name, sx, sy, sz, blocks, devices,
                    System.currentTimeMillis(), dir, "", "系统模板", true, tag, true, -1, "");
            if (!ShipLibrary.writeMeta(dir, entry)) {
                return false;
            }
            Path tmp = dir.resolve(ShipLibrary.STRUCTURE_FILE + ".tmp");
            NbtIo.writeCompressed(nbt, tmp.toFile());
            ShipLibrary.moveReplace(tmp, structureFile);
            return Files.isRegularFile(structureFile)
                    && Files.isRegularFile(metaFile)
                    && Files.isRegularFile(presetFile);
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isUpToDateBuiltin(Path structureFile) {
        try {
            CompoundTag existing = ShipyardStructureIO.readLimited(structureFile);
            return existing.getInt("BaroBuiltinVersion") >= BUILTIN_VERSION;
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    /** 构造一座水密、连通且包含核心/反应堆/引擎/泵/门/接线盒的标准潜艇 StructureTemplate NBT。 */
    public static CompoundTag buildSubmarineTag(int sx, int sy, int sz) {
        List<String> paletteNames = List.of(
                "barotrauma:submarine_plating", // 0
                "barotrauma:sonar",         // 1
                "barotrauma:reactor",       // 2
                "barotrauma:junction_box",  // 3
                "barotrauma:engine",        // 4
                "barotrauma:ballast_pump",  // 5
                "barotrauma:drain_pump",    // 6
                "barotrauma:bulkhead_door"  // 7
        );
        ListTag palette = new ListTag();
        for (String name : paletteNames) {
            CompoundTag p = new CompoundTag();
            p.putString("Name", name);
            palette.add(p);
        }

        ListTag blocks = new ListTag();
        List<int[]> occupied = new ArrayList<>();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    boolean shell = x == 0 || x == sx - 1 || y == 0 || y == sy - 1 || z == 0 || z == sz - 1;
                    if (shell) {
                        blocks.add(blockTag(x, y, z, 0));
                        occupied.add(new int[]{x, y, z});
                    }
                }
            }
        }
        int midZ = sz / 2;
        int midX = sx / 2;
        blocks.add(blockTag(midX, 1, midZ, 1));
        blocks.add(blockTag(Math.max(1, midX - 2), 1, midZ, 2));
        blocks.add(blockTag(Math.max(1, midX - 1), 1, midZ, 3));
        blocks.add(blockTag(1, 1, midZ, 4));
        blocks.add(blockTag(Math.min(sx - 2, midX + 2), 1, midZ, 5));
        blocks.add(blockTag(Math.min(sx - 2, midX + 3), 1, midZ, 6));
        blocks.add(blockTag(midX, 1, Math.max(1, midZ - 1), 7));

        CompoundTag root = new CompoundTag();
        ListTag sizeTag = new ListTag();
        sizeTag.add(IntTag.valueOf(sx));
        sizeTag.add(IntTag.valueOf(sy));
        sizeTag.add(IntTag.valueOf(sz));
        root.put("size", sizeTag);
        root.put("palette", palette);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        root.putInt("DataVersion", 3465);
        root.putInt("BaroSchema", 2);
        root.putInt("BaroBuiltinVersion", BUILTIN_VERSION);
        root.putIntArray("BaroOrigin", new int[]{0, 64, 0});
        return root;
    }

    private static CompoundTag blockTag(int x, int y, int z, int state) {
        CompoundTag b = new CompoundTag();
        ListTag pos = new ListTag();
        pos.add(IntTag.valueOf(x));
        pos.add(IntTag.valueOf(y));
        pos.add(IntTag.valueOf(z));
        b.put("pos", pos);
        b.putInt("state", state);
        return b;
    }
}
