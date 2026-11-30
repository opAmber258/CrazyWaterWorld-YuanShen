package com.opamb.barotrauma.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * 平滑水泥墙：潜渊症风格的水泥舱壁装饰墙，{@link HullBlock} 船壳类型
 * （带 breached 状态，数值与潜艇装甲板一致，破坏音效为原版混凝土的 STONE，见 ModBlocks 注册处）。
 *
 * <p>放置时按固定概率权重从 6 张差分贴图里随机一张写进 blockstate 的
 * {@link #VARIANT}，之后该位置保持不变；挖掉重放会重新掷骰。权重为
 * 标准 50%（100/200），竖纹 1 / 竖纹 2 各 2.5%（各 5/200），横纹 1-3 各 15%（各 30/200）。
 * 手持物品形态固定显示标准贴图（item model 直接引用标准模型）。
 * 无合成方式，仅「潜渊症」创造页签获取。</p>
 */
public class SmoothCementWallBlock extends HullBlock {

    /** 贴图差分：0 = 标准；1-2 = 竖纹 1-2；3-5 = 横纹 1-3。 */
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 5);

    public SmoothCementWallBlock(BlockBehaviour.Properties properties) {
        super(properties);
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

    /** 掷骰（分母 200）：标准 50%，竖纹各 2.5%，横纹各 15%。 */
    private static int pickWeightedVariant(RandomSource random) {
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
