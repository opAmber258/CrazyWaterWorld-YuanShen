package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** Reads the installed game's atlas directly, using its own crop coordinates. */
final class MedicalReferenceIcons {
    private static final String CONFIG_FILE = "Content/Afflictions.xml";
    private static final String ATLAS_FILE = "Content/UI/MainIconsAtlas.png";
    private static final ResourceLocation TEXTURE = new ResourceLocation(BarotraumaMod.MOD_ID,
            "local_reference/medical_icons");
    private static final Atlas ATLAS = loadAtlas();

    private record Sprite(int x, int y, int width, int height) {
        boolean fits(int atlasWidth, int atlasHeight) {
            return x >= 0 && y >= 0 && width > 0 && height > 0
                    && x <= atlasWidth - width && y <= atlasHeight - height;
        }
    }

    private record Atlas(int width, int height, Map<String, Sprite> sprites) {}

    private MedicalReferenceIcons() {}

    static boolean draw(GuiGraphics graphics, AfflictionType type, int x, int y, int size) {
        Sprite sprite = ATLAS == null ? null : ATLAS.sprites().get(type.id());
        if (sprite == null) {
            return false;
        }
        graphics.blit(TEXTURE, x, y, size, size, sprite.x(), sprite.y(), sprite.width(), sprite.height(),
                ATLAS.width(), ATLAS.height());
        return true;
    }

    private static Atlas loadAtlas() {
        var home = LocalReferenceGame.findInstallation(ATLAS_FILE);
        if (home == null) {
            return null;
        }
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var afflictions = factory.newDocumentBuilder().parse(home.resolve(CONFIG_FILE).toFile())
                    .getDocumentElement().getChildNodes();
            Map<String, Sprite> sprites = new HashMap<>();
            for (int i = 0; i < afflictions.getLength(); i++) {
                if (!(afflictions.item(i) instanceof Element affliction)) {
                    continue;
                }
                String id = affliction.getAttribute("identifier");
                if (AfflictionType.byId(id) == null || id.equals(AfflictionType.STUN.id())) {
                    continue;
                }
                var icons = affliction.getElementsByTagName("icon");
                if (icons.item(0) instanceof Element icon && ATLAS_FILE.equals(icon.getAttribute("texture"))) {
                    Sprite sprite = parseSprite(icon.getAttribute("sourcerect"));
                    if (sprite != null) {
                        sprites.put(id, sprite);
                    }
                }
            }
            if (sprites.isEmpty()) {
                return null;
            }
            try (var input = Files.newInputStream(home.resolve(ATLAS_FILE))) {
                NativeImage image = NativeImage.read(input);
                int width = image.getWidth();
                int height = image.getHeight();
                sprites.values().removeIf(sprite -> !sprite.fits(width, height));
                if (sprites.isEmpty()) {
                    image.close();
                    return null;
                }
                Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(image));
                BarotraumaMod.LOGGER.info("[medical] Loaded {} icons from local reference atlas", sprites.size());
                return new Atlas(width, height, Map.copyOf(sprites));
            }
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException | IOException error) {
            BarotraumaMod.LOGGER.warn("[medical] Could not read local reference icons from {}", home, error);
            return null;
        }
    }

    private static Sprite parseSprite(String rectangle) {
        String[] parts = rectangle.split(",");
        if (parts.length != 4) {
            return null;
        }
        try {
            return new Sprite(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()), Integer.parseInt(parts[3].trim()));
        } catch (NumberFormatException error) {
            return null;
        }
    }
}
