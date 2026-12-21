package com.pushdozer.network;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * S2C: syncs per-player undo/redo stack depth for the bottom-left Status HUD.
 */
public record UndoStatusPayload(int undoCount, int redoCount, int maxSteps) implements CustomPayload {
    public static final CustomPayload.Id<UndoStatusPayload> ID =
        new CustomPayload.Id<>(Identifier.of("pushdozer", "undo_status"));

    public static final PacketCodec<PacketByteBuf, UndoStatusPayload> CODEC = new PacketCodec<>() {
        @Override
        public void encode(PacketByteBuf buf, UndoStatusPayload payload) {
            buf.writeVarInt(Math.max(0, payload.undoCount()));
            buf.writeVarInt(Math.max(0, payload.redoCount()));
            buf.writeVarInt(Math.max(1, payload.maxSteps()));
        }

        @Override
        public UndoStatusPayload decode(PacketByteBuf buf) {
            int undoCount = buf.readVarInt();
            int redoCount = buf.readVarInt();
            int maxSteps = buf.readVarInt();
            return new UndoStatusPayload(undoCount, redoCount, maxSteps);
        }
    };

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
