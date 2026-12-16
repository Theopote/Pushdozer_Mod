package com.pushdozer.network;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * C2S payload notifying the server when a continuous hold-to-stroke session starts or ends
 * so all terrain changes within a single stroke merge into one undo step.
 */
public record StrokeStatePayload(boolean active) implements CustomPayload {
    public static final CustomPayload.Id<StrokeStatePayload> ID =
        new CustomPayload.Id<>(Identifier.of("pushdozer", "stroke_state"));

    public static final PacketCodec<PacketByteBuf, StrokeStatePayload> CODEC = new PacketCodec<>() {
        @Override
        public void encode(PacketByteBuf buf, StrokeStatePayload payload) {
            buf.writeBoolean(payload.active());
        }

        @Override
        public StrokeStatePayload decode(PacketByteBuf buf) {
            return new StrokeStatePayload(buf.readBoolean());
        }
    };

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
