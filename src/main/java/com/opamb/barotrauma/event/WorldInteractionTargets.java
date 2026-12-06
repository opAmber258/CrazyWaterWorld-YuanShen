package com.opamb.barotrauma.event;

import com.opamb.barotrauma.block.BallastPumpBlock;
import com.opamb.barotrauma.block.BulkheadDoorBlock;
import com.opamb.barotrauma.block.CabinetBlock;
import com.opamb.barotrauma.block.CoilgunBlock;
import com.opamb.barotrauma.block.DeconstructorBlock;
import com.opamb.barotrauma.block.EngineBlock;
import com.opamb.barotrauma.block.FabricatorBlock;
import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.block.NavigationTerminalBlock;
import com.opamb.barotrauma.block.ReactorBlock;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.ship.vs.VsBlockHit;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/** Shared by the label renderer and the server. A label never supplies its own reach or ray. */
public final class WorldInteractionTargets {
    public record BlockTarget(BlockPos owner, BlockHitResult hit, Vec3 anchor, double distanceSq) {}

    private WorldInteractionTargets() {}

    public static boolean hasLabel(BlockState state) {
        return ShipBlockUseEvents.interactive(state) || state.is(ModBlocks.IRON_LADDER.get());
    }

    public static boolean canSelect(BlockState state) {
        // Climbing continues to use physical contact and movement in the three-dimensional world.
        return ShipBlockUseEvents.interactive(state);
    }

    @Nullable
    public static BlockTarget block(Player player, BlockPos pos, BlockState state) {
        double reach = player.getBlockReach();
        if (reach <= 0) return null;
        Level level = player.level();
        BlockPos owner = owner(pos, state).immutable();
        if (!level.hasChunkAt(owner) || !level.getBlockState(owner).is(state.getBlock())) return null;
        var shape = state.getShape(level, pos, CollisionContext.of(player));
        if (shape.isEmpty()) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 localEye = VsBlockHit.interactionPoint(level, pos, eye, false);
        BlockTarget closest = null;
        for (AABB box : shape.toAabbs()) {
            AABB bounds = box.move(pos);
            Vec3 nearest = closestPoint(bounds, localEye);
            // Extend just inside the box so the outline ray crosses the surface.
            Vec3 inside = nearest.lerp(bounds.getCenter(), 1.0E-4D);
            BlockHitResult hit = shape.clip(localEye, inside, pos);
            if (hit == null) continue;
            Vec3 hitWorld = VsBlockHit.interactionPoint(level, pos, hit.getLocation(), true);
            double distanceSq = eye.distanceToSqr(hitWorld);
            if (distanceSq > reach * reach || closest != null && distanceSq >= closest.distanceSq()) continue;
            BlockHitResult obstruction = trace(player, eye, VsBlockHit.interactionPoint(level, pos, inside, true));
            if (obstruction.getType() == HitResult.Type.BLOCK
                    && !obstruction.getBlockPos().equals(pos)) continue;
            Vec3 anchor = VsBlockHit.interactionPoint(level, pos, bounds.getCenter(), true);
            closest = new BlockTarget(owner, hit, anchor, distanceSq);
        }
        return closest;
    }

    public static boolean loose(Player player, ItemEntity item) {
        double reach = player.getEntityReach();
        if (reach <= 0) return false;
        if (!item.isAlive() || item.isInvisible() || item.getItem().isEmpty()) return false;
        var owner = item.getOwner();
        if (owner != null && !owner.getUUID().equals(player.getUUID())) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 anchor = closestPoint(item.getBoundingBox().inflate(item.getPickRadius()), eye);
        return eye.distanceToSqr(anchor) <= reach * reach
                && trace(player, eye, anchor).getType() == HitResult.Type.MISS;
    }

    static Vec3 closestPoint(AABB bounds, Vec3 eye) {
        return new Vec3(Mth.clamp(eye.x, bounds.minX, bounds.maxX),
                Mth.clamp(eye.y, bounds.minY, bounds.maxY), Mth.clamp(eye.z, bounds.minZ, bounds.maxZ));
    }

    private static BlockHitResult trace(Player player, Vec3 eye, Vec3 target) {
        // VS2 hooks Level.clip on both sides to include physical ships in the world ray.
        return player.level().clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
    }

    private static BlockPos owner(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof CabinetBlock) return CabinetBlock.masterPos(pos, state);
        if (state.getBlock() instanceof HatchBlock) return HatchBlock.masterPos(pos, state);
        if (state.getBlock() instanceof BulkheadDoorBlock) return BulkheadDoorBlock.masterPos(pos, state);
        if (state.getBlock() instanceof ReactorBlock) return ReactorBlock.masterPos(pos, state);
        if (state.getBlock() instanceof EngineBlock) return EngineBlock.masterPos(pos, state);
        if (state.getBlock() instanceof BallastPumpBlock) return BallastPumpBlock.masterPos(pos, state);
        if (state.getBlock() instanceof FabricatorBlock) return FabricatorBlock.masterPos(pos, state);
        if (state.getBlock() instanceof DeconstructorBlock) return DeconstructorBlock.masterPos(pos, state);
        if (state.getBlock() instanceof NavigationTerminalBlock) return NavigationTerminalBlock.masterPos(pos, state);
        if (state.getBlock() instanceof CoilgunBlock) return CoilgunBlock.masterPos(state, pos);
        return pos.immutable();
    }
}
