package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.MapNode;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads optional local reference-game localization without bundling its files. */
final class CampaignLocalText {
    private static final class Local {
        static final Map<String, List<String>> ENGLISH = load("English");
        static final Map<String, List<String>> CHINESE = load("SimplifiedChinese");
    }

    private CampaignLocalText() {}

    private static Map<String, List<String>> language() {
        return "zh_cn".equals(Minecraft.getInstance().getLanguageManager().getSelected())
                ? Local.CHINESE : Local.ENGLISH;
    }

    static Component name(MapNode node) {
        if (!node.generated()) return node.displayName();
        String id = node.name().toLowerCase(Locale.ROOT);
        List<String> names = values(id);
        if (names.isEmpty()) return node.displayName();
        String base = names.get(0);
        List<String> formats = values("locationnameformat." + node.locationType());
        String full = formats.isEmpty() || node.nameFormat() < 0 ? base
                : formats.get(node.nameFormat() % formats.size()).replace("[name]", base);
        return Component.literal(full);
    }

    static Component localized(String key, Component fallback) {
        List<String> entries = values(key);
        return entries.isEmpty() ? fallback : Component.literal(entries.get(0));
    }

    static String breakingNews() {
        return values("breakingnews").stream().findFirst().orElse("News");
    }

    static List<String> randomNews() {
        List<String> news = new ArrayList<>();
        for (int i = 1; ; i++) {
            List<String> values = values("randomnews" + i);
            if (values.isEmpty()) return news;
            news.add(values.get(0));
        }
    }

    private static List<String> values(String key) {
        return language().getOrDefault(key, Local.ENGLISH.getOrDefault(key, List.of()));
    }

    private static Map<String, List<String>> load(String language) {
        String configured = System.getProperty("barotrauma.referenceGame", System.getenv("BAROTRAUMA_REFERENCE_GAME"));
        List<Path> installations = configured == null ? List.of(
                Path.of("D:/Steam/steamapps/common/Barotrauma"),
                Path.of("C:/Program Files (x86)/Steam/steamapps/common/Barotrauma"))
                : List.of(Path.of(configured));
        Path home = installations.stream().filter(path -> Files.isDirectory(path.resolve("Content/Texts")))
                .findFirst().orElse(null);
        if (home == null) return Map.of();
        Map<String, List<String>> data = new HashMap<>();
        Path folder = home.resolve("Content/Texts").resolve(language);
        try (var files = Files.list(folder)) {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            for (Path path : files.filter(file -> file.toString().endsWith(".xml")).sorted().toList()) {
                var nodes = factory.newDocumentBuilder().parse(path.toFile()).getDocumentElement().getChildNodes();
                for (int i = 0; i < nodes.getLength(); i++) {
                    if (!(nodes.item(i) instanceof Element entry)) continue;
                    String key = entry.getTagName().toLowerCase(Locale.ROOT);
                    if (key.startsWith("locationname") || key.startsWith("locationdescription.") || key.equals("eyeofeuropa")
                            || key.startsWith("missiondescription.") || key.startsWith("faction.") || key.equals("breakingnews") || key.matches("randomnews[0-9]+")) {
                        data.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry.getTextContent().strip());
                    }
                }
            }
        } catch (Exception error) {
            BarotraumaMod.LOGGER.warn("Could not load campaign reference localization: {}", folder, error);
        }
        return Map.copyOf(data);
    }
}
