package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class NotificationManager {
    public static final NotificationManager INSTANCE = new NotificationManager();

    private NotificationManager() { }

    private void emit(String level, String title, String message) {
        HostRegistry.CHAT.accept(level, message);
    }

    public void success(String title, String message) { emit("success", title, message); }
    public void error(String title, String message) { emit("error", title, message); }
    public void warning(String title, String message) { emit("warning", title, message); }
    public void info(String title, String message) { emit("info", title, message); }
}
