package com.opamb.barotrauma.gametest;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.LightBlockEntity;
import com.opamb.barotrauma.blockentity.PeriscopeBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.blockentity.TurretBlockEntity;
import com.opamb.barotrauma.campaign.CampaignEvents;
import com.opamb.barotrauma.campaign.CampaignManager;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.CampaignSpectating;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.mission.MissionCargo;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionType;
import com.opamb.barotrauma.mission.MissionNpc;
import com.opamb.barotrauma.entity.NpcEntity;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket;
import com.opamb.barotrauma.network.StoreActionPacket;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.station.StoreService;
import com.opamb.barotrauma.station.StoreDeliverySavedData;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DeepSeaChunkGenerator;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.OceanEnvironment;
import com.opamb.barotrauma.world.StarterSub;
import com.opamb.barotrauma.world.StationWaters;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CampaignGameTests {
    @GameTest(batch = "campaign_transitions", template = "empty_16x8x16", timeoutTicks = 400)
    public static void dockingMovesShipIntoStationAndSupportsReturn(GameTestHelper helper) {
        ServerLevel deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        try {
            checkTransfers(helper, deep);
        } catch (RuntimeException | Error failure) {
            if (VsPilot.hasShip()) VsPilot.dock(deep, true);
            throw failure;
        }
    }

    @GameTest(batch = "campaign_entrance_roof", template = "empty_16x8x16", timeoutTicks = 400)
    public static void routeEntrancesConnectToTheCeiling(GameTestHelper helper) {
        ServerLevel deep = helper.getLevel().getServer().getLevel(ModDimensions.THE_DEEP);
        var generator = (DeepSeaChunkGenerator) deep.getChunkSource().getGenerator();
        var connection = CampaignLevels.connection(0, 1);
        var route = connection.level(generator.terrainSeed(deep));
        DockingBay.Site entrance = connection.endpoint(route, 1);
        var origin = connection.endpoint(route, 0);
        for (DockingBay.Site site : List.of(origin, entrance)) {
            for (int y = -62; y <= -44; y++) {
                helper.assertTrue(deep.getBlockState(site.at(0, y, 0)).is(Blocks.STONE),
                        "航行关入口顶盖和岩壁之间有空隙");
            }
            helper.assertTrue(deep.isEmptyBlock(site.at(10, -62, 0))
                    && deep.isEmptyBlock(site.at(0, -74, 0)), "岩壁堵到入口侧边或泊位");
        }
        var oldGap = entrance.at(0, -62, 0);
        var placedBlock = oldGap.above();
        deep.setBlockAndUpdate(oldGap, Blocks.AIR.defaultBlockState());
        deep.setBlockAndUpdate(placedBlock, Blocks.GOLD_BLOCK.defaultBlockState());
        DockingBay.repairEntranceRoof(deep, entrance);
        helper.assertTrue(deep.getBlockState(oldGap).is(Blocks.STONE)
                && deep.getBlockState(placedBlock).is(Blocks.GOLD_BLOCK), "旧入口补岩没有保留已有方块");
        deep.setBlockAndUpdate(placedBlock, Blocks.STONE.defaultBlockState());
        helper.succeed();
    }

    private static void checkTransfers(GameTestHelper helper, ServerLevel deep) {
        var generator = (DeepSeaChunkGenerator) deep.getChunkSource().getGenerator();
        var connection = CampaignLevels.connection(0, 1);
        var route = connection.level(generator.terrainSeed(deep));
        DockingBay.Site entrance = connection.endpoint(route, 1);
        DockingBay.Site station = CampaignLevels.station(1);
        deep.getChunkAt(entrance.at(0, -68, 0));
        helper.assertTrue(DockingBay.hasBerth(deep, entrance), "航行关缺少对接入口");
        helper.assertTrue(!deep.isEmptyBlock(entrance.at(0, -64, 0)), "入口顶板漏水");
        helper.assertTrue(!OceanEnvironment.isInOutpostDryZone(deep, Vec3.atCenterOf(entrance.at(4, -62, 3))),
                "航行关入口外有虚构的干燥站区");
        var outside = entrance.at(640, -120, 0);
        deep.getChunkAt(outside);
        helper.assertTrue(deep.getBlockState(outside).isSolid(), "航行关外围连通全局海域");
        deep.getChunkAt(station.at(4, -62, 3));
        helper.assertTrue(DockingBay.hasBerth(deep, station)
                && OceanEnvironment.isInOutpostDryZone(deep, Vec3.atCenterOf(station.at(4, -62, 3))),
                "独立站区的码头或站内干区未生成");
        var openWater = station.at(72, -150, 64);
        var oldChunk = deep.getChunkAt(openWater);
        helper.assertTrue(deep.isEmptyBlock(openWater), "独立站区还被限制在旧椭球里");
        helper.assertTrue(deep.getBlockState(station.at(72, -22, 64)).isSolid(), "独立站区缺少顶部岩层");
        for (int[] sample : new int[][]{{2, 2}, {13, 2}, {8, 8}, {2, 13}, {13, 13}}) {
            deep.setBlockAndUpdate(new net.minecraft.core.BlockPos(oldChunk.getPos().getBlockX(sample[0]),
                    station.y(-132), oldChunk.getPos().getBlockZ(sample[1])), Blocks.STONE.defaultBlockState());
        }
        deep.setBlockAndUpdate(openWater, Blocks.STONE.defaultBlockState());
        deep.setBlockAndUpdate(openWater.above(), Blocks.GOLD_BLOCK.defaultBlockState());
        helper.assertTrue(StationWaters.repairLegacyChunk(deep, oldChunk)
                && deep.isEmptyBlock(openWater) && deep.getBlockState(openWater.above()).is(Blocks.GOLD_BLOCK),
                "旧站区迁移未打开岩层，或改变了人工方块");
        deep.removeBlock(openWater.above(), false);

        var startingCore = StarterSub.ensure(deep);
        helper.assertTrue(startingCore != null, "起始泊位没有潜艇");
        helper.assertTrue(deep.getBlockState(new BlockPos(2, -76, -5)).is(ModBlocks.DECONSTRUCTOR.get()),
                "初始船缺少工坊分解机");
        helper.assertTrue(deep.getBlockState(new BlockPos(0, DockingBay.SUB_HATCH_Y, 0))
                .is(ModShipBlocks.HATCH_LADDER.get()), "初始船对接舱口偏离竖井");
        var lowerTurret = new BlockPos(0, -83, -4);
        helper.assertTrue(deep.getBlockEntity(lowerTurret) instanceof TurretBlockEntity turret
                && Set.copyOf(turret.powerSourcePositions()).equals(
                        Set.of(new BlockPos(-3, -76, 0), new BlockPos(-1, -76, 0)))
                && new BlockPos(-5, -76, 0).equals(turret.loaderPos()), "倒装炮或供弹、供电绑定遗漏");
        helper.assertTrue(deep.getBlockEntity(new BlockPos(-4, -75, 0)) instanceof PeriscopeBlockEntity scope
                && lowerTurret.equals(scope.turretPos()), "潜望镜未绑定倒装炮");
        helper.assertTrue(deep.getBlockEntity(new BlockPos(-14, -79, -8)) instanceof LightBlockEntity lamp
                && new BlockPos(1, -78, 0).equals(lamp.powerBox()), "护罩灯的接线盒坐标未重定基");
        var stationCore = DockingBay.dockCore(station, StarterSub.layout(deep));
        var state = CampaignState.get(deep);
        // 本用例用真实潜艇和区块验证转场，不向无连接的测试玩家发送网络数据。
        ServerPlayer requester = new ServerPlayer(deep.getServer(), deep,
                new GameProfile(UUID.randomUUID(), "CampaignTest")) {
            @Override public void sendSystemMessage(Component message) {}
        };
        new ServerGamePacketListenerImpl(deep.getServer(), new Connection(PacketFlow.SERVERBOUND), requester);
        requester.setPos(Vec3.atCenterOf(startingCore.getBlockPos()));
        int initialCredits = state.credits();
        var origin = connection.endpoint(route, 0);
        helper.assertTrue(CampaignManager.startTravel(requester, 0, 1, List.of()), "首航没有成功进入航行关");
        helper.assertTrue(state.round().isDiving() && state.round().connection()
                && VsPilot.shipPosition().distanceToSqr(Vec3.atBottomCenterOf(origin.at(0, -80, 0))) < 4,
                "首航落点或战役状态错误");
        // 空载折返，保持资金和航海记录。
        helper.assertTrue(state.selectedMissions().isEmpty() && state.credits() == initialCredits,
                "空载航程不应接单或变更钱包");
        moveToApproach(helper, deep, origin);
        helper.assertTrue(!VsPilot.hasShip() && state.currentNode() == 0
                && state.round().stationNode() == 0 && state.roundsCompleted() == 0, "返港未回原站");
        NpcEntity clerk = spawnStaff(deep, NpcEntity.ROLE_MISSION);
        requester.setPos(clerk.position());
        MissionNpc.askForWork(requester);
        var data = MissionSavedData.get(deep);
        Mission cargo = data.offerIds(0).stream().map(data.missions()::get)
                .filter(mission -> mission.type == MissionType.DELIVERY && data.offerDestination(0, mission.id) == 1)
                .findFirst().orElseThrow();
        var selection = List.of(Integer.toString(cargo.id));
        NpcEntity merchant = spawnStaff(deep, NpcEntity.ROLE_MERCHANT);
        ServerPlayer buyer = new ServerPlayer(deep.getServer(), deep,
                new GameProfile(UUID.randomUUID(), "CampaignBuyer"));
        new ServerGamePacketListenerImpl(deep.getServer(), new Connection(PacketFlow.SERVERBOUND), buyer);
        buyer.setPos(merchant.position());
        String suitId = ModItems.DIVING_SUIT.getId().toString();
        StoreService.handle(buyer, new StoreActionPacket(merchant.getId(), StoreActionPacket.BUY,
                List.of(new StoreActionPacket.Line(suitId, 0, 1)), false));
        int creditsAfterPurchase = state.credits();
        helper.assertTrue(creditsAfterPurchase < initialCredits && StoreDeliverySavedData.get(deep)
                .save(new net.minecraft.nbt.CompoundTag()).getList("Pending", net.minecraft.nbt.Tag.TAG_COMPOUND)
                .size() == 1, "送至潜艇的订单没有扣款并进入待交付列表");
        var mate = new ServerPlayer(deep.getServer(), deep, new GameProfile(UUID.randomUUID(), "CampaignMate"));
        new ServerGamePacketListenerImpl(deep.getServer(), new Connection(PacketFlow.SERVERBOUND), mate);
        mate.setPos(clerk.position());
        deep.addNewPlayer(buyer);
        deep.addNewPlayer(mate);
        try {
            helper.assertTrue(CampaignManager.startTravel(buyer, 0, 1, selection), "海图货运首单无法出航");
            helper.assertTrue(CampaignManager.crewAboard(deep), "两名船员未一起进入航段");
        } finally {
            deep.removePlayerImmediately(buyer, Entity.RemovalReason.DISCARDED);
            deep.removePlayerImmediately(mate, Entity.RemovalReason.DISCARDED);
        }
        helper.assertTrue(cargo.state() == Mission.State.ACTIVE && cargo.cargoTotal() > 0,
                "从报价离港后没有实际装载合同货物");
        var purchased = deep.getEntitiesOfClass(ItemEntity.class,
                new AABB(VsPilot.shipPosition(), VsPilot.shipPosition()).inflate(32),
                item -> item.getItem().is(ModItems.DIVING_SUIT.get()));
        helper.assertTrue(purchased.size() == 1, "购买的潜水服没有送到船上，或重复送货");
        var expiredCrate = MissionCargo.createCrate(cargo, MissionCargo.manifestFor(cargo));
        Vec3 atSea = VsPilot.shipPosition().add(64, 0, 0);
        helper.assertTrue(VsPilot.teleportShipTo(deep, atSea) == null, "无法进入航段中途");
        moveToApproach(helper, deep, origin);
        helper.assertTrue(purchased.get(0).position().distanceToSqr(Vec3.atCenterOf(startingCore.getBlockPos()))
                < 32 * 32, "采购散货没有被带回出发站：" + purchased.get(0).position());
        helper.assertTrue(state.credits() == creditsAfterPurchase && state.currentNode() == 0
                && cargo.assignedTo() == null && MissionCargo.countAtBerth(deep,
                DockingBay.dockCore(CampaignLevels.station(0), StarterSub.layout(deep)), cargo, false) == 0,
                "带合同返港不应发钱或保留合同");
        helper.assertTrue(CampaignManager.startTravel(requester, 0, 1, selection), "返港后无法重接委托");
        helper.assertTrue(!MissionCargo.isCargo(expiredCrate, cargo), "返港前的旧箱被算进新合同");
        net.minecraft.nbt.CompoundTag savedCargo = cargo.save();
        cargo.load(savedCargo);
        helper.assertTrue(!MissionCargo.isCargo(expiredCrate, cargo), "合同读档后接收了旧箱");
        helper.assertTrue(state.round().levelSeed() == route.seed(), "重试改变了同一条航线的种子");

        int creditsBefore = state.credits();
        int payout = cargo.cargoPayout();
        helper.assertTrue(cargo.cargoUnits() > cargo.cargoTotal()
                && MissionCargo.countDeliveryUnits(deep, null, cargo) == cargo.cargoUnits(),
                "任务生成的内件没有按任务实例统计");
        var shelf = MissionCargo.shelves(deep).stream().filter(container -> java.util.stream.IntStream
                .range(0, container.getContainerSize()).anyMatch(slot -> MissionCargo.isCargo(container.getItem(slot), cargo)))
                .findFirst().orElseThrow();
        int slot = java.util.stream.IntStream.range(0, shelf.getContainerSize())
                .filter(i -> MissionCargo.isCargo(shelf.getItem(i), cargo)).findFirst().orElseThrow();
        var intact = shelf.getItem(slot).copy();
        var emptied = intact.copy();
        var crate = (com.opamb.barotrauma.item.CrateItem) emptied.getItem();
        new com.opamb.barotrauma.equipment.CrateContainer(emptied, crate.capacity()).clearContent();
        shelf.setItem(slot, emptied);
        helper.assertTrue(!MissionCargo.checkDelivery(deep, null, null, cargo).completed(),
                "箱子在船上但取空一整箱货物时仍判交付成功");
        shelf.setItem(slot, intact);
        helper.assertTrue(MissionCargo.countDeliveredOffline(deep, cargo) == cargo.cargoTotal(),
                "持单者离线后船上货物发生变化");

        var entranceCore = DockingBay.dockCore(entrance, StarterSub.layout(deep));
        Vec3 shipCore = VsPilot.shipPosition().add(VsPilot.shipCoreOffset());
        helper.assertTrue(Math.hypot(shipCore.x - entranceCore.getX(), shipCore.z - entranceCore.getZ()) > 16,
                "快捷对接必须从目标入口的正常对接距离外开始");
        Vec3 boarding = com.opamb.barotrauma.ship.vs.VsState.boardingPositions(deep, 1).get(0);
        var rider = new ServerPlayer(deep.getServer(), deep,
                new GameProfile(UUID.randomUUID(), "DockingTest"));
        new ServerGamePacketListenerImpl(deep.getServer(), new Connection(PacketFlow.SERVERBOUND), rider);
        rider.moveTo(boarding.x, boarding.y, boarding.z);
        deep.addNewPlayer(rider);
        var swimmer = crewPlayer(deep, new GameProfile(UUID.randomUUID(), "DockingSwimmer"));
        swimmer.setPos(boarding.add(80, 0, 0));
        deep.addNewPlayer(swimmer);
        try {
            var source = rider.createCommandSourceStack().withPermission(2).withSuppressedOutput();
            var commands = deep.getServer().getCommands();
            String shortcut = "/barotrauma campaign verify approach";
            var active = com.opamb.barotrauma.ship.vs.VsState.queryActiveShipId(deep);
            com.opamb.barotrauma.ship.vs.VsServerDrag.keepDragged(deep, rider, active);
            deep.setBlockAndUpdate(stationCore, Blocks.GOLD_BLOCK.defaultBlockState());
            helper.assertTrue(commands.performPrefixedCommand(source, shortcut) == 0
                    && VsPilot.hasShip() && state.round().isDiving()
                    && deep.getBlockState(stationCore).is(Blocks.GOLD_BLOCK), "受阻靠泊不应拆船或推进战役");
            deep.removeBlock(stationCore, false);
            helper.assertTrue(commands.performPrefixedCommand(source, shortcut) == 1 && !VsPilot.hasShip(),
                    "航段内快捷靠泊失败");
            helper.assertTrue(rider.position().distanceTo(Vec3.atCenterOf(stationCore)) < 24,
                    "乘员没有落到 B 站船内：" + rider.position());
            helper.assertTrue(swimmer.position().distanceTo(Vec3.atCenterOf(stationCore)) < 24,
                    "船外幸存船员没有随下一轮进入 B 站：" + swimmer.position());
            rider.moveTo(station.x() - 4, stationCore.getY(), station.z() - 252);
            helper.assertTrue(CampaignManager.rejoinScene(rider, deep, false)
                    && rider.position().distanceTo(Vec3.atCenterOf(stationCore)) < 24,
                    "旧档玩家没有回到已抵达站区的泊位：" + rider.position());
        } finally {
            deep.removePlayerImmediately(rider, Entity.RemovalReason.DISCARDED);
            deep.removePlayerImmediately(swimmer, Entity.RemovalReason.DISCARDED);
        }
        helper.assertTrue(cargo.state() == Mission.State.DONE
                && state.credits() == creditsBefore + payout,
                "离线持单者的货物没有按船上存量结算");
        int creditsAtArrival = state.credits();
        VsPilot.dock(deep);
        CampaignManager.onDocked(deep, entrance, station);
        helper.assertTrue(state.credits() == creditsAtArrival && state.roundsCompleted() == 1,
                "重复对接发放了第二次报酬");
        helper.assertTrue(purchased.get(0).position().distanceToSqr(Vec3.atCenterOf(stationCore)) < 32 * 32,
                "已购买的补给没有随船到站");
        helper.assertTrue(deep.getBlockEntity(stationCore) instanceof ShipCoreBlockEntity
                && state.currentNode() == 1 && state.round().phase() == RoundPhase.AT_NODE
                && state.round().stationNode() == 1 && !state.round().hasInstance(), "船或战役未进入独立 B 站");
        var dockedTerminal = (ShipCoreBlockEntity) deep.getBlockEntity(stationCore);
        helper.assertTrue(com.opamb.barotrauma.world.StarterOutpost.terminalShoreVoltage(deep, dockedTerminal)
                        >= ShipCoreBlockEntity.TERMINAL_MIN_VOLTAGE,
                "B 站对接后导航终端应接上岸电");
        var terminalBox = (com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity)
                deep.getBlockEntity(dockedTerminal.powerBox());
        terminalBox.damage(200);
        try {
            helper.assertTrue(com.opamb.barotrauma.world.StarterOutpost.terminalShoreVoltage(deep, dockedTerminal) == 0.0D,
                    "船侧接线盒损坏时必须切断导航终端岸电");
        } finally {
            terminalBox.applyRepair(200);
        }

        helper.assertTrue(CampaignManager.startTravel(requester, 1, 0, List.of()), "B 站无法启程返往起始站");
        helper.assertTrue(state.round().levelSeed() == route.seed()
                && CampaignLevels.destination(state.round()).equals(origin), "反向航行没有复用地图并交换端点");
        moveToApproach(helper, deep, origin);
        helper.assertTrue(state.currentNode() == 0 && state.roundsCompleted() == 2
                && StarterSub.starterCore(deep) != null, "完整返航没有把潜艇送回起始站");

        helper.assertTrue(CampaignManager.startTravel(requester, 0, 1, List.of()), "第二次去 B 站未能出航");
        moveToApproach(helper, deep, entrance);
        helper.assertTrue(CampaignManager.startTravel(requester, 1, 2, List.of()), "B 站无法出发前往无人航路点");
        var exit = CampaignLevels.destinationExit(state.round());
        helper.assertTrue(VsPilot.teleportShipTo(deep, Vec3.atCenterOf(exit)) == null
                && CampaignManager.exitAt(deep, VsPilot.shipPosition()) == 2, "无人航路点出口未识别");
        var pilot = crewPlayer(deep, new GameProfile(UUID.randomUUID(), "ExitPilot"));
        CampaignManager.rejoinScene(pilot, deep, true);
        deep.addNewPlayer(pilot);
        try {
            helper.assertTrue(CampaignManager.leaveAtExit(pilot, deep)
                    && state.currentNode() == 2 && state.round().phase() == RoundPhase.AT_NODE
                    && VsPilot.hasShip() && state.round().stationNode() == -1, "无人出口没有停留在艇上并结束航程");
        } finally {
            deep.removePlayerImmediately(pilot, Entity.RemovalReason.DISCARDED);
        }
        helper.assertTrue(CampaignManager.startTravel(requester, 2, 1, List.of()), "无人航路点不能进入下一关");
        var relayEntrance = CampaignLevels.destination(state.round());
        moveToApproach(helper, deep, relayEntrance);
        helper.assertTrue(state.currentNode() == 1 && state.round().stationNode() == 1,
                "无人航路点返航未进入完整站区");
        checkSpectating(helper, deep, state, requester);
    }

    private static void checkSpectating(GameTestHelper helper, ServerLevel deep, CampaignState state,
                                        ServerPlayer requester) {
        int credits = state.credits();
        int rounds = state.roundsCompleted();
        var data = MissionSavedData.get(deep);
        data.grantBatch(1, List.of(0), 3);
        Mission cargo = data.offerIds(1).stream().map(data.missions()::get)
                .filter(mission -> mission.type == MissionType.DELIVERY && data.offerDestination(1, mission.id) == 0)
                .findFirst().orElseThrow();
        helper.assertTrue(CampaignManager.startTravel(requester, 1, 0, List.of(Integer.toString(cargo.id))),
                "团灭测试未能离港");
        helper.assertTrue(cargo.assignedTo() != null, "团灭测试没有加载合同货物");
        var first = crewPlayer(deep, new GameProfile(UUID.randomUUID(), "WipeTest1"));
        var second = crewPlayer(deep, new GameProfile(UUID.randomUUID(), "WipeTest2"));
        CampaignManager.rejoinScene(first, deep, true);
        CampaignManager.rejoinScene(second, deep, true);
        helper.assertTrue(!CampaignSpectating.handle(first, CrewSpectatorActionPacket.Action.RESPAWN, -1),
                "活着的船员可以跳过死亡直接重生");
        var firstSpectator = spectateAfterDeath(deep, first);
        var secondSpectator = spectateAfterDeath(deep, second);
        helper.assertTrue(firstSpectator.isSpectator() && secondSpectator.isSpectator(),
                "两名阵亡船员应进入原版旁观模式");
        Vec3 ship = VsPilot.shipPosition();
        CampaignManager.tick(deep.getServer());
        helper.assertTrue(state.currentNode() == 1 && state.round().isDiving() && VsPilot.hasShip()
                && ship.distanceToSqr(VsPilot.shipPosition()) < 1, "团灭导致航程结束或潜艇被移动");
        int crates = MissionCargo.countDeliveredOffline(deep, cargo);
        helper.assertTrue(state.credits() == credits && state.roundsCompleted() == rounds
                && cargo.assignedTo() != null && crates > 0, "团灭改变了钱包、航次或货运");
        firstSpectator.setPos(ship.add(48, 0, 0));
        var before = firstSpectator.position();
        helper.assertTrue(CampaignSpectating.handle(firstSpectator, CrewSpectatorActionPacket.Action.WAIT, -1)
                && firstSpectator.isSpectator() && firstSpectator.position().equals(before),
                "选择等待改变了镜头坐标或角色控制权");
        helper.assertTrue(CampaignSpectating.handle(secondSpectator, CrewSpectatorActionPacket.Action.RESPAWN, -1)
                && secondSpectator.isSpectator(), "立即重生应排队，不能同步取得身体控制权");
        helper.assertTrue(CampaignSpectating.handle(secondSpectator, CrewSpectatorActionPacket.Action.WAIT, -1)
                && secondSpectator.isSpectator(), "排队后无法改选等待");
        helper.assertTrue(!CampaignSpectating.handle(firstSpectator, CrewSpectatorActionPacket.Action.LOOK_AT_CREW,
                Integer.MAX_VALUE), "服务端接受了无效观战目标");
        moveToApproach(helper, deep, CampaignLevels.origin(state.round()));
        helper.assertTrue(state.round().phase() == RoundPhase.AT_NODE, "仍有玩家时靠泊失败");
        helper.succeed();
    }

    private static ServerPlayer crewPlayer(ServerLevel deep, GameProfile profile) {
        var player = new ServerPlayer(deep.getServer(), deep, profile);
        new ServerGamePacketListenerImpl(deep.getServer(), new Connection(PacketFlow.SERVERBOUND), player);
        return player;
    }

    private static ServerPlayer spectateAfterDeath(ServerLevel deep, ServerPlayer player) {
        CampaignEvents.death(new LivingDeathEvent(player, deep.damageSources().generic()));
        var replacement = crewPlayer(deep, player.getGameProfile());
        CampaignEvents.cloneOnDeath(new PlayerEvent.Clone(replacement, player, true));
        CampaignEvents.respawn(new PlayerEvent.PlayerRespawnEvent(replacement, false));
        return replacement;
    }

    private static NpcEntity spawnStaff(ServerLevel level, String role) {
        var site = CampaignLevels.station(0);
        BlockPos spot = com.opamb.barotrauma.world.StarterOutpost.staffSpot(level, site, role);
        var npc = java.util.Objects.requireNonNull(ModEntities.NPC.get().create(level));
        npc.setRole(role);
        Vec3 position = Vec3.atBottomCenterOf(java.util.Objects.requireNonNull(spot));
        level.getChunkAt(spot);
        npc.moveTo(position.x, position.y, position.z);
        level.addFreshEntity(npc);
        return npc;
    }

    private static void moveToApproach(GameTestHelper helper, ServerLevel level, DockingBay.Site approach) {
        moveShipNear(helper, level, approach);
        var pilot = crewPlayer(level, new GameProfile(UUID.randomUUID(), "PassagePilot"));
        CampaignManager.rejoinScene(pilot, level, true);
        level.addNewPlayer(pilot);
        try {
            String message = VsPilot.dock(level);
            helper.assertTrue(!VsPilot.hasShip(), "靠泊失败：" + message);
        } finally {
            level.removePlayerImmediately(pilot, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void moveShipNear(GameTestHelper helper, ServerLevel level, DockingBay.Site approach) {
        var dockCore = DockingBay.dockCore(approach, StarterSub.layout(level));
        Vec3 target = new Vec3(dockCore.getX() + 0.5D, dockCore.getY(), dockCore.getZ() + 0.5D)
                .subtract(VsPilot.shipCoreOffset());
        String message = VsPilot.teleportShipTo(level, target);
        helper.assertTrue(message == null, "测试船无法移动：" + message);
    }
}
