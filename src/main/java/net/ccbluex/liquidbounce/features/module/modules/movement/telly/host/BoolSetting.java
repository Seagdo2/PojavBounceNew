package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

public final class BoolSetting {
    private final String name;
    private boolean value;

    public BoolSetting(String name, boolean value) {
        this.name = name;
        this.value = value;
    }

    public String getName() { return name; }
    public boolean getValue() { return value; }
    public void setValue(boolean v) { this.value = v; }
}
