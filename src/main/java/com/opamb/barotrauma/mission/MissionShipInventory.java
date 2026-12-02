package com.opamb.barotrauma.mission;

import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.equipment.BagContainer;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.CrateContainer;
import com.opamb.barotrauma.item.CrateItem;
import com.opamb.barotrauma.ship.vs.VsPilot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** The active player vessel's containers and loose cargo at settlement. */
final class MissionShipInventory {
    private final List<Container> containers = new ArrayList<>();
    private final List<ItemEntity> loose = new ArrayList<>();

    private MissionShipInventory() {}

    static MissionShipInventory of(ServerLevel level, BlockPos berth, boolean allCrew) {
        var inventory = new MissionShipInventory();
        Predicate<Vec3> aboard;
        if (berth == null) {
            aboard = pos -> VsPilot.isInsideInterior(level, pos);
            VsPilot.assembledBlocks().keySet().stream().sorted(Comparator.comparingLong(BlockPos::asLong))
                    .map(VsPilot::toYard).filter(java.util.Objects::nonNull)
                    .forEach(pos -> inventory.addBlockContainer(level, pos));
        } else if (level.getBlockEntity(berth) instanceof ShipCoreBlockEntity core) {
            var ship = core.state() == null ? core.rescan(level) : core.state();
            if (ship == null) return inventory;
            var cells = new java.util.HashSet<BlockPos>();
            for (var room : ship.geometry().compartments()) cells.addAll(room.interiorCells());
            for (var pocket : ship.geometry().openPockets()) cells.addAll(pocket.interiorCells());
            aboard = pos -> cells.contains(BlockPos.containing(pos));
            ship.collectBlocks(level).stream().sorted(Comparator.comparingLong(BlockPos::asLong))
                    .forEach(pos -> inventory.addBlockContainer(level, pos));
        } else {
            return inventory;
        }
        level.players().stream().filter(p -> p.isAlive() && !p.isSpectator())
                .filter(p -> allCrew || aboard.test(p.position()) || aboard.test(p.getBoundingBox().getCenter()))
                .sorted(Comparator.comparing(ServerPlayer::getUUID))
                .forEach(p -> {
                    inventory.containers.add(p.getInventory());
                    inventory.containers.add(BagManager.container(p));
                });
        for (var entity : level.getAllEntities()) {
            if (entity instanceof ItemEntity item && aboard.test(item.position())) inventory.loose.add(item);
        }
        return inventory;
    }

    private void addBlockContainer(ServerLevel level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof Container container) containers.add(container);
    }

    int count(Predicate<ItemStack> matches) {
        int total = 0;
        for (Container container : containers) total += count(container, matches);
        for (ItemEntity entity : loose) total += count(entity.getItem(), matches);
        return total;
    }

    static int count(ItemStack stack, Predicate<ItemStack> matches) {
        if (stack.isEmpty()) return 0;
        int direct = matches.test(stack) ? stack.getCount() : 0;
        Container child = nestedContainer(stack);
        return direct + (child == null ? 0 : count(child, matches));
    }

    private static int count(Container container, Predicate<ItemStack> matches) {
        int total = 0;
        for (int i = 0; i < container.getContainerSize(); i++) total += count(container.getItem(i), matches);
        return total;
    }

    void take(Predicate<ItemStack> matches, int amount) {
        if (amount <= 0) return;
        for (Container container : containers) {
            amount -= take(container, matches, amount);
            if (amount == 0) return;
        }
        for (ItemEntity entity : loose) {
            ItemStack stack = entity.getItem();
            int taken = take(stack, matches, amount);
            if (taken == 0) continue;
            amount -= taken;
            if (stack.isEmpty()) entity.discard();
            else entity.setItem(stack.copy());
            if (amount == 0) return;
        }
    }

    static int take(Container container, Predicate<ItemStack> matches, int amount) {
        int removed = 0;
        for (int i = 0; i < container.getContainerSize() && removed < amount; i++) {
            ItemStack stack = container.getItem(i);
            int taken = take(stack, matches, amount - removed);
            if (taken > 0) container.setItem(i, stack.isEmpty() ? ItemStack.EMPTY : stack);
            removed += taken;
        }
        return removed;
    }

    static int take(ItemStack stack, Predicate<ItemStack> matches, int amount) {
        if (amount <= 0 || stack.isEmpty()) return 0;
        if (matches.test(stack)) {
            int taken = Math.min(amount, stack.getCount());
            stack.shrink(taken);
            return taken;
        }
        Container child = nestedContainer(stack);
        return child == null ? 0 : take(child, matches, amount);
    }

    private static Container nestedContainer(ItemStack stack) {
        if (!stack.hasTag()) return null;
        if (stack.getItem() instanceof CrateItem crate) return new CrateContainer(stack, crate.capacity());
        int capacity = BagManager.capacityOf(stack);
        if (capacity == 0) return null;
        var bag = new BagContainer();
        bag.bind(stack, capacity);
        return bag;
    }
}
