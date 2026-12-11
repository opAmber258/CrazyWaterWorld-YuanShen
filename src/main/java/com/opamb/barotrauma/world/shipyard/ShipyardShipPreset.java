package com.opamb.barotrauma.world.shipyard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 单艘潜艇专属的「出厂船体状态预设」（`<shipDir>/state-preset.json`）。
 *
 * <p>用于控制船只在造船厂载入、试航下水或战役下水时的初始状态：
 * 反应堆燃料棒、电网自动补连线与蓄电比例、泵/照明状态、电磁炮弹药与绑定、
 * 以及潜水服柜/货箱架/钢柜的默认出航物资配给。每艘船独立一份，可按船型定制，
 * 也可通过 {@code /barotrauma shipyard preset capture} 从实船直接捕获更新。</p>
 */
public record ShipyardShipPreset(
        int schema,
        String profile,
        boolean preserveExistingItems,
        String fuelRodId,
        int fuelRodCount,
        boolean reactorPowerOn,
        boolean reactorAutoTemp,
        boolean autoWireMissingPower,
        double batteryChargeRatio,
        double batteryRechargeRate,
        double supercapacitorChargeRatio,
        double supercapacitorRechargeRate,
        boolean pumpsAuto,
        boolean lightsOn,
        boolean autoBindMissingWeapons,
        boolean loadCoilgunLoaders,
        String coilgunAmmoId,
        String divingSuitId,
        boolean divingSuitPreloadTank,
        String crateItemId,
        int cratesPerShelf,
        List<SupplyPack> cabinetPacks
) {

    public static final int SCHEMA = 1;
    public static final String FILE_NAME = "state-preset.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 单条预设物品配置（可选带子格耗材，如潜水服→氧气瓶、焊枪→燃料罐、手电→电池）。 */
    public record ItemEntry(String itemId, int count, @Nullable String containedItemId) {
        public ItemEntry(String itemId, int count) {
            this(itemId, count, null);
        }
    }

    /** 一个钢柜补给包（按全船钢柜顺序轮分配给，避免所有柜子塞满一模一样的杂物）。 */
    public record SupplyPack(String role, List<ItemEntry> items) {
    }

    /** 旗舰巡洋艇「崔顿号」专属出厂预设：完整双铀棒、满电满弹、3 套带氧潜水服、16 补给箱与 6 套分区物资包。 */
    public static ShipyardShipPreset tritonCruiser() {
        return new ShipyardShipPreset(
                SCHEMA,
                "cruiser",
                true,
                "barotrauma:uranium_fuel_rod",
                2,
                true,
                true,
                true,
                1.0D,
                250.0D,
                1.0D,
                400.0D,
                true,
                true,
                true,
                true,
                "barotrauma:coilgun_ammo_box",
                "barotrauma:diving_suit",
                true,
                "barotrauma:supply_crate",
                2,
                List.of(
                        new SupplyPack("damage_control", List.of(
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_fuel_tank", 4),
                                new ItemEntry("barotrauma:wrench", 2),
                                new ItemEntry("barotrauma:screwdriver", 2)
                        )),
                        new SupplyPack("medical", List.of(
                                new ItemEntry("barotrauma:bandage", 6),
                                new ItemEntry("barotrauma:morphine", 3),
                                new ItemEntry("barotrauma:saline", 3),
                                new ItemEntry("barotrauma:blood_pack", 2)
                        )),
                        new SupplyPack("diving", List.of(
                                new ItemEntry("barotrauma:plasma_cutter", 1, "barotrauma:oxygen_tank"),
                                new ItemEntry("barotrauma:plasma_cutter", 1, "barotrauma:oxygen_tank"),
                                new ItemEntry("barotrauma:oxygen_tank", 6),
                                new ItemEntry("barotrauma:diving_knife", 2),
                                new ItemEntry("barotrauma:flashlight", 2, "barotrauma:battery_cell")
                        )),
                        new SupplyPack("engineering", List.of(
                                new ItemEntry("barotrauma:uranium_fuel_rod", 4),
                                new ItemEntry("barotrauma:wrench", 2),
                                new ItemEntry("barotrauma:screwdriver", 2),
                                new ItemEntry("barotrauma:battery_cell", 4)
                        )),
                        new SupplyPack("bridge", List.of(
                                new ItemEntry("barotrauma:flashlight", 2, "barotrauma:battery_cell"),
                                new ItemEntry("barotrauma:oxygen_tank", 4),
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:bandage", 4)
                        )),
                        new SupplyPack("armory", List.of(
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:flashlight", 1, "barotrauma:battery_cell"),
                                new ItemEntry("barotrauma:wrench", 1)
                        ))
                )
        );
    }

    /** 轻型侦察艇预设：1 根铀棒、轻量损管与医疗包。 */
    public static ShipyardShipPreset scout() {
        return new ShipyardShipPreset(
                SCHEMA, "scout", true,
                "barotrauma:uranium_fuel_rod", 1, true, true,
                true, 0.85D, 250.0D, 0.90D, 400.0D,
                true, true, true, true, "barotrauma:coilgun_ammo_box",
                "barotrauma:diving_suit", true,
                "barotrauma:supply_crate", 1,
                List.of(
                        new SupplyPack("scout_kit", List.of(
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_fuel_tank", 2),
                                new ItemEntry("barotrauma:wrench", 1),
                                new ItemEntry("barotrauma:screwdriver", 1),
                                new ItemEntry("barotrauma:oxygen_tank", 4),
                                new ItemEntry("barotrauma:uranium_fuel_rod", 2),
                                new ItemEntry("barotrauma:bandage", 4)
                        ))
                )
        );
    }

    /** 货运艇预设：2 根铀棒、高补给箱配额（每架 3 箱）与长航程备用燃料/损管。 */
    public static ShipyardShipPreset cargo() {
        return new ShipyardShipPreset(
                SCHEMA, "cargo", true,
                "barotrauma:uranium_fuel_rod", 2, true, true,
                true, 1.0D, 250.0D, 0.85D, 400.0D,
                true, true, true, true, "barotrauma:coilgun_ammo_box",
                "barotrauma:diving_suit", true,
                "barotrauma:supply_crate", 3,
                List.of(
                        new SupplyPack("cargo_engineering", List.of(
                                new ItemEntry("barotrauma:uranium_fuel_rod", 4),
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_fuel_tank", 4),
                                new ItemEntry("barotrauma:wrench", 2),
                                new ItemEntry("barotrauma:screwdriver", 2)
                        )),
                        new SupplyPack("cargo_crew", List.of(
                                new ItemEntry("barotrauma:oxygen_tank", 6),
                                new ItemEntry("barotrauma:flashlight", 2, "barotrauma:battery_cell"),
                                new ItemEntry("barotrauma:bandage", 6),
                                new ItemEntry("barotrauma:morphine", 2)
                        ))
                )
        );
    }

    /** 战斗炮艇预设：3 根铀棒、满超容满弹药、强化军械与战损抢修包。 */
    public static ShipyardShipPreset gunboat() {
        return new ShipyardShipPreset(
                SCHEMA, "gunboat", true,
                "barotrauma:uranium_fuel_rod", 3, true, true,
                true, 1.0D, 300.0D, 1.0D, 500.0D,
                true, true, true, true, "barotrauma:coilgun_ammo_box",
                "barotrauma:diving_suit", true,
                "barotrauma:supply_crate", 2,
                List.of(
                        new SupplyPack("gunboat_armory", List.of(
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:coilgun_ammo_box", 1),
                                new ItemEntry("barotrauma:plasma_cutter", 1, "barotrauma:oxygen_tank")
                        )),
                        new SupplyPack("gunboat_repair", List.of(
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_tool", 1, "barotrauma:welding_fuel_tank"),
                                new ItemEntry("barotrauma:welding_fuel_tank", 6),
                                new ItemEntry("barotrauma:uranium_fuel_rod", 4),
                                new ItemEntry("barotrauma:wrench", 2),
                                new ItemEntry("barotrauma:bandage", 6),
                                new ItemEntry("barotrauma:morphine", 4)
                        ))
                )
        );
    }

    /** 极简出航预设：仅补 1 根燃料棒、连线与基础电力，不往柜子塞多余杂物。 */
    public static ShipyardShipPreset minimal() {
        return new ShipyardShipPreset(
                SCHEMA, "minimal", true,
                "barotrauma:uranium_fuel_rod", 1, true, true,
                true, 1.0D, 250.0D, 1.0D, 400.0D,
                true, true, true, true, "barotrauma:coilgun_ammo_box",
                "barotrauma:diving_suit", true,
                "barotrauma:supply_crate", 0,
                List.of()
        );
    }

    /** 按预设档位名获取内建预设。 */
    public static @Nullable ShipyardShipPreset byProfileName(String name) {
        if (name == null) {
            return null;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "cruiser", "triton", "default", "standard" -> tritonCruiser();
            case "scout", "minnow" -> scout();
            case "cargo", "mule" -> cargo();
            case "gunboat", "orca", "combat" -> gunboat();
            case "minimal", "bare" -> minimal();
            default -> null;
        };
    }

    /** 根据每艘船的 ID、标签与设备构成，自动匹配最合适的默认出厂预设。 */
    public static ShipyardShipPreset defaultForShip(@Nullable String shipId,
                                                    @Nullable String tag,
                                                    @Nullable Map<String, Integer> devices) {
        if (ShipyardDefaultSubmarineBuilder.ID.equals(shipId)) {
            return tritonCruiser();
        }
        String lowerId = shipId == null ? "" : shipId.toLowerCase(Locale.ROOT);
        String lowerTag = tag == null ? "" : tag.toLowerCase(Locale.ROOT);
        if (lowerId.contains("scout") || lowerTag.contains("侦察")) {
            return scout();
        }
        if (lowerId.contains("cargo") || lowerTag.contains("货运")) {
            return cargo();
        }
        if (lowerId.contains("gunboat") || lowerId.contains("orca") || lowerTag.contains("战斗")) {
            return gunboat();
        }
        if (devices != null) {
            int guns = devices.getOrDefault("coilgun", 0) + devices.getOrDefault("turret", 0);
            int shelves = devices.getOrDefault("crate_shelf", 0);
            if (guns >= 3) {
                return gunboat();
            }
            if (shelves >= 6) {
                return cargo();
            }
        }
        return tritonCruiser();
    }

    /** 从船库目录读取该船专属的 {@code state-preset.json}；文件不存在或损坏时返回 null。 */
    public static @Nullable ShipyardShipPreset readFromDir(@Nullable Path shipDir) {
        if (shipDir == null) {
            return null;
        }
        Path file = shipDir.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            if (Files.size(file) > 256L * 1024L) {
                return null;
            }
            return fromJson(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** 读取指定船 ID 的专属预设；若尚未单独落盘，则按其 meta 自动生成默认出厂预设。 */
    public static ShipyardShipPreset resolveForShipId(@Nullable String shipId) {
        if (shipId != null && ShipLibrary.validId(shipId)) {
            Path dir = ShipLibrary.directory(shipId);
            ShipyardShipPreset loaded = readFromDir(dir);
            if (loaded != null) {
                return loaded;
            }
            ShipLibrary.Entry meta = ShipLibrary.readMeta(dir);
            if (meta != null) {
                return defaultForShip(meta.id(), meta.tag(), meta.devices());
            }
            return defaultForShip(shipId, null, null);
        }
        return tritonCruiser();
    }

    /** 将本预设原子写入船库目录的 {@code state-preset.json}。 */
    public static boolean writeToDir(Path shipDir, ShipyardShipPreset preset) {
        if (shipDir == null || preset == null) {
            return false;
        }
        try {
            Files.createDirectories(shipDir);
            Path target = shipDir.resolve(FILE_NAME);
            Path tmp = shipDir.resolve(FILE_NAME + ".tmp");
            Files.writeString(tmp, toJson(preset), StandardCharsets.UTF_8);
            ShipLibrary.moveReplace(tmp, target);
            return true;
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    public static String toJson(ShipyardShipPreset p) {
        JsonObject root = new JsonObject();
        root.addProperty("schema", SCHEMA);
        root.addProperty("profile", p.profile());
        root.addProperty("preserveExistingItems", p.preserveExistingItems());

        JsonObject reactor = new JsonObject();
        reactor.addProperty("fuelRodId", p.fuelRodId());
        reactor.addProperty("fuelRodCount", Math.max(0, Math.min(4, p.fuelRodCount())));
        reactor.addProperty("powerOn", p.reactorPowerOn());
        reactor.addProperty("autoTemp", p.reactorAutoTemp());
        root.add("reactor", reactor);

        JsonObject power = new JsonObject();
        power.addProperty("autoWireMissing", p.autoWireMissingPower());
        power.addProperty("batteryChargeRatio", clamp01(p.batteryChargeRatio()));
        power.addProperty("batteryRechargeRate", Math.max(0.0D, p.batteryRechargeRate()));
        power.addProperty("supercapacitorChargeRatio", clamp01(p.supercapacitorChargeRatio()));
        power.addProperty("supercapacitorRechargeRate", Math.max(0.0D, p.supercapacitorRechargeRate()));
        power.addProperty("pumpsAuto", p.pumpsAuto());
        power.addProperty("lightsOn", p.lightsOn());
        root.add("power", power);

        JsonObject weapons = new JsonObject();
        weapons.addProperty("autoBindMissing", p.autoBindMissingWeapons());
        weapons.addProperty("loadCoilgunLoaders", p.loadCoilgunLoaders());
        weapons.addProperty("coilgunAmmoId", p.coilgunAmmoId());
        root.add("weapons", weapons);

        JsonObject stock = new JsonObject();
        stock.addProperty("divingSuitId", p.divingSuitId());
        stock.addProperty("divingSuitPreloadTank", p.divingSuitPreloadTank());
        stock.addProperty("crateItemId", p.crateItemId());
        stock.addProperty("cratesPerShelf", Math.max(0, Math.min(4, p.cratesPerShelf())));
        JsonArray packs = new JsonArray();
        for (SupplyPack pack : p.cabinetPacks()) {
            JsonObject po = new JsonObject();
            po.addProperty("role", pack.role());
            JsonArray items = new JsonArray();
            for (ItemEntry ie : pack.items()) {
                JsonObject io = new JsonObject();
                io.addProperty("id", ie.itemId());
                io.addProperty("count", Math.max(1, Math.min(64, ie.count())));
                if (ie.containedItemId() != null && !ie.containedItemId().isBlank()) {
                    io.addProperty("contained", ie.containedItemId());
                }
                items.add(io);
            }
            po.add("items", items);
            packs.add(po);
        }
        stock.add("cabinetPacks", packs);
        root.add("stock", stock);
        return GSON.toJson(root);
    }

    public static ShipyardShipPreset fromJson(String jsonText) {
        JsonObject root = JsonParser.parseString(jsonText).getAsJsonObject();
        int schema = root.has("schema") ? root.get("schema").getAsInt() : 1;
        String profile = str(root, "profile", "custom");
        boolean preserve = bool(root, "preserveExistingItems", true);

        JsonObject reactor = obj(root, "reactor");
        String fuelRodId = str(reactor, "fuelRodId", "barotrauma:uranium_fuel_rod");
        int fuelRodCount = Math.max(0, Math.min(4, numInt(reactor, "fuelRodCount", 2)));
        boolean reactorPowerOn = bool(reactor, "powerOn", true);
        boolean reactorAutoTemp = bool(reactor, "autoTemp", true);

        JsonObject power = obj(root, "power");
        boolean autoWire = bool(power, "autoWireMissing", true);
        double batRatio = clamp01(numDouble(power, "batteryChargeRatio", 1.0D));
        double batRate = Math.max(0.0D, numDouble(power, "batteryRechargeRate", 250.0D));
        double capRatio = clamp01(numDouble(power, "supercapacitorChargeRatio", 1.0D));
        double capRate = Math.max(0.0D, numDouble(power, "supercapacitorRechargeRate", 400.0D));
        boolean pumpsAuto = bool(power, "pumpsAuto", true);
        boolean lightsOn = bool(power, "lightsOn", true);

        JsonObject weapons = obj(root, "weapons");
        boolean autoBind = bool(weapons, "autoBindMissing", true);
        boolean loadLoaders = bool(weapons, "loadCoilgunLoaders", true);
        String ammoId = str(weapons, "coilgunAmmoId", "barotrauma:coilgun_ammo_box");

        JsonObject stock = obj(root, "stock");
        String suitId = str(stock, "divingSuitId", "barotrauma:diving_suit");
        boolean preloadTank = bool(stock, "divingSuitPreloadTank", true);
        String crateId = str(stock, "crateItemId", "barotrauma:supply_crate");
        int cratesPerShelf = Math.max(0, Math.min(4, numInt(stock, "cratesPerShelf", 2)));

        List<SupplyPack> packs = new ArrayList<>();
        if (stock.has("cabinetPacks") && stock.get("cabinetPacks").isJsonArray()) {
            for (JsonElement el : stock.getAsJsonArray("cabinetPacks")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject po = el.getAsJsonObject();
                String role = str(po, "role", "general");
                List<ItemEntry> items = new ArrayList<>();
                if (po.has("items") && po.get("items").isJsonArray()) {
                    for (JsonElement iel : po.getAsJsonArray("items")) {
                        if (!iel.isJsonObject()) {
                            continue;
                        }
                        JsonObject io = iel.getAsJsonObject();
                        String itemId = str(io, "id", "");
                        if (itemId.isBlank()) {
                            continue;
                        }
                        int count = Math.max(1, Math.min(64, numInt(io, "count", 1)));
                        String contained = io.has("contained") && !io.get("contained").isJsonNull()
                                ? io.get("contained").getAsString() : null;
                        items.add(new ItemEntry(itemId, count, contained));
                    }
                }
                packs.add(new SupplyPack(role, List.copyOf(items)));
            }
        }

        return new ShipyardShipPreset(
                schema, profile, preserve,
                fuelRodId, fuelRodCount, reactorPowerOn, reactorAutoTemp,
                autoWire, batRatio, batRate, capRatio, capRate, pumpsAuto, lightsOn,
                autoBind, loadLoaders, ammoId,
                suitId, preloadTank, crateId, cratesPerShelf, List.copyOf(packs)
        );
    }

    public String describeShort() {
        return String.format(Locale.ROOT,
                "档位=%s | 燃料=%d×%s(%s) | 电池=%.0f%% 超容=%.0f%% | 自动补线=%s | 货箱=%d/架 | 柜子物资包=%d套",
                profile,
                fuelRodCount,
                fuelRodId.replace("barotrauma:", ""),
                reactorPowerOn ? "开机自动" : "待机",
                batteryChargeRatio * 100.0D,
                supercapacitorChargeRatio * 100.0D,
                autoWireMissingPower ? "开" : "关",
                cratesPerShelf,
                cabinetPacks.size());
    }

    private static double clamp01(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }

    private static JsonObject obj(JsonObject parent, String key) {
        return parent != null && parent.has(key) && parent.get(key).isJsonObject()
                ? parent.getAsJsonObject(key) : new JsonObject();
    }

    private static String str(JsonObject obj, String key, String fallback) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsString() : fallback;
    }

    private static boolean bool(JsonObject obj, String key, boolean fallback) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsBoolean() : fallback;
    }

    private static int numInt(JsonObject obj, String key, int fallback) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsInt() : fallback;
    }

    private static double numDouble(JsonObject obj, String key, double fallback) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsDouble() : fallback;
    }
}
