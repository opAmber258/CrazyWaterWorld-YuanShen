package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.block.BatteryBlock;
import com.opamb.barotrauma.block.CabinetBlock;
import com.opamb.barotrauma.block.SupercapacitorBlock;
import com.opamb.barotrauma.blockentity.BatteryBlockEntity;
import com.opamb.barotrauma.blockentity.CabinetBlockEntity;
import com.opamb.barotrauma.blockentity.CoilgunLoaderBlockEntity;
import com.opamb.barotrauma.blockentity.DrainPumpBlockEntity;
import com.opamb.barotrauma.blockentity.ReactorBlockEntity;
import com.opamb.barotrauma.blockentity.SupercapacitorBlockEntity;
import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.reactor.ReactorFuel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 潜艇出厂状态预设执行服务：负责把 {@link ShipyardShipPreset} 注入蓝图 NBT、
 * 实时应用到造船厂地块，或从玩家手调好的地块反向捕获为该船专属预设。
 */
public final class ShipyardShipPresetService {

    private static final double BATTERY_MAX_CHARGE = 1600.0D;
    private static final double SUPERCAP_MAX_CHARGE = 20.0D;

    /** 单次预设应用结果统计，用于指令反馈与单元测试断言。 */
    public record ApplySummary(
            int fuelRodsLoaded,
            int powerLinksAdded,
            int weaponLinksAdded,
            int batteriesConfigured,
            int supercapacitorsConfigured,
            int loadersStocked,
            int divingLockersStocked,
            int cratesStocked,
            int cabinetsStocked
    ) {
        public String describe() {
            return String.format(
                    "燃料棒 %d 根 | 补接电线 %d 条 | 补绑火控 %d 条 | 电池 %d / 超容 %d | 弹药装填 %d | 潜水服 %d | 补给箱 %d | 物资柜 %d",
                    fuelRodsLoaded, powerLinksAdded, weaponLinksAdded,
                    batteriesConfigured, supercapacitorsConfigured,
                    loadersStocked, divingLockersStocked, cratesStocked, cabinetsStocked);
        }
    }

    private ShipyardShipPresetService() {
    }

    /**
     * 对 {@code StructureTemplate} NBT 就地应用出厂预设（不要求 Minecraft 运行时注册表初始化，可直接单测）。
     *
     * @param tag               结构 NBT
     * @param worldOrigin       PowerBox 坐标基准原点；为 null 时优先读取 {@code BaroOrigin}，缺省 (0,0,0)
     * @param preset            船体预设配置
     * @param overwriteExisting true=强行覆写已有燃料/电/仓内容；false=按 {@code preset.preserveExistingItems()} 保护已有配置
     */
    public static ApplySummary applyToStructureTag(CompoundTag tag,
                                                   @Nullable BlockPos worldOrigin,
                                                   ShipyardShipPreset preset,
                                                   boolean overwriteExisting) {
        if (tag == null || preset == null) {
            return new ApplySummary(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        BlockPos origin = resolveOrigin(tag, worldOrigin);
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        if (palette.isEmpty() || blocks.isEmpty()) {
            return new ApplySummary(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        // 建立调色板缓存，方便给 battery/supercapacitor 更新 charge 状态
        Map<String, Integer> paletteLookup = new LinkedHashMap<>();
        List<String> paletteNames = new ArrayList<>(palette.size());
        List<Map<String, String>> paletteProps = new ArrayList<>(palette.size());
        for (int i = 0; i < palette.size(); i++) {
            CompoundTag p = palette.getCompound(i);
            String name = p.getString("Name");
            Map<String, String> props = new TreeMap<>();
            if (p.contains("Properties", Tag.TAG_COMPOUND)) {
                CompoundTag pr = p.getCompound("Properties");
                for (String k : pr.getAllKeys()) {
                    props.put(k, pr.getString(k));
                }
            }
            paletteNames.add(name);
            paletteProps.add(props);
            paletteLookup.put(paletteSignature(name, props), i);
        }

        // 扫描全部主设备格
        List<BlockEntry> entries = new ArrayList<>(blocks.size());
        List<BlockEntry> junctionBoxes = new ArrayList<>();
        List<BlockEntry> coilguns = new ArrayList<>();
        List<BlockEntry> loaders = new ArrayList<>();
        List<BlockEntry> supercaps = new ArrayList<>();
        List<BlockEntry> periscopes = new ArrayList<>();
        List<BlockEntry> cabinets = new ArrayList<>();

        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            int st = b.getInt("state");
            if (st < 0 || st >= paletteNames.size()) {
                continue;
            }
            ListTag posTag = b.getList("pos", Tag.TAG_INT);
            if (posTag.size() != 3) {
                continue;
            }
            BlockPos pos = new BlockPos(posTag.getInt(0), posTag.getInt(1), posTag.getInt(2));
            String id = paletteNames.get(st);
            Map<String, String> props = paletteProps.get(st);
            BlockEntry entry = new BlockEntry(b, pos, id, props);
            entries.add(entry);

            if ("barotrauma:junction_box".equals(id)) {
                junctionBoxes.add(entry);
            } else if ("barotrauma:coilgun".equals(id) && "0".equals(props.get("part"))) {
                coilguns.add(entry);
            } else if ("barotrauma:coilgun_loader".equals(id)) {
                loaders.add(entry);
            } else if ("barotrauma:supercapacitor".equals(id)) {
                supercaps.add(entry);
            } else if ("barotrauma:periscope".equals(id)) {
                periscopes.add(entry);
            } else if (("barotrauma:medium_steel_cabinet".equals(id)
                    || "barotrauma:medium_windowed_steel_cabinet".equals(id))
                    && isPartZero(props)) {
                cabinets.add(entry);
            }
        }

        Comparator<BlockEntry> posOrder = Comparator
                .comparingInt((BlockEntry e) -> e.pos.getY())
                .thenComparingInt(e -> e.pos.getX())
                .thenComparingInt(e -> e.pos.getZ());
        junctionBoxes.sort(posOrder);
        coilguns.sort(posOrder);
        loaders.sort(posOrder);
        supercaps.sort(posOrder);
        periscopes.sort(posOrder);
        cabinets.sort(posOrder);

        boolean preserve = preset.preserveExistingItems() && !overwriteExisting;
        int fuelRodsLoaded = 0;
        int powerLinksAdded = 0;
        int weaponLinksAdded = 0;
        int batteriesConfigured = 0;
        int supercapsConfigured = 0;
        int loadersStocked = 0;
        int divingLockersStocked = 0;
        int cratesStocked = 0;
        int cabinetsStocked = 0;

        // 1) 自动补齐缺失的接线盒级联与用电器连线（仅选已确认连通根节点的上级，避免成环；用空间桶索引限控耗时）
        final int maxAutoWires = 4096;
        SpatialPosIndex jbIndex = new SpatialPosIndex();
        if (preset.autoWireMissingPower() && !junctionBoxes.isEmpty()) {
            Set<BlockPos> allJbSet = new HashSet<>(junctionBoxes.size() * 2);
            Map<BlockPos, BlockPos> existingParent = new HashMap<>(junctionBoxes.size() * 2);
            Map<BlockPos, List<BlockPos>> childrenByParent = new HashMap<>();
            for (BlockEntry jb : junctionBoxes) {
                allJbSet.add(jb.pos);
                CompoundTag nbt = ensureNbt(jb.blockTag, "barotrauma:junction_box");
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                if (nbt.contains("PowerBox", Tag.TAG_LONG)) {
                    BlockPos raw = BlockPos.of(nbt.getLong("PowerBox"));
                    BlockPos localParent = raw.subtract(origin);
                    existingParent.put(jb.pos, localParent);
                    childrenByParent.computeIfAbsent(localParent, ignored -> new ArrayList<>()).add(jb.pos);
                }
            }

            Set<BlockPos> rooted = new HashSet<>(junctionBoxes.size() * 2);
            SpatialPosIndex rootedIndex = new SpatialPosIndex();
            Deque<BlockPos> propagate = new ArrayDeque<>();

            // 指向接线盒集合外部（例如直连反应堆）的节点天然已连通根
            for (Map.Entry<BlockPos, BlockPos> pe : existingParent.entrySet()) {
                if (!allJbSet.contains(pe.getValue()) && rooted.add(pe.getKey())) {
                    rootedIndex.add(pe.getKey());
                    propagate.add(pe.getKey());
                }
            }
            // 若无外部根，选首个无上级指针的接线盒为主根（回退第 0 个）
            BlockEntry primaryJb = null;
            for (BlockEntry jb : junctionBoxes) {
                if (!existingParent.containsKey(jb.pos)) {
                    primaryJb = jb;
                    break;
                }
            }
            if (primaryJb == null) {
                primaryJb = junctionBoxes.get(0);
            }
            if (rooted.isEmpty() && rooted.add(primaryJb.pos)) {
                rootedIndex.add(primaryJb.pos);
                propagate.add(primaryJb.pos);
            }
            propagateRooted(propagate, childrenByParent, rooted, rootedIndex);

            for (BlockEntry jb : junctionBoxes) {
                if (powerLinksAdded >= maxAutoWires) {
                    break;
                }
                if (rooted.contains(jb.pos) || existingParent.containsKey(jb.pos)) {
                    continue;
                }
                CompoundTag nbt = ensureNbt(jb.blockTag, "barotrauma:junction_box");
                BlockPos upstream = rootedIndex.nearest(jb.pos);
                if (upstream != null) {
                    nbt.putLong("PowerBox", origin.offset(upstream).asLong());
                    powerLinksAdded++;
                    if (rooted.add(jb.pos)) {
                        rootedIndex.add(jb.pos);
                        propagate.add(jb.pos);
                        propagateRooted(propagate, childrenByParent, rooted, rootedIndex);
                    }
                }
            }
            for (BlockPos r : rooted) {
                jbIndex.add(r);
            }
        }
        if (jbIndex.isEmpty()) {
            for (BlockEntry jb : junctionBoxes) {
                jbIndex.add(jb.pos);
            }
        }

        // 2) 逐设备应用燃料、供电、电量、泵、照明、装填与容器预设
        for (BlockEntry e : entries) {
            String id = e.id;
            Map<String, String> props = e.props;

            // 自动补齐主控用电器 PowerBox（优先接入已连通根节点的接线盒，并受单次预算上限保护）
            if (preset.autoWireMissingPower() && !jbIndex.isEmpty()
                    && powerLinksAdded < maxAutoWires && isMasterPowerDevice(id, props)) {
                CompoundTag nbt = ensureNbt(e.blockTag, beIdFor(id));
                if (!nbt.contains("PowerBox", Tag.TAG_LONG)) {
                    BlockPos nearest = jbIndex.nearest(e.pos);
                    if (nearest != null) {
                        nbt.putLong("PowerBox", origin.offset(nearest).asLong());
                        powerLinksAdded++;
                    }
                }
            }

            // 反应堆燃料棒 + 自动控温开机
            if ("barotrauma:reactor".equals(id) && isMasterPart(props, "front_lower_middle")) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:reactor");
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                if (overwriteExisting || !nbt.contains("ReactorState", Tag.TAG_LIST)) {
                    ListTag state = new ListTag();
                    double[] vals = {
                            preset.reactorPowerOn() ? 1.0D : 0.0D,
                            preset.reactorAutoTemp() ? 1.0D : 0.0D,
                            0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D
                    };
                    for (double v : vals) {
                        state.add(DoubleTag.valueOf(v));
                    }
                    nbt.put("ReactorState", state);
                }
                fuelRodsLoaded += supplyReactor(nbt, preset, preserve);
            }

            // 蓄电池充能与方块状态同步
            if ("barotrauma:battery".equals(id)) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:battery");
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                if (overwriteExisting || !nbt.contains("Charge", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Charge", BATTERY_MAX_CHARGE * preset.batteryChargeRatio());
                    nbt.putDouble("Recharge", preset.batteryRechargeRate());
                    int chargeProp = (int) Math.round(preset.batteryChargeRatio() * 3.0D);
                    chargeProp = Math.max(0, Math.min(3, chargeProp));
                    updateBlockProperty(e.blockTag, id, props, "charge", Integer.toString(chargeProp),
                            palette, paletteLookup, paletteNames, paletteProps);
                    batteriesConfigured++;
                }
            }

            // 超级电容器充能与方块状态同步
            if ("barotrauma:supercapacitor".equals(id)) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:supercapacitor");
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                if (overwriteExisting || !nbt.contains("Charge", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Charge", SUPERCAP_MAX_CHARGE * preset.supercapacitorChargeRatio());
                    nbt.putDouble("Recharge", preset.supercapacitorRechargeRate());
                    int chargeProp = (int) Math.round(preset.supercapacitorChargeRatio() * 5.0D);
                    chargeProp = Math.max(0, Math.min(5, chargeProp));
                    updateBlockProperty(e.blockTag, id, props, "charge", Integer.toString(chargeProp),
                            palette, paletteLookup, paletteNames, paletteProps);
                    supercapsConfigured++;
                }
            }

            // 压载泵 / 排水泵 / 小泵自动模式
            if (("barotrauma:ballast_pump".equals(id) && isMasterPart(props, "lower_middle"))
                    || "barotrauma:drain_pump".equals(id)
                    || "barotrauma:small_pump".equals(id)) {
                CompoundTag nbt = ensureNbt(e.blockTag, beIdFor(id));
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                if (overwriteExisting || !nbt.contains("PumpAuto", Tag.TAG_BYTE)) {
                    nbt.putBoolean("PumpOn", true);
                    nbt.putBoolean("PumpAuto", preset.pumpsAuto());
                    nbt.putInt("PumpFlow", -100);
                }
            }

            // 照明灯具默认开启
            if (id.startsWith("barotrauma:fluorescent_light") || "barotrauma:lamp".equals(id)) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:light");
                if (overwriteExisting || !nbt.contains("Lit", Tag.TAG_BYTE)) {
                    nbt.putBoolean("Lit", preset.lightsOn());
                }
            }

            // 电磁炮装填器预装弹药箱
            if ("barotrauma:coilgun_loader".equals(id) && preset.loadCoilgunLoaders()
                    && !preset.coilgunAmmoId().isBlank()) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:coilgun_loader");
                if (!nbt.contains("Condition", Tag.TAG_DOUBLE)) {
                    nbt.putDouble("Condition", 100.0D);
                }
                boolean hasAmmo = nbt.contains("Ammo", Tag.TAG_COMPOUND)
                        && !nbt.getCompound("Ammo").getString("id").isBlank();
                if (!preserve || !hasAmmo) {
                    CompoundTag ammo = new CompoundTag();
                    ammo.putString("id", preset.coilgunAmmoId());
                    ammo.putByte("Count", (byte) 1);
                    nbt.put("Ammo", ammo);
                    loadersStocked++;
                }
            }

            // 潜水服柜预装带氧气瓶潜水服
            if ("barotrauma:diving_suit_locker".equals(id) && isPartZero(props)
                    && !preset.divingSuitId().isBlank()) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:cabinet");
                boolean hasItems = !nbt.getList("Items", Tag.TAG_COMPOUND).isEmpty();
                if (!preserve || !hasItems) {
                    ListTag items = new ListTag();
                    String tank = preset.divingSuitPreloadTank() ? "barotrauma:oxygen_tank" : null;
                    items.add(makeSlotItem(0, preset.divingSuitId(), 1, tank));
                    nbt.put("Items", items);
                    divingLockersStocked++;
                }
            }

            // 货箱架预装补给箱
            if ("barotrauma:crate_shelf".equals(id) && isPartZero(props)
                    && preset.cratesPerShelf() > 0 && !preset.crateItemId().isBlank()) {
                CompoundTag nbt = ensureNbt(e.blockTag, "barotrauma:cabinet");
                boolean hasItems = !nbt.getList("Items", Tag.TAG_COMPOUND).isEmpty();
                if (!preserve || !hasItems) {
                    ListTag items = new ListTag();
                    int n = Math.min(4, preset.cratesPerShelf());
                    for (int slot = 0; slot < n; slot++) {
                        items.add(makeSlotItem(slot, preset.crateItemId(), 1, null));
                    }
                    nbt.put("Items", items);
                    cratesStocked += n;
                }
            }
        }

        // 3) 钢柜 / 带窗钢柜按包轮分配给船员出航物资
        if (!preset.cabinetPacks().isEmpty() && !cabinets.isEmpty()) {
            int packCount = preset.cabinetPacks().size();
            for (int idx = 0; idx < cabinets.size(); idx++) {
                BlockEntry cab = cabinets.get(idx);
                CompoundTag nbt = ensureNbt(cab.blockTag, "barotrauma:cabinet");
                boolean hasItems = !nbt.getList("Items", Tag.TAG_COMPOUND).isEmpty();
                if (preserve && hasItems) {
                    continue;
                }
                ShipyardShipPreset.SupplyPack pack = preset.cabinetPacks().get(idx % packCount);
                ListTag items = new ListTag();
                int slot = 0;
                for (ShipyardShipPreset.ItemEntry item : pack.items()) {
                    if (slot >= 20) {
                        break;
                    }
                    items.add(makeSlotItem(slot++, item.itemId(), item.count(), item.containedItemId()));
                }
                nbt.put("Items", items);
                cabinetsStocked++;
            }
        }

        // 4) 自动补齐缺失的电磁炮 ↔ 装填器 / 超容 / 潜望镜火控绑定
        if (preset.autoBindMissingWeapons() && !coilguns.isEmpty()) {
            Set<BlockPos> usedLoaders = new HashSet<>();
            for (BlockEntry gun : coilguns) {
                CompoundTag nbt = ensureNbt(gun.blockTag, "barotrauma:turret");
                if (!nbt.contains("LoaderOffset", Tag.TAG_LONG) && !loaders.isEmpty()) {
                    BlockPos pick = nearestUnused(gun.pos, loaders, usedLoaders);
                    if (pick != null) {
                        nbt.putLong("LoaderOffset", pick.subtract(gun.pos).asLong());
                        usedLoaders.add(pick);
                        weaponLinksAdded++;
                    }
                }
                if ((!nbt.contains("PowerOffsets", Tag.TAG_LONG_ARRAY)
                        || nbt.getLongArray("PowerOffsets").length == 0) && !supercaps.isEmpty()) {
                    List<BlockPos> sortedCaps = supercaps.stream()
                            .map(c -> c.pos)
                            .sorted(Comparator.comparingDouble(p -> p.distSqr(gun.pos)))
                            .limit(2)
                            .toList();
                    long[] offs = new long[sortedCaps.size()];
                    for (int i = 0; i < sortedCaps.size(); i++) {
                        offs[i] = sortedCaps.get(i).subtract(gun.pos).asLong();
                    }
                    nbt.putLongArray("PowerOffsets", offs);
                    weaponLinksAdded += offs.length;
                }
            }
            Set<BlockPos> usedGuns = new HashSet<>();
            for (BlockEntry scope : periscopes) {
                CompoundTag nbt = ensureNbt(scope.blockTag, "barotrauma:periscope");
                if (!nbt.contains("TurretOffset", Tag.TAG_LONG)) {
                    BlockPos pick = nearestUnused(scope.pos, coilguns, usedGuns);
                    if (pick != null) {
                        nbt.putLong("TurretOffset", pick.subtract(scope.pos).asLong());
                        usedGuns.add(pick);
                        weaponLinksAdded++;
                    }
                }
            }
        }

        return new ApplySummary(
                fuelRodsLoaded, powerLinksAdded, weaponLinksAdded,
                batteriesConfigured, supercapsConfigured,
                loadersStocked, divingLockersStocked, cratesStocked, cabinetsStocked);
    }

    /**
     * 将预设实时应用到当前造船厂地块的世界方块实体中（不拆船、就地回写 NBT 与电量方块状态）。
     */
    public static ApplySummary applyToPlotInWorld(ServerLevel level,
                                                  ShipyardSavedData.Plot plot,
                                                  ShipyardShipPreset preset,
                                                  boolean overwriteExisting) {
        if (level == null || plot == null || preset == null) {
            return new ApplySummary(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        int minX = plot.minX;
        int minY = plot.originY();
        int minZ = plot.minZ;
        int sizeX = Math.max(1, plot.maxX - minX + 1);
        int sizeY = Math.max(1, plot.maxY - minY + 1);
        int sizeZ = Math.max(1, plot.maxZ - minZ + 1);
        BlockPos origin = new BlockPos(minX, minY, minZ);

        StructureTemplate snapshot = new StructureTemplate();
        snapshot.fillFromWorld(level, origin, new Vec3i(sizeX, sizeY, sizeZ), false, Blocks.AIR);
        CompoundTag tag = snapshot.save(new CompoundTag());
        ApplySummary summary = applyToStructureTag(tag, origin, preset, overwriteExisting);

        // 把修改后的 BlockEntity NBT 与电池/超容 charge 属性就地写回世界
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            ListTag posTag = b.getList("pos", Tag.TAG_INT);
            if (posTag.size() != 3) {
                continue;
            }
            BlockPos worldPos = origin.offset(posTag.getInt(0), posTag.getInt(1), posTag.getInt(2));
            int stIdx = b.getInt("state");
            if (stIdx >= 0 && stIdx < palette.size()) {
                CompoundTag p = palette.getCompound(stIdx);
                String name = p.getString("Name");
                BlockState cur = level.getBlockState(worldPos);
                if ("barotrauma:battery".equals(name) && cur.hasProperty(BatteryBlock.CHARGE)
                        && p.contains("Properties", Tag.TAG_COMPOUND)) {
                    int ch = parseIntSafe(p.getCompound("Properties").getString("charge"), 3);
                    BlockState next = cur.setValue(BatteryBlock.CHARGE, Math.max(0, Math.min(3, ch)));
                    if (!next.equals(cur)) {
                        level.setBlock(worldPos, next, Block.UPDATE_CLIENTS);
                    }
                } else if ("barotrauma:supercapacitor".equals(name) && cur.hasProperty(SupercapacitorBlock.CHARGE)
                        && p.contains("Properties", Tag.TAG_COMPOUND)) {
                    int ch = parseIntSafe(p.getCompound("Properties").getString("charge"), 5);
                    BlockState next = cur.setValue(SupercapacitorBlock.CHARGE, Math.max(0, Math.min(5, ch)));
                    if (!next.equals(cur)) {
                        level.setBlock(worldPos, next, Block.UPDATE_CLIENTS);
                    }
                }
            }
            if (b.contains("nbt", Tag.TAG_COMPOUND)) {
                CompoundTag beTag = b.getCompound("nbt");
                BlockEntity be = level.getBlockEntity(worldPos);
                if (be != null) {
                    be.load(beTag);
                    // 储能设备由 ShipSimulation 持有权威电量：通过服务端接口同步写入模拟，避免下一 tick 被旧值覆盖。
                    if (be instanceof com.opamb.barotrauma.blockentity.BatteryBlockEntity bat
                            && beTag.contains("ChargeKwm", Tag.TAG_DOUBLE)) {
                        bat.setPresetCharge(level, beTag.getDouble("ChargeKwm"));
                    } else if (be instanceof com.opamb.barotrauma.blockentity.SupercapacitorBlockEntity cap
                            && beTag.contains("ChargeKwm", Tag.TAG_DOUBLE)) {
                        cap.setPresetCharge(level, beTag.getDouble("ChargeKwm"));
                    } else {
                        be.setChanged();
                    }
                    level.sendBlockUpdated(worldPos, level.getBlockState(worldPos),
                            level.getBlockState(worldPos), Block.UPDATE_CLIENTS);
                }
            }
        }
        return summary;
    }

    /**
     * 从当前造船厂地块捕获玩家手工配置好的燃料、供电、弹药与仓库内容，生成该船专属预设。
     */
    public static ShipyardShipPreset captureFromPlotInWorld(ServerLevel level,
                                                            ShipyardSavedData.Plot plot,
                                                            String profileName) {
        String fuelRodId = "barotrauma:uranium_fuel_rod";
        int fuelRodCount = 0;
        boolean hasReactor = false;
        boolean reactorPowerOn = true;
        boolean reactorAutoTemp = true;

        double batSum = 0.0D;
        int batCount = 0;
        double capSum = 0.0D;
        int capCount = 0;
        boolean pumpsAuto = true;
        String ammoId = "barotrauma:coilgun_ammo_box";
        boolean hasLoadedLoader = false;
        String suitId = "barotrauma:diving_suit";
        boolean suitHasTank = true;
        String crateId = "barotrauma:supply_crate";
        int crateTotal = 0;
        int shelfCount = 0;
        List<ShipyardShipPreset.SupplyPack> capturedPacks = new ArrayList<>();

        BlockPos min = new BlockPos(plot.minX, plot.originY(), plot.minZ);
        BlockPos max = new BlockPos(plot.maxX, plot.maxY, plot.maxZ);
        int cabIdx = 0;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                continue;
            }
            if (be instanceof ReactorBlockEntity reactor) {
                hasReactor = true;
                int rods = 0;
                for (int s = 0; s < reactor.getContainerSize(); s++) {
                    ItemStack st = reactor.getItem(s);
                    if (ReactorFuel.fuelValue(st) > 0.0D) {
                        rods++;
                        ResourceLocation key = BuiltInRegistries.ITEM.getKey(st.getItem());
                        if (key != null) {
                            fuelRodId = key.toString();
                        }
                    }
                }
                if (rods > fuelRodCount) {
                    fuelRodCount = rods;
                }
                CompoundTag saved = reactor.saveWithoutMetadata();
                ListTag rs = saved.getList("ReactorState", Tag.TAG_DOUBLE);
                if (rs.size() >= 2) {
                    reactorPowerOn = rs.getDouble(0) != 0.0D;
                    reactorAutoTemp = rs.getDouble(1) != 0.0D;
                }
            } else if (be instanceof BatteryBlockEntity battery) {
                CompoundTag saved = battery.saveWithoutMetadata();
                batSum += Math.max(0.0D, Math.min(1.0D, saved.getDouble("Charge") / BATTERY_MAX_CHARGE));
                batCount++;
            } else if (be instanceof SupercapacitorBlockEntity cap) {
                CompoundTag saved = cap.saveWithoutMetadata();
                capSum += Math.max(0.0D, Math.min(1.0D, saved.getDouble("Charge") / SUPERCAP_MAX_CHARGE));
                capCount++;
            } else if (be instanceof DrainPumpBlockEntity pump) {
                CompoundTag saved = pump.saveWithoutMetadata();
                if (saved.contains("PumpAuto", Tag.TAG_BYTE)) {
                    pumpsAuto = saved.getBoolean("PumpAuto");
                }
            } else if (be instanceof CoilgunLoaderBlockEntity loader) {
                ItemStack ammo = loader.ammo();
                if (!ammo.isEmpty()) {
                    hasLoadedLoader = true;
                    ResourceLocation key = BuiltInRegistries.ITEM.getKey(ammo.getItem());
                    if (key != null) {
                        ammoId = key.toString();
                    }
                }
            } else if (be instanceof CabinetBlockEntity cabinet) {
                CabinetBlock.Kind kind = cabinet.kind();
                if (kind == CabinetBlock.Kind.DIVING_SUIT_LOCKER) {
                    ItemStack suit = cabinet.getItem(0);
                    if (!suit.isEmpty()) {
                        ResourceLocation key = BuiltInRegistries.ITEM.getKey(suit.getItem());
                        if (key != null) {
                            suitId = key.toString();
                        }
                        suitHasTank = !ItemSubSlot.get(suit).isEmpty();
                    }
                } else if (kind == CabinetBlock.Kind.CRATE_SHELF) {
                    shelfCount++;
                    for (int s = 0; s < cabinet.getContainerSize(); s++) {
                        ItemStack cr = cabinet.getItem(s);
                        if (!cr.isEmpty()) {
                            crateTotal++;
                            ResourceLocation key = BuiltInRegistries.ITEM.getKey(cr.getItem());
                            if (key != null) {
                                crateId = key.toString();
                            }
                        }
                    }
                } else if (kind == CabinetBlock.Kind.MEDIUM_STEEL_CABINET
                        || kind == CabinetBlock.Kind.MEDIUM_WINDOWED_STEEL_CABINET) {
                    List<ShipyardShipPreset.ItemEntry> items = new ArrayList<>();
                    for (int s = 0; s < cabinet.getContainerSize(); s++) {
                        ItemStack st = cabinet.getItem(s);
                        if (st.isEmpty()) {
                            continue;
                        }
                        ResourceLocation key = BuiltInRegistries.ITEM.getKey(st.getItem());
                        if (key == null) {
                            continue;
                        }
                        ItemStack sub = ItemSubSlot.get(st);
                        String subId = null;
                        if (!sub.isEmpty()) {
                            ResourceLocation sk = BuiltInRegistries.ITEM.getKey(sub.getItem());
                            if (sk != null) {
                                subId = sk.toString();
                            }
                        }
                        items.add(new ShipyardShipPreset.ItemEntry(key.toString(), st.getCount(), subId));
                    }
                    if (!items.isEmpty()) {
                        capturedPacks.add(new ShipyardShipPreset.SupplyPack("cabinet_" + (++cabIdx), List.copyOf(items)));
                    }
                }
            }
        }

        int finalRods = hasReactor ? (fuelRodCount > 0 ? fuelRodCount : 2) : 2;
        double batRatio = batCount > 0 ? batSum / batCount : 1.0D;
        double capRatio = capCount > 0 ? capSum / capCount : 1.0D;
        int cratesPerShelf = shelfCount > 0 ? Math.max(0, Math.min(4, Math.round((float) crateTotal / shelfCount))) : 2;
        List<ShipyardShipPreset.SupplyPack> packs = capturedPacks.isEmpty()
                ? ShipyardShipPreset.tritonCruiser().cabinetPacks()
                : List.copyOf(capturedPacks);

        return new ShipyardShipPreset(
                ShipyardShipPreset.SCHEMA,
                profileName == null || profileName.isBlank() ? "custom" : profileName,
                true,
                fuelRodId,
                finalRods,
                reactorPowerOn,
                reactorAutoTemp,
                true,
                batRatio,
                250.0D,
                capRatio,
                400.0D,
                pumpsAuto,
                true,
                true,
                hasLoadedLoader || true,
                ammoId,
                suitId,
                suitHasTank,
                crateId,
                cratesPerShelf,
                packs
        );
    }

    // ------------------------------------------------------------------
    // 内部辅助方法
    // ------------------------------------------------------------------

    private record BlockEntry(CompoundTag blockTag, BlockPos pos, String id, Map<String, String> props) {
    }

    private static BlockPos resolveOrigin(CompoundTag tag, @Nullable BlockPos explicit) {
        if (explicit != null) {
            return explicit;
        }
        if (tag.contains("BaroOrigin", Tag.TAG_INT_ARRAY)) {
            int[] arr = tag.getIntArray("BaroOrigin");
            if (arr.length == 3) {
                return new BlockPos(arr[0], arr[1], arr[2]);
            }
        }
        return BlockPos.ZERO;
    }

    private static boolean isPartZero(Map<String, String> props) {
        return isMasterPart(props, "0");
    }

    private static boolean isMasterPart(Map<String, String> props, String masterPart) {
        String part = props.get("part");
        return part == null || masterPart.equals(part);
    }

    private static boolean isMasterPowerDevice(String id, Map<String, String> props) {
        return switch (id) {
            case "barotrauma:sonar", "barotrauma:drain_pump", "barotrauma:small_pump",
                    "barotrauma:oxygen_generator", "barotrauma:battery", "barotrauma:supercapacitor",
                    "barotrauma:fluorescent_light", "barotrauma:fluorescent_light_l01",
                    "barotrauma:fluorescent_light_l02", "barotrauma:lamp" -> true;
            case "barotrauma:navigation_terminal", "barotrauma:ballast_pump" ->
                    isMasterPart(props, "lower_middle");
            case "barotrauma:reactor", "barotrauma:engine" ->
                    isMasterPart(props, "front_lower_middle");
            case "barotrauma:fabricator", "barotrauma:deconstructor" ->
                    isMasterPart(props, "lower_left");
            default -> false;
        };
    }

    private static String beIdFor(String blockId) {
        if (blockId.startsWith("barotrauma:fluorescent_light") || "barotrauma:lamp".equals(blockId)) {
            return "barotrauma:light";
        }
        return blockId;
    }

    private static CompoundTag ensureNbt(CompoundTag blockTag, String beId) {
        if (blockTag.contains("nbt", Tag.TAG_COMPOUND)) {
            CompoundTag existing = blockTag.getCompound("nbt");
            if (!existing.contains("id", Tag.TAG_STRING)) {
                existing.putString("id", beId);
            }
            return existing;
        }
        CompoundTag created = new CompoundTag();
        created.putString("id", beId);
        blockTag.put("nbt", created);
        return created;
    }

    // 结构预设也在没有运行时注册表的环境中使用，直接检查存档里的物品 ID。
    private static boolean isFuelRodId(String id) {
        return switch (id) {
            case "barotrauma:uranium_fuel_rod", "barotrauma:thorium_fuel_rod",
                    "barotrauma:fulgurium_fuel_rod", "barotrauma:volatile_fulgurium_fuel_rod" -> true;
            default -> false;
        };
    }

    private static int supplyReactor(CompoundTag reactor, ShipyardShipPreset preset, boolean preserve) {
        if (preset.fuelRodCount() <= 0 || !isFuelRodId(preset.fuelRodId())) {
            return 0;
        }
        ListTag items = preserve ? reactor.getList("Items", Tag.TAG_COMPOUND) : new ListTag();
        boolean[] occupied = new boolean[ReactorBlockEntity.FUEL_SLOTS];
        for (int i = 0; i < items.size(); i++) {
            CompoundTag item = items.getCompound(i);
            int slot = item.getByte("Slot") & 255;
            if (slot >= occupied.length) continue;
            if (isFuelRodId(item.getString("id"))) return 0;
            // 空棒仍属于玩家，保护模式只向空闲槽位补给。
            occupied[slot] = true;
        }
        int loaded = 0;
        for (int slot = 0; slot < occupied.length && loaded < preset.fuelRodCount(); slot++) {
            if (!occupied[slot]) {
                items.add(makeSlotItem(slot, preset.fuelRodId(), 1, null));
                loaded++;
            }
        }
        reactor.put("Items", items);
        return loaded;
    }

    private static CompoundTag makeSlotItem(int slot, String itemId, int count, @Nullable String containedId) {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) slot);
        item.putString("id", itemId);
        item.putByte("Count", (byte) Math.max(1, Math.min(64, count)));
        CompoundTag itemTag = new CompoundTag();
        if (itemId.endsWith("_fuel_rod")) {
            itemTag.putInt("Damage", 0);
        }
        if (containedId != null && !containedId.isBlank()) {
            CompoundTag contained = new CompoundTag();
            contained.putString("id", containedId);
            contained.putByte("Count", (byte) 1);
            itemTag.put("ContainedItem", contained);
        }
        if (!itemTag.isEmpty()) {
            item.put("tag", itemTag);
        }
        return item;
    }

    private static BlockPos nearestPos(BlockPos from, Iterable<BlockPos> candidates) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos c : candidates) {
            double d = c.distSqr(from);
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    private static BlockPos nearestUnused(BlockPos from, List<BlockEntry> entries, Set<BlockPos> used) {
        BlockPos bestUnused = null;
        double bestUnusedDist = Double.MAX_VALUE;
        BlockPos bestAny = null;
        double bestAnyDist = Double.MAX_VALUE;
        for (BlockEntry e : entries) {
            double d = e.pos.distSqr(from);
            if (d < bestAnyDist) {
                bestAnyDist = d;
                bestAny = e.pos;
            }
            if (!used.contains(e.pos) && d < bestUnusedDist) {
                bestUnusedDist = d;
                bestUnused = e.pos;
            }
        }
        return bestUnused != null ? bestUnused : bestAny;
    }

    private static void updateBlockProperty(CompoundTag blockTag, String blockId,
                                            Map<String, String> oldProps, String key, String value,
                                            ListTag palette, Map<String, Integer> lookup,
                                            List<String> names, List<Map<String, String>> propsList) {
        if (value.equals(oldProps.get(key))) {
            return;
        }
        Map<String, String> nextProps = new TreeMap<>(oldProps);
        nextProps.put(key, value);
        String sig = paletteSignature(blockId, nextProps);
        Integer idx = lookup.get(sig);
        if (idx == null) {
            idx = palette.size();
            CompoundTag entry = new CompoundTag();
            entry.putString("Name", blockId);
            CompoundTag pTag = new CompoundTag();
            for (Map.Entry<String, String> pe : nextProps.entrySet()) {
                pTag.putString(pe.getKey(), pe.getValue());
            }
            entry.put("Properties", pTag);
            palette.add(entry);
            names.add(blockId);
            propsList.add(nextProps);
            lookup.put(sig, idx);
        }
        blockTag.putInt("state", idx);
    }

    private static String paletteSignature(String name, Map<String, String> props) {
        StringBuilder sb = new StringBuilder(name);
        for (Map.Entry<String, String> e : props.entrySet()) {
            sb.append('|').append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static void propagateRooted(Deque<BlockPos> queue,
                                        Map<BlockPos, List<BlockPos>> childrenByParent,
                                        Set<BlockPos> rooted,
                                        SpatialPosIndex rootedIndex) {
        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            List<BlockPos> children = childrenByParent.get(cur);
            if (children == null) {
                continue;
            }
            for (BlockPos child : children) {
                if (rooted.add(child)) {
                    rootedIndex.add(child);
                    queue.add(child);
                }
            }
        }
    }

    /** 8×8×8 网格空间桶索引：避免大规模蓝图补线退化为 O(N×M) 全表距离扫描。 */
    private static final class SpatialPosIndex {
        private static final int SHIFT = 3; // cell size = 8
        private static final int CELL = 1 << SHIFT;
        private final Map<Long, List<BlockPos>> buckets = new HashMap<>();
        private int minCx = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE;
        private int minCy = Integer.MAX_VALUE, maxCy = Integer.MIN_VALUE;
        private int minCz = Integer.MAX_VALUE, maxCz = Integer.MIN_VALUE;
        private int count;

        void add(BlockPos pos) {
            int cx = pos.getX() >> SHIFT;
            int cy = pos.getY() >> SHIFT;
            int cz = pos.getZ() >> SHIFT;
            buckets.computeIfAbsent(packCell(cx, cy, cz), ignored -> new ArrayList<>(4)).add(pos);
            if (cx < minCx) minCx = cx;
            if (cx > maxCx) maxCx = cx;
            if (cy < minCy) minCy = cy;
            if (cy > maxCy) maxCy = cy;
            if (cz < minCz) minCz = cz;
            if (cz > maxCz) maxCz = cz;
            count++;
        }

        boolean isEmpty() {
            return count == 0;
        }

        BlockPos nearest(BlockPos from) {
            if (count == 0) {
                return null;
            }
            int fx = from.getX() >> SHIFT;
            int fy = from.getY() >> SHIFT;
            int fz = from.getZ() >> SHIFT;
            int maxSpan = Math.max(
                    Math.max(Math.abs(fx - minCx), Math.abs(maxCx - fx)),
                    Math.max(
                            Math.max(Math.abs(fy - minCy), Math.abs(maxCy - fy)),
                            Math.max(Math.abs(fz - minCz), Math.abs(maxCz - fz))));
            BlockPos best = null;
            double bestDistSq = Double.MAX_VALUE;
            int stopRing = maxSpan;
            for (int r = 0; r <= stopRing; r++) {
                int x0 = Math.max(minCx, fx - r);
                int x1 = Math.min(maxCx, fx + r);
                int y0 = Math.max(minCy, fy - r);
                int y1 = Math.min(maxCy, fy + r);
                int z0 = Math.max(minCz, fz - r);
                int z1 = Math.min(maxCz, fz + r);
                for (int cx = x0; cx <= x1; cx++) {
                    for (int cy = y0; cy <= y1; cy++) {
                        for (int cz = z0; cz <= z1; cz++) {
                            if (r > 0 && Math.abs(cx - fx) < r && Math.abs(cy - fy) < r && Math.abs(cz - fz) < r) {
                                continue;
                            }
                            List<BlockPos> list = buckets.get(packCell(cx, cy, cz));
                            if (list == null) {
                                continue;
                            }
                            for (BlockPos p : list) {
                                double d = p.distSqr(from);
                                if (d < bestDistSq) {
                                    bestDistSq = d;
                                    best = p;
                                }
                            }
                        }
                    }
                }
                if (best != null) {
                    int maxNeededRing = (int) Math.ceil(Math.sqrt(bestDistSq) / CELL) + 1;
                    if (maxNeededRing < stopRing) {
                        stopRing = maxNeededRing;
                    }
                }
            }
            return best;
        }

        private static long packCell(int cx, int cy, int cz) {
            return (((long) cx & 0x1FFFFFL) << 42)
                    | (((long) cy & 0x1FFFFFL) << 21)
                    | ((long) cz & 0x1FFFFFL);
        }
    }

    private static int parseIntSafe(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
