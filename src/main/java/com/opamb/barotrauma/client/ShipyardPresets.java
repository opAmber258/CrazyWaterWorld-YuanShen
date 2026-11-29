package com.opamb.barotrauma.client;

import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 造船厂内置 + 玩家自定义模块化潜艇分段/舱室预制件，支持持久化与一键装入三维剪贴板。 */
public final class ShipyardPresets {

    public record Preset(String name, String subtitle, List<ShipyardClient.ClipboardBlock> blocks, boolean custom) {
        public Preset(String name, String subtitle, List<ShipyardClient.ClipboardBlock> blocks) {
            this(name, subtitle, blocks, false);
        }
    }

    private static List<Preset> builtIn;
    private static final List<Preset> CUSTOM = new ArrayList<>();
    private static boolean customLoaded;

    private ShipyardPresets() {
    }

    public static List<Preset> all() {
        if (builtIn == null) {
            builtIn = List.of(
                    buildStandardCabin(),
                    buildStreamlinedBow(),
                    buildDoubleBallast(),
                    buildAirlockSection()
            );
        }
        ensureCustomLoaded();
        if (CUSTOM.isEmpty()) {
            return builtIn;
        }
        List<Preset> combined = new ArrayList<>(builtIn.size() + CUSTOM.size());
        combined.addAll(CUSTOM);
        combined.addAll(builtIn);
        return combined;
    }

    /** 将当前三维剪贴板保存为玩家自定义舱室预设并落盘到本地。 */
    public static boolean saveCurrentClipboardAsPreset() {
        List<ShipyardClient.ClipboardBlock> clip = ShipyardClient.rotatedClipboard();
        if (clip.isEmpty()) {
            return false;
        }
        ensureCustomLoaded();
        int maxX = 0, maxY = 0, maxZ = 0;
        for (ShipyardClient.ClipboardBlock b : clip) {
            maxX = Math.max(maxX, b.rel().getX());
            maxY = Math.max(maxY, b.rel().getY());
            maxZ = Math.max(maxZ, b.rel().getZ());
        }
        String name = "我的舱室 #" + (CUSTOM.size() + 1);
        String sub = (maxX + 1) + "×" + (maxY + 1) + "×" + (maxZ + 1) + " · " + clip.size() + " 格（自定义）";
        CUSTOM.add(0, new Preset(name, sub, List.copyOf(clip), true));
        if (!saveCustom()) {
            CUSTOM.remove(0);
            return false;
        }
        return true;
    }

    public static void deleteCustomPreset(Preset preset) {
        if (preset == null || !preset.custom()) {
            return;
        }
        ensureCustomLoaded();
        if (CUSTOM.remove(preset)) {
            saveCustom();
        }
    }

    private static boolean customLoadFailed;

    private static void ensureCustomLoaded() {
        if (customLoaded) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return;
        }
        customLoaded = true;
        customLoadFailed = false;
        Path file = customFile();
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(file.toFile());
            ListTag presetsTag = root.getList("presets", Tag.TAG_COMPOUND);
            var lookup = mc.level.holderLookup(Registries.BLOCK);
            for (int i = 0; i < presetsTag.size(); i++) {
                CompoundTag pTag = presetsTag.getCompound(i);
                String name = pTag.getString("name");
                String sub = pTag.getString("sub");
                ListTag blocksTag = pTag.getList("blocks", Tag.TAG_COMPOUND);
                List<ShipyardClient.ClipboardBlock> blocks = new ArrayList<>();
                for (int j = 0; j < blocksTag.size(); j++) {
                    CompoundTag bTag = blocksTag.getCompound(j);
                    BlockPos rel = new BlockPos(bTag.getInt("x"), bTag.getInt("y"), bTag.getInt("z"));
                    BlockState st = NbtUtils.readBlockState(lookup, bTag.getCompound("s"));
                    CompoundTag be = bTag.contains("be", Tag.TAG_COMPOUND) ? bTag.getCompound("be").copy() : null;
                    if (!st.isAir()) {
                        blocks.add(new ShipyardClient.ClipboardBlock(rel, st, be));
                    }
                }
                if (!blocks.isEmpty()) {
                    CUSTOM.add(new Preset(name, sub, List.copyOf(blocks), true));
                }
            }
        } catch (IOException | RuntimeException e) {
            customLoadFailed = true;
            ShipyardClient.showAlertToast("自定义舱室预设读取失败，已阻止覆盖原文件（请检查 barotrauma-shipyard-presets.nbt）", true);
        }
    }

    private static boolean saveCustom() {
        Path file = customFile();
        if (file == null) {
            return false;
        }
        if (customLoadFailed && Files.isRegularFile(file)) {
            try {
                Path backup = file.resolveSibling(file.getFileName().toString() + ".corrupt.bak");
                Files.copy(file, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                customLoadFailed = false;
            } catch (IOException e) {
                ShipyardClient.showAlertToast("无法备份损坏的预设文件，已取消保存以免丢失数据", true);
                return false;
            }
        }
        CompoundTag root = new CompoundTag();
        ListTag presetsTag = new ListTag();
        for (Preset p : CUSTOM) {
            CompoundTag pTag = new CompoundTag();
            pTag.putString("name", p.name());
            pTag.putString("sub", p.subtitle());
            ListTag blocksTag = new ListTag();
            for (ShipyardClient.ClipboardBlock b : p.blocks()) {
                CompoundTag bTag = new CompoundTag();
                bTag.putInt("x", b.rel().getX());
                bTag.putInt("y", b.rel().getY());
                bTag.putInt("z", b.rel().getZ());
                bTag.put("s", NbtUtils.writeBlockState(b.state()));
                if (b.beTag() != null && !b.beTag().isEmpty()) {
                    bTag.put("be", b.beTag().copy());
                }
                blocksTag.add(bTag);
            }
            pTag.put("blocks", blocksTag);
            presetsTag.add(pTag);
        }
        root.put("presets", presetsTag);
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName().toString() + ".tmp");
            NbtIo.writeCompressed(root, temp.toFile());
            Files.move(temp, file,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException e) {
            ShipyardClient.showAlertToast("自定义舱室预设保存失败：" + e.getMessage(), true);
            return false;
        }
    }

    private static Path customFile() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameDirectory == null) {
            return null;
        }
        return mc.gameDirectory.toPath().resolve("config").resolve("barotrauma-shipyard-presets.nbt");
    }

    private static Preset buildStandardCabin() {
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState glass = ModShipBlocks.HULL_GLASS.get().defaultBlockState();
        BlockState lamp = ModBlocks.LAMP.get().defaultBlockState();
        List<ShipyardClient.ClipboardBlock> list = new ArrayList<>();
        for (BlockPos p : ShipyardShapes.collectCells(
                new BlockPos(0, 0, 0), new BlockPos(8, 4, 6), ShipyardShapes.MODE_FILL_HOLLOW, 4096)) {
            boolean window = p.getY() == 2 && (p.getZ() == 0 || p.getZ() == 6)
                    && p.getX() >= 3 && p.getX() <= 5;
            list.add(new ShipyardClient.ClipboardBlock(p, window ? glass : hull));
        }
        list.add(new ShipyardClient.ClipboardBlock(new BlockPos(4, 3, 3), lamp));
        return new Preset("标准舱室", "9×5×7 · 带舷窗与照明", List.copyOf(list));
    }

    private static Preset buildStreamlinedBow() {
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState glass = ModShipBlocks.HULL_GLASS.get().defaultBlockState();
        List<ShipyardClient.ClipboardBlock> list = new ArrayList<>();
        for (BlockPos p : ShipyardShapes.collectCells(
                new BlockPos(0, 0, 0), new BlockPos(10, 5, 8), ShipyardShapes.MODE_ELLIPSOID, 4096)) {
            boolean noseWindow = p.getY() == 3 && p.getX() >= 8;
            list.add(new ShipyardClient.ClipboardBlock(p, noseWindow ? glass : hull));
        }
        return new Preset("流线艇首", "11×6×9 · 曲面抗压艇壳", List.copyOf(list));
    }

    private static Preset buildDoubleBallast() {
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState pump = ModBlocks.SMALL_PUMP.get().defaultBlockState();
        BlockState hatch = ModShipBlocks.HATCH_LADDER.get().defaultBlockState();
        if (hatch.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            hatch = hatch.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        }
        List<ShipyardClient.ClipboardBlock> list = new ArrayList<>();
        for (BlockPos p : ShipyardShapes.collectCells(
                new BlockPos(0, 0, 0), new BlockPos(8, 6, 6), ShipyardShapes.MODE_FILL_HOLLOW, 4096)) {
            list.add(new ShipyardClient.ClipboardBlock(p, hull));
        }
        // 中层甲板（中间 3 格留出带梯舱口通道）
        for (int x = 1; x <= 7; x++) {
            for (int z = 1; z <= 5; z++) {
                if (z == 3 && x >= 3 && x <= 5) {
                    continue;
                }
                list.add(new ShipyardClient.ClipboardBlock(new BlockPos(x, 3, z), hull));
            }
        }
        list.add(new ShipyardClient.ClipboardBlock(new BlockPos(4, 3, 3), hatch));
        list.add(new ShipyardClient.ClipboardBlock(new BlockPos(2, 1, 3), pump));
        return new Preset("双层压载舱", "9×7×7 · 含甲板梯口与水泵", List.copyOf(list));
    }

    private static Preset buildAirlockSection() {
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState hatch = ModShipBlocks.HATCH.get().defaultBlockState();
        BlockState door = ModShipBlocks.BULKHEAD_DOOR.get().defaultBlockState();
        if (door.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            door = door.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        }
        List<ShipyardClient.ClipboardBlock> list = new ArrayList<>();
        for (BlockPos p : ShipyardShapes.collectCells(
                new BlockPos(0, 0, 0), new BlockPos(6, 4, 6), ShipyardShapes.MODE_FILL_HOLLOW, 4096)) {
            boolean topOpening = p.getY() == 4 && p.getZ() == 3 && p.getX() >= 2 && p.getX() <= 4;
            boolean sideDoor = p.getX() == 0 && p.getZ() == 3 && (p.getY() == 1 || p.getY() == 2);
            if (topOpening || sideDoor) {
                continue;
            }
            list.add(new ShipyardClient.ClipboardBlock(p, hull));
        }
        list.add(new ShipyardClient.ClipboardBlock(new BlockPos(3, 4, 3), hatch));
        list.add(new ShipyardClient.ClipboardBlock(new BlockPos(0, 1, 3), door));
        return new Preset("气闸对接段", "7×5×7 · 顶舱口与侧舱壁门", List.copyOf(list));
    }
}
