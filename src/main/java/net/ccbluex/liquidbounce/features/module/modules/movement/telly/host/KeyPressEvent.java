package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class KeyPressEvent {
    private final int key;
    private final int action;
    private boolean cancelled;

    public KeyPressEvent(int key, int action) {
        this.key = key;
        this.action = action;
    }

    public int getKey() { return key; }

    public int getAction() { return action; }

    public void cancel() { this.cancelled = true; }

    public boolean isCancelled() { return cancelled; }
}
