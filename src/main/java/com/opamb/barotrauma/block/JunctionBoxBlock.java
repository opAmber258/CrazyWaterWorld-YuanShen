package com.opamb.barotrauma.block;

import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.network.PowerPanelState;
import com.opamb.barotrauma.registry.ModBlockEntities;
import com.opamb.barotrauma.ship.ShipCores;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 接线盒：墙上分线/过压保护节点。
 *
 * <p>模型真实大小 12×19×8.25 像素（高 = 一方块 + 3 像素），碰撞/轮廓随模型。
 * 放置有两种高度模式（2026-11-30 用户要求），按玩家点击墙面的位置决定：</p>
 * <ul>
 *   <li>点墙面<b>上半</b>：顶面对齐方块顶面，盒体向下探出自身格子 3 像素；</li>
 *   <li>点墙面<b>下半</b>：整体下移半格，顶面对齐半砖线，盒体向下探出 11 像素。</li>
 * </ul>
 *
 * <p>两种模式都会探出格子下沿，因此<b>不能贴地放置</b>：放置时接线盒所在格子
 * 的下方必须不是实心方块（否则盒体会陷进地面），且盒子顶面至少高于地面一格半
 * ——满足条件时上方贴墙放置即为两格高度（2026-11-30 用户要求）。FACING 记录
 * 的是背面（贴墙面）的朝向，门板朝向其反面。</p>
 */
public class JunctionBoxBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** 放置高度模式：false = 顶面对齐方块顶面（探出 3 像素）；true = 顶面对齐半砖线（探出 11 像素）。 */
    public static final BooleanProperty LOWER = BooleanProperty.create("lower");

    // 模型占地：宽 12 像素（左右各留 2）、深 8.25 像素（背面 0.25 嵌入墙内）。
    private static final double EDGE = 2.0D;
    private static final double DEPTH = 8.25D;

    public JunctionBoxBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.SOUTH)
                .setValue(LOWER, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LOWER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        // 只能贴墙（水平墙面）放置：点地面/天花板就是贴地/贴顶，直接拒绝。
        if (face.getAxis() == Direction.Axis.Y) {
            return null;
        }
        BlockPos wall = context.getClickedPos().relative(face.getOpposite());
        if (!context.getLevel().getBlockState(wall).isFaceSturdy(context.getLevel(), wall, face)) {
            return null;
        }
        double relY = context.getClickLocation().y - context.getClickedPos().getY();
        boolean lower = relY < 0.5D;
        // FACING = 门板（正面）朝向；贴墙面在 FACING 的反面。
        return defaultBlockState()
                .setValue(FACING, face)
                .setValue(LOWER, lower);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    private static VoxelShape shape(BlockState state) {
        boolean lower = state.getValue(LOWER);
        // 高度模式：上对齐 = 底 -3 像素、顶 16 像素；下错位 = 底 -11 像素、顶 8 像素。
        double y1 = lower ? -11.0D / 16.0D : -3.0D / 16.0D;
        double y2 = lower ? 8.0D / 16.0D : 1.0D;
        // FACING = 门板（正面）朝向；贴墙面在 FACING 的反面，深度从贴墙一侧算起。
        return switch (state.getValue(FACING)) {
            case SOUTH -> Shapes.box(EDGE / 16.0D, y1, 0.0D,
                    1.0D - EDGE / 16.0D, y2, DEPTH / 16.0D);
            case EAST -> Shapes.box(0.0D, y1, EDGE / 16.0D,
                    DEPTH / 16.0D, y2, 1.0D - EDGE / 16.0D);
            case WEST -> Shapes.box(1.0D - DEPTH / 16.0D, y1, EDGE / 16.0D,
                    1.0D, y2, 1.0D - EDGE / 16.0D);
            default -> Shapes.box(EDGE / 16.0D, y1, 1.0D - DEPTH / 16.0D,
                    1.0D - EDGE / 16.0D, y2, 1.0D);
        };
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                               CollisionContext context) {
        return shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                        CollisionContext context) {
        return shape(state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            // 只有船坞里的方块才做装配坐标换算；普通世界的接线盒仍用世界坐标。
            boolean physical = com.opamb.barotrauma.ship.vs.VsState.active()
                    && com.opamb.barotrauma.ship.vs.VsPilot.isYardBlock(pos);
            BlockPos cell = physical
                    ? com.opamb.barotrauma.ship.vs.VsPilot.toAssembly(pos) : pos;
            net.minecraft.world.phys.Vec3 center = physical
                    ? com.opamb.barotrauma.ship.vs.VsPilot.assemblyToWorld(cell)
                    : net.minecraft.world.phys.Vec3.atCenterOf(pos);
            if (center == null || serverPlayer.distanceToSqr(center) > 64.0D) {
                return InteractionResult.CONSUME;
            }
            // 旧存档/刚放下的盒子可能还没进船体几何，开面板前补一次重扫。
            if (level.getBlockEntity(pos) instanceof JunctionBoxBlockEntity box) {
                if (!box.inHull()) {
                    rescanShip(level, pos);
                }
            }
            PowerPanelState.send(serverPlayer, cell, physical);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        rescanShip(level, pos);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos,
                         BlockState newState, boolean isMoving) {
        super.onRemove(state, level, pos, newState, isMoving);
        if (!state.is(newState.getBlock())) {
            rescanShip(level, pos);
        }
    }

    /**
     * 新放的接线盒必须让船几何重扫一次，否则它不在 {@code geometry.hull()} 里，
     * 方块实体会一直 {@code tracksHullBlock == false}，P 面板也找不到它。
     */
    private static void rescanShip(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return;
        }
        // 附近核心按 64 格找（大船的盒子可能离核心很远），并让物理船重扫船坞几何。
        ShipCores.refreshNearby(level, pos);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new JunctionBoxBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.JUNCTION_BOX.get(),
                JunctionBoxBlockEntity::serverTick);
    }
}
