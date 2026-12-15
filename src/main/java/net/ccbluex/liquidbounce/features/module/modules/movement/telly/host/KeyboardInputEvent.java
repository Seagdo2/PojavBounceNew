package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class KeyboardInputEvent {
    private float forward;
    private float strafe;
    private boolean jump;
    private boolean sneak;
    private boolean sprint;

    public float getForward() { return forward; }
    public void setForward(float v) { this.forward = v; }

    public float getStrafe() { return strafe; }
    public void setStrafe(float v) { this.strafe = v; }

    public boolean isJump() { return jump; }
    public void setJump(boolean v) { this.jump = v; }

    public boolean isSneak() { return sneak; }
    public void setSneak(boolean v) { this.sneak = v; }

    public boolean isSprint() { return sprint; }
    public void setSprint(boolean v) { this.sprint = v; }
}
