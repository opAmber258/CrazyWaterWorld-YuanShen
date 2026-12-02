package com.opamb.barotrauma.mission;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.opamb.barotrauma.BarotraumaMod;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 寒冷深穴任务目录：把原版 Missions.xml 里该群系能出的任务全部登记下来，
 * 但只有 {@link MissionFeature#implemented()} 的功能对应条目会被终端发布。
 *
 * <p>数据文件：{@code /data/barotrauma/missions/cold_caverns.json}。</p>
 */
public final class MissionCatalog {

    private static final String RESOURCE = "/data/barotrauma/missions/cold_caverns.json";

    /** 数字 ID 已写入历史存档和货箱。按首次发布时的绑定追加新项。 */
    private static final List<String> SAVED_TEMPLATE_IDS = List.of(
            "cargochemicals", "cargoconstructionminerals", "cargomeditems", "cargovolatilecompoundn",
            "salvageartifactcave", "pyromorphitecollection", "quartzcollection", "uraniumcollection_small",
            "cargosecurityminerals", "diamondcollection", "galenacollection",
            "uraniumcollection", "triphylitecollection", "langbeinitecollection", "ilmenitechamositecollection");

    private static final List<MissionSpec> SPECS = load();
    private static final List<MissionSpec> OFFERS = buildOffers();

    private MissionCatalog() {
    }

    /** 全部已登记的寒冷深穴任务。 */
    public static List<MissionSpec> specs() {
        return SPECS;
    }

    /** 可从存档解析的历史合同模板。正常发布由站点检查模板可用性。 */
    public static List<MissionSpec> offers() {
        return OFFERS;
    }

    /** 按任务 id（1 起）取终端发布的条目；越界返回 null。 */
    public static MissionSpec offer(int contractId) {
        if (contractId <= 0) return null;
        int index = Mission.templateId(contractId) - 1;
        return index >= 0 && index < OFFERS.size() ? OFFERS.get(index) : null;
    }

    private static List<MissionSpec> buildOffers() {
        Map<String, MissionSpec> byId = SPECS.stream()
                .collect(Collectors.toMap(MissionSpec::id, Function.identity()));
        List<MissionSpec> ordered = new ArrayList<>();
        for (String id : SAVED_TEMPLATE_IDS) {
            MissionSpec spec = byId.get(id);
            if (spec == null) throw new IllegalStateException("Missing saved mission template: " + id);
            ordered.add(spec);
        }
        return List.copyOf(ordered);
    }

    private static List<MissionSpec> load() {
        try (InputStream stream = MissionCatalog.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                BarotraumaMod.LOGGER.warn("[missions] 找不到任务目录 {}", RESOURCE);
                return List.of();
            }
            JsonObject root = JsonParser.parseReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray array = root.getAsJsonArray("specs");
            List<MissionSpec> list = new ArrayList<>();
            for (JsonElement element : array) {
                JsonObject obj = element.getAsJsonObject();
                MissionKind kind = MissionKind.fromJson(string(obj, "kind"));
                if (kind == null) {
                    BarotraumaMod.LOGGER.warn("[missions] 未知任务类型 {}",
                            string(obj, "kind") + " (" + string(obj, "id") + ")");
                    continue;
                }
                list.add(new MissionSpec(
                        string(obj, "id"), kind, string(obj, "text"),
                        string(obj, "nameZh"), string(obj, "nameEn"),
                        integer(obj, "reward"), integer(obj, "difficulty"),
                        integer(obj, "minLevelDifficulty"), integer(obj, "maxLevelDifficulty"),
                        string(obj, "spawnType"), string(obj, "fromType"), string(obj, "toType"),
                        string(obj, "mineralItem"), integer(obj, "mineralCount"),
                        decimal(obj, "handover"), reputation(obj.getAsJsonObject("reputation")),
                        additionalMinerals(obj.getAsJsonArray("additionalMinerals"))));
            }
            return List.copyOf(list);
        } catch (Exception e) {
            BarotraumaMod.LOGGER.error("[missions] 读取任务目录失败", e);
            return List.of();
        }
    }

    private static List<Mission.MineralRequirement> additionalMinerals(JsonArray entries) {
        if (entries == null) return List.of();
        List<Mission.MineralRequirement> requirements = new ArrayList<>();
        for (JsonElement element : entries) {
            JsonObject entry = element.getAsJsonObject();
            requirements.add(new Mission.MineralRequirement(string(entry, "item"), integer(entry, "count")));
        }
        return List.copyOf(requirements);
    }

    private static MissionSpec.ReputationReward reputation(JsonObject obj) {
        return obj == null ? null : new MissionSpec.ReputationReward(
                string(obj, "faction"), integer(obj, "amount"), integer(obj, "opposing"));
    }

    private static String string(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return el == null || el.isJsonNull() ? "" : el.getAsString();
    }

    private static double decimal(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return el == null || el.isJsonNull() ? 0.0D : el.getAsDouble();
    }

    private static int integer(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return el == null || el.isJsonNull() ? 0 : el.getAsInt();
    }
}
