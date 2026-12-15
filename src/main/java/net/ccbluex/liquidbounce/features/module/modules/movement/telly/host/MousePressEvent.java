package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class MousePressEvent {
    private final int button;
    private final int action;
    private boolean cancelled;

    public MousePressEvent(int button, int action) {
        this.button = button;
        this.action = action;
    }

    public int getButton() { return button; }

    public int getAction() { return action; }

    public void cancel() { this.cancelled = true; }

    public boolean isCancelled() { return cancelled; }
}
