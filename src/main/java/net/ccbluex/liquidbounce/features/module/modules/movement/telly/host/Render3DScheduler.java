package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import net.minecraft.world.phys.AABB;

import java.awt.Color;

/** 纯视觉替身：Show Activation Hitbox 不绘制，只保证脚本能编译运行。 */
public final class Render3DScheduler {
    public static final Render3DScheduler INSTANCE = new Render3DScheduler();

    private Render3DScheduler() { }

    public void addFilledBox(AABB box, Color color) { }

    public void addOutlineBox(AABB box, Color color, float width) { }
}
