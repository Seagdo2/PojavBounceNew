package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 2D 文本渲染器（旧版是空实现，所以激活提示一行都画不出来）。
 *
 * <p>脚本侧的用法保持不变：{@code addText(...)} 入队，帧末 {@code drawAndClear()} 归档。
 * 真正的绘制交给宿主 {@code ModuleTelly} 用静态的 {@link #takePending()} 取走条目后画到当前帧上 ——
 * Java 侧不直接碰 GUI 上下文，避免版本间方法签名差异。
 */
public final class TextRenderer {

    private static final List<Entry> QUEUE = new ArrayList<>();
    private static final List<Entry> PENDING = new ArrayList<>();

    private TextRenderer() { }

    public static TextRenderer create(int capacity) {
        return new TextRenderer();
    }

    public float getWidth(String text, float scale) {
        if (text == null || text.isEmpty()) return 0.0f;
        Font font = Minecraft.getInstance().font;
        if (font == null) return text.length() * 6.0f * scale;
        return font.width(text) * scale;
    }

    public void addText(String text, float x, float y, float scale, Color color) {
        if (text == null || text.isEmpty() || color == null) return;
        int argb = (color.getAlpha() << 24)
                | (color.getRed() << 16)
                | (color.getGreen() << 8)
                | color.getBlue();
        QUEUE.add(new Entry(text, Math.round(x), Math.round(y), argb));
    }

    /** 脚本在 onRender2D 末尾调用：把这一帧要画的东西归档，等宿主来取。 */
    public void drawAndClear() {
        if (QUEUE.isEmpty()) return;
        PENDING.addAll(QUEUE);
        QUEUE.clear();
    }

    /** 宿主取走本帧待绘制的文本并清空。 */
    public static List<Entry> takePending() {
        if (PENDING.isEmpty()) return Collections.emptyList();
        List<Entry> copy = new ArrayList<>(PENDING);
        PENDING.clear();
        return copy;
    }

    /** 一条待绘制文本：屏幕坐标 + ARGB 颜色。 */
    public static final class Entry {
        private final String text;
        private final int x;
        private final int y;
        private final int argb;

        Entry(String text, int x, int y, int argb) {
            this.text = text;
            this.x = x;
            this.y = y;
            this.argb = argb;
        }

        public String getText() { return text; }

        public int getX() { return x; }

        public int getY() { return y; }

        public int getArgb() { return argb; }
    }
}
