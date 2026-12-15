package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

public class Module {
    protected static final Minecraft mc = Minecraft.getInstance();

    private final String name;
    private final Category category;
    private final List<Object> settings = new ArrayList<>();
    private boolean enabled = false;

    public Module(String name, Category category) {
        this.name = name;
        this.category = category;
    }

    public String getName() { return name; }

    public Category getCategory() { return category; }

    public boolean isEnabled() { return enabled; }

    public void setEnabled(boolean state) {
        if (this.enabled == state) return;
        this.enabled = state;
        if (state) {
            onEnable();
        } else {
            onDisable();
        }
    }

    public void toggle() { setEnabled(!enabled); }

    protected void onEnable() { }

    protected void onDisable() { }

    public String getInfo() { return null; }

    public boolean nullCheck() {
        return mc.player == null || mc.level == null;
    }

    public List<Object> getSettings() { return settings; }

    protected BoolSetting boolSetting(String name, boolean value) {
        BoolSetting setting = new BoolSetting(name, value);
        settings.add(setting);
        return setting;
    }

    protected DoubleSetting doubleSetting(String name, double value, double min, double max, double step) {
        DoubleSetting setting = new DoubleSetting(name, value, min, max, step);
        settings.add(setting);
        return setting;
    }
}
