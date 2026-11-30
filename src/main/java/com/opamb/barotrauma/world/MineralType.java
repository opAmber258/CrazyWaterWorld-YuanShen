package com.opamb.barotrauma.world;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/** Cold Caverns ore commonness from the vanilla mineral prefabs. */
public enum MineralType implements StringRepresentable {
    ARAGONITE(0.15, 0.1, 0.0),
    BORNITE(0.8, 0.8, 10.0),
    CASSITERITE(0.3, 0.3, 10.0),
    CHALCOPYRITE(0.25, 0.2, 20.0),
    CHAMOSITE(0.4, 0.4, 50.0),
    CHRYSOPRASE(0.65, 0.65, 5.0),
    CRYOLITE(0.1, 0.4, 30.0),
    DIAMOND(0.6, 0.6, 50.0),
    ESPERITE(0.4, 0.4, 0.0),
    GALENA(0.9, 0.9, 0.0),
    GRAPHITE(0.3, 0.3, 0.0),
    HYDROXYAPATITE(0.45, 0.45, 25.0),
    IRONORE(0.65, 0.65, 10.0),
    LANGBEINITE(0.15, 0.15, 100.0),
    LAZULITE(0.5, 0.5, 15.0),
    POLYHALITE(0.2, 0.2, 25.0),
    PYROMORPHITE(0.2, 0.2, 5.0),
    QUARTZ(0.7, 0.7, 1.0),
    SPHALERITE(0.2, 0.2, 0.0),
    STANNITE(0.75, 0.75, 20.0),
    SYLVITE(0.1, 0.1, 30.0),
    TRIPHYLITE(0.1, 0.1, 10.0),
    URANIUMORE(0.45, 0.1, 25.0);

    public enum Zone { PASSAGE, CAVE, ABYSS }

    private final String id = name().toLowerCase(Locale.ROOT);
    private final double passageWeight;
    private final double caveWeight;
    private final double abyssWeight;

    MineralType(double passageWeight, double caveWeight, double abyssWeight) {
        this.passageWeight = passageWeight;
        this.caveWeight = caveWeight;
        this.abyssWeight = abyssWeight;
    }

    public double weight(Zone zone) {
        return switch (zone) {
            case PASSAGE -> passageWeight;
            case CAVE -> caveWeight;
            case ABYSS -> abyssWeight;
        };
    }

    public Item item() {
        return ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("barotrauma", id));
    }

    public static MineralType byItemId(String itemId) {
        for (MineralType type : values()) {
            if (("barotrauma:" + type.id).equals(itemId)) return type;
        }
        return null;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}
