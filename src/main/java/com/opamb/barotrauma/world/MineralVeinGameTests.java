package com.opamb.barotrauma.world;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.MineralDepositBlock;
import com.opamb.barotrauma.block.MineralVeinBlock;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.RoundState;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionType;
import com.opamb.barotrauma.mission.MissionProgress;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MineralVeinGameTests {
    private MineralVeinGameTests() {}

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void miningPaysForCurrentRoundOnly(GameTestHelper helper) {
        var round = new RoundState();
        round.beginTravel(0, 1, 60);
        UUID previous = round.mineralHarvestRound();
        round.arrive(1);
        round.beginTravel(1, 0, 60);
        var saved = round.save();
        var reloaded = new RoundState();
        reloaded.load(saved);
        UUID current = reloaded.mineralHarvestRound();
        helper.assertTrue(current.equals(round.mineralHarvestRound()) && !current.equals(previous),
                "航次标记应在读档后保留，同一 tick 再出航也应使用新标记");

        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "mineral-test"));
        var quartz = ModItems.QUARTZ.get();
        var inventory = player.getInventory();
        inventory.setItem(0, MineralVeinBlock.mined(quartz, 8, previous));
        inventory.setItem(1, MineralVeinBlock.mined(quartz, 3, current));
        inventory.setItem(2, MineralVeinBlock.mined(quartz, 5, null));
        inventory.setItem(3, new ItemStack(quartz, 10));
        helper.assertTrue(MissionProgress.countMineral(player, "barotrauma:quartz", current) == 3,
                "旧航次、旧版矿物和商店存货不能计入新任务");
        helper.assertTrue(MissionProgress.consumeMineral(player, "barotrauma:quartz", 2, current) == 2
                        && inventory.getItem(0).getCount() == 8 && inventory.getItem(1).getCount() == 1,
                "交付只应消耗本航次矿物");
        saved.remove("mineralHarvestRound");
        reloaded.load(saved);
        helper.assertTrue(reloaded.mineralHarvestRound() == null
                        && MissionProgress.countMineral(player, "barotrauma:quartz", null) == 14,
                "升级前已出航的旧存档应继续沿用旧任务判定");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID, batch = "route_minerals")
    public static void depositsReplenishOnNewTraversal(GameTestHelper helper) {
        ServerLevel deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null || !(deep.getChunkSource().getGenerator() instanceof DeepSeaChunkGenerator generator)) {
            helper.fail("测试需要真实深海关卡");
            return;
        }
        long terrainSeed = generator.terrainSeed(deep);
        var connection = CampaignLevels.connection(4, 11);
        var route = connection.level(terrainSeed);
        var start = connection.endpoint(route, connection.first());
        var data = MineralVeins.Deposits.get(deep);
        String key = Integer.toString(route.anchorX());

        MineralVeins.spawnForTravel(deep, route, start, List.of(), terrainSeed);
        List<BlockPos> initial = data.positions(key);
        helper.assertTrue(!initial.isEmpty(), "无委托的航次也应生成自然矿簇");
        List<BlockPos> persisted = new MineralVeins.Deposits(data.save(new CompoundTag())).positions(key);
        helper.assertTrue(initial.equals(persisted), "航线矿物坐标应能从存档恢复");

        BlockPos mined = initial.get(0);
        var expected = deep.getBlockState(mined);
        var activeRound = CampaignState.get(deep).round();
        CompoundTag originalRound = activeRound.save();
        var harvestRound = new RoundState();
        harvestRound.beginTravel(connection.first(), connection.second(), deep.getGameTime());
        harvestRound.setInstance(route.anchorX(), mined.getY(), 0);
        var testRound = harvestRound.save();
        testRound.putBoolean("connection", true);
        try {
            activeRound.load(testRound);
            ItemStack drop = Block.getDrops(expected, deep, mined, null).get(0);
            helper.assertTrue(MineralVeinBlock.isMined(drop, harvestRound.mineralHarvestRound()),
                    "航线生成的矿物掉落时应携带当前航次标记");
            var deposit = (MineralVeinBlock) expected.getBlock();
            var untracked = deposit.harvest(deep, new BlockPos(route.anchorX(), 0, 0), expected, 1);
            helper.assertTrue(!MineralVeinBlock.isMined(untracked, harvestRound.mineralHarvestRound()),
                    "航线生成表之外的矿物不能取得当前航次标记");
        } finally {
            activeRound.load(originalRound);
        }
        deep.destroyBlock(mined, false);
        helper.assertTrue(deep.isEmptyBlock(mined), "采掉的矿物应在本次航行保持空位");

        Mission mission = MissionSavedData.get(deep).missions().values().stream()
                .filter(m -> m.type == MissionType.MINERAL).findFirst().orElseThrow();
        MineralType type = MineralType.byItemId(mission.mineralItem());
        MineralVeins.spawnForTravel(deep, route, start, List.of(mission.id), terrainSeed);
        List<BlockPos> next = data.positions(key);
        helper.assertTrue(deep.getBlockState(mined).equals(expected) && next.containsAll(initial),
                "同一航线再次出航应生成同样的自然矿簇");
        var missionDeposits = next.stream().filter(pos -> !initial.contains(pos)).toList();
        helper.assertTrue(missionDeposits.size() == mission.mineralCount(),
                "任务应另放正好所需数量的矿物");
        for (BlockPos pos : missionDeposits) {
            var state = deep.getBlockState(pos);
            helper.assertTrue(state.is(ModBlocks.MINERAL_DEPOSIT.get()) && state.getValue(MineralDepositBlock.TYPE) == type,
                    "任务簇中的矿种应与委托一致");
        }

        var reloadedDeposits = new MineralVeins.Deposits(data.save(new CompoundTag()));
        var savedClusters = reloadedDeposits.clusters(key);
        helper.assertTrue(savedClusters.size() == 1 && savedClusters.get(0).missionId() == mission.id
                        && savedClusters.get(0).mineral() == type
                        && savedClusters.get(0).blocks().equals(missionDeposits),
                "任务簇应保存实例、矿种及实际生成的方块");
        var campaign = CampaignState.get(deep);
        var previousSelection = campaign.selectedMissions();
        var previousState = mission.state();
        try {
            activeRound.load(testRound);
            campaign.selectMissions(List.of(Integer.toString(mission.id)));
            mission.setState(Mission.State.ACTIVE);
            var expectedObjective = new MineralVeins.Objective(type, savedClusters.get(0).center());
            helper.assertTrue(MineralVeins.missionObjectives(deep).equals(List.of(expectedObjective)),
                    "在途只标记任务矿簇，普通矿物即便同种也不加入");
            data.remove("clusters:" + key);
            helper.assertTrue(MineralVeins.missionObjectives(deep).equals(List.of(expectedObjective)),
                    "旧档的单矿种合同应从任务专用坐标恢复标记");
            data.putClusters(key, savedClusters);
            for (BlockPos pos : missionDeposits) deep.destroyBlock(pos, false);
            helper.assertTrue(MineralVeins.missionObjectives(deep).isEmpty(), "切空任务簇后应撤去标记");
            campaign.selectMissions(List.of());
            helper.assertTrue(MineralVeins.missionObjectives(deep).isEmpty(), "空载航次不得显示任务标记");
        } finally {
            activeRound.load(originalRound);
            campaign.selectMissions(previousSelection);
            mission.setState(previousState);
        }

        deep.setBlockAndUpdate(mined, Blocks.GOLD_BLOCK.defaultBlockState());
        MineralVeins.spawnForTravel(deep, route, start, List.of(), terrainSeed);
        helper.assertTrue(deep.getBlockState(mined).is(Blocks.GOLD_BLOCK), "刷新应保留玩家替换的方块");
        helper.succeed();
    }
}
