package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.equipment.CarriedCratePanel;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.BagSlot;
import com.opamb.barotrauma.medical.MedicalItem;
import com.opamb.barotrauma.medical.ModMedicalItems;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import com.opamb.barotrauma.network.MedicalRequestPacket;
import com.opamb.barotrauma.network.MedicalTreatPacket;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Player inventory with a medical sidebar for the player or a teammate. */
public final class MedicalInventoryScreen extends InventoryScreen {

    private static final int SIDEBAR_W = 132;
    private static final int SIDEBAR_MAX_HEIGHT = 250;
    private static final int SIDEBAR_GAP = 6;
    private static final int VITALITY_Y = 30;
    private static final int VITALITY_H = 10;
    private static final int SCAN_Y = 46;
    private static final int BODY_Y = SCAN_Y + 7;
    private static final int INK = 0xFF273136;

    private static final Map<AfflictionType, List<Supplier<? extends Item>>> SUITABLE = buildSuitable();

    private final Player owner;
    private final UUID target;
    private final String targetName;
    private final boolean viewingSelf;
    private final MedicalAfflictionPanel afflictions = new MedicalAfflictionPanel();
    private Limb selectedLimb;
    private List<Item> medicines = List.of();
    private long lastSlotClickAt;
    private int lastSlotClickIndex = -1;
    private int refreshTicks;
    private boolean requestedSnapshot;
    private ClientMedicalCache.Snapshot lastShownSnapshot;
    private List<String> previousRows = List.of();
    private int[] craftCoverRect;

    public MedicalInventoryScreen(Player player) {
        this(player, player);
    }

    public MedicalInventoryScreen(Player player, Player patient) {
        super(player);
        this.owner = player;
        this.target = patient.getUUID();
        this.targetName = patient.getName().getString();
        this.viewingSelf = target.equals(player.getUUID());
    }

    boolean viewingSelf() {
        return viewingSelf;
    }

    private static Map<AfflictionType, List<Supplier<? extends Item>>> buildSuitable() {
        Map<AfflictionType, List<Supplier<? extends Item>>> map = new LinkedHashMap<>();
        map.put(AfflictionType.BLEEDING, List.of(ModMedicalItems.ANTIBIOTIC_GLUE, ModMedicalItems.BANDAGE));
        map.put(AfflictionType.BURN, List.of(ModMedicalItems.BANDAGE, ModMedicalItems.ANTIBIOTIC_GLUE));
        map.put(AfflictionType.BLOODLOSS, List.of(ModMedicalItems.BLOOD_PACK, ModMedicalItems.SALINE));
        map.put(AfflictionType.BLUNT_TRAUMA, List.of(ModMedicalItems.MORPHINE, ModMedicalItems.FENTANYL));
        map.put(AfflictionType.OPIATE_OVERDOSE, List.of(ModMedicalItems.NALOXONE));
        return map;
    }

    @Override
    protected void init() {
        super.init();
        alignInventory();
        if (!requestedSnapshot) {
            requestedSnapshot = true;
            if (!viewingSelf) {
                ClientMedicalCache.clear(target);
            }
            ModNetwork.sendToServer(new MedicalRequestPacket(target));
        }
    }

    private void alignInventory() {
        if (getRecipeBookComponent().isVisible()) {
            return;
        }
        int alignedLeft = Math.max(2, (width - imageWidth - SIDEBAR_GAP - SIDEBAR_W) / 2);
        int shift = alignedLeft - leftPos;
        if (shift == 0) {
            return;
        }
        leftPos = alignedLeft;
        children().stream().filter(ImageButton.class::isInstance).map(ImageButton.class::cast)
                .findFirst().ifPresent(button -> button.setX(button.getX() + shift));
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (!viewingSelf && ++refreshTicks >= 20) {
            refreshTicks = 0;
            ModNetwork.sendToServer(new MedicalRequestPacket(target));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int sidebarX() {
        return leftPos + imageWidth + SIDEBAR_GAP;
    }

    private int sidebarHeight() {
        return Math.min(SIDEBAR_MAX_HEIGHT, height - 16);
    }

    private int sidebarTop() {
        return (height - sidebarHeight()) / 2;
    }

    private int drugY() {
        return sidebarTop() + sidebarHeight() - 27;
    }

    private int bodyHeight() {
        return sidebarHeight() - BODY_Y - 48;
    }

    private boolean sidebarVisible() {
        return sidebarHeight() >= 144 && sidebarX() + SIDEBAR_W <= width;
    }

    void positionStatusEffects(net.minecraftforge.client.event.ScreenEvent.RenderInventoryMobEffects event) {
        if (sidebarVisible()) {
            int effectsX = sidebarX() + SIDEBAR_W + SIDEBAR_GAP;
            int room = width - effectsX;
            if (room < 32) {
                event.setCanceled(true);
            } else {
                event.setHorizontalOffset(effectsX);
                event.setCompact(room < 120);
            }
        }
    }

    private boolean inSidebar(double x, double y) {
        return sidebarVisible() && x >= sidebarX() && x < sidebarX() + SIDEBAR_W
                && y >= sidebarTop() && y < sidebarTop() + sidebarHeight();
    }

    private boolean overCrate(double x, double y) {
        return ((CarriedCratePanel.Host) (InventoryScreen) this).barotrauma$cratePanel().contains(x, y);
    }

    @Override
    protected boolean hasClickedOutside(double x, double y, int left, int top, int button) {
        return !inSidebar(x, y) && super.hasClickedOutside(x, y, left, top, button);
    }

    private boolean patientAvailable() {
        if (!owner.isAlive() || owner.isSpectator()) {
            return false;
        }
        if (viewingSelf) {
            return true;
        }
        Player patient = owner.level().getPlayerByUUID(target);
        return patient != null && patient.isAlive() && !patient.isSpectator()
                && owner.distanceToSqr(patient) <= MedicalRequestPacket.MAX_DISTANCE_SQUARED;
    }

    private Limb limbAt(double x, double y) {
        int width = MedicalArt.bodyWidth(bodyHeight());
        int bodyLeft = sidebarX() + (SIDEBAR_W - width) / 2;
        return MedicalArt.limbAt(x - bodyLeft, y - sidebarTop() - BODY_Y, width, bodyHeight());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        alignInventory();
        super.render(graphics, mouseX, mouseY, partialTick);
        coverCrafting(graphics);
        if (!sidebarVisible()) {
            medicines = List.of();
            afflictions.clear();
            return;
        }

        int x = sidebarX();
        int y = sidebarTop();
        int drugY = drugY();
        MedicalArt.frame(graphics, x, y, SIDEBAR_W, sidebarHeight());
        drawPatientHeader(graphics, x, y);
        if (!overCrate(mouseX, mouseY)) {
            drawFullPatientName(graphics, mouseX, mouseY);
        }
        int scanTop = y + SCAN_Y;
        MedicalArt.well(graphics, x + 7, scanTop, SIDEBAR_W - 14, drugY - 15 - scanTop);
        graphics.drawCenteredString(font, Component.translatable("medical.barotrauma.suitable"),
                x + SIDEBAR_W / 2, drugY - 12, INK);
        MedicalArt.well(graphics, x + 7, drugY, SIDEBAR_W - 14, 19);

        var snapshot = ClientMedicalCache.snapshot(target);
        boolean available = patientAvailable();
        if (!available || snapshot == null) {
            medicines = List.of();
            afflictions.clear();
            var patient = owner.level().getPlayerByUUID(target);
            String key = patient != null && patient.isDeadOrDying()
                    ? "medical.barotrauma.deceased"
                    : available ? "medical.barotrauma.loading" : "medical.barotrauma.patient_unavailable";
            Component status = Component.translatable(key);
            graphics.drawString(font, font.plainSubstrByWidth(status.getString(), SIDEBAR_W - 18),
                    x + 9, y + 72, PanelStyle.TEXT, false);
            return;
        }

        BaroHud.drawVitalityBar(graphics, x + 8, y + VITALITY_Y, SIDEBAR_W - 16, VITALITY_H, snapshot.vitality());
        boolean canHover = !overCrate(mouseX, mouseY);
        Limb hovered = canHover ? limbAt(mouseX, mouseY) : null;
        int bodyWidth = MedicalArt.bodyWidth(bodyHeight());
        MedicalArt.body(graphics, x + (SIDEBAR_W - bodyWidth) / 2, y + BODY_Y,
                bodyWidth, bodyHeight(), snapshot.rows(), hovered, selectedLimb,
                (int) ((owner.tickCount + partialTick) * 8 / 20));
        if (snapshot != lastShownSnapshot) {
            previousRows = lastShownSnapshot == null ? snapshot.rows() : lastShownSnapshot.rows();
            lastShownSnapshot = snapshot;
        }
        MedicalArt.drawAfflictions(graphics, font, x + (SIDEBAR_W - bodyWidth) / 2, y + BODY_Y,
                bodyWidth, bodyHeight(), snapshot.rows(), previousRows);
        medicines = matchingMedicines(snapshot.rows());
        ItemStack carried = menu.getCarried();
        boolean holdingMedicine = carried.getItem() instanceof MedicalItem;
        Item hoveredMedicine = null;
        if (holdingMedicine) {
            graphics.drawCenteredString(font,
                    Component.translatable("medical.barotrauma.carried_medicine", carried.getCount()),
                    x + SIDEBAR_W / 2, drugY + 5, PanelStyle.TEXT);
        } else {
            hoveredMedicine = drawMedicines(graphics, x, drugY, mouseX, mouseY, canHover);
        }
        Limb viewed = selectedLimb == null ? hovered : selectedLimb;
        boolean medicineUsable = canTreat() && menu.getCarried().isEmpty();
        afflictions.update(snapshot.rows(), viewed, owner.tickCount);
        afflictions.render(graphics, font, x + 11, y + BODY_Y, bodyHeight(), mouseX, mouseY,
                canHover, viewingSelf, owner.tickCount);
        if (canHover && !holdingMedicine) {
            drawMedicineHover(graphics, hoveredMedicine, medicineUsable, mouseX, mouseY);
        }
        if (canHover && mouseX >= x + 6 && mouseX < x + SIDEBAR_W - 6
                && mouseY >= y + VITALITY_Y && mouseY < y + VITALITY_Y + VITALITY_H) {
            List<Component> status = new ArrayList<>();
            status.add(Component.translatable("medical.barotrauma.vitality", Math.round(snapshot.vitality())));
            for (var line : MedicalBodyRenderer.globalLines(snapshot.rows())) {
                status.add(Component.literal(line.text()).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(line.color()))));
            }
            if (snapshot.rows().stream().anyMatch(row -> row.startsWith("t|"))) {
                status.add(Component.translatable("medical.barotrauma.treatment_active"));
            }
            graphics.renderTooltip(font, status, Optional.empty(), mouseX, mouseY);
        }
    }

    private void drawPatientHeader(GuiGraphics graphics, int x, int y) {
        var patient = owner.level().getPlayerByUUID(target);
        var skin = patient instanceof AbstractClientPlayer clientPatient
                ? clientPatient.getSkinTextureLocation() : DefaultPlayerSkin.getDefaultSkin(target);
        PlayerFaceRenderer.draw(graphics, skin, x + 8, y + 7, 18);
        int maxName = SIDEBAR_W - 38;
        String name = font.width(targetName) <= maxName ? targetName
                : font.plainSubstrByWidth(targetName, maxName - font.width("…")) + "…";
        graphics.drawString(font, name, x + 29, y + 11, INK, false);
    }

    private void drawFullPatientName(GuiGraphics graphics, int mouseX, int mouseY) {
        int nameX = sidebarX() + 29;
        int nameY = sidebarTop() + 11;
        int nameWidth = SIDEBAR_W - 38;
        if (font.width(targetName) > nameWidth && mouseX >= nameX && mouseX < nameX + nameWidth
                && mouseY >= nameY && mouseY < nameY + font.lineHeight) {
            graphics.renderTooltip(font, Component.literal(targetName), mouseX, mouseY);
        }
    }

    private List<Item> matchingMedicines(List<String> rows) {
        Set<Item> matches = new LinkedHashSet<>();
        for (var entry : SUITABLE.entrySet()) {
            AfflictionType type = entry.getKey();
            if (type.limbSpecific() && selectedLimb == null) {
                continue;
            }
            if (!type.limbSpecific() && selectedLimb != null
                    && !(selectedLimb == Limb.HEAD && type.headIndicator())) {
                continue;
            }
            if (MedicalBodyRenderer.strengthOf(rows, type, selectedLimb) <= 0) {
                continue;
            }
            for (var supplier : entry.getValue()) {
                Item item = supplier.get();
                if (owner.getInventory().hasAnyOf(Set.of(item))
                        || BagManager.contents(owner).stream().anyMatch(stack -> stack.is(item))) {
                    matches.add(item);
                }
            }
        }
        return List.copyOf(matches);
    }

    private int drugX(int index) {
        return sidebarX() + (SIDEBAR_W - medicines.size() * 18) / 2 + index * 18;
    }

    private boolean inDrugSlot(int index, double x, double y) {
        int dx = drugX(index);
        return x >= dx && x < dx + 18 && y >= drugY() && y < drugY() + 18;
    }

    private Item drawMedicines(GuiGraphics graphics, int x, int drugY, int mouseX, int mouseY, boolean canHover) {
        if (medicines.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("medical.barotrauma.no_treatment"),
                    x + SIDEBAR_W / 2, drugY + 5, PanelStyle.TEXT);
            return null;
        }
        Item hovered = null;
        for (int i = 0; i < medicines.size(); i++) {
            Item item = medicines.get(i);
            int slotX = drugX(i);
            boolean hover = canHover && inDrugSlot(i, mouseX, mouseY);
            MedicalArt.medicineSlot(graphics, slotX, drugY, hover);
            graphics.renderItem(new ItemStack(item), slotX + 1, drugY + 1);
            if (hover) {
                hovered = item;
            }
        }
        return hovered;
    }

    private void drawMedicineHover(GuiGraphics graphics, Item hovered, boolean usable, int x, int y) {
        if (hovered == null) {
            if (medicines.isEmpty() && x >= sidebarX() + 7 && x < sidebarX() + SIDEBAR_W - 7
                    && y >= drugY() && y < drugY() + 18) {
                String key = selectedLimb == null ? "medical.barotrauma.inspect_limb"
                        : "medical.barotrauma.no_held_treatment";
                graphics.renderTooltip(font, Component.translatable(key), x, y);
            }
            return;
        }
        ItemStack stack = ownedMedicine(hovered);
        List<Component> tooltip = new ArrayList<>(getTooltipFromItem(minecraft,
                stack.isEmpty() ? new ItemStack(hovered) : stack));
        if (usable) {
            highlightMedicineSource(graphics, stack);
            tooltip.add(0, Component.translatable("medical.barotrauma.use_treatment")
                    .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x91D479))));
        }
        graphics.renderTooltip(font, tooltip, Optional.empty(), x, y);
    }

    private ItemStack ownedMedicine(Item item) {
        if (owner.getMainHandItem().is(item)) {
            return owner.getMainHandItem();
        }
        var inventory = owner.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.is(item)) {
                return stack;
            }
        }
        return BagManager.contents(owner).stream().filter(stack -> stack.is(item)).findFirst().orElse(ItemStack.EMPTY);
    }

    private void highlightMedicineSource(GuiGraphics graphics, ItemStack medicine) {
        if (medicine.isEmpty() || getRecipeBookComponent().isVisible() && width < 379) {
            return;
        }
        for (Slot slot : menu.slots) {
            if ((slot.container == owner.getInventory() || slot instanceof BagSlot)
                    && slot.isActive() && slot.getItem() == medicine) {
                int x = leftPos + slot.x;
                int y = topPos + slot.y;
                if (x >= 0 && y >= 0 && x + 16 <= width && y + 16 <= height && !overCrate(x + 8, y + 8)) {
                    graphics.renderOutline(x - 1, y - 1, 18, 18, 0xFF91D479);
                }
                return;
            }
        }
    }

    private void coverCrafting(GuiGraphics graphics) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (int i = 0; i <= 4 && i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            minX = Math.min(minX, slot.x);
            minY = Math.min(minY, slot.y);
            maxX = Math.max(maxX, slot.x + 16);
            maxY = Math.max(maxY, slot.y + 16);
        }
        craftCoverRect = new int[]{leftPos + minX - 4, topPos + minY - 4,
                leftPos + maxX + 4, topPos + maxY + 4};
        graphics.fill(craftCoverRect[0], craftCoverRect[1], craftCoverRect[2], craftCoverRect[3], 0xFFC6C6C6);
    }

    private boolean canTreat() {
        var self = ClientMedicalCache.snapshot(owner.getUUID());
        return patientAvailable() && ClientMedicalCache.snapshot(target) != null
                && (self == null || !self.downed());
    }

    private void sendTreatment(Item item, Limb limb, boolean carried) {
        var itemId = ForgeRegistries.ITEMS.getKey(item);
        if (itemId != null) {
            ModNetwork.sendToServer(new MedicalTreatPacket(target, limb == null ? "-" : limb.name(),
                    itemId.toString(), carried));
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (overCrate(x, y)) {
            return super.mouseClicked(x, y, button);
        }
        if (inSidebar(x, y)) {
            if (button == 0 && canTreat()) {
                if (menu.getCarried().isEmpty() && afflictions.click(x, y)) {
                    return true;
                }
                Limb limb = limbAt(x, y);
                if (limb != null) {
                    selectedLimb = limb;
                    medicines = List.of();
                } else if (menu.getCarried().isEmpty()) {
                    for (int i = 0; i < medicines.size(); i++) {
                        if (inDrugSlot(i, x, y)) {
                            sendTreatment(medicines.get(i), selectedLimb, false);
                            break;
                        }
                    }
                }
            }
            return true;
        }
        if (button == 0) {
            if (craftCoverRect != null && x >= craftCoverRect[0] && x < craftCoverRect[2]
                    && y >= craftCoverRect[1] && y < craftCoverRect[3]) {
                return true;
            }
            // Retain the inventory's double-click shortcut on an actual inventory slot.
            var carried = menu.getCarried();
            var slot = hoveredSlot;
            if (canTreat() && slot != null && (viewingSelf || selectedLimb != null)
                    && (carried.getItem() instanceof MedicalItem || slot.getItem().getItem() instanceof MedicalItem)) {
                long now = System.currentTimeMillis();
                if (lastSlotClickIndex == slot.index && now - lastSlotClickAt < 400) {
                    boolean fromCarried = carried.getItem() instanceof MedicalItem;
                    ItemStack source = fromCarried ? carried : slot.getItem();
                    sendTreatment(source.getItem(), selectedLimb, fromCarried);
                    lastSlotClickIndex = -1;
                    return true;
                }
                lastSlotClickAt = now;
                lastSlotClickIndex = slot.index;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (!overCrate(x, y) && inSidebar(x, y) && patientAvailable() && afflictions.scroll(x, y, delta)) {
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (!overCrate(x, y) && inSidebar(x, y) && button == 0 && canTreat()
                && menu.getCarried().getItem() instanceof MedicalItem) {
            Limb limb = limbAt(x, y);
            if (limb != null) {
                selectedLimb = limb;
                medicines = List.of();
                sendTreatment(menu.getCarried().getItem(), limb, true);
                setDragging(false);
                return true;
            }
        }
        return super.mouseReleased(x, y, button);
    }
}
