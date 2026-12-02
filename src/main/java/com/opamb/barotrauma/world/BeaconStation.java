package com.opamb.barotrauma.world;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.block.ReactorBlock;
import com.opamb.barotrauma.blockentity.DrainPumpBlockEntity;
import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.blockentity.ReactorBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.sonar.SonarScan;
import com.opamb.barotrauma.world.level.CampaignRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 布置独立信标站并复用正常船体模拟、供电和维修交互。 */
public final class BeaconStation {
    // BaseSubFile.UintIdentifier 顺序。装饰采用本模组的方块，房间保留进出方向及设备分层。
    public enum Template {
        ASUMUS(10, true, 8, 5, 5000, 100, 2, 1),
        HISSIHISS(20, true, 8, 6, 0, 100, 2, 2),
        JAGALA(10, false, 11, 5, 3000, 30, 1, 1),
        TELAKKA(20, false, 8, 6, 0, 100, 1, 1),
        TASKUMATTI(0, true, 6, 5, 5000, 100, 1, 2),
        KOPRA_KOHT(0, false, 8, 5, 5000, 100, 1, 1),
        KEILA_JOA(0, false, 7, 5, 0, 100, 1, 1),
        AJOKKI(0, false, 10, 5, 5000, 100, 2, 1),
        MORKO(0, false, 7, 5, 10000, 100, 2, 1);

        final int minimum;
        final boolean top;
        final int halfWidth;
        final int halfLength;
        final int reactorKw;
        final int sonarKw;
        final int sonarDeck;
        final int reactorDeck;

        Template(int minimum, boolean top, int halfWidth, int halfLength, int reactorKw,
                 int sonarKw, int sonarDeck, int reactorDeck) {
            this.minimum = minimum;
            this.top = top;
            this.halfWidth = halfWidth;
            this.halfLength = halfLength;
            this.reactorKw = reactorKw;
            this.sonarKw = sonarKw;
            this.sonarDeck = sonarDeck;
            this.reactorDeck = reactorDeck;
        }

        public boolean supported() { return reactorKw > 0; }
    }

    private static final TicketType<BlockPos> TICKET = TicketType.create("barotrauma_beacon",
            Comparator.comparingLong(BlockPos::asLong));
    private static final int HEIGHT = 11;

    private BeaconStation() {}

    public static Template selectTemplate(String seed, float difficulty) {
        var candidates = java.util.Arrays.stream(Template.values())
                .filter(template -> difficulty >= template.minimum).toList();
        return candidates.get((int) (new CampaignRandom(seed).nextDouble() * candidates.size()));
    }

    public static boolean supports(GeneratedCampaignMap.Edge edge) {
        if (!edge.survey().beacon() || !selectTemplate(edge.seed(), edge.difficulty()).supported()) return false;
        return switch (edge.type()) {
            case TUTORIAL, BASIC, ADVANCED, MAZE, COLD_CAVERNS_TRANSITION -> true;
            default -> false;
        };
    }

    public static BlockPos prepare(ServerLevel level, GeneratedCampaignMap.Edge edge, long terrainSeed) {
        if (!supports(edge)) return null;
        Template template = selectTemplate(edge.seed(), edge.difficulty());
        RoutePath path = MissionInstance.activePath();
        RouteTerrain terrain = MissionInstance.activeTerrain();
        if (path == null || terrain == null) return null;

        CampaignRandom random = new CampaignRandom(edge.seed());
        var candidates = new ArrayList<Double>();
        for (int i = 2; i <= 8; i++) candidates.add(i * 0.1);
        for (int i = candidates.size() - 1; i > 0; i--) {
            java.util.Collections.swap(candidates, i, (int) (random.nextDouble() * (i + 1)));
        }
        for (double fraction : candidates) {
            var point = path.pointAt(fraction);
            int x = (int) Math.floor(point.x()), z = (int) Math.floor(point.z()) + template.halfLength + 18;
            int y = placementY(terrain, terrainSeed, template, x, z);
            if (y < level.getMinBuildHeight() || y + HEIGHT >= level.getMaxBuildHeight()) continue;
            BlockPos center = new BlockPos(x, y, z);
            BlockPos sonar = center.offset(template.halfWidth - 3, 1 + (template.sonarDeck - 1) * 5, 2);
            MissionInstance.preloadNear(level, center, 1);
            if (!spaceAvailable(level, template, center, sonar)) continue;
            build(level, template, center, sonar, edge);
            keepLoaded(level, sonar, true);
            BarotraumaMod.LOGGER.info("[beacon] {} → {} 模板 {}，声呐 {}，长期激活={}",
                    edge.first(), edge.second(), template, sonar.toShortString(), edge.beaconActive());
            return sonar;
        }
        BarotraumaMod.LOGGER.warn("[beacon] {} → {} 未找到可用放置点", edge.first(), edge.second());
        return null;
    }

    private static int placementY(RouteTerrain terrain, long seed, Template model, int x, int z) {
        int floor = Integer.MIN_VALUE / 2, ceiling = Integer.MAX_VALUE / 2;
        for (int dx = -model.halfWidth; dx <= model.halfWidth; dx++) {
            for (int dz = -model.halfLength; dz <= model.halfLength; dz++) {
                var column = terrain.column(seed, x + dx, z + dz);
                int lower = column.floor(), upper = column.ceiling();
                if (column.rockBottom() <= column.rockTop()) {
                    if (model.top) lower = Math.max(lower, column.rockTop());
                    else upper = Math.min(upper, column.rockBottom());
                }
                floor = Math.max(floor, lower);
                ceiling = Math.min(ceiling, upper);
            }
        }
        if (ceiling - floor < HEIGHT + 5) return Integer.MIN_VALUE;
        return model.top ? ceiling - HEIGHT - 1 : floor + 1;
    }

    private static boolean spaceAvailable(ServerLevel level, Template model, BlockPos center, BlockPos sonar) {
        if (level.getBlockEntity(sonar) instanceof ShipCoreBlockEntity existing && existing.isBeaconSonar()) {
            return true;
        }
        for (BlockPos pos : cells(model, center)) {
            if (!level.getBlockState(pos).isAir()) return false;
        }
        return true;
    }

    private static Iterable<BlockPos> cells(Template template, BlockPos center) {
        return BlockPos.betweenClosed(center.offset(-template.halfWidth, 0, -template.halfLength),
                center.offset(template.halfWidth, HEIGHT, template.halfLength));
    }

    private static void build(ServerLevel level, Template model, BlockPos center, BlockPos sonar,
                              GeneratedCampaignMap.Edge edge) {
        BlockState plating = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        int entranceX = -model.halfWidth + 3;
        var damageWalls = new ArrayList<BlockPos>();
        for (BlockPos cursor : cells(model, center)) {
            int dx = cursor.getX() - center.getX(), dy = cursor.getY() - center.getY();
            int dz = cursor.getZ() - center.getZ();
            boolean wall = Math.abs(dx) == model.halfWidth || Math.abs(dz) == model.halfLength;
            boolean deck = dy == 0 || dy == 5 || dy == HEIGHT;
            if (level.getBlockEntity(cursor) instanceof Container container) container.clearContent();
            level.setBlock(cursor, wall || deck ? plating : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (wall && dy == 2) damageWalls.add(cursor.immutable());
        }
        // 顶置站从底面进入，底置站从顶部进入；中间甲板的舱口可隔水。
        for (int y : new int[]{model.top ? 0 : HEIGHT, 5}) {
            for (HatchBlock.Part part : HatchBlock.Part.values()) {
                level.setBlock(center.offset(entranceX + part.ordinal() - 1, y, 0),
                        ModShipBlocks.HATCH.get().defaultBlockState().setValue(HatchBlock.FACING, Direction.NORTH)
                                .setValue(HatchBlock.PART, part), Block.UPDATE_CLIENTS);
            }
        }
        for (int y = 1; y < HEIGHT; y++) {
            if (y != 5) level.setBlock(center.offset(entranceX, y, 0),
                    ModBlocks.IRON_LADDER.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        BlockPos reactor = center.offset(-2, 1 + (model.reactorDeck - 1) * 5, -model.halfLength + 3);
        BlockPos box = reactor.offset(3, 1, -1);
        for (ReactorBlock.Part part : ReactorBlock.Part.values()) {
            level.setBlock(ReactorBlock.partPos(reactor, Direction.SOUTH, part), ModBlocks.REACTOR.get()
                    .defaultBlockState().setValue(ReactorBlock.FACING, Direction.SOUTH)
                    .setValue(ReactorBlock.PART, part), Block.UPDATE_CLIENTS);
        }
        level.setBlock(box, ModBlocks.JUNCTION_BOX.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos pump = center.offset(model.halfWidth - 3, 1, -1);
        level.setBlock(pump, ModBlocks.SMALL_PUMP.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(sonar, ModShipBlocks.SONAR.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        var core = (ShipCoreBlockEntity) level.getBlockEntity(sonar);
        var power = (ReactorBlockEntity) level.getBlockEntity(reactor);
        var junction = (JunctionBoxBlockEntity) level.getBlockEntity(box);
        var drain = (DrainPumpBlockEntity) level.getBlockEntity(pump);
        core.setScanBounds(new ShipGeometry.Bounds(center.getX() - model.halfWidth, center.getY(),
                center.getZ() - model.halfLength, center.getX() + model.halfWidth, center.getY() + HEIGHT,
                center.getZ() + model.halfLength));
        core.setPowerBox(box);
        core.configureBeaconSonar(model.sonarKw, edge.beaconActive());
        power.setPowerBox(box);
        power.configureBeaconReactor(model.reactorKw, edge.beaconActive());
        junction.markBeaconJunction();
        if (model == Template.JAGALA) power.setAutoTemp(true);
        drain.setPowerBox(box);
        core.rescan(level);
        if (edge.beaconActive()) return;

        // randomevents_campaign.xml: only variants with eligible spawn tags enter the weighted pool.
        boolean bandits = model != Template.ASUMUS;
        boolean crawlers = model == Template.ASUMUS || model == Template.AJOKKI || model == Template.TASKUMATTI;
        int damageWeight = switch (edge.type()) {
            case ADVANCED, MAZE -> 40;
            case COLD_CAVERNS_TRANSITION -> 50;
            default -> 0;
        };
        int pool = edge.type() == com.opamb.barotrauma.world.level.LevelType.COLD_CAVERNS_TRANSITION
                ? 50 + 50 + (bandits ? 5 : 0) + (crawlers ? 10 : 0) + (model == Template.ASUMUS ? 5 : 0)
                : 40 + 50 + (bandits ? 5 : 0) + (crawlers ? 5 : 0);
        if (damageWeight > 0 && level.random.nextInt(pool) < damageWeight) {
            for (var device : List.<com.opamb.barotrauma.ship.RepairTarget>of(core, power, junction, drain)) {
                if (level.random.nextBoolean()) device.damage(device.condition() * (0.2 + level.random.nextDouble() * 0.2));
            }
            // 每面外板分段取若干代表点，对应设施损伤而非整层失压。
            for (int i = 0; i < damageWalls.size(); i += 8) {
                if (level.random.nextFloat() < 0.25F) {
                    float maximum = com.opamb.barotrauma.ship.HullDamage.PLATING_MAX_HEALTH;
                    core.damageBlock(level, damageWalls.get(i), maximum * (0.2F + 0.8F * level.random.nextFloat()), null);
                }
            }
        }
    }

    public static void keepLoaded(ServerLevel level, BlockPos sonar, boolean loaded) {
        if (sonar == null) return;
        if (loaded) level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(sonar), 2, sonar);
        else level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(sonar), 2, sonar);
    }

    public static boolean protectsDevice(net.minecraft.world.level.Level level, BlockPos device) {
        if (!(level instanceof ServerLevel server) || !server.dimension().equals(ModDimensions.THE_DEEP)) return false;
        var round = CampaignState.get(server).round();
        return round.isDiving() && round.beaconObjectiveShown() && round.beacon() != null
                && round.beacon().distSqr(device) <= 32 * 32;
    }

    public static boolean working(ServerLevel level, BlockPos sonar) {
        if (sonar == null || !(level.getBlockEntity(sonar) instanceof ShipCoreBlockEntity core)
                || !core.isBeaconSonar() || core.state() == null) return false;
        return core.condition() > 0 && core.sonarCycle().mode() == SonarScan.Mode.ACTIVE
                && core.operatingVoltage(level, core.state(), false) >= ShipCoreBlockEntity.TERMINAL_MIN_VOLTAGE;
    }
}
