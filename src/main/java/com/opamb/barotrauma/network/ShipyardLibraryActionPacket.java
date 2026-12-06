package com.opamb.barotrauma.network;

import com.opamb.barotrauma.world.shipyard.ShipyardLibraryServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：船库列表/保存/加载/导出/删除。 */
public record ShipyardLibraryActionPacket(byte action, String id, String name) {

    public static final byte LIST = 1;
    public static final byte SAVE = 2;
    public static final byte LOAD = 3;
    public static final byte EXPORT = 4;
    public static final byte DELETE = 5;
    public static final byte NEW_PROJECT = 6;
    public static final byte SAVE_AS_NEW = 7;
    public static final byte DUPLICATE = 8;
    public static final byte RENAME = 9;

    public static ShipyardLibraryActionPacket list() {
        return new ShipyardLibraryActionPacket(LIST, "", "");
    }

    public static ShipyardLibraryActionPacket save(String name) {
        return new ShipyardLibraryActionPacket(SAVE, "", name);
    }

    public static ShipyardLibraryActionPacket saveAsNew(String name) {
        return new ShipyardLibraryActionPacket(SAVE_AS_NEW, "", name);
    }

    public static ShipyardLibraryActionPacket load(String id) {
        return new ShipyardLibraryActionPacket(LOAD, id, "");
    }

    public static ShipyardLibraryActionPacket export(String id) {
        return new ShipyardLibraryActionPacket(EXPORT, id, "");
    }

    public static ShipyardLibraryActionPacket delete(String id) {
        return new ShipyardLibraryActionPacket(DELETE, id, "");
    }

    /** mode: "starter" | "blank" | "save_starter" | "save_blank" */
    public static ShipyardLibraryActionPacket newProject(String mode, String saveNameIfNeeded) {
        return new ShipyardLibraryActionPacket(NEW_PROJECT, mode, saveNameIfNeeded);
    }

    public static ShipyardLibraryActionPacket duplicate(String id, String copyName) {
        return new ShipyardLibraryActionPacket(DUPLICATE, id, copyName);
    }

    public static ShipyardLibraryActionPacket rename(String id, String newName) {
        return new ShipyardLibraryActionPacket(RENAME, id, newName);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeUtf(id == null ? "" : id, 64);
        buf.writeUtf(name == null ? "" : name, 64);
    }

    public static ShipyardLibraryActionPacket decode(FriendlyByteBuf buf) {
        return new ShipyardLibraryActionPacket(buf.readByte(), buf.readUtf(64), buf.readUtf(64));
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                ShipyardLibraryServer.handle(player, action, id, name);
            }
        });
        context.setPacketHandled(true);
    }
}
