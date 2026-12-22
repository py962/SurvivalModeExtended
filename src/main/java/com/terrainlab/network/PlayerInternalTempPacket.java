package com.terrainlab.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C: the local player's internal temperature, current rain/water cooling and whether a Shield conduit
 * holds the air around them at 20°C, for the HUD.
 * Accumulated server state, so unlike heat sources it cannot be derived client-side.
 */
public record PlayerInternalTempPacket(float internalTemp, float wetCooling, boolean shielded) implements CustomPacketPayload {

    public PlayerInternalTempPacket(float internalTemp, float wetCooling) {
        this(internalTemp, wetCooling, false);
    }

    public static final Type<PlayerInternalTempPacket> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("terrainlab", "player_internal_temp"));

    public static final StreamCodec<FriendlyByteBuf, PlayerInternalTempPacket> STREAM_CODEC =
            StreamCodec.of(
                    (buf, packet) -> {
                        buf.writeFloat(packet.internalTemp);
                        buf.writeFloat(packet.wetCooling);
                        buf.writeBoolean(packet.shielded);
                    },
                    buf -> new PlayerInternalTempPacket(buf.readFloat(), buf.readFloat(), buf.readBoolean())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PlayerInternalTempPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            com.terrainlab.client.ClientInternalTempState.setInternalTemp(packet.internalTemp());
            com.terrainlab.client.ClientInternalTempState.setWetCooling(packet.wetCooling());
            com.terrainlab.client.ClientInternalTempState.setShielded(packet.shielded());
        });
    }
}
