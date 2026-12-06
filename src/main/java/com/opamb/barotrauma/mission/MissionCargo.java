package com.opamb.barotrauma.mission;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.CabinetBlock;
import com.opamb.barotrauma.blockentity.CabinetBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.equipment.BagContainer;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.CrateContainer;
import com.opamb.barotrauma.item.CrateItem;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 货运任务的货物（照原版 {@code CargoMission}）：
 *
 * <ul>
 *   <li>接取时把真实箱子生成到船上 {@code crateshelf} 的空格里（一箱一格），
 *       箱子里按 {@link CargoManifest} 塞内容物，箱子 NBT 记下任务 id；</li>
 *   <li>船上没有空货架时退化成 1 个散箱（掉在货架/玩家旁边，出航后跟着船走）；</li>
 *   <li>靠泊目的站时统计“还在船上/玩家身上”的任务箱，达到 98% 才成功，
 *       结算按 箱数 × 每箱报酬，任务结束（成功/失败/放弃/超时）清掉所有任务箱。</li>
 * </ul>
 *
 * <p>原版完成判定见 {@code CargoMission.DetermineCompleted}/{@code IsItemDelivered}：
 * 靠站时统计未移除、Condition&gt;0、还在本船（或连挂船）上的货物 / 总数 ≥
 * {@code requireddeliveryamount}（默认 0.98）。</p>
 */
public final class MissionCargo {

    /** 箱子物品 NBT：这条货物属于哪个任务（{@link Mission#id}）。 */
    public static final String TAG_MISSION = "BarotraumaCargoMission";
    private static final String TAG_ASSIGNMENT = "BarotraumaCargoAssignment";
    /** 散箱 ItemEntity 持久数据：相对船核心的偏移（出航后跟船用）。 */
    public static final String TAG_OFFSET = "BarotraumaCargoOffset";
    /** 散箱 ItemEntity 持久数据：只有接任务时生成的那一个散箱会跟船（玩家事后丢下海的不会）。 */
    public static final String TAG_PINNED = "BarotraumaCargoPinned";

    /** 统计“还在船上”的散箱半径（相对船核心）。 */
    private static final double LOOSE_RADIUS = 48.0D;

    /** 原版默认 {@code requireddeliveryamount}。 */
    public static final float REQUIRED_DELIVERY_AMOUNT = CargoManifest.REQUIRED_DELIVERY_AMOUNT;

    private MissionCargo() {
    }

    /** 这条任务的货物清单；不是货运任务返回 null。 */
    @Nullable
    public static CargoManifest manifestFor(Mission mission) {
        MissionSpec spec = MissionCatalog.offer(mission.id);
        return spec == null ? null : CargoManifest.forMission(spec.id());
    }

    public static boolean isCargoMission(Mission mission) {
        return manifestFor(mission) != null;
    }

    /** 生成一箱任务货物（箱型 + 内容物 + 任务 id 标签）。 */
    public static ItemStack createCrate(Mission mission, CargoManifest manifest) {
        Item crateItem = BuiltInRegistries.ITEM.get(
                new ResourceLocation(BarotraumaMod.MOD_ID, manifest.crateItemId()));
        ItemStack stack = new ItemStack(crateItem);
        markCargo(stack, mission);
        if (!(crateItem instanceof CrateItem crate)) {
            // 箱型物品没注册上（不该发生）：至少别把任务卡死。
            return stack;
        }
        int capacity = crate.capacity();
        CrateContainer container = new CrateContainer(stack, capacity);
        int slot = 0;
        for (CargoManifest.Entry entry : manifest.contents()) {
            Item item = BuiltInRegistries.ITEM.get(
                    new ResourceLocation(BarotraumaMod.MOD_ID, entry.itemId()));
            int left = entry.count();
            int maxStack = Math.max(1, item.getMaxStackSize());
            while (left > 0 && slot < capacity) {
                int amount = Math.min(left, maxStack);
                ItemStack inner = new ItemStack(item, amount);
                if (container.canPlaceItem(slot, inner)) {
                    markCargo(inner, mission);
                    // 原作：任务货物（含箱内每一件）都是 AllowStealing=false + 在站内生成
                    // → 算赃物，格子上显示红手。
                    container.setItem(slot, com.opamb.barotrauma.item.Illegitimate.mark(inner));
                    left -= amount;
                }
                slot++;
            }
        }
        return com.opamb.barotrauma.item.Illegitimate.mark(stack);
    }

    private static void markCargo(ItemStack stack, Mission mission) {
        var tag = stack.getOrCreateTag();
        tag.putInt(TAG_MISSION, mission.id);
        if (mission.cargoAssignment() != null) tag.putUUID(TAG_ASSIGNMENT, mission.cargoAssignment());
    }

    public static boolean isCargo(ItemStack stack, Mission mission) {
        if (!isMissionCrate(stack) || stack.getTag().getInt(TAG_MISSION) != mission.id) return false;
        var tag = stack.getTag();
        var assignment = mission.cargoAssignment();
        return assignment == null ? !tag.hasUUID(TAG_ASSIGNMENT)
                : tag.hasUUID(TAG_ASSIGNMENT) && assignment.equals(tag.getUUID(TAG_ASSIGNMENT));
    }

    /** 是不是任意一条任务的货物箱。 */
    public static boolean isMissionCrate(ItemStack stack) {
        return !stack.isEmpty() && stack.getTag() != null && stack.getTag().contains(TAG_MISSION);
    }

    // ------------------------------------------------------------------ 生成

    /**
     * 接取货运任务：把货装到船上货架（有几个空位装几箱），一个空位都没有时
     * 生成 1 个散箱。返回实际生成的箱数（&gt;0），失败返回 0。
     */
    public static int spawn(ServerLevel level, ServerPlayer player, Mission mission) {
        CargoManifest manifest = manifestFor(mission);
        if (manifest == null) {
            return 0;
        }
        int placed = 0;
        int units = 0;
        for (CabinetBlockEntity shelf : shelves(level, player)) {
            for (int slot = 0; slot < shelf.getContainerSize() && placed < manifest.maxCrates();
                 slot++) {
                if (!shelf.getItem(slot).isEmpty()) {
                    continue;
                }
                ItemStack crate = createCrate(mission, manifest);
                if (!shelf.canPlaceItem(slot, crate)) {
                    continue;
                }
                shelf.setItem(slot, crate);
                placed++;
                units += MissionShipInventory.count(crate, stack -> isCargo(stack, mission));
            }
        }
        if (placed == 0) {
            // 原版退化成 1 个散箱；我们把它掉在货架/玩家旁边，出航后由
            // CargoFollowEvents 钉在船上。
            Vec3 at = looseSpawnPoint(level, player);
            ItemEntity entity = new ItemEntity(level, at.x, at.y, at.z,
                    createCrate(mission, manifest));
            entity.setPickUpDelay(10);
            // 只有这一只"接任务时生成的散箱"打跟船标记；玩家事后自己丢下海的箱子不钉。
            entity.getPersistentData().putBoolean(TAG_PINNED, true);
            entity.setUnlimitedLifetime();
            if (level.addFreshEntity(entity)) {
                placed = 1;
                units = MissionShipInventory.count(entity.getItem(), stack -> isCargo(stack, mission));
            }
        }
        mission.setCargo(placed, manifest.rewardPerCrate());
        mission.setCargoUnits(units);
        BarotraumaMod.LOGGER.info("[missions] 货运 {} 装了 {} 箱（每箱 {} credits）",
                mission.id, placed, manifest.rewardPerCrate());
        return placed;
    }

    // ------------------------------------------------------------------ 判定 / 清理

    /** 靠泊目的站时统计货架、舱内散箱及船员手上的货。 */
    public static int countDelivered(ServerLevel level, ServerPlayer player, Mission mission) {
        Vec3 center = coreWorld(level, player);
        return countDelivered(level, shelves(level, player), center == null ? player.position() : center,
                mission, true);
    }

    public static int countDeliveredOffline(ServerLevel level, Mission mission) {
        return countDelivered(level, shelves(level), coreWorld(level), mission, false);
    }

    /** 到站后物理船已拆回方块，按新泊位查找货物，无需从玩家位置猜船的位置。 */
    public static int countAtBerth(ServerLevel level, BlockPos berth, Mission mission, boolean includePlayers) {
        return countDelivered(level, shelvesNear(level, berth), Vec3.atCenterOf(berth), mission, includePlayers);
    }

    private static int countDelivered(ServerLevel level, List<CabinetBlockEntity> shelves, Vec3 center,
                                      Mission mission, boolean includePlayers) {
        int total = 0;
        for (CabinetBlockEntity shelf : shelves) {
            for (int slot = 0; slot < shelf.getContainerSize(); slot++) {
                if (isCargoCrate(shelf.getItem(slot), mission)) total++;
            }
        }
        if (center != null) {
            if (includePlayers) {
                for (ServerPlayer player : level.players()) {
                    if (player.position().distanceToSqr(center) <= LOOSE_RADIUS * LOOSE_RADIUS) {
                        total += countInventory(player, mission);
                    }
                }
            }
            for (ItemEntity entity : looseCrates(level, center)) {
                if (isCargoCrate(entity.getItem(), mission)) total++;
            }
        }
        return Math.min(total, Math.max(1, mission.cargoTotal()));
    }

    /** 这条任务是否达到交付阈值（原版默认 98%）。 */
    public static boolean deliveredEnough(Mission mission, int delivered) {
        return CargoManifest.deliveredEnough(mission.cargoTotal(), delivered);
    }

    public static int countDeliveryUnits(ServerLevel level, BlockPos berth, Mission mission) {
        return MissionShipInventory.of(level, berth, false).count(stack -> isCargo(stack, mission));
    }

    public record Delivery(int delivered, int total, String unit) {
        public boolean completed() { return CargoManifest.deliveredEnough(total, delivered); }
        public String detail() { return "货物 " + delivered + "/" + total + " " + unit; }
    }

    public static Delivery checkDelivery(ServerLevel level, ServerPlayer owner, BlockPos berth, Mission mission) {
        if (mission.cargoUnits() > 0) {
            return new Delivery(countDeliveryUnits(level, berth, mission), mission.cargoUnits(), "件");
        }
        int delivered = berth != null ? countAtBerth(level, berth, mission, owner != null)
                : owner != null ? countDelivered(level, owner, mission) : countDeliveredOffline(level, mission);
        return new Delivery(delivered, mission.cargoTotal(), "箱");
    }

    private static boolean isCargoCrate(ItemStack stack, Mission mission) {
        return stack.getItem() instanceof CrateItem && isCargo(stack, mission);
    }

    /** 清掉这条任务的所有货物：货架、玩家背包/双手、装备背包、地上散箱。 */
    public static void clear(ServerLevel level, ServerPlayer player, Mission mission) {
        MissionShipInventory.of(level, null, true).take(stack -> isCargo(stack, mission), Integer.MAX_VALUE);
        clearShelves(shelves(level, player), mission);
        clearInventories(level, mission);
        clearShipCrates(level, mission);
    }

    /** 只清船上的任务货（货架 + 地上的散箱），离线结算用。 */
    public static void clearShip(ServerLevel level, Mission mission) {
        MissionShipInventory.of(level, null, true).take(stack -> isCargo(stack, mission), Integer.MAX_VALUE);
        clearShelves(shelves(level), mission);
        clearShipCrates(level, mission);
    }

    public static void clearAtBerth(ServerLevel level, BlockPos berth, Mission mission) {
        MissionShipInventory.of(level, berth, true).take(stack -> isCargo(stack, mission), Integer.MAX_VALUE);
        clearShelves(shelvesNear(level, berth), mission);
        clearShipCrates(level, mission);
        clearInventories(level, mission);
    }

    private static void clearShelves(List<CabinetBlockEntity> shelves, Mission mission) {
        for (CabinetBlockEntity shelf : shelves) {
            for (int slot = 0; slot < shelf.getContainerSize(); slot++) {
                if (isCargo(shelf.getItem(slot), mission)) {
                    shelf.setItem(slot, ItemStack.EMPTY);
                }
            }
        }
    }

    private static void clearInventories(ServerLevel level, Mission mission) {
        for (ServerPlayer online : level.getServer().getPlayerList().getPlayers()) {
            clearInventory(online, stack -> isCargo(stack, mission));
        }
    }

    /** Offline inventories are cleaned when their holders next log in. */
    public static void clearExpiredInventory(ServerLevel level, ServerPlayer player) {
        var missions = com.opamb.barotrauma.data.MissionSavedData.get(level).missions();
        clearInventory(player, stack -> {
            if (!isMissionCrate(stack)) return false;
            Mission mission = missions.get(stack.getTag().getInt(TAG_MISSION));
            return mission == null || (mission.state() != Mission.State.ACTIVE
                    && mission.state() != Mission.State.READY) || !isCargo(stack, mission);
        });
    }

    private static void clearShipCrates(ServerLevel level, Mission mission) {
        for (ItemEntity entity : allLooseCrates(level)) {
            ItemStack stack = entity.getItem();
            if (MissionShipInventory.take(stack, item -> isCargo(item, mission), Integer.MAX_VALUE) == 0) continue;
            if (stack.isEmpty()) entity.discard();
            else entity.setItem(stack.copy());
        }
    }

    // ------------------------------------------------------------------ 内部

    /** 船上还有没有能放货的空货架格（给接任务提示用）。 */
    public static boolean hasFreeShelf(ServerLevel level, ServerPlayer player) {
        for (CabinetBlockEntity shelf : shelves(level, player)) {
            for (int slot = 0; slot < shelf.getContainerSize(); slot++) {
                if (shelf.getItem(slot).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 船上所有箱子货架的方块实体（按坐标排序，保证装载顺序稳定）。 */
    public static List<CabinetBlockEntity> shelves(ServerLevel level, ServerPlayer player) {
        List<CabinetBlockEntity> assembled = assembledShelves(level);
        if (assembled != null) {
            return assembled;
        }
        ShipCoreBlockEntity core = ShipCores.nearestCore(
                level, player.blockPosition(), 64.0D);
        return core == null ? List.of() : shelvesOf(level, core, BlockPos.ZERO);
    }

    /** 不依赖玩家实体的货架列表（离线结算/清理用）。 */
    public static List<CabinetBlockEntity> shelves(ServerLevel level) {
        List<CabinetBlockEntity> assembled = assembledShelves(level);
        if (assembled != null) {
            return assembled;
        }
        Vec3 center = coreWorld(level);
        ShipCoreBlockEntity core = center == null ? null
                : ShipCores.nearestCore(level, BlockPos.containing(center), 64.0D);
        return core == null ? List.of() : shelvesOf(level, core, BlockPos.ZERO);
    }

    /**
     * 按给定锚点找货架（起航交付用）。
     *
     * <p>未装配时 {@link #coreWorld(ServerLevel)} 是 null，离线订单又没有玩家
     * 位置可用；起航流程手里只有潜艇锚点，用它在附近找核心。</p>
     */
    public static List<CabinetBlockEntity> shelvesNear(ServerLevel level, BlockPos anchor) {
        List<CabinetBlockEntity> assembled = assembledShelves(level);
        if (assembled != null) {
            return assembled;
        }
        ShipCoreBlockEntity core = ShipCores.nearestCore(level, anchor, 64.0D);
        return core == null ? List.of() : shelvesOf(level, core, BlockPos.ZERO);
    }

    /**
     * 装配后的货架：方块被 VS2 搬到船坞，直接按**装配快照**里的方块位置找。
     *
     * <p>不能拿 {@code core.state()} + {@code collectBlocks(translate)} 去推：
     * 船坞里的核心第一次重扫会把几何记成船坞坐标，再叠一次 translate 就整片
     * 偏移，货架一个都找不到（用户实测：送货任务只掉出 1 个散箱）。快照本来就是
     * 装配坐标，用 {@link VsPilot#toYard} 换到船坞坐标读方块实体最稳。</p>
     *
     * @return null = 没装配/船坞偏移还没对账，调用方退回世界查找
     */
    @Nullable
    private static List<CabinetBlockEntity> assembledShelves(ServerLevel level) {
        if (!com.opamb.barotrauma.ship.vs.VsState.active()) {
            return null;
        }
        if (com.opamb.barotrauma.ship.vs.VsPilot.coreYardPos() == null
                && !com.opamb.barotrauma.ship.vs.VsPilot.ensureYardOffset(level)) {
            // 船坞偏移还没对账：急着回去世界查找只会找到空气，货会掉地上。
            return null;
        }
        Map<BlockPos, net.minecraft.world.level.block.state.BlockState> blocks =
                com.opamb.barotrauma.ship.vs.VsPilot.assembledBlocks();
        if (blocks.isEmpty()) {
            return null;
        }
        List<CabinetBlockEntity> out = new ArrayList<>();
        for (Map.Entry<BlockPos, net.minecraft.world.level.block.state.BlockState> entry
                : blocks.entrySet()) {
            if (entry.getValue().getBlock() != com.opamb.barotrauma.registry.ModBlocks.CRATE_SHELF.get()) {
                continue;
            }
            BlockPos yardPos = com.opamb.barotrauma.ship.vs.VsPilot.toYard(entry.getKey());
            if (yardPos == null) {
                continue;
            }
            if (level.getBlockEntity(yardPos) instanceof CabinetBlockEntity cabinet
                    && cabinet.kind() == CabinetBlock.Kind.CRATE_SHELF) {
                out.add(cabinet);
            }
        }
        out.sort(Comparator.comparingLong(cabinet -> cabinet.getBlockPos().asLong()));
        return out;
    }

    private static List<CabinetBlockEntity> shelvesOf(ServerLevel level, ShipCoreBlockEntity core,
                                                      BlockPos translate) {
        // 船状态不存档：世界重开后没扫过就是 null，这里补一次，否则货架会"凭空消失"。
        ShipState state = core.state() != null ? core.state() : core.rescan(level);
        if (state == null) {
            return List.of();
        }
        Set<BlockPos> blocks = state.collectBlocks(level, translate);
        List<CabinetBlockEntity> out = new ArrayList<>();
        for (BlockPos pos : blocks) {
            if (level.getBlockEntity(pos) instanceof CabinetBlockEntity cabinet
                    && cabinet.kind() == CabinetBlock.Kind.CRATE_SHELF) {
                out.add(cabinet);
            }
        }
        out.sort(Comparator.comparingLong(cabinet -> cabinet.getBlockPos().asLong()));
        return out;
    }

    /** 船核心的世界坐标（船坞里用船体位置 + 核心偏移）。 */
    @Nullable
    public static Vec3 coreWorld(ServerLevel level, ServerPlayer player) {
        Vec3 world = coreWorld(level);
        if (world != null) {
            return world;
        }
        ShipCoreBlockEntity core = ShipCores.nearestCore(level, player.blockPosition(), 64.0D);
        return core == null ? null : Vec3.atCenterOf(core.getBlockPos());
    }

    /** 不依赖玩家实体的船核心世界坐标（离线结算用）。 */
    @Nullable
    public static Vec3 coreWorld(ServerLevel level) {
        Vec3 ship = com.opamb.barotrauma.ship.vs.VsPilot.shipPosition();
        Vec3 offset = com.opamb.barotrauma.ship.vs.VsPilot.shipCoreOffset();
        return ship != null && offset != null ? ship.add(offset) : null;
    }

    /** 按给定锚点找船核心世界坐标（起航交付、未装配潜艇用）。 */
    @Nullable
    public static Vec3 coreWorldNear(ServerLevel level, BlockPos anchor) {
        Vec3 world = coreWorld(level);
        if (world != null) {
            return world;
        }
        ShipCoreBlockEntity core = ShipCores.nearestCore(level, anchor, 64.0D);
        return core == null ? null : Vec3.atCenterOf(core.getBlockPos());
    }

    /** 散箱落点：停泊时掉在货架顶上，出航（物理船装配）时掉在玩家脚边。 */
    private static Vec3 looseSpawnPoint(ServerLevel level, ServerPlayer player) {
        if (com.opamb.barotrauma.ship.vs.VsState.active()) {
            // 物理船装配后货架方块在船坞坐标系里，世界坐标不能用；直接掉在玩家脚边。
            return player.position().add(0.0D, 0.2D, 0.0D);
        }
        for (CabinetBlockEntity shelf : shelves(level, player)) {
            BlockPos pos = shelf.getBlockPos();
            return new Vec3(pos.getX() + 0.5D, pos.getY() + 1.05D, pos.getZ() + 0.5D);
        }
        return player.position().add(0.0D, 0.2D, 0.0D);
    }

    private static int countInventory(ServerPlayer player, Mission mission) {
        int count = 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (isCargoCrate(inventory.getItem(i), mission)) {
                count++;
            }
        }
        BagContainer bag = BagManager.container(player);
        for (int i = 0; i < bag.capacity(); i++) {
            if (isCargoCrate(bag.getItem(i), mission)) {
                count++;
            }
        }
        return count;
    }

    private static void clearInventory(ServerPlayer player, java.util.function.Predicate<ItemStack> remove) {
        MissionShipInventory.take(player.getInventory(), remove, Integer.MAX_VALUE);
        MissionShipInventory.take(BagManager.container(player), remove, Integer.MAX_VALUE);
    }

    /** 当前维度里 center 附近 {@link #LOOSE_RADIUS} 格内躺着的 ItemEntity（算“在船上”）。 */
    private static List<ItemEntity> looseCrates(ServerLevel level, Vec3 center) {
        List<ItemEntity> out = new ArrayList<>();
        double radiusSqr = LOOSE_RADIUS * LOOSE_RADIUS;
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && !item.getItem().isEmpty()
                    && item.position().distanceToSqr(center) <= radiusSqr) {
                out.add(item);
            }
        }
        return out;
    }

    /** 当前维度里所有躺在地上的 ItemEntity（结算清理用，不限制距离）。 */
    private static List<ItemEntity> allLooseCrates(ServerLevel level) {
        List<ItemEntity> out = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && !item.getItem().isEmpty()) {
                out.add(item);
            }
        }
        return out;
    }
}
