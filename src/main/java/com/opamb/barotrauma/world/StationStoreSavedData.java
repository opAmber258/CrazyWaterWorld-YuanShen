package com.opamb.barotrauma.world;

import com.opamb.barotrauma.station.StoreCatalog;
import com.opamb.barotrauma.station.MerchantStock;
import com.opamb.barotrauma.station.StorePricing;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 每个哨站商人自己的库存/余额/价格修正。
 *
 * <p>对照原作 {@code Location.StoreInfo}：商人余额初始 5000，买进增加、卖出减少；
 * 每次到访新哨站库存 +1；每个商店独立 ±5% 价格修正。按站点 (x,z) 存，
 * 主站和每轮副本站各有一份。</p>
 */
public final class StationStoreSavedData extends SavedData {

    public static final String NAME = "barotrauma_station_stores";
    private static final int INITIAL_BALANCE = 5000;

    private final Map<String, SiteStore> stores = new LinkedHashMap<>();

    public static StationStoreSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                StationStoreSavedData::load, StationStoreSavedData::new, NAME);
    }

    /** 取站点商店；第一次访问时按目录生成库存，新的轮次自动补货。 */
    public SiteStore store(DockingBay.Site site, String merchant, int initialBalance, long worldSeed, int round) {
        String key = site.x() + "," + site.z();
        if ("merchantarmory".equals(merchant)) key += ":" + merchant;
        SiteStore store = stores.get(key);
        if (store == null) {
            store = new SiteStore(key, 0, round);
            store.balance = initialBalance;
            stores.put(key, store);
            setDirty();
        }
        if (store.ensureStock(merchant, initialBalance, worldSeed, round)) {
            setDirty();
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (SiteStore store : stores.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("key", store.key);
            entry.putInt("balance", store.balance);
            entry.putInt("round", store.lastRestockRound);
            entry.putInt("modifier", store.modifier);
            entry.putString("merchant", store.merchant);
            CompoundTag stock = new CompoundTag();
            for (Map.Entry<String, Integer> item : store.stock.entrySet()) {
                stock.putInt(item.getKey(), item.getValue());
            }
            entry.put("stock", stock);
            list.add(entry);
        }
        tag.put("stores", list);
        return tag;
    }

    private static StationStoreSavedData load(CompoundTag tag) {
        StationStoreSavedData data = new StationStoreSavedData();
        ListTag list = tag.getList("stores", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            String key = entry.getString("key");
            if (key.isBlank()) {
                continue;
            }
            SiteStore store = new SiteStore(key,
                    entry.contains("modifier") ? entry.getInt("modifier") : 0,
                    entry.contains("round") ? entry.getInt("round") : 0);
            store.merchant = entry.getString("merchant");
            store.balance = entry.contains("balance") ? entry.getInt("balance") : INITIAL_BALANCE;
            CompoundTag stock = entry.getCompound("stock");
            for (String itemId : stock.getAllKeys()) {
                store.stock.put(itemId, Math.max(0, stock.getInt(itemId)));
            }
            data.stores.put(key, store);
        }
        return data;
    }

    /** 一个站点的商店状态。 */
    public static final class SiteStore {
        private final String key;
        private final Map<String, Integer> stock = new LinkedHashMap<>();
        private int balance = INITIAL_BALANCE;
        private int lastRestockRound;
        private int modifier;
        private String merchant = "";

        private SiteStore(String key, int modifier, int round) {
            this.key = key;
            this.modifier = modifier;
            this.lastRestockRound = round;
        }

        private boolean ensureStock(String merchant, int startingBalance, long worldSeed, int round) {
            boolean changedMerchant = !merchant.equals(this.merchant);
            int steps = Math.max(0, round - lastRestockRound);
            if (!changedMerchant && steps == 0) return false;
            this.merchant = merchant;
            var random = new java.util.Random(worldSeed ^ ((long) key.hashCode() << 32) ^ round);
            modifier = random.nextInt(-StorePricing.PRICE_MODIFIER_RANGE, StorePricing.PRICE_MODIFIER_RANGE + 1);
            if (balance < startingBalance) {
                balance = (int) Math.min(startingBalance, balance + (long) steps * (startingBalance / 10));
            }
            for (StoreCatalog.Entry entry : StoreCatalog.entries()) {
                String itemId = entry.itemId();
                MerchantStock.ItemPrice price = price(itemId);
                if (price == null || !price.buyable()) {
                    stock.remove(itemId);
                    continue;
                }
                int initial = random.nextInt(price.minStock(), price.maxStock() + 1);
                int current = stock.getOrDefault(itemId, initial);
                stock.put(itemId, (int) Math.min(price.maxStock(), (long) current + steps));
            }
            lastRestockRound = round;
            return true;
        }

        public MerchantStock.ItemPrice price(String itemId) {
            return MerchantStock.price(merchant, itemId);
        }

        public int buyPrice(String itemId, int reputation) {
            MerchantStock.ItemPrice price = price(itemId);
            return price == null ? 0 : StorePricing.buyPrice(price.base(), modifier, reputation, price.buyingMultiplier());
        }

        public int sellPrice(String itemId, int reputation) {
            MerchantStock.ItemPrice price = price(itemId);
            return price == null ? 0 : StorePricing.sellPrice(price.base(), modifier, reputation);
        }

        public int stock(String itemId) {
            return Math.max(0, stock.getOrDefault(itemId, 0));
        }

        public void takeOne(String itemId) {
            int current = stock(itemId);
            if (current > 0) {
                stock.put(itemId, current - 1);
            }
        }

        public int balance() {
            return balance;
        }

        public void addBalance(int amount) {
            balance += amount;
        }

        public boolean canPay(int amount) {
            return balance >= amount;
        }

        public void pay(int amount) {
            balance -= amount;
        }

        public int modifier() {
            return modifier;
        }
    }
}
