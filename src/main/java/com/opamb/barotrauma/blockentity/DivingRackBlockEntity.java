package com.opamb.barotrauma.blockentity;

import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.item.DivingSuitItem;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Diving lockers draw power and use the generator's oxygen line to fill their actual contents. */
public final class DivingRackBlockEntity extends CabinetBlockEntity implements PowerConsumer {
    private static final double REFILL_VOLTAGE = 0.1D;
    private BlockPos boundBox;
    private ShipState cachedShip;
    private long nextShipLookup;
    private int refillPhase;

    public DivingRackBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public void tick(ServerLevel level) {
        BlockPos cell = getBlockPos();
        ShipState ship;
        if (VsState.active() && VsPilot.isYardBlock(cell)) {
            ship = VsState.activeState();
            cell = VsPilot.toAssembly(cell);
        } else {
            if (level.getGameTime() >= nextShipLookup) {
                nextShipLookup = level.getGameTime() + 20;
                cachedShip = ShipCores.stateOwning(level, cell, 64.0D);
            }
            ship = cachedShip;
        }
        if (ship == null || !ship.tracksHullBlock(cell)) return;

        var simulation = ship.simulation();
        simulation.reportConsumer(cell, powerDemandKw(), minVoltage(), boundBox);
        if (simulation.consumerVoltage(cell) <= REFILL_VOLTAGE || simulation.pumpBody(cell) < 0
                || simulation.submergedAt(cell, ship.breaches().stream().map(ShipState.Breach::pos).toList())
                || !simulation.drawDivingRackOxygen(1.0D / 20.0D)) return;

        // XML adds 1/200 per second. The existing 300-point bottles gain 3 points per 40 active ticks.
        int oldPhase = refillPhase;
        refillPhase = (refillPhase + 3) % 40;
        if (refillPhase >= oldPhase) return;
        boolean changed = false;
        for (int i = 0; i < getContainerSize(); i++) {
            ItemStack stack = getItem(i);
            boolean suit = stack.getItem() instanceof DivingSuitItem;
            ItemStack tank = suit ? ItemSubSlot.get(stack) : stack;
            if (!OxygenGeneratorBlockEntity.isTankItem(tank) || tank.getDamageValue() <= 0) continue;
            tank.setDamageValue(tank.getDamageValue() - 1);
            if (suit) ItemSubSlot.set(stack, tank);
            changed = true;
        }
        if (changed) setChanged();
    }

    @Override
    public double powerDemandKw() {
        return switch (kind()) {
            case DIVING_SUIT_LOCKER -> 10.0D;
            case OXYGEN_TANK_SHELF -> 30.0D;
            case DIVING_SUIT_STATION -> 40.0D;
            default -> 0.0D;
        };
    }

    @Override
    public double minVoltage() { return REFILL_VOLTAGE; }

    @Override
    public @Nullable BlockPos powerBox() { return boundBox; }

    @Override
    public void setPowerBox(@Nullable BlockPos box) {
        boundBox = box == null ? null : box.immutable();
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (boundBox != null) tag.putLong("PowerBox", boundBox.asLong());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        boundBox = tag.contains("PowerBox") ? BlockPos.of(tag.getLong("PowerBox")) : null;
    }
}
