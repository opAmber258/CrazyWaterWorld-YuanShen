package com.opamb.barotrauma.client;

import com.opamb.barotrauma.block.HullBlock;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 编辑器方块库：按船壳 / 舱门 / 动力 / 设备分类，只列能进船体或属于船内设备的方块。 */
public final class ShipyardPalette {

    public enum Category {
        ALL("全部"),
        HULL("船壳"),
        DOORS("舱门"),
        POWER("动力"),
        WEAPONS("武器"),
        EQUIPMENT("设备"),
        DECOR("内饰");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Entry(BlockState state, ItemStack icon, String name, Category category) {
    }

    private static List<Entry> cache;

    private ShipyardPalette() {
    }

    public static List<Entry> entries() {
        if (cache != null) {
            return cache;
        }
        List<Entry> list = new ArrayList<>();
        add(list, ModShipBlocks.BLOCKS.getEntries());
        add(list, ModBlocks.BLOCKS.getEntries());
        addVanilla(list);
        list.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
        cache = List.copyOf(list);
        return cache;
    }

    private static void addVanilla(List<Entry> list) {
        Block[] vanilla = {
                Blocks.GRAY_BED,
                Blocks.BLUE_BED,
                Blocks.RED_BED,
                Blocks.IRON_BARS,
                Blocks.IRON_TRAPDOOR,
                Blocks.CHAIN,
                Blocks.DEEPSLATE_TILE_STAIRS,
                Blocks.DEEPSLATE_TILE_SLAB,
                Blocks.STONE_BRICK_STAIRS,
                Blocks.BARREL,
                Blocks.CHEST,
                Blocks.REDSTONE_LAMP,
                Blocks.LEVER,
                Blocks.STONE_BUTTON,
                Blocks.OAK_SIGN
        };
        for (Block block : vanilla) {
            ItemStack icon = new ItemStack(block.asItem());
            if (!icon.isEmpty()) {
                list.add(new Entry(block.defaultBlockState(), icon, block.getName().getString(), classify(block)));
            }
        }
    }

    public static List<Entry> entries(Category category, String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Category want = category == null ? Category.ALL : category;
        return entries().stream()
                .filter(entry -> want == Category.ALL || entry.category() == want)
                .filter(entry -> needle.isEmpty()
                        || entry.name().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
    }

    private static void add(List<Entry> list, Iterable<? extends RegistryObject<Block>> blocks) {
        for (RegistryObject<Block> holder : blocks) {
            Block block = holder.get();
            // 尚未完成模型的占位方块不进造船厂方块库，避免显示紫黑缺失贴图块
            if (block == ModBlocks.OXYGEN_TANK_SHELF.get()
                    || block == ModBlocks.DIVING_SUIT_STATION.get()) {
                continue;
            }
            BlockState state = block.defaultBlockState();
            if (!ModShipBlocks.isShipBlock(state) && !ModShipBlocks.isEquipment(state)) {
                continue;
            }
            ItemStack icon = new ItemStack(block.asItem());
            if (icon.isEmpty()) {
                continue;
            }
            list.add(new Entry(state, icon, block.getName().getString(), classify(block)));
        }
    }

    private static Category classify(Block block) {
        String path = BuiltInRegistries.BLOCK.getKey(block).getPath().toLowerCase(Locale.ROOT);
        if (path.contains("door") || path.contains("hatch") || path.contains("trapdoor")) {
            return Category.DOORS;
        }
        if (path.contains("reactor") || path.contains("engine")
                || path.contains("battery") || path.contains("capacitor")
                || path.contains("junction")) {
            return Category.POWER;
        }
        if (path.contains("coilgun") || path.contains("turret")
                || path.contains("periscope") || path.contains("dummy_station")) {
            return Category.WEAPONS;
        }
        if (block instanceof HullBlock || path.contains("hull") || path.contains("plating")
                || path.contains("glass") || path.contains("ladder")
                || path.contains("wall") || path.contains("floor")
                || path.contains("stair") || path.contains("slab")
                || path.contains("iron_bars") || path.contains("chain")) {
            return Category.HULL;
        }
        if (path.contains("cabinet") || path.contains("shelf") || path.contains("locker")
                || path.contains("light") || path.contains("lamp")
                || path.contains("bed") || path.contains("barrel") || path.contains("chest")
                || path.contains("sign") || path.contains("lever") || path.contains("button")
                || path.contains("cpu_6700x3d")) {
            return Category.DECOR;
        }
        return Category.EQUIPMENT;
    }

    /** 判断该方块是否可用于满足指定的船厂校验条件（用于“跟踪条件 → 方块库高亮”）。 */
    public static boolean satisfiesRequirement(BlockState state, String reqId) {
        if (state == null || reqId == null || reqId.isEmpty()) {
            return false;
        }
        return switch (reqId) {
            case "core", "helm" -> state.is(ModShipBlocks.NAVIGATION_TERMINAL.get())
                    || state.is(ModShipBlocks.SONAR.get());
            case "reactor" -> state.is(ModBlocks.REACTOR.get());
            case "engine" -> state.is(ModBlocks.ENGINE.get());
            case "pump" -> state.is(ModBlocks.DRAIN_PUMP.get())
                    || state.is(ModBlocks.SMALL_PUMP.get());
            case "ballast" -> state.is(ModBlocks.BALLAST_PUMP.get());
            case "oxygen" -> state.is(ModBlocks.OXYGEN_GENERATOR.get())
                    || state.is(ModBlocks.VENT.get());
            case "doors" -> state.is(ModShipBlocks.BULKHEAD_DOOR.get())
                    || state.is(ModShipBlocks.HATCH.get())
                    || state.is(ModShipBlocks.HATCH_LADDER.get());
            case "power" -> state.is(ModBlocks.REACTOR.get())
                    || state.is(ModBlocks.BATTERY.get())
                    || state.is(ModBlocks.SUPERCAPACITOR.get())
                    || state.is(ModBlocks.JUNCTION_BOX.get());
            case "sealed" -> state.getBlock() instanceof HullBlock
                    || state.is(ModShipBlocks.BULKHEAD_DOOR.get())
                    || state.is(ModShipBlocks.HATCH.get())
                    || state.is(ModShipBlocks.HATCH_LADDER.get());
            case "structure" -> state.getBlock() instanceof HullBlock;
            default -> false;
        };
    }
}
