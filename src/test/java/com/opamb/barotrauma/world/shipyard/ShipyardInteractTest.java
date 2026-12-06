package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.client.ShipyardClient;
import com.opamb.barotrauma.network.ShipyardInteractPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShipyardInteractTest {

    @Test
    void protectedPropertiesAreGuarded() {
        assertTrue(ShipyardServer.isProtectedProperty("part"));
        assertTrue(ShipyardServer.isProtectedProperty("half_part"));
        assertTrue(ShipyardServer.isProtectedProperty("waterlogged"));
        assertFalse(ShipyardServer.isProtectedProperty("facing"));
        assertFalse(ShipyardServer.isProtectedProperty("open"));
        assertFalse(ShipyardServer.isProtectedProperty("lit"));
        assertNull(ShipyardServer.rotateBlockState(null, true));
        assertNull(ShipyardServer.flipBlockState(null));
        assertNull(ShipyardServer.applySafeProperty(null, "facing", "east"));
    }

    @Test
    void interactPacketRoundTripsThroughFriendlyByteBuf() {
        CompoundTag payload = new CompoundTag();
        CompoundTag props = new CompoundTag();
        props.putString("facing", "south");
        payload.put("Props", props);

        ShipyardInteractPacket original = ShipyardInteractPacket.applyConfig(new BlockPos(12, 65, -8), payload);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        original.encode(buf);
        ShipyardInteractPacket decoded = ShipyardInteractPacket.decode(buf);

        assertEquals(ShipyardInteractPacket.ACTION_APPLY_CONFIG, decoded.action());
        assertEquals(new BlockPos(12, 65, -8), decoded.pos());
        assertEquals("south", decoded.payload().getCompound("Props").getString("facing"));

        ShipyardInteractPacket setProp = ShipyardInteractPacket.setProperty(new BlockPos(1, 2, 3), "open", "true");
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        setProp.encode(buf2);
        ShipyardInteractPacket decoded2 = ShipyardInteractPacket.decode(buf2);
        assertEquals(ShipyardInteractPacket.ACTION_SET_PROPERTY, decoded2.action());
        assertEquals("open", decoded2.propName());
        assertEquals("true", decoded2.propValue());
    }

    @Test
    void interactToolsHaveUniqueKeysAndValidTextures() {
        ShipyardClient.InteractTool[] tools = ShipyardClient.InteractTool.values();
        assertEquals(6, tools.length);
        for (int i = 0; i < tools.length; i++) {
            assertEquals(String.valueOf(i + 1), tools[i].keyHint);
            assertTrue(tools[i].iconTexture.getPath().startsWith("textures/gui/shipyard_interact/tool_"));
        }
    }
}
