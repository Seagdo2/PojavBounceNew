package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import net.minecraft.network.protocol.Packet;

public abstract class PacketEvent {
    private final Packet<?> packet;
    private boolean cancelled;

    protected PacketEvent(Packet<?> packet) { this.packet = packet; }

    public Packet<?> getPacket() { return packet; }

    public void cancel() { this.cancelled = true; }

    public boolean isCancelled() { return cancelled; }

    public static final class Send extends PacketEvent {
        public Send(Packet<?> packet) { super(packet); }
    }

    public static final class Receive extends PacketEvent {
        public Receive(Packet<?> packet) { super(packet); }
    }
}
