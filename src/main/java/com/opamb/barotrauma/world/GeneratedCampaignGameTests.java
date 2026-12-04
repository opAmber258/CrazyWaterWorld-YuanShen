package com.opamb.barotrauma.world;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import com.opamb.barotrauma.world.level.LevelType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GeneratedCampaignGameTests {
    @GameTest(batch = "generated_campaign_passages", template = "empty_16x8x16", timeoutTicks = 400)
    public static void ridgeTransitionGeneratesActualRoute(GameTestHelper helper) {
        ServerLevel deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        var saved = CampaignState.get(deep).map();
        var map = GeneratedCampaignMap.generate("20261130");
        CampaignLevels.setServerMap(map);
        try {
            var gate = map.edges().stream().filter(edge -> edge.type() == LevelType.COLD_CAVERNS_TRANSITION)
                    .findFirst().orElseThrow();
            int index = map.edges().indexOf(gate);
            var connection = CampaignLevels.generatedConnection(gate, index);
            var route = connection.level(0);
            var start = connection.endpoint(route, connection.first());
            var end = connection.endpoint(route, connection.second());
            for (var site : java.util.List.of(start, end)) {
                MissionInstance.preloadNear(deep, site.at(0, MissionInstance.ANCHOR_Y, 0), 1);
            }
            helper.assertTrue(gate.locked() && !gate.navigable(), "关口初始封锁失效");
            helper.assertTrue(CampaignLevels.regionConnection(start.x(), start.z()).level(0).equals(route),
                    "关口封锁期间的区块没有使用实际跨区关卡");
            var near = map.node(gate.first()).zone() == 1 ? start : end;
            helper.assertTrue(DockingBay.hasBerth(deep, near), "跨界关浅端没有泊位");
            var path = RoutePath.build(route.type().params(), route.seed(),
                    start.x(), start.z(), end.x(), end.z(), route.terrain());
            var middle = path.pointAt(0.5);
            helper.assertTrue(deep.getBlockState(BlockPos.containing(middle.x(), middle.y(), middle.z())).isAir(),
                    "跨界段主航道中心被岩层堵住");
            helper.succeed();
        } finally {
            CampaignLevels.setServerMap(saved);
        }
    }

    @GameTest(batch = "generated_campaign_passages", template = "empty_16x8x16", timeoutTicks = 400)
    public static void seededMazeUsesGeneratedBerthsAndTerrain(GameTestHelper helper) {
        ServerLevel deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        var saved = CampaignState.get(deep).map();
        var map = GeneratedCampaignMap.generate("20261130");
        CampaignLevels.setServerMap(map);
        try {
            var basic = CampaignLevels.connection(0, 49);
            var first = basic.level(0);
            helper.assertTrue(first.type() == LevelType.BASIC,
                    "新图起点相邻航线应使用基础预设");
            for (int node : new int[]{0, 49}) {
                var site = basic.endpoint(first, node);
                MissionInstance.preloadNear(deep, site.at(0, MissionInstance.ANCHOR_Y, 0), 1);
            }
            helper.assertTrue(DockingBay.hasBerth(deep, basic.endpoint(first, 0))
                    && DockingBay.hasBerth(deep, basic.endpoint(first, 49)), "生成图首航缺少泊位");

            var tooEasy = CampaignLevels.connection(49, 37).level(0);
            helper.assertTrue(tooEasy.difficulty() < 8 && tooEasy.type() == LevelType.ADVANCED,
                    "低于迷宫门槛的航线已选进阶关");
            var maze = CampaignLevels.connection(37, 38);
            var route = maze.level(0);
            helper.assertTrue(route.type() == LevelType.MAZE,
                    "固定种子的目标航线没有选择迷宫");
            helper.assertTrue(maze.equals(CampaignLevels.connection(38, 37))
                    && route.equals(maze.level(42)), "反向或重新加载后航段配置不一致");
            var firstEnd = maze.endpoint(route, maze.first());
            var secondEnd = maze.endpoint(route, maze.second());
            var path = RoutePath.build(route.type().params(), route.seed(),
                    firstEnd.x(), firstEnd.z(), secondEnd.x(), secondEnd.z(), route.terrain());
            helper.assertTrue(path.branches().size() == 3, "迷宫侧道没有生成");
            var middle = path.pointAt(0.5);
            helper.assertTrue(deep.getBlockState(BlockPos.containing(middle.x(), middle.y(), middle.z())).isAir(),
                    "主航道中心被岩层堵住");
            helper.succeed();
        } finally {
            CampaignLevels.setServerMap(saved);
        }
    }
}
