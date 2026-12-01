package com.opamb.barotrauma.campaign;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 战役存档：共享资金、快照/回档、NBT 往返。 */
class CampaignStateTest {

    @Test
    void passedConnectionRecordsCrossingInEitherDirectionAndSurvivesReload() {
        var state = new CampaignState();
        long edge = CampaignMap.edgeKey(0, 1);
        state.beginTravel(1, 42L);
        state.finishTravel(0, true);
        assertTrue(state.passed().isEmpty(), "从起点返港时没有通过整条航线");

        state.beginTravel(1, 84L);
        state.arrive();
        state = CampaignState.load(state.save(new CompoundTag()));
        assertEquals(java.util.Set.of(edge), state.passed());

        state.beginTravel(0, 126L);
        state.arrive();
        assertEquals(java.util.Set.of(edge), state.passed(), "返程使用同一条无向边");
    }

    @Test
    void olderCampaignHasNoInventedPassageHistory() {
        var state = new CampaignState();
        state.beginTravel(1, 42L);
        state.arrive();
        CompoundTag legacy = state.save(new CompoundTag());
        legacy.getCompound("core").remove("passed");
        var restored = CampaignState.load(legacy);
        assertEquals(1, restored.currentNode());
        assertTrue(restored.visited().contains(1));
        assertTrue(restored.passed().isEmpty());
    }

    @Test
    @DisplayName("出发后未抵达时回档恢复节点/资金/轮数/阶段")
    void rollbackRestoresBeforeArrival() {
        CampaignState state = new CampaignState();
        int startNode = state.currentNode();
        int startCredits = state.credits();

        state.takeSnapshot();
        state.addCredits(500);
        state.beginTravel(1, 100L);

        assertTrue(state.rollback());
        assertEquals(startNode, state.currentNode());
        assertEquals(startCredits, state.credits());
        assertEquals(0, state.roundsCompleted());
        assertEquals(RoundPhase.AT_NODE, state.round().phase());
    }

    @Test
    @DisplayName("抵达后清除出发快照，不能再回档撤销抵达")
    void arriveClearsSnapshot() {
        CampaignState state = new CampaignState();
        int startCredits = state.credits();

        state.takeSnapshot();
        state.addCredits(500);
        state.beginTravel(1, 100L);
        state.arrive();

        assertEquals(1, state.currentNode());
        assertEquals(startCredits + 500, state.credits());
        assertEquals(1, state.roundsCompleted());

        assertFalse(state.rollback());
        assertEquals(1, state.currentNode());
        assertEquals(startCredits + 500, state.credits());
        assertEquals(1, state.roundsCompleted());
        assertEquals(RoundPhase.AT_NODE, state.round().phase());
    }

    @Test
    @DisplayName("没有快照时回档失败")
    void rollbackWithoutSnapshotFails() {
        CampaignState state = new CampaignState();
        assertFalse(state.rollback());
    }

    @Test
    @DisplayName("资金不能扣成负数")
    void creditsCannotGoNegative() {
        CampaignState state = new CampaignState();
        assertTrue(state.spendCredits(100));
        assertFalse(state.spendCredits(Integer.MAX_VALUE));
        assertTrue(state.credits() >= 0);
    }

    @Test
    @DisplayName("NBT 往返保留核心状态和下潜阶段")
    void nbtRoundTrip() {
        CampaignState state = new CampaignState();
        state.addCredits(250);
        state.beginTravel(1, 42L);

        CompoundTag tag = state.save(new CompoundTag());
        CampaignState restored = CampaignState.load(tag);

        assertEquals(state.currentNode(), restored.currentNode());
        assertEquals(state.credits(), restored.credits());
        assertEquals(RoundPhase.DIVING, restored.round().phase());
        assertEquals(1, restored.round().destination());
        assertTrue(restored.visited().contains(state.currentNode()));
    }

    @Test
    void connectionAndStationPersistSeparately() {
        CampaignState state = new CampaignState();
        state.beginTravel(1, 42L);
        state.setInstance(-32768, -152, 0);
        state.round().updateConnection(true);
        state = CampaignState.load(state.save(new CompoundTag()));
        assertTrue(state.round().connection());
        assertEquals(-32768, state.round().instanceX());

        state.finishTravel(1, true);
        state = CampaignState.load(state.save(new CompoundTag()));
        assertEquals(1, state.round().stationNode());
        assertFalse(state.round().connection());
        assertFalse(state.round().hasInstance());
        assertEquals(RoundPhase.AT_NODE, state.round().phase());
    }

    @Test
    @DisplayName("NBT 往返保留快照：重进后仍能回档")
    void snapshotSurvivesNbt() {
        CampaignState state = new CampaignState();
        int creditsBefore = state.credits();
        state.takeSnapshot();
        state.addCredits(1000);
        assertNotEquals(creditsBefore, state.credits());

        CampaignState restored = CampaignState.load(state.save(new CompoundTag()));
        assertTrue(restored.hasSnapshot());
        assertTrue(restored.rollback());
        assertEquals(creditsBefore, restored.credits());
    }
}
