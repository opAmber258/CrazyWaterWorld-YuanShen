package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.ClientMedicalCache;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：某玩家的完整病症行 + 未钳制 vitality（可为负）+ 倒地标志 + 精神抗性点数。
 *
 * <p>target 通常是接收者自己（每秒变化同步）；治疗面板打开时也可以是队友的快照
 * （由 {@link MedicalRequestPacket} 请求）。行格式与 {@code AfflictionContainer.rows()}
 * 一致（id|LIMB|strength、t|... 治疗行）。患者离线、越距或暂不可诊断时，
 * 以不可用应答清掉该 UUID 的旧快照。</p>
 */
public record MedicalSyncPacket(UUID target, String[] rows, float vitality, boolean downed, float resistancePoints, boolean available) {

    public MedicalSyncPacket(UUID target, String[] rows, float vitality, boolean downed) {
        this(target, rows, vitality, downed, 0, true);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(target);
        buf.writeBoolean(available);
        if (!available) {
            return;
        }
        buf.writeVarInt(rows.length);
        for (String row : rows) {
            buf.writeUtf(row, 256);
        }
        buf.writeFloat(vitality);
        buf.writeBoolean(downed);
        buf.writeFloat(resistancePoints);
    }

    public static MedicalSyncPacket decode(FriendlyByteBuf buf) {
        UUID target = buf.readUUID();
        if (!buf.readBoolean()) {
            return unavailable(target);
        }
        int count = buf.readVarInt();
        if (count < 0 || count > AfflictionContainer.MAX_ROWS) {
            throw new IllegalArgumentException("MedicalSyncPacket row count out of range: " + count);
        }
        String[] rows = new String[count];
        for (int i = 0; i < count; i++) {
            rows[i] = buf.readUtf(256);
        }
        float vitality = buf.readFloat();
        boolean downed = buf.readBoolean();
        return new MedicalSyncPacket(target, rows, vitality, downed, buf.readFloat(), true);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            if (available) {
                ClientMedicalCache.accept(target, rows, vitality, downed, resistancePoints);
            } else {
                ClientMedicalCache.clear(target);
            }
        });
        context.setPacketHandled(true);
    }

    static MedicalSyncPacket unavailable(UUID target) {
        return new MedicalSyncPacket(target, new String[0], 0, false, 0, false);
    }

    /** 服务端辅助：把 target 的医疗快照定向发给 viewer（治疗面板请求的应答）。 */
    public static void respondSnapshot(ServerPlayer viewer, ServerPlayer target) {
        com.opamb.barotrauma.medical.affliction.AfflictionContainer container =
                com.opamb.barotrauma.medical.MedicalCapabilities.container(target);
        if (container == null) {
            return;
        }
        float raw = (float) container.rawVitality(
                com.opamb.barotrauma.medical.bridge.MedicalEvents.MAX_VITALITY);
        ModNetwork.sendToPlayer(viewer, new MedicalSyncPacket(target.getUUID(),
                container.rows().toArray(String[]::new), raw, raw <= 0, (float) container.mentalResistancePoints(), true));
    }
}
