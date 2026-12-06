package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.NpcDialoguePacket;
import com.opamb.barotrauma.network.NpcTalkPacket;
import net.minecraft.client.Minecraft;
import com.opamb.barotrauma.client.gui.PanelStyle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 站务员对话框：照原作“对话 → 拿到任务 → 海图勾选 → 下潜”。
 *
 * <p>右键站务员先打招呼；点「有什么活儿？」才走服务端发任务的流程，回复里带上
 * 本次发放（或当前站已有）的任务 id，列表从 {@link ClientMissionCache} 里取。</p>
 */
public final class NpcDialogueScreen extends ScaledScreen {

    private static final int PANEL_W = 360;
    private static final int PANEL_H = 150;

    private static final int EDGE = PanelStyle.EDGE;
    private static final int TITLE = PanelStyle.TEXT;
    private static final int TEXT = PanelStyle.TEXT;
    private static final int DIM = PanelStyle.DIM;
    private static final int ACCENT = PanelStyle.SERVICE;

    private NpcDialoguePacket packet;
    private Button primary;
    private Button secondary;
    private boolean waiting;
    private long waitingSince;

    private NpcDialogueScreen(NpcDialoguePacket packet) {
        super(Component.translatable(packet.border() ? "dialogue.barotrauma.border.title" : "entity.barotrauma.npc"),
                PANEL_W, PANEL_H);
        this.packet = packet;
    }

    /** 服务端包处理器调用（客户端主线程）。 */
    public static void receive(NpcDialoguePacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (packet.border()) {
            com.opamb.barotrauma.BarotraumaMod.LOGGER.info("[border] client dialogue station={} phase={}",
                    packet.node(), packet.phase());
        }
        if (minecraft.screen instanceof NpcDialogueScreen screen && packet.border() == screen.packet.border()) {
            screen.packet = packet;
            screen.waiting = false;
            screen.rebuildWidgets();
        } else if (packet.phase() == NpcDialoguePacket.GREETING || packet.border()) {
            // 只有打招呼能新开对话；玩家已经关掉对话后的迟到应答直接丢弃。
            minecraft.setScreen(new NpcDialogueScreen(packet));
        }
    }

    private static Component tr(String key) {
        return Component.translatable("dialogue.barotrauma.clerk." + key);
    }

    @Override
    protected void init() {
        super.init();
        int left = 0;
        int top = 0;
        int buttonY = top + PANEL_H - 28;
        if (packet.border()) {
            if (packet.phase() == NpcDialoguePacket.BORDER_OFFER) {
                primary = addRenderableWidget(PanelStyle.button(borderText("pay"), button -> {
                    button.active = false;
                    waiting = true;
                    waitingSince = System.currentTimeMillis();
                    ModNetwork.CHANNEL.sendToServer(new NpcTalkPacket(NpcTalkPacket.PAY_BORDER));
                }).bounds(PANEL_W - 212, buttonY, 126, 20));
                primary.active = !waiting;
                var decline = addRenderableWidget(PanelStyle.button(borderText("decline"), button -> {
                    waiting = true;
                    waitingSince = System.currentTimeMillis();
                    button.active = false;
                    primary.active = false;
                    ModNetwork.CHANNEL.sendToServer(new NpcTalkPacket(NpcTalkPacket.DECLINE_BORDER));
                }).bounds(PANEL_W - 80, buttonY, 70, 20));
                decline.active = !waiting;
            } else {
                addRenderableWidget(PanelStyle.button(tr("leave"), button -> onClose())
                        .bounds(PANEL_W - 80, buttonY, 70, 20));
            }
            return;
        }
        boolean asked = packet.phase() != NpcDialoguePacket.GREETING;
        if (asked) {
            primary = addRenderableWidget(PanelStyle.button(tr("open_map"),
                    button -> CampaignMapScreen.openFromNpc()).bounds(left + PANEL_W - 184, buttonY, 84, 20));
            secondary = addRenderableWidget(PanelStyle.button(tr("leave"), button -> onClose())
                    .bounds(left + PANEL_W - 94, buttonY, 84, 20));
        } else {
            primary = addRenderableWidget(PanelStyle.button(tr("ask"), button -> {
                waiting = true;
                waitingSince = System.currentTimeMillis();
                button.active = false;
                ModNetwork.CHANNEL.sendToServer(new NpcTalkPacket(NpcTalkPacket.ASK_FOR_WORK));
            }).bounds(left + PANEL_W - 184, buttonY, 104, 20));
            secondary = addRenderableWidget(PanelStyle.button(tr("leave"), button -> onClose())
                    .bounds(left + PANEL_W - 74, buttonY, 64, 20));
        }
        if (waiting) {
            primary.active = false;
        }
    }

    private static Component borderText(String key) {
        return Component.translatable("dialogue.barotrauma.border." + key);
    }

    private Component borderLine() {
        var state = CampaignClient.state();
        var station = state == null ? null : state.node(packet.node());
        String faction = station != null && "separatists".equals(station.faction()) ? "separatists" : "coalition";
        return borderText(switch (packet.phase()) {
            case NpcDialoguePacket.BORDER_OFFER -> faction + ".offer";
            case NpcDialoguePacket.BORDER_REPUTATION -> faction + ".free";
            case NpcDialoguePacket.BORDER_PAID -> "paid";
            case NpcDialoguePacket.BORDER_INSUFFICIENT -> "insufficient";
            case NpcDialoguePacket.BORDER_DECLINED -> "declined";
            default -> "unavailable";
        });
    }

    @Override
    protected void renderDesign(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = 0;
        int top = 0;
        PanelStyle.frame(graphics, left, top, PANEL_W, PANEL_H, PanelStyle.SERVICE);
        PanelStyle.divider(graphics, 10, 23, PANEL_W - 20);
        graphics.drawString(font, title, 12, 9, TITLE, false);

        int x = left + 12;
        int y = top + 31;
        int maxWidth = PANEL_W - 24;
        String line = packet.border() ? borderLine().getString() : switch (packet.phase()) {
            case NpcDialoguePacket.GRANTED -> tr("granted").getString();
            case NpcDialoguePacket.ALREADY -> tr("already").getString();
            case NpcDialoguePacket.NO_MISSIONS -> tr("none").getString();
            default -> tr("greeting").getString();
        };
        for (var wrapped : font.split(Component.literal(line), maxWidth)) {
            graphics.drawString(font, wrapped, x, y, TEXT, false);
            y += 10;
        }
        y += 4;

        if (!packet.border() && packet.phase() != NpcDialoguePacket.GREETING) {
            for (Mission mission : missions()) {
                String dest = missionDestination(mission);
                String row = CampaignMapScreen.missionName(mission)
                        + (dest.isBlank() ? "" : " → " + dest)
                        + " · " + CampaignMapScreen.missionReward(mission);
                for (var wrapped : font.split(Component.literal(row), maxWidth)) {
                    graphics.drawString(font, wrapped, x, y, ACCENT, false);
                    y += 10;
                }
                y += 3;
                if (y > top + PANEL_H - 34) {
                    break;
                }
            }
        }
        if (waiting) {
            graphics.drawString(font, tr("waiting"), x, top + PANEL_H - 24, DIM, false);
        }
    }

    /** 对话里要列出的任务：从客户端缓存按 id 找。 */
    private List<Mission> missions() {
        List<Mission> out = new ArrayList<>();
        for (int id : packet.missionIds()) {
            for (Mission mission : ClientMissionCache.offered()) {
                if (mission.id == id) {
                    out.add(mission);
                    break;
                }
            }
        }
        return out;
    }

    private static String missionDestination(Mission mission) {
        int dest = ClientMissionCache.offerDestination(mission.id);
        if (dest < 0) {
            dest = mission.destinationNode();
        }
        return dest < 0 ? ""
                : CampaignClient.locationName(dest);
    }

    @Override
    public void tick() {
        super.tick();
        // 服务端拒绝（例如被移出对话范围）时不会有回包：超时后恢复提问按钮。
        if (waiting && System.currentTimeMillis() - waitingSince > 3000L) {
            waiting = false;
            rebuildWidgets();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
