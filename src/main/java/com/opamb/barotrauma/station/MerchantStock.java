package com.opamb.barotrauma.station;

import com.opamb.barotrauma.campaign.MapNode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** 原作 1.15.33.2 各站主商人的已接入商品价格与库存范围。 */
public final class MerchantStock {
    private static final String PATH = "/data/barotrauma/stations/primary_store_prices.tsv";
    private static final Map<String, Map<String, ItemPrice>> PRICES = load();

    private MerchantStock() {}

    public record ItemPrice(int base, float buyingMultiplier, int minStock, int maxStock) {
        public boolean buyable() { return maxStock > 0; }
    }

    public static String primaryMerchant(MapNode node) {
        return switch (node.locationType()) {
            case "city" -> "merchantcity";
            case "mine" -> "merchantmine";
            case "military" -> "merchantmilitary";
            case "research" -> "merchantresearch";
            case "uusi-turcu" -> "merchantuusiturcu";
            case "newiapetus" -> "merchantnewiapetus";
            case "tutorialoutpost" -> "merchanttutorial";
            default -> "merchantoutpost";
        };
    }

    public static int initialBalance(String merchant) {
        return "merchantcity".equals(merchant) ? 6000 : 5000;
    }

    public static ItemPrice price(String merchant, String itemId) {
        return PRICES.getOrDefault(merchant, Map.of()).get(itemId);
    }

    private static Map<String, Map<String, ItemPrice>> load() {
        var stream = MerchantStock.class.getResourceAsStream(PATH);
        if (stream == null) throw new IllegalStateException("Missing " + PATH);
        Map<String, Map<String, ItemPrice>> prices = new HashMap<>();
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String row; (row = reader.readLine()) != null; ) {
                if (row.isBlank() || row.startsWith("#")) continue;
                String[] fields = row.split("\\t");
                prices.computeIfAbsent(fields[0], ignored -> new HashMap<>()).put(
                        "barotrauma:" + fields[1], new ItemPrice(Integer.parseInt(fields[2]),
                                Float.parseFloat(fields[3]), Integer.parseInt(fields[4]), Integer.parseInt(fields[5])));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + PATH, e);
        }
        return prices;
    }
}
