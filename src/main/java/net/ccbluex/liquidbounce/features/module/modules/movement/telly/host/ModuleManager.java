package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import java.util.List;

public final class ModuleManager {
    public static final ModuleManager INSTANCE = new ModuleManager();

    private ModuleManager() { }

    public List<Module> getModules() { return HostRegistry.MODULES; }
}
