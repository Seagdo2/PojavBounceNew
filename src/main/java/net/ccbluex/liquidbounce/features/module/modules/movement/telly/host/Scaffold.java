package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import java.util.function.BooleanSupplier;

public final class Scaffold {
    public static final Scaffold INSTANCE = new Scaffold();

    public static BooleanSupplier STATE = () -> false;

    private Scaffold() { }

    public boolean isEnabled() { return STATE.getAsBoolean(); }
}
