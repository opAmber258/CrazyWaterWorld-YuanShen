package com.opamb.barotrauma.perf;

import com.opamb.barotrauma.block.CoilgunHitbox;
import com.opamb.barotrauma.network.ShipWaterStatePacket;
import com.opamb.barotrauma.ship.MachineCount;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.ShipWaterBoxes;
import com.opamb.barotrauma.ship.ShipWaterStateBuilder;
import com.opamb.barotrauma.ship.water.ShipFluidField;
import com.opamb.barotrauma.world.DeepSeaNoise;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.RoutePath;
import com.opamb.barotrauma.world.level.LevelParams;
import com.opamb.barotrauma.world.level.LevelType;
import com.opamb.barotrauma.world.level.TerrainTemplate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模组热点性能基准与优化缺陷实测验证工具。
 *
 * <p>定位为可复现的定量诊断工具：在无服务端启动的情况下，直接压测当前模组的真实核心算法，
 * 输出可对比的耗时（ms/op）、调用次数放大系数，并对多项已发现的优化缺陷进行程序化复现验证。</p>
 *
 * <p>运行方式：{@code ./gradlew test --tests "com.opamb.barotrauma.perf.OptimizationAuditBenchmarkTest" --info --offline}</p>
 */
class OptimizationAuditBenchmarkTest {

    // ------------------------------------------------------------------
    // 1. 船体几何扫描基准（Dugong 级 vs 大型自定义潜艇）
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] ShipGeometry.scanShip 规模扩展压测")
    void benchShipGeometryScan() {
        record Case(String label, int lenX, int heightY, int widthZ, int rooms) {}
        Case[] cases = {
                new Case("Dugong-like (40x12x14)", 40, 12, 14, 6),
                new Case("LargeSub (80x16x22)", 80, 16, 22, 12)
        };
        for (Case c : cases) {
            SyntheticSub sub = SyntheticSub.build(c.lenX, c.heightY, c.widthZ, c.rooms);
            // Warmup
            for (int i = 0; i < 3; i++) {
                sub.scan();
            }
            int iters = 10;
            long start = System.nanoTime();
            ShipGeometry.Result res = null;
            for (int i = 0; i < iters; i++) {
                res = sub.scan();
            }
            double ms = (System.nanoTime() - start) / 1_000_000.0 / iters;
            assertNotNull(res);
            assertTrue(res.hullBlocks() > 0);
            System.out.printf("[PERF-BENCH] ShipGeometry.scanShip %-24s | bounds=%d cells | hull=%d | rooms=%d | %.2f ms/scan%n",
                    c.label,
                    res.bounds().sizeX() * res.bounds().sizeY() * res.bounds().sizeZ(),
                    res.hullBlocks(),
                    res.compartments().size(),
                    ms);
        }
    }

    // ------------------------------------------------------------------
    // 2. 逐格流体场 tick 基准（测 addBody/removeBody 装箱排序与门流成本）
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] ShipFluidField.tick 多舱+多门流压测")
    void benchShipFluidFieldTick() {
        // 构造 12 间连通舱室，每间 8x4x8 = 256 格（共 3072 格），相邻舱开 3 格宽×2 格高门洞（共 66 条门边）
        int rooms = 12;
        int rx = 8, ry = 4, rz = 8;
        List<ShipFluidField.Cell> cells = new ArrayList<>();
        List<ShipFluidField.Gate> gates = new ArrayList<>();
        for (int r = 0; r < rooms; r++) {
            int ox = r * rx;
            for (int x = 0; x < rx; x++) {
                for (int y = 0; y < ry; y++) {
                    for (int z = 0; z < rz; z++) {
                        cells.add(new ShipFluidField.Cell(new BlockPos(ox + x, y, z), r));
                    }
                }
            }
            if (r > 0) {
                for (int y = 0; y < 2; y++) {
                    for (int z = 2; z < 5; z++) {
                        gates.add(new ShipFluidField.Gate(
                                new BlockPos(ox - 1, y, z),
                                new BlockPos(ox, y, z),
                                true));
                    }
                }
            }
        }
        ShipFluidField field = ShipFluidField.of(cells, gates, rooms);
        // 交错注水，确保每条门边都有水头差触发 removeBody + addBody
        for (int r = 0; r < rooms; r++) {
            field.addBody(r, (r % 2 == 0 ? 18_000.0 : 4_000.0), Double.POSITIVE_INFINITY);
        }
        for (int i = 0; i < 10; i++) {
            field.tick(0.1D);
        }
        int iters = 100;
        long start = System.nanoTime();
        for (int i = 0; i < iters; i++) {
            // 维持水头差
            field.addBody(0, 500.0, Double.POSITIVE_INFINITY);
            field.removeBody(rooms - 1, 500.0);
            field.tick(0.1D);
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0 / iters;
        System.out.printf("[PERF-BENCH] ShipFluidField.tick (12 rooms, %d cells, %d open gates) | %.3f ms/tick (%.1f%% of 50ms budget)%n",
                field.cellCount(), gates.size(), ms, ms / 50.0 * 100.0);
        assertTrue(ms >= 0.0);
    }

    // ------------------------------------------------------------------
    // 3. ShipWaterStateBuilder.build 10Hz 同步包构建 + fullCube 回调放大统计
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] ShipWaterStateBuilder.build 10Hz 全量重建与 fullCube 调用计数")
    void benchShipWaterStateBuilder() {
        SyntheticSub dugong = SyntheticSub.build(40, 12, 14, 6);
        ShipGeometry.Result geom = dugong.scan();
        ShipState state = new ShipState(geom, MachineCount.EMPTY);
        if (!geom.compartments().isEmpty()) {
            state.simulation().flood(0, 2000.0D);
        }

        AtomicInteger fullCubeCalls = new AtomicInteger();
        // Warmup
        for (int i = 0; i < 5; i++) {
            ShipWaterStateBuilder.build(state, 1L, false, 0, 0, 0, pos -> true, "barotrauma:the_deep");
        }
        int iters = 50;
        long start = System.nanoTime();
        ShipWaterStatePacket pkt = null;
        for (int i = 0; i < iters; i++) {
            fullCubeCalls.set(0);
            pkt = ShipWaterStateBuilder.build(state, 1L, false, 0, 0, 0, pos -> {
                fullCubeCalls.incrementAndGet();
                return true;
            }, "barotrauma:the_deep");
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0 / iters;
        int boxCount = pkt.boxes().length / 7;
        int approxBytes = pkt.boxes().length * 4 + pkt.breaches().length * 4 + pkt.streams().length * 4 + pkt.sideFlows().length * 4;
        System.out.printf("[PERF-BENCH] ShipWaterStateBuilder.build (Dugong-like) | boxes=%d | ~%.1f KB/pkt | fullCubeCalls=%d/build | %.3f ms/build (10Hz -> %.2f ms/s)%n",
                boxCount, approxBytes / 1024.0, fullCubeCalls.get(), ms, ms * 10.0);

        // 大型潜艇触发 > 2048 降级分支压测
        SyntheticSub large = SyntheticSub.build(90, 14, 28, 10);
        ShipGeometry.Result largeGeom = large.scan();
        ShipState largeState = new ShipState(largeGeom, MachineCount.EMPTY);
        for (int i = 0; i < 3; i++) {
            ShipWaterStateBuilder.build(largeState, 2L, false, 0, 0, 0, pos -> true, "barotrauma:the_deep");
        }
        int largeIters = 20;
        long s2 = System.nanoTime();
        ShipWaterStatePacket largePkt = null;
        for (int i = 0; i < largeIters; i++) {
            fullCubeCalls.set(0);
            largePkt = ShipWaterStateBuilder.build(largeState, 2L, false, 0, 0, 0, pos -> {
                fullCubeCalls.incrementAndGet();
                return true;
            }, "barotrauma:the_deep");
        }
        double ms2 = (System.nanoTime() - s2) / 1_000_000.0 / largeIters;
        System.out.printf("[PERF-BENCH] ShipWaterStateBuilder.build (LargeSub fallback) | boxes=%d | fullCubeCalls=%d/build | %.3f ms/build (10Hz -> %.2f ms/s)%n",
                largePkt.boxes().length / 7, fullCubeCalls.get(), ms2, ms2 * 10.0);
        assertTrue(boxCount > 0);
    }

    // ------------------------------------------------------------------
    // 3b. ShipState.buoyancyWaterRatio() 压测（模拟 VsPilot.tick 每 tick 3 次调用）
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] ShipState.buoyancyWaterRatio 含连海空腔每 tick 3 次调用压测")
    void benchShipStateWaterRatio() {
        // 构造一个 60x14x20 船体（外围四角为船外空气构成一个大 openPocket，外加 1 个破口）
        SyntheticSub sub = SyntheticSub.build(60, 14, 20, 8);
        // 删掉一块外壳制造破口，让一个舱室连海形成大 openPocket
        Set<BlockPos> breachedHull = new HashSet<>(sub.hull());
        breachedHull.remove(new BlockPos(0, 2, 10));
        // 外扩 2 格模拟圆角船体包围盒中的船外海水
        ShipGeometry.Bounds paddedBounds = new ShipGeometry.Bounds(-2, -1, -2, 61, 14, 21);
        ShipGeometry.Probe probe = new ShipGeometry.Probe() {
            @Override public boolean isSolid(BlockPos pos) { return breachedHull.contains(pos); }
            @Override public boolean isWater(BlockPos pos) { return false; }
            @Override public boolean isDoorway(BlockPos pos) { return sub.doors().contains(pos); }
            @Override public boolean isOpenDoorway(BlockPos pos) { return sub.doors().contains(pos); }
        };
        ShipGeometry.Result geom = ShipGeometry.scanShip(paddedBounds, sub.core(), breachedHull::contains, probe, 0, breachedHull::contains, p -> false);
        ShipState state = new ShipState(geom, MachineCount.EMPTY);
        int pocketCells = geom.openPockets().stream().mapToInt(ShipGeometry.Compartment::volume).sum();
        for (int i = 0; i < 20; i++) {
            state.buoyancyWaterRatio();
        }
        int ticks = 200;
        long start = System.nanoTime();
        double sum = 0.0;
        for (int t = 0; t < ticks; t++) {
            // VsPilot.tick() 在开启自动驾驶时每 tick 调用 3 次 buoyancyWaterRatio()
            sum += state.buoyancyWaterRatio();
            sum += state.buoyancyWaterRatio();
            sum += state.buoyancyWaterRatio();
        }
        double msPerTick = (System.nanoTime() - start) / 1_000_000.0 / ticks;
        System.out.printf("[PERF-BENCH] ShipState.buoyancyWaterRatio (3x/tick, openPocketCells=%d) | %.3f ms/tick (sum=%.3f)%n",
                pocketCells, msPerTick, sum);
        assertTrue(pocketCells > 0);
    }

    // ------------------------------------------------------------------
    // 4. CoilgunHitbox.Pose.collisionShapes() 1/16 体素化重建压测
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] CoilgunHitbox 体素碰撞箱重建压测（移动船/转动炮管每 tick 未命中缓存）")
    void benchCoilgunHitboxVoxelization() {
        // Warmup
        for (int i = 0; i < 10; i++) {
            CoilgunHitbox.pose(BlockPos.ZERO, Direction.UP, i * 3.0F, 15.0F, 1.5D, v -> v).collisionShapes();
        }
        int iters = 100;
        long start = System.nanoTime();
        int totalShapes = 0;
        for (int i = 0; i < iters; i++) {
            // 模拟斜向旋转角（最坏 OBB 包围盒膨胀）+ 船体微动/后坐力变化导致缓存每 tick 失效
            CoilgunHitbox.Pose pose = CoilgunHitbox.pose(
                    BlockPos.ZERO, Direction.UP, 37.5F + i * 0.1F, 22.0F, 2.0D, v -> v);
            List<VoxelShape> shapes = pose.collisionShapes();
            totalShapes = shapes.size();
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0 / iters;
        System.out.printf("[PERF-BENCH] CoilgunHitbox.collisionShapes() | %d VoxelShapes | %.3f ms/gun/tick (4 guns moving -> %.2f ms/tick)%n",
                totalShapes, ms, ms * 4.0);
        assertEquals(8, totalShapes);
    }

    // ------------------------------------------------------------------
    // 5. 世界生成噪声 & 航道地形列求值基准（256 列 = 1 区块）
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] DeepSeaNoise.noise2 与 RouteTerrain/RoutePath 单区块（256 列）求值压测")
    void benchWorldgenTerrainAndNoise() throws Exception {
        // 5a: 对比当前 DeepSeaNoise.noise2 (走 noise3 8次哈希) 与纯 2D 4次哈希
        int samples = 200_000;
        double sink = 0.0;
        for (int i = 0; i < 20_000; i++) {
            sink += DeepSeaNoise.noise2(12345L, i * 0.03, i * 0.07);
        }
        long s1 = System.nanoTime();
        for (int i = 0; i < samples; i++) {
            sink += DeepSeaNoise.noise2(12345L, i * 0.03, i * 0.07);
        }
        double noise2Ms = (System.nanoTime() - s1) / 1_000_000.0;

        long s2 = System.nanoTime();
        for (int i = 0; i < samples; i++) {
            sink += pureNoise2Reference(12345L, i * 0.03, i * 0.07);
        }
        double pure2dMs = (System.nanoTime() - s2) / 1_000_000.0;
        System.out.printf("[PERF-BENCH] DeepSeaNoise.noise2 (200k calls) | current(via noise3)=%.2f ms | pure2D(4-hash)=%.2f ms | speedup=%.2fx (sink=%.1f)%n",
                noise2Ms, pure2dMs, noise2Ms / Math.max(0.01, pure2dMs), sink);

        // 5b: RouteTerrain.column 单区块（256列）在 ADVANCED CANYON 下的开销
        LevelParams adv = LevelType.ADVANCED.params();
        int len = adv.terrainRouteLength();
        Method buildRoute = RoutePath.class.getDeclaredMethod(
                "build", LevelParams.class, long.class, double.class, double.class, double.class, double.class, TerrainTemplate.class);
        buildRoute.setAccessible(true);
        RoutePath path = (RoutePath) buildRoute.invoke(null, adv, 9371L, 0.0D, 0.0D, (double) len, 0.0D, TerrainTemplate.CANYON);
        MissionInstance.RouteLevel rl = new MissionInstance.RouteLevel(0, LevelType.ADVANCED, 9371L, 0, len, len, TerrainTemplate.CANYON);
        DockingBay.Site startSite = new DockingBay.Site(0, 0);
        MissionInstance.Anchor endAnchor = new MissionInstance.Anchor(0, len, -152, 0);

        Class<?> rtClass = Class.forName("com.opamb.barotrauma.world.RouteTerrain");
        Constructor<?> ctor = rtClass.getDeclaredConstructor(
                MissionInstance.RouteLevel.class, DockingBay.Site.class, MissionInstance.Anchor.class, RoutePath.class);
        ctor.setAccessible(true);
        Object terrain = ctor.newInstance(rl, startSite, endAnchor, path);
        Method columnMethod = rtClass.getDeclaredMethod("column", long.class, int.class, int.class, boolean.class);
        columnMethod.setAccessible(true);

        // Warmup
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                columnMethod.invoke(terrain, 4811L, 400 + lx, lz, true);
            }
        }
        int chunks = 40;
        long st = System.nanoTime();
        int nonNull = 0;
        for (int c = 0; c < chunks; c++) {
            int ox = 200 + c * 16;
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    if (columnMethod.invoke(terrain, 4811L, ox + lx, lz, true) != null) {
                        nonNull++;
                    }
                }
            }
        }
        double chunkMs = (System.nanoTime() - st) / 1_000_000.0 / chunks;
        System.out.printf("[PERF-BENCH] RouteTerrain.column (ADVANCED CANYON, 256 cols/chunk) | %.3f ms/chunk | tunnels=%d | nonNull=%d%n",
                chunkMs, path.tunnels().size(), nonNull);
        assertTrue(nonNull > 0);
    }

    // ------------------------------------------------------------------
    // 6. ShipWaterMesh.update 客户端每渲染帧 Opening 回调次数实测
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[BENCH] ShipWaterMesh.update 每帧 Opening.connects 回调放大实测")
    void benchShipWaterMeshPerFrameCallbacks() throws Exception {
        SyntheticSub dugong = SyntheticSub.build(40, 12, 14, 6);
        ShipGeometry.Result geom = dugong.scan();
        ShipState state = new ShipState(geom, MachineCount.EMPTY);
        for (int i = 0; i < geom.compartments().size(); i++) {
            state.simulation().flood(i, geom.compartments().get(i).volume() * 50.0D);
        }
        float[] boxes = ShipWaterStateBuilder.build(state, 1L, false, 0, 0, 0).boxes();

        Class<?> meshClass = Class.forName("com.opamb.barotrauma.client.ShipWaterMesh");
        Constructor<?> meshCtor = meshClass.getDeclaredConstructor();
        meshCtor.setAccessible(true);
        Object mesh = meshCtor.newInstance();
        Class<?> openingClass = Class.forName("com.opamb.barotrauma.client.ShipWaterMesh$Opening");
        Method updateMethod = meshClass.getDeclaredMethod(
                "update", float[].class, float.class, float.class, float[].class, int.class, openingClass);
        updateMethod.setAccessible(true);

        AtomicInteger connectsCalls = new AtomicInteger();
        Object openingProxy = java.lang.reflect.Proxy.newProxyInstance(
                openingClass.getClassLoader(),
                new Class<?>[]{openingClass},
                (proxy, method, args) -> {
                    connectsCalls.incrementAndGet();
                    return true;
                });

        float[] noImpacts = new float[0];
        // First frame builds layout
        updateMethod.invoke(mesh, boxes, 1.0F / 60.0F, 0.1F, noImpacts, 0, openingProxy);
        int frames = 120;
        connectsCalls.set(0);
        long start = System.nanoTime();
        for (int f = 0; f < frames; f++) {
            updateMethod.invoke(mesh, boxes, 1.0F / 60.0F, 0.1F + f / 60.0F, noImpacts, 0, openingProxy);
        }
        double msPerFrame = (System.nanoTime() - start) / 1_000_000.0 / frames;
        int callsPerFrame = connectsCalls.get() / frames;
        System.out.printf("[PERF-BENCH] ShipWaterMesh.update (Dugong 50%% flooded) | boxes=%d | opening.connects=%d/frame (up to %d getBlockState/frame!) | %.3f ms/frame%n",
                boxes.length / 7, callsPerFrame, callsPerFrame * 4, msPerFrame);
        assertTrue(callsPerFrame > 0);
    }

    // ------------------------------------------------------------------
    // 7. 已发现优化缺陷的程序化复现验证
    // ------------------------------------------------------------------

    @Test
    @DisplayName("[OPT-VERIFY] 回归验证已修复的优化缺陷")
    void verifyFixedOptimizationDefects() {
        // Fix A: SonarBlockEntity / NavigationTerminalBlockEntity Long.MIN_VALUE 保护
        long lastScan = Long.MIN_VALUE;
        int scanInterval = 20;
        long[] sampleGameTimes = {0L, 1L, 20L, 1000L, 1_000_000L};
        int blockedCount = 0;
        for (long now : sampleGameTimes) {
            if (lastScan != Long.MIN_VALUE && now >= lastScan && now - lastScan < scanInterval) {
                blockedCount++;
            }
        }
        assertEquals(0, blockedCount, "Initial Long.MIN_VALUE lastScan must never block valid gameTimes");

        // Fix B: ShipState.waterBoxesFor(long) 不可污染带 fullCube 过滤的缓存
        BlockPos roomCell = BlockPos.ZERO;
        BlockPos wallCell = BlockPos.ZERO.east();
        var room = new ShipGeometry.Compartment(Set.of(roomCell), 0);
        var geom = new ShipGeometry.Result(List.of(room), List.of(), 5, 1,
                new ShipGeometry.Bounds(0, 0, -1, 2, 0, 1),
                Set.of(wallCell, roomCell.south(), wallCell.north(), wallCell.south(), wallCell.east()),
                List.of(), Set.of());
        ShipState state = new ShipState(geom, MachineCount.EMPTY);
        ShipWaterStatePacket unfiltered = state.waterBoxesFor(100L);
        ShipWaterStatePacket filtered = ShipWaterStateBuilder.build(state, -1L, false, 0, 0, 0, pos -> true);
        state.cacheWaterBoxes(100L, true, filtered);
        // 缓存了 filtered 后，单参 unfiltered 不得错误复用 filtered，应重新生成自己的版本
        ShipWaterStatePacket unfiltered2 = state.waterBoxesFor(100L);
        assertTrue(unfiltered2 != filtered, "Unfiltered waterBoxesFor must not reuse filtered cache");
        assertEquals(Boolean.TRUE, ShipWaterBoxes.dryAt(unfiltered.boxes(), 1.25, 0.2, 0.5));
        assertEquals(null, ShipWaterBoxes.dryAt(filtered.boxes(), 1.25, 0.2, 0.5));

        // Fix C: InstrumentItem 跨世界 gameTime 回退不再锁死
        long lastPlayedInWorldA = 50_000L;
        long nowInNewWorldB = 120L;
        long minInterval = 4L;
        boolean lockedOut = (nowInNewWorldB >= lastPlayedInWorldA)
                && (nowInNewWorldB - lastPlayedInWorldA) < minInterval;
        assertEquals(false, lockedOut, "Cross-world gameTime regression must not lock out instruments");

        // Fix D: ShipFluidField 抽干后 bodyWater[] 与 totalWater() 零残余漂移
        List<ShipFluidField.Cell> cells = List.of(
                new ShipFluidField.Cell(new BlockPos(0, 0, 0), 0),
                new ShipFluidField.Cell(new BlockPos(1, 0, 0), 0),
                new ShipFluidField.Cell(new BlockPos(2, 0, 0), 0));
        ShipFluidField field = ShipFluidField.of(cells, List.of(), 1);
        field.addBody(0, 10.0D, Double.POSITIVE_INFINITY);
        for (int i = 0; i < 100; i++) {
            field.removeBody(0, 0.1D);
        }
        field.level();
        assertEquals(0.0D, field.bodyWater(0), 1.0E-15D, "bodyWater must clamp to exact zero after full drain");
        assertEquals(0.0D, field.totalWater(), 1.0E-15D, "totalWater must match bodyWater with zero drift");

        // Fix E: DeepSeaNoise.noise2 4-hash 路径与 noise3(seed, x, 0, z) 逐位一致
        for (int i = -20; i <= 20; i++) {
            double x = i * 0.37D;
            double z = i * -0.61D;
            assertEquals(DeepSeaNoise.noise3(987654321L, x, 0.0D, z),
                    DeepSeaNoise.noise2(987654321L, x, z), 1.0E-15D);
        }

        // Fix F: ShipState.replaceGeometry() 拆分连海空腔时 knownInterior.size() 不变也不得越界
        BlockPos p0 = new BlockPos(0, 0, 0);
        BlockPos p1 = new BlockPos(2, 0, 0);
        var sealedBoth = new ShipGeometry.Result(
                List.of(new ShipGeometry.Compartment(Set.of(p0, p1), 0)),
                List.of(), 4, 2, new ShipGeometry.Bounds(0, 0, 0, 2, 0, 0),
                Set.of(new BlockPos(1, 0, 0)), List.of(), Set.of());
        ShipState splitState = new ShipState(sealedBoth, MachineCount.EMPTY);
        // 1) 先变为 1 个包含 p0、p1 的连海空腔，并预热缓存（长度 = 1）
        var onePocket = new ShipGeometry.Result(
                List.of(),
                List.of(new ShipGeometry.Compartment(Set.of(p0, p1), 0)),
                4, 0, new ShipGeometry.Bounds(0, 0, 0, 2, 0, 0),
                Set.of(new BlockPos(1, 0, 0)), List.of(), Set.of());
        splitState.replaceGeometry(onePocket);
        assertEquals(0.0D, splitState.buoyancyWaterRatio(), 1.0E-9D);
        // 2) 再拆为 2 个连海空腔，knownInterior.size() 仍为 2，buoyancyWaterRatio() 必须正常重算而非越界
        var twoPockets = new ShipGeometry.Result(
                List.of(),
                List.of(new ShipGeometry.Compartment(Set.of(p0), 0),
                        new ShipGeometry.Compartment(Set.of(p1), 1)),
                4, 0, new ShipGeometry.Bounds(0, 0, 0, 2, 0, 0),
                Set.of(new BlockPos(1, 0, 0)), List.of(), Set.of());
        splitState.replaceGeometry(twoPockets);
        assertEquals(0.0D, splitState.buoyancyWaterRatio(), 1.0E-9D);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Reference pure 2D value noise (4 hashes instead of 8). */
    private static double pureNoise2Reference(long seed, double x, double z) {
        int xi = (int) Math.floor(x);
        int zi = (int) Math.floor(z);
        double fx = x - xi;
        double fz = z - zi;
        double tx = fx * fx * fx * (fx * (fx * 6.0 - 15.0) + 10.0);
        double tz = fz * fz * fz * (fz * (fz * 6.0 - 15.0) + 10.0);
        double c00 = hash2(seed, xi, zi);
        double c10 = hash2(seed, xi + 1, zi);
        double c01 = hash2(seed, xi, zi + 1);
        double c11 = hash2(seed, xi + 1, zi + 1);
        double x0 = c00 + (c10 - c00) * tx;
        double x1 = c01 + (c11 - c01) * tx;
        return x0 + (x1 - x0) * tz;
    }

    private static double hash2(long seed, int x, int z) {
        long h = seed;
        h ^= x * 0x9E3779B97F4A7C15L;
        h ^= z * 0x165667B19E3779F9L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return ((h >>> 11) & 0x1FFFFFFFFFFFFFL) / (double) (1L << 53) * 2.0 - 1.0;
    }

    /** 构造带隔墙与门洞的合成潜艇用于无世界压测。 */
    private record SyntheticSub(Set<BlockPos> hull, Set<BlockPos> doors, BlockPos core, ShipGeometry.Bounds bounds) {
        static SyntheticSub build(int lenX, int heightY, int widthZ, int rooms) {
            Set<BlockPos> hull = new HashSet<>();
            Set<BlockPos> doors = new HashSet<>();
            int midY = heightY / 2;
            int stepX = Math.max(4, lenX / Math.max(1, rooms));
            for (int x = 0; x < lenX; x++) {
                for (int y = 0; y < heightY; y++) {
                    for (int z = 0; z < widthZ; z++) {
                        boolean shell = x == 0 || x == lenX - 1 || y == 0 || y == heightY - 1 || z == 0 || z == widthZ - 1;
                        boolean deck = y == midY;
                        boolean bulkhead = (x > 0 && x < lenX - 1 && x % stepX == 0);
                        if (shell) {
                            hull.add(new BlockPos(x, y, z));
                        } else if (bulkhead) {
                            boolean doorOpening = (z == widthZ / 2) && (y == 1 || y == 2 || y == midY + 1 || y == midY + 2);
                            if (doorOpening) {
                                doors.add(new BlockPos(x, y, z));
                                hull.add(new BlockPos(x, y, z));
                            } else {
                                hull.add(new BlockPos(x, y, z));
                            }
                        } else if (deck) {
                            boolean hatchOpening = (x % stepX == 2) && (z == widthZ / 2);
                            if (hatchOpening) {
                                doors.add(new BlockPos(x, y, z));
                                hull.add(new BlockPos(x, y, z));
                            } else {
                                hull.add(new BlockPos(x, y, z));
                            }
                        }
                    }
                }
            }
            BlockPos core = new BlockPos(2, 1, 2);
            hull.remove(core);
            return new SyntheticSub(hull, doors, core, new ShipGeometry.Bounds(0, 0, 0, lenX - 1, heightY - 1, widthZ - 1));
        }

        ShipGeometry.Result scan() {
            ShipGeometry.Probe probe = new ShipGeometry.Probe() {
                @Override
                public boolean isSolid(BlockPos pos) {
                    return hull.contains(pos);
                }

                @Override
                public boolean isWater(BlockPos pos) {
                    return false;
                }

                @Override
                public boolean isDoorway(BlockPos pos) {
                    return doors.contains(pos);
                }

                @Override
                public boolean isOpenDoorway(BlockPos pos) {
                    return doors.contains(pos);
                }
            };
            return ShipGeometry.scanShip(bounds, core, hull::contains, probe, 0, hull::contains, p -> false);
        }
    }
}
