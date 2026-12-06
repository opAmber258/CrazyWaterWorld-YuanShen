package com.opamb.barotrauma.block;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** 放置时为水泥船壳墙选定并保存一个贴图差分。 */
public class CementWallBlock extends HullBlock {

    /** 模型 0 是物品与默认方块状态共用的标准贴图。 */
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 5);

    public enum Finish { SMOOTH, ROUGH }

    private final Finish finish;

    public CementWallBlock(BlockBehaviour.Properties properties, Finish finish) {
        super(properties);
        this.finish = finish;
        registerDefaultState(defaultBlockState().setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(VARIANT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(VARIANT, pickWeightedVariant(context.getLevel().random));
    }

    @Override
    public SoundEvent getBreachSound() {
        return SoundType.STONE.getBreakSound();
    }

    /** 平滑墙按 200 份分配，普通墙按 100 份分配。 */
    private int pickWeightedVariant(RandomSource random) {
        if (finish == Finish.ROUGH) {
            int roll = random.nextInt(100);
            if (roll < 80) {
                return roll / 40;
            }
            return 2 + (roll - 80) / 5;
        }
        int roll = random.nextInt(200);
        if (roll < 100) {
            return 0;
        }
        if (roll < 105) {
            return 1;
        }
        if (roll < 110) {
            return 2;
        }
        if (roll < 140) {
            return 3;
        }
        return roll < 170 ? 4 : 5;
    }
}
