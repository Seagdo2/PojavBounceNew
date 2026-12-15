package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class SendPositionEvent {
    private float yaw;
    private float pitch;
    private boolean yawSet;
    private boolean pitchSet;

    public float getYaw() { return yaw; }
    public boolean isYawSet() { return yawSet; }
    public void setYaw(float v) { this.yaw = v; this.yawSet = true; }

    public float getPitch() { return pitch; }
    public boolean isPitchSet() { return pitchSet; }
    public void setPitch(float v) { this.pitch = v; this.pitchSet = true; }

    public void clear() { yawSet = false; pitchSet = false; }
}
