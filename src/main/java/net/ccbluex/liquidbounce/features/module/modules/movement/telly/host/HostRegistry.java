package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** 宿主登记表：脚本透过它拿到同名的其它模块，以及聊天输出。 */
public final class HostRegistry {
    public static final List<Module> MODULES = new ArrayList<>();
    public static BiConsumer<String, String> CHAT = (prefix, message) -> { };

    private HostRegistry() { }
}
