package com.pushdozer.network;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * S2C: syncs two-point ramp start anchor so client HUD / world highlight stay visible.
 */
public record RampAnchorPayload(boolean active, BlockPos pos) implements CustomPayload {
    public static final CustomPayload.Id<RampAnchorPayload> ID =
        new CustomPayload.Id<>(Identifier.of("pushdozer", "ramp_anchor"));

    public static final PacketCodec<PacketByteBuf, RampAnchorPayload> CODEC = new PacketCodec<>() {
        @Override
        public void encode(PacketByteBuf buf, RampAnchorPayload payload) {
            buf.writeBoolean(payload.active());
            buf.writeBlockPos(payload.pos() != null ? payload.pos() : BlockPos.ORIGIN);
        }

        @Override
        public RampAnchorPayload decode(PacketByteBuf buf) {
            boolean active = buf.readBoolean();
            BlockPos pos = buf.readBlockPos();
            return new RampAnchorPayload(active, pos);
        }
    };

    public static RampAnchorPayload set(BlockPos pos) {
        return new RampAnchorPayload(true, pos.toImmutable());
    }

    public static RampAnchorPayload clear() {
        return new RampAnchorPayload(false, BlockPos.ORIGIN);
    }

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
