package com.opamb.barotrauma.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PlacementRules {
    private PlacementRules() {}

    private static boolean machine(BlockState state) {
        return state.hasBlockEntity()
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("barotrauma");
    }

    private static VoxelShape footprint(Level level, BlockPos pos, BlockState state, boolean machine) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (!machine || shape.isEmpty()) return shape;
        AABB bounds = shape.bounds();
        // Extend only the ends of the machine. Preserve holes and the horizontal outline.
        double bottom = Math.floor(bounds.minY * 2) / 2;
        double top = Math.ceil(bounds.maxY * 2) / 2;
        if (bottom == bounds.minY && top == bounds.maxY) return shape;
        VoxelShape padded = Shapes.empty();
        for (AABB box : shape.toAabbs()) {
            padded = Shapes.or(padded, Shapes.box(box.minX,
                    box.minY == bounds.minY ? bottom : box.minY, box.minZ, box.maxX,
                    box.maxY == bounds.maxY ? top : box.maxY, box.maxZ));
        }
        return padded;
    }

    public static boolean fits(BlockPlaceContext context, BlockState state) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        boolean placingMachine = machine(state);
        VoxelShape placement = footprint(level, pos, state, placingMachine);
        if (placement.isEmpty()) return true;
        AABB bounds = placement.bounds().move(pos);
        // Include neighboring anchors whose collision boxes protrude into the target cells.
        BlockPos from = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ).offset(-1, -1, -1);
        BlockPos to = BlockPos.containing(Math.nextDown(bounds.maxX), Math.nextDown(bounds.maxY),
                Math.nextDown(bounds.maxZ)).offset(1, 1, 1);
        for (BlockPos other : BlockPos.betweenClosed(from, to)) {
            if (other.equals(pos)) continue; // Vanilla has already checked replacement of the anchor.
            BlockState neighbor = level.getBlockState(other);
            if (neighbor.isAir()) continue;
            boolean existingMachine = machine(neighbor);
            if (!placingMachine && !existingMachine) continue;
            VoxelShape occupied = footprint(level, other, neighbor, existingMachine)
                    .move(other.getX() - pos.getX(), other.getY() - pos.getY(), other.getZ() - pos.getZ());
            if (Shapes.joinIsNotEmpty(placement, occupied, BooleanOp.AND)) return false;
        }
        return true;
    }
}
