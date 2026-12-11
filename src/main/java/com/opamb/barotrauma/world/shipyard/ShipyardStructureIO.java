package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * 船库 structure.nbt 的读写：原版 StructureTemplate 格式，兼容外部工具。
 *
 * <p>平台层（地块 y-1 的 smooth_stone）不写进蓝图；加载时只清空平台上方的
 * 编辑区，避免把地块本身铲掉。</p>
 */
public final class ShipyardStructureIO {

    private ShipyardStructureIO() {
    }

    public static boolean save(ServerLevel level, ShipyardSavedData.Plot plot, String id, String name) {
        return save(level, plot, id, name, "", "", false);
    }

    public static boolean save(ServerLevel level, ShipyardSavedData.Plot plot, String id, String name,
                               String ownerUuid, String ownerName, boolean verified) {
        if (!ShipLibrary.validId(id)) {
            return false;
        }
        int minX = plot.minX;
        int minZ = plot.minZ;
        // 平台层（originY-1）不属于蓝图；加载也从 originY 起放，两者必须一致。
        int minY = Math.max(plot.minY, plot.originY());
        int sizeX = Math.max(1, plot.maxX - minX + 1);
        int sizeY = Math.max(1, plot.maxY - minY + 1);
        int sizeZ = Math.max(1, plot.maxZ - minZ + 1);
        if (!validSize(sizeX, sizeY, sizeZ)) {
            return false;
        }
        long t0 = System.nanoTime();
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, new BlockPos(minX, minY, minZ),
                new Vec3i(sizeX, sizeY, sizeZ), false, Blocks.AIR);
        CompoundTag tag = template.save(new CompoundTag());
        tag.putIntArray("BaroOrigin", new int[]{minX, minY, minZ});
        tag.putInt("BaroSchema", 2);
        stripScaffoldsFromTag(tag);
        TagCounts counts = countFromTag(tag);
        long mainNs = System.nanoTime() - t0;
        ShipyardMetrics.LAST_SAVE_MAIN_MS.set((int) (mainNs / 1_000_000L));
        boolean ok = writeTagAndMeta(id, name, sizeX, sizeY, sizeZ, tag, counts, ownerUuid, ownerName, verified);
        ShipyardMetrics.SAVE.record(System.nanoTime() - t0);
        return ok;
    }

    /** 按蓝图 ID 的并发文件锁，消除后台 saveAsync 与主线程 load/delete/rename/duplicate 的文件竞态。 */
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> ID_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static Object lockFor(String id) {
        return ID_LOCKS.computeIfAbsent(id == null ? "" : id, k -> new Object());
    }

    private static final java.util.concurrent.ExecutorService IO_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "barotrauma-shipyard-io");
                t.setDaemon(true);
                return t;
            });

    public static void saveAsync(ServerLevel level, ShipyardSavedData.Plot plot, String id, String name,
                                 String ownerUuid, String ownerName, boolean verified,
                                 java.util.function.Consumer<Boolean> onComplete) {
        if (plot == null || !ShipLibrary.validId(id)) {
            onComplete.accept(false);
            return;
        }
        int minX = plot.minX;
        int minZ = plot.minZ;
        int minY = Math.max(plot.minY, plot.originY());
        int sizeX = Math.max(1, plot.maxX - minX + 1);
        int sizeY = Math.max(1, plot.maxY - minY + 1);
        int sizeZ = Math.max(1, plot.maxZ - minZ + 1);
        if (!validSize(sizeX, sizeY, sizeZ)) {
            onComplete.accept(false);
            return;
        }
        long t0 = System.nanoTime();
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, new BlockPos(minX, minY, minZ),
                new Vec3i(sizeX, sizeY, sizeZ), false, Blocks.AIR);
        CompoundTag tag = template.save(new CompoundTag());
        tag.putIntArray("BaroOrigin", new int[]{minX, minY, minZ});
        tag.putInt("BaroSchema", 2);
        long mainNs = System.nanoTime() - t0;
        ShipyardMetrics.LAST_SAVE_MAIN_MS.set((int) (mainNs / 1_000_000L));
        net.minecraft.server.MinecraftServer server = level.getServer();
        IO_EXECUTOR.submit(() -> {
            stripScaffoldsFromTag(tag);
            TagCounts counts = countFromTag(tag);
            boolean ok = writeTagAndMeta(id, name, sizeX, sizeY, sizeZ, tag, counts,
                    ownerUuid, ownerName, verified);
            ShipyardMetrics.SAVE.record(System.nanoTime() - t0);
            if (server != null) {
                server.execute(() -> onComplete.accept(ok));
            }
        });
    }

    private static boolean writeTagAndMeta(String id, String name, int sizeX, int sizeY, int sizeZ,
                                           CompoundTag tag, TagCounts counts,
                                           String ownerUuid, String ownerName, boolean verified) {
        synchronized (lockFor(id)) {
            Path dir = ShipLibrary.directory(id);
            Path target = ShipLibrary.structurePath(id);
            Path temp = dir.resolve(ShipLibrary.STRUCTURE_FILE + ".tmp");
            Path backup = dir.resolve(ShipLibrary.STRUCTURE_FILE + ".bak");
            boolean hadOriginal = false;
            boolean movedNewStructure = false;
            try {
                Files.createDirectories(dir);
                NbtIo.writeCompressed(tag, temp.toFile());
                if (Files.exists(target)) {
                    Files.copy(target, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    hadOriginal = true;
                }
                ShipLibrary.moveReplace(temp, target);
                movedNewStructure = true;
                ShipLibrary.Entry entry = new ShipLibrary.Entry(id, name, sizeX, sizeY, sizeZ,
                        counts.shipBlocks(), counts.devices(), System.currentTimeMillis(), dir,
                        ownerUuid == null ? "" : ownerUuid, ownerName == null ? "" : ownerName, verified);
                boolean metaOk = ShipLibrary.writeMeta(dir, entry);
                if (!metaOk) {
                    rollbackStructure(target, backup, hadOriginal);
                    return false;
                }
                if (hadOriginal) {
                    Files.deleteIfExists(backup);
                }
                if (!Files.isRegularFile(dir.resolve(ShipyardShipPreset.FILE_NAME))) {
                    ShipyardShipPreset.writeToDir(dir,
                            ShipyardShipPreset.defaultForShip(id, entry.tag(), counts.devices()));
                }
                return true;
            } catch (IOException | RuntimeException ignored) {
                if (movedNewStructure) {
                    rollbackStructure(target, backup, hadOriginal);
                } else {
                    try {
                        Files.deleteIfExists(temp);
                        if (hadOriginal) {
                            Files.deleteIfExists(backup);
                        }
                    } catch (IOException ignoredCleanup) {
                    }
                }
                return false;
            }
        }
    }

    private static void rollbackStructure(Path target, Path backup, boolean hadOriginal) {
        try {
            if (hadOriginal && Files.exists(backup)) {
                ShipLibrary.moveReplace(backup, target);
            } else {
                Files.deleteIfExists(target);
            }
        } catch (IOException ignored) {
        }
    }

    private record TagCounts(int shipBlocks, Map<String, Integer> devices) {
    }

    private static TagCounts countFromTag(CompoundTag tag) {
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        int palSize = palette.size();
        boolean[] isShip = new boolean[palSize];
        String[] shortNames = new String[palSize];
        for (int i = 0; i < palSize; i++) {
            String fullName = palette.getCompound(i).getString("Name");
            ResourceLocation rl = ResourceLocation.tryParse(fullName);
            if (rl != null) {
                Block b = BuiltInRegistries.BLOCK.get(rl);
                if (ModShipBlocks.isShipBlock(b.defaultBlockState())) {
                    isShip[i] = true;
                    shortNames[i] = rl.getPath();
                }
            }
        }
        int total = 0;
        Map<String, Integer> devices = new LinkedHashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            int st = blocks.getCompound(i).getInt("state");
            if (st >= 0 && st < palSize && isShip[st]) {
                total++;
                devices.merge(shortNames[st], 1, Integer::sum);
            }
        }
        return new TagCounts(total, devices);
    }

    /** 将 StructureTemplate 内的方块实体绝对坐标（PowerBox / TurretPos）按新旧原点差值平移。 */
    public static void rebaseBlockEntityTags(CompoundTag tag, int dx, int dy, int dz) {
        if (dx == 0 && dy == 0 && dz == 0) {
            return;
        }
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            if (!b.contains("nbt", Tag.TAG_COMPOUND)) {
                continue;
            }
            CompoundTag nbt = b.getCompound("nbt");
            if (nbt.contains("PowerBox", Tag.TAG_LONG)) {
                BlockPos oldPos = BlockPos.of(nbt.getLong("PowerBox"));
                nbt.putLong("PowerBox", oldPos.offset(dx, dy, dz).asLong());
            }
            if (nbt.contains("TurretPos", Tag.TAG_LONG)) {
                BlockPos oldPos = BlockPos.of(nbt.getLong("TurretPos"));
                nbt.putLong("TurretPos", oldPos.offset(dx, dy, dz).asLong());
            }
        }
    }

    /** 过滤蓝图中的临时脚手架（YELLOW / WHITE_STAINED_GLASS、ORANGE_CONCRETE），避免保存后载入被白名单拒绝。 */
    private static void stripScaffoldsFromTag(CompoundTag tag) {
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        if (palette.isEmpty()) {
            return;
        }
        String scaffoldId = BuiltInRegistries.BLOCK.getKey(Blocks.YELLOW_STAINED_GLASS).toString();
        String scaffoldAltId = BuiltInRegistries.BLOCK.getKey(Blocks.WHITE_STAINED_GLASS).toString();
        String scaffoldMarkId = BuiltInRegistries.BLOCK.getKey(Blocks.ORANGE_CONCRETE).toString();
        boolean[] isScaffoldIdx = new boolean[palette.size()];
        boolean anyScaffold = false;
        for (int i = 0; i < palette.size(); i++) {
            String name = palette.getCompound(i).getString("Name");
            if (scaffoldId.equals(name) || scaffoldAltId.equals(name) || scaffoldMarkId.equals(name)) {
                isScaffoldIdx[i] = true;
                anyScaffold = true;
            }
        }
        if (!anyScaffold) {
            return;
        }
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        ListTag filtered = new ListTag();
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            int st = b.getInt("state");
            if (st < 0 || st >= isScaffoldIdx.length || !isScaffoldIdx[st]) {
                filtered.add(b);
            }
        }
        tag.put("blocks", filtered);
    }

    public static boolean load(ServerLevel level, ShipyardSavedData.Plot plot, String id) {
        if (id != null && id.startsWith("sample_")) {
            ShipyardBuiltins.ensureInstalled();
        }
        Path file = ShipLibrary.structurePath(id);
        if (!Files.isRegularFile(file)) {
            com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: structure file missing", id);
            return false;
        }
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: file exceeds size limit", id);
                return false;
            }
            CompoundTag tag = readLimited(file);
            migrateLegacyPalette(tag);
            if (tag.contains("BaroSchema", Tag.TAG_INT) && tag.getInt("BaroSchema") > 2) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: unsupported BaroSchema={}", id, tag.getInt("BaroSchema"));
                return false;
            }
            Vec3i size = tagSize(tag);
            if (!validSize(size.getX(), size.getY(), size.getZ())) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: invalid size {}", id, size);
                return false;
            }
            // 载入后必须仍落在地块可编辑范围内，否则船体一半会落在权限边界外。
            if (size.getX() > 2 * ShipyardServer.PLOT_RADIUS + 1
                    || size.getZ() > 2 * ShipyardServer.PLOT_RADIUS + 1
                    || size.getY() > ShipyardServer.PLOT_RADIUS + 1) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: size {} exceeds plot", id, size);
                return false;
            }
            BlockPos origin = new BlockPos(plot.originX() - size.getX() / 2, plot.originY(),
                    plot.originZ() - size.getZ() / 2);
            if (!validStructureTag(tag, size, origin, plot)) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: structure tag validation rejected", id);
                return false;
            }
            if (tag.contains("BaroOrigin", Tag.TAG_INT_ARRAY)) {
                int[] src = tag.getIntArray("BaroOrigin");
                if (src.length == 3) {
                    rebaseBlockEntityTags(tag, origin.getX() - src[0], origin.getY() - src[1], origin.getZ() - src[2]);
                }
            }
            // 按本船专属出厂预设补齐未配置的燃料/电力/连线/空仓物资（不覆盖已手工配置的物品与连线）。
            ShipyardShipPreset preset = ShipyardShipPreset.resolveForShipId(id);
            ShipyardShipPresetService.applyToStructureTag(tag, origin, preset, false);
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), tag);
            // 先备份旧船，放置中途失败时回滚；太大的地块跳过备份但仍有前面的 NBT 校验。
            StructureTemplate backup = null;
            BlockPos backupPos = null;
            Vec3i backupSize = null;
            int backupY = Math.max(plot.minY, plot.originY());
            int backupX = plot.maxX - plot.minX + 1;
            int backupHeight = plot.maxY - backupY + 1;
            int backupZ = plot.maxZ - plot.minZ + 1;
            if (plot.maxY >= backupY && validSize(backupX, backupHeight, backupZ)
                    && (long) backupX * backupHeight * backupZ <= 4_000_000L) {
                backup = new StructureTemplate();
                backupPos = new BlockPos(plot.minX, backupY, plot.minZ);
                backupSize = new Vec3i(backupX, backupHeight, backupZ);
                backup.fillFromWorld(level, backupPos, backupSize, false, Blocks.AIR);
            }
            try {
                clearAbovePlatform(level, plot, origin, size);
                // 外部 NBT 里的实体整表忽略：避免 TNT/刷怪笼/盔甲架被带进地块。
                boolean placed = template.placeInWorld(level, origin, origin,
                        new StructurePlaceSettings().setIgnoreEntities(true),
                        level.random, Block.UPDATE_ALL);
                if (!placed) {
                    throw new IllegalStateException("structure placement failed");
                }
            } catch (RuntimeException e) {
                if (backup != null) {
                    // 回滚时同步清理失败放置区并取消任何后台清场任务，防止后台任务误删刚恢复的旧船备份。
                    ShipyardServer.cancelPlotClears(plot.index);
                    for (BlockPos pos : BlockPos.betweenClosed(
                            origin.getX() - 1, plot.originY(), origin.getZ() - 1,
                            origin.getX() + size.getX(), origin.getY() + size.getY(), origin.getZ() + size.getZ())) {
                        if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                                    Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                        }
                    }
                    backup.placeInWorld(level, backupPos, backupPos,
                            new StructurePlaceSettings(), level.random, Block.UPDATE_ALL);
                }
                return false;
            }
            plot.minX = origin.getX();
            plot.minY = origin.getY();
            plot.minZ = origin.getZ();
            plot.maxX = origin.getX() + size.getX() - 1;
            plot.maxY = origin.getY() + size.getY() - 1;
            plot.maxZ = origin.getZ() + size.getZ() - 1;
            plot.shipId = id;
            ShipyardServer.clearPlotScaffolds(plot.index);
            for (var core : ShipCores.coresNear(level, origin,
                    Math.max(96.0D, Math.max(size.getX(), size.getZ())))) {
                core.setScanBounds(new ShipGeometry.Bounds(plot.minX, plot.minY, plot.minZ,
                        plot.maxX, plot.maxY, plot.maxZ));
                core.rescan(level);
            }
            ShipLibrary.Entry meta = ShipLibrary.readMeta(ShipLibrary.directory(id));
            if (meta != null) {
                plot.shipId = meta.id();
            }
            return true;
        } catch (IOException | RuntimeException | StackOverflowError err) {
            com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] load failed for {}: {}", id, err.toString());
            return false;
        }
    }

    /** 兼容早期模板/蓝图中的历史方块 ID（如 barotrauma:ship_core → barotrauma:sonar）。 */
    static void migrateLegacyPalette(CompoundTag tag) {
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < palette.size(); i++) {
            CompoundTag entry = palette.getCompound(i);
            if ("barotrauma:ship_core".equals(entry.getString("Name"))) {
                entry.putString("Name", "barotrauma:sonar");
            }
        }
    }

    private static final long MAX_FILE_BYTES = 64L * 1024L * 1024L;
    private static final long MAX_NBT_BYTES = 128L * 1024L * 1024L;

    static CompoundTag readLimited(Path file) throws IOException {
        try (InputStream raw = Files.newInputStream(file);
             GZIPInputStream gzip = new GZIPInputStream(raw);
             DataInputStream data = new DataInputStream(gzip)) {
            return NbtIo.read(data, new NbtAccounter(MAX_NBT_BYTES));
        }
    }

    static Vec3i tagSize(CompoundTag tag) {
        ListTag list = tag.getList("size", Tag.TAG_INT);
        if (list.size() != 3) {
            return Vec3i.ZERO;
        }
        return new Vec3i(list.getInt(0), list.getInt(1), list.getInt(2));
    }

    /**
     * 在真正放置前校验 palette 与每个方块坐标：
     * 只允许本模组的船体/设备方块，且不能越出当前地块（plot 为 null 时跳过地块边界限制）。
     */
    static boolean validStructureTag(CompoundTag tag, Vec3i size, BlockPos origin,
                                     ShipyardSavedData.Plot plot) {
        // 拒绝带多套 palettes 变体的外部结构，防止绕过单一 palette 白名单校验。
        if (tag.contains("palettes")) {
            return false;
        }
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        if (palette.isEmpty() || palette.size() > 4096) {
            return false;
        }
        boolean[] allowedState = new boolean[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            CompoundTag entry = palette.getCompound(i);
            String name = entry.getString("Name");
            ResourceLocation location = ResourceLocation.tryParse(name);
            if (location == null || !BuiltInRegistries.BLOCK.containsKey(location)) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] reject structure palette entry: unregistered block {}", name);
                return false;
            }
            Block block = BuiltInRegistries.BLOCK.get(location);
            BlockState state = block.defaultBlockState();
            // 空气允许出现在 palette 里（结构模板可能显式清空），其余必须是船体/设备（兼容旧档中的脚手架）。
            allowedState[i] = state.isAir()
                    || ModShipBlocks.isShipBlock(state)
                    || ModShipBlocks.isEquipment(state)
                    || ShipyardServer.isScaffold(state);
            if (!allowedState[i]) {
                com.opamb.barotrauma.BarotraumaMod.LOGGER.warn("[shipyard] reject structure palette entry: disallowed block {}", name);
                return false;
            }
        }
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        long cells = (long) size.getX() * size.getY() * size.getZ();
        if (blocks.size() > cells || blocks.size() > ShipGeometry.MAX_SCAN_BOUNDS_CELLS) {
            return false;
        }
        // 拒绝极端稀疏的大包围盒 NBT（例如声明 257×129×257 却仅数十个方块），防止主线程清场 DoS。
        if (cells > 131_072L && (long) blocks.size() * 64L < cells) {
            return false;
        }
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompound(i);
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            if (pos.size() != 3) {
                return false;
            }
            int x = pos.getInt(0);
            int y = pos.getInt(1);
            int z = pos.getInt(2);
            if (x < 0 || y < 0 || z < 0
                    || x >= size.getX() || y >= size.getY() || z >= size.getZ()) {
                return false;
            }
            int state = block.getInt("state");
            if (state < 0 || state >= palette.size() || !allowedState[state]) {
                return false;
            }
            if (plot != null && !ShipyardServer.insidePlot(plot, origin.offset(x, y, z))) {
                return false;
            }
            if (block.contains("nbt", Tag.TAG_COMPOUND)) {
                CompoundTag nbt = block.getCompound("nbt");
                // 剥离外部结构中可能夹带的命令/刷怪笼/战利品表等危险字段，同时限制单个方块实体 NBT 体积。
                nbt.remove("Command");
                nbt.remove("LootTable");
                nbt.remove("LootTableSeed");
                nbt.remove("SpawnData");
                nbt.remove("SpawnPotentials");
                if (nbt.toString().length() > 32_768) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean export(String id) {
        Path source = ShipLibrary.structurePath(id);
        if (!Files.isRegularFile(source)) {
            return false;
        }
        try {
            // 导出目录放在船库根目录之外，避免与名为 "exports" 的船只 ID 冲突。
            Path exports = ShipLibrary.root().getParent().resolve("shipyard-exports");
            Files.createDirectories(exports);
            Files.copy(source, exports.resolve(id + ".nbt"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static void clearAbovePlatform(ServerLevel level, ShipyardSavedData.Plot plot,
                                           BlockPos origin, Vec3i size) {
        ShipyardManager.purgeStrayPhysicsShips(level);
        // 先吸收并取消该地块残留的异步清场范围，避免快速连续载入（大船 A → 小船 C）时丢弃 A 的外围清理。
        int[] prevPending = ShipyardServer.takePendingClearBounds(plot.index);
        int minX = Math.min(plot.minX, origin.getX()) - 1;
        int minZ = Math.min(plot.minZ, origin.getZ()) - 1;
        int maxX = Math.max(plot.maxX, origin.getX() + size.getX()) + 1;
        int maxZ = Math.max(plot.maxZ, origin.getZ() + size.getZ()) + 1;
        int minY = plot.originY();
        int maxY = Math.max(plot.maxY, origin.getY() + size.getY()) + 1;
        if (prevPending != null) {
            minX = Math.min(minX, prevPending[0]);
            minY = Math.min(minY, Math.max(plot.originY(), prevPending[1]));
            minZ = Math.min(minZ, prevPending[2]);
            maxX = Math.max(maxX, prevPending[3]);
            maxY = Math.max(maxY, prevPending[4]);
            maxZ = Math.max(maxZ, prevPending[5]);
        }
        long vol = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (vol <= 131_072L) {
            for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            return;
        }
        // 大蓝图载入：无论放置区体积多大，先同步清理旧地块包围盒与放置区交集（仅扫已加载区块非空气格），
        // 绝不让旧船残块混入新蓝图空位；放置区之外的旧船外围交由代次受控的分 tick 队列清理。
        int pMinX = origin.getX() - 1;
        int pMinZ = origin.getZ() - 1;
        int pMaxX = origin.getX() + size.getX();
        int pMaxZ = origin.getZ() + size.getZ();
        int pMaxY = origin.getY() + size.getY();
        int oMinX = Math.max(pMinX, plot.minX - 1);
        int oMaxX = Math.min(pMaxX, plot.maxX + 1);
        int oMinZ = Math.max(pMinZ, plot.minZ - 1);
        int oMaxZ = Math.min(pMaxZ, plot.maxZ + 1);
        int oMaxY = Math.min(pMaxY, plot.maxY + 1);
        if (oMinX <= oMaxX && minY <= oMaxY && oMinZ <= oMaxZ) {
            for (BlockPos pos : BlockPos.betweenClosed(oMinX, minY, oMinZ, oMaxX, oMaxY, oMaxZ)) {
                if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        ShipyardServer.enqueuePlotClear(level, plot, minX, minY, minZ, maxX, maxY, maxZ,
                pMinX, minY, pMinZ, pMaxX, pMaxY, pMaxZ, false);
    }

    static boolean validSize(int x, int y, int z) {
        return x > 0 && y > 0 && z > 0
                && x <= ShipGeometry.MAX_SCAN_BOUNDS_SPAN
                && y <= ShipGeometry.MAX_SCAN_BOUNDS_SPAN
                && z <= ShipGeometry.MAX_SCAN_BOUNDS_SPAN
                && (long) x * y * z <= ShipGeometry.MAX_SCAN_BOUNDS_CELLS;
    }

    static int countShipBlocks(ServerLevel level, ShipyardSavedData.Plot plot) {
        int count = 0;
        for (BlockPos pos : BlockPos.betweenClosed(plot.minX, plot.originY(), plot.minZ,
                plot.maxX, plot.maxY, plot.maxZ)) {
            if (ModShipBlocks.isShipBlock(level.getBlockState(pos))) {
                count++;
            }
        }
        return count;
    }

    private static Map<String, Integer> deviceCounts(ServerLevel level, ShipyardSavedData.Plot plot) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(plot.minX, plot.originY(), plot.minZ,
                plot.maxX, plot.maxY, plot.maxZ)) {
            BlockState state = level.getBlockState(pos);
            if (!ModShipBlocks.isShipBlock(state)) {
                continue;
            }
            String key = state.getBlock().builtInRegistryHolder().key().location().getPath();
            counts.merge(key, 1, Integer::sum);
        }
        return counts;
    }
}
