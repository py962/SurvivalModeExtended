package com.terrainlab.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** S2C: the ores Eye conduit ore vision currently lights up for this player (see EyeOreSense). */
public record EyeOreSyncPacket(List<BlockPos> ores) implements CustomPacketPayload {

    public static final Type<EyeOreSyncPacket> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("terrainlab", "eye_ore_sync"));

    public static final StreamCodec<FriendlyByteBuf, EyeOreSyncPacket> STREAM_CODEC =
            StreamCodec.of(EyeOreSyncPacket::write, EyeOreSyncPacket::read);

    private static final int MAX_ORES = 256;

    private static void write(FriendlyByteBuf buf, EyeOreSyncPacket packet) {
        buf.writeVarInt(packet.ores.size());
        for (BlockPos pos : packet.ores) {
            buf.writeBlockPos(pos);
        }
    }

    private static EyeOreSyncPacket read(FriendlyByteBuf buf) {
        int count = Math.min(buf.readVarInt(), MAX_ORES);
        List<BlockPos> ores = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ores.add(buf.readBlockPos());
        }
        return new EyeOreSyncPacket(ores);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(EyeOreSyncPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> com.terrainlab.client.EyeOreGlowClient.receive(packet.ores()));
    }
}
