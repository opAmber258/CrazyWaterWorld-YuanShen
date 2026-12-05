package com.opamb.barotrauma.world.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShipyardFeatureAndScaleTest {

    @Test
    void metricsSeriesComputesPercentilesAndReport() {
        ShipyardMetrics.resetCounters();
        for (int i = 1; i <= 100; i++) {
            ShipyardMetrics.VALIDATE.record(i * 1_000_000L);
        }
        assertEquals(100L, ShipyardMetrics.VALIDATE.count());
        assertTrue(ShipyardMetrics.VALIDATE.p50Ms() >= 49.0D && ShipyardMetrics.VALIDATE.p50Ms() <= 51.0D);
        assertTrue(ShipyardMetrics.VALIDATE.p95Ms() >= 94.0D && ShipyardMetrics.VALIDATE.p95Ms() <= 96.0D);
        String report = ShipyardMetrics.formatStatsReport(2, 1, 3);
        assertTrue(report.contains("queues[clear=2,pending=1,dirtyCores=3]"));
    }

    @Test
    void savedDataMigratesLegacySchemaAndPersistsMembers() {
        UUID owner = UUID.randomUUID();
        UUID builder = UUID.randomUUID();
        UUID visitor = UUID.randomUUID();

        ShipyardSavedData data = new ShipyardSavedData();
        ShipyardSavedData.Plot plot = data.allocate(owner);
        plot.members.put(builder, ShipyardSavedData.Plot.Role.BUILDER);
        plot.members.put(visitor, ShipyardSavedData.Plot.Role.VISITOR);
        plot.writeLockOwner = builder;
        plot.onboarded = true;

        CompoundTag saved = data.save(new CompoundTag());
        assertEquals(ShipyardSavedData.CURRENT_SCHEMA, saved.getInt("DataVersion"));

        ShipyardSavedData reloaded = ShipyardSavedData.load(saved);
        assertTrue(reloaded.joinPlot(builder, owner));
        assertTrue(reloaded.joinPlot(visitor, owner));
        ShipyardSavedData.Plot loadedPlot = reloaded.activePlot(builder);
        assertNotNull(loadedPlot);
        assertTrue(loadedPlot.onboarded);
        assertTrue(loadedPlot.canEdit(builder));
        assertFalse(loadedPlot.canEdit(owner)); // writeLockOwner == builder
        assertFalse(loadedPlot.canEdit(visitor));

        // Legacy tag without DataVersion loads cleanly and marks dirty for upgrade
        CompoundTag legacy = saved.copy();
        legacy.remove("DataVersion");
        ShipyardSavedData migrated = ShipyardSavedData.load(legacy);
        assertTrue(migrated.isDirty());
    }

    @Test
    void shipLibraryRejectsFutureSchema(@TempDir Path tempDir) throws Exception {
        Path meta = tempDir.resolve(ShipLibrary.META_FILE);
        Files.writeString(meta, "{\"schema\":999,\"id\":\"future_ship\",\"name\":\"Future\"}");
        assertNull(ShipLibrary.readMeta(tempDir));

        Files.writeString(meta, "{\"schema\":1,\"id\":\"old_ship\",\"name\":\"Old\",\"size\":[5,3,5],\"blocks\":12}");
        ShipLibrary.Entry old = ShipLibrary.readMeta(tempDir);
        assertNotNull(old);
        assertEquals("old_ship", old.id());
    }

    @Test
    void builtinSubmarineTagIsValidAndNonEmpty() {
        CompoundTag sub = ShipyardBuiltins.buildSubmarineTag(13, 6, 7);
        assertEquals(2, sub.getInt("BaroSchema"));
        assertTrue(sub.getList("blocks", 10).size() > 100);
        var palette = sub.getList("palette", 10);
        assertTrue(palette.size() >= 8);
        assertEquals("barotrauma:sonar", palette.getCompound(1).getString("Name"));
    }

    @Test
    void writeLockExpiresAfterTtlAndResetIncrementsEpoch() {
        UUID owner = UUID.randomUUID();
        UUID builder = UUID.randomUUID();
        ShipyardSavedData data = new ShipyardSavedData();
        ShipyardSavedData.Plot plot = data.allocate(owner);
        plot.members.put(builder, ShipyardSavedData.Plot.Role.BUILDER);
        plot.writeLockOwner = builder;
        plot.writeLockAtMs = System.currentTimeMillis() - 11L * 60_000L;

        assertTrue(plot.canEdit(owner));
        assertNull(plot.writeLockOwner);

        int prevEpoch = plot.projectEpoch;
        plot.resetForNewProject();
        assertEquals(prevEpoch + 1, plot.projectEpoch);
    }

    @Test
    void shipLibraryClipsTagAndScenarioToNetworkLimits(@TempDir Path tempDir) throws Exception {
        String longTag = "T".repeat(40);
        String longScenario = "S".repeat(50);
        Files.writeString(tempDir.resolve(ShipLibrary.META_FILE),
                "{\"schema\":2,\"id\":\"clip_test\",\"name\":\"Clip\",\"tag\":\"" + longTag
                        + "\",\"lastScenario\":\"" + longScenario + "\"}");
        ShipLibrary.Entry entry = ShipLibrary.readMeta(tempDir);
        assertNotNull(entry);
        assertEquals(24, entry.tag().length());
        assertEquals(32, entry.lastScenario().length());
    }

    @Test
    void repairShortestBridgeConnectsFiveBlockGap() {
        Set<BlockPos> hull = new HashSet<>();
        Set<BlockPos> targets = new HashSet<>();
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(6, 64, 0);
        hull.add(start);
        targets.add(target);

        List<BlockPos> bridge = ShipyardRepairService.shortestBridge(
                hull, targets, start, -10, 60, -10, 10, 70, 10, 64);
        assertEquals(5, bridge.size());
        for (BlockPos p : bridge) {
            assertEquals(64, p.getY());
            assertTrue(p.getX() >= 1 && p.getX() <= 5);
        }
    }

    @Test
    void testScenarioScoringProducesExpectedBounds() {
        var pass = ShipyardTestScenario.evaluate(
                ShipyardTestScenario.SPEED_RUN, true, true, 25_000L, 12.0D, -15.0D, 220.0D);
        assertEquals(100, pass.totalScore());

        var partial = ShipyardTestScenario.evaluate(
                ShipyardTestScenario.DIVE_SURFACE, true, false, 15_000L, 4.0D, -20.0D, 50.0D);
        assertTrue(partial.totalScore() > 0 && partial.totalScore() < 100);
    }
}
