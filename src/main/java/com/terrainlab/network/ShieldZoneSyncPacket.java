package com.terrainlab.network;

import com.terrainlab.temperature.ShieldZones;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** S2C: active Shield conduit ranges in the player's dimension, so client-side temperature reads match the server. */
public record ShieldZoneSyncPacket(List<ShieldZones.Zone> zones) implements CustomPacketPayload {

    public static final Type<ShieldZoneSyncPacket> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("terrainlab", "shield_zone_sync"));

    public static final StreamCodec<FriendlyByteBuf, ShieldZoneSyncPacket> STREAM_CODEC =
            StreamCodec.of(ShieldZoneSyncPacket::write, ShieldZoneSyncPacket::read);

    private static void write(FriendlyByteBuf buf, ShieldZoneSyncPacket packet) {
        buf.writeVarInt(packet.zones.size());
        for (ShieldZones.Zone zone : packet.zones) {
            buf.writeBlockPos(zone.pos());
            buf.writeVarInt(zone.radius());
        }
    }

    private static ShieldZoneSyncPacket read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<ShieldZones.Zone> zones = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            zones.add(new ShieldZones.Zone(buf.readBlockPos(), buf.readVarInt()));
        }
        return new ShieldZoneSyncPacket(zones);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ShieldZoneSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ShieldZones.set(packet.zones()));
    }
}
