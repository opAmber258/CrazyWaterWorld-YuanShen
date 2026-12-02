package com.opamb.barotrauma.world;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.ReactorBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.sonar.SonarScan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeaconStationGameTests {
    @GameTest(batch = "beacon_station", template = "empty_16x8x16", timeoutTicks = 500)
    public static void stationUsesLiveSonarModeAndGrid(GameTestHelper helper) {
        var deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        var original = CampaignState.get(deep).map();
        var map = GeneratedCampaignMap.generate("20261130");
        var edge = map.edge(63, 76);
        CampaignLevels.setServerMap(map);
        BlockPos sonar;
        try {
            var connection = CampaignLevels.connection(63, 76);
            var generator = (DeepSeaChunkGenerator) deep.getChunkSource().getGenerator();
            long terrainSeed = generator.terrainSeed(deep);
            var route = connection.level(terrainSeed);
            MissionInstance.publishRoute(route, route.slot(), false, true);
            sonar = BeaconStation.prepare(deep, edge, terrainSeed);
        } finally {
            CampaignLevels.setServerMap(original);
            MissionInstance.publishRoute(null, Integer.MIN_VALUE, true, true);
        }
        helper.assertTrue(sonar != null, "固定航段没有放置信标");
        var core = (ShipCoreBlockEntity) deep.getBlockEntity(sonar);
        helper.assertTrue(core.state() != null, "信标未扫描出船体");
        var bounds = core.scanBounds();
        BlockPos min = new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
        BlockPos max = new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ());
        ReactorBlockEntity reactor = null;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (deep.getBlockEntity(pos) instanceof ReactorBlockEntity candidate) {
                reactor = candidate;
                break;
            }
        }
        helper.assertTrue(reactor != null, "模板缺失反应堆");
        helper.assertTrue(!BeaconStation.working(deep, sonar) && reactor.isEmpty(), "停机模板应无燃料");
        reactor.setItem(0, new ItemStack(ModItems.URANIUM_FUEL_ROD.get()));
        reactor.setAutoTemp(true);
        reactor.setPowerOn(true);
        core.setSonarMode(SonarScan.Mode.ACTIVE, core.sonarCycle().range(), core.sonarCycle().direction());
        var source = reactor;
        helper.succeedWhen(() -> {
            // GameTest 玩家不在深海维度，该维度无玩家满 300 刻会跳过方块实体 tick。
            deep.resetEmptyTime();
            helper.assertTrue(BeaconStation.working(deep, sonar), "主动声呐尚未达到 50% 电压，当前 "
                    + core.operatingVoltage(deep, core.state(), false) + "，反应堆 "
                    + source.generatedKw() + " / " + source.lastLoadKw() + " kW，温度 "
                    + source.state().temperature() + "，接线盒接通 "
                    + core.state().simulation().boxConnected(core.powerBox()));
            core.setSonarMode(SonarScan.Mode.PASSIVE, core.sonarCycle().range(), core.sonarCycle().direction());
            helper.assertTrue(!BeaconStation.working(deep, sonar), "切回被动后仍判定在传输");
            BeaconStation.keepLoaded(deep, sonar, false);
        });
    }
}
