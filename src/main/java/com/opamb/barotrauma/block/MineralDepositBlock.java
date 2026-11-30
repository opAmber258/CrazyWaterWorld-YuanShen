package com.opamb.barotrauma.block;

import com.opamb.barotrauma.world.MineralType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A removable specimen attached to rock; cutting it leaves the rock intact. */
public final class MineralDepositBlock extends MineralVeinBlock {
    public static final EnumProperty<MineralType> TYPE = EnumProperty.create("mineral", MineralType.class);
    private static final VoxelShape OUTLINE = box(3, 2, 3, 13, 13, 13);

    public MineralDepositBlock(Properties properties) {
        super(properties, MineralType.QUARTZ::item);
        registerDefaultState(stateDefinition.any().setValue(TYPE, MineralType.QUARTZ));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TYPE);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override
    public Item mineral(BlockState state) {
        return state.getValue(TYPE).item();
    }

    @Override
    public int cutYield(RandomSource random) {
        return 1;
    }
}
