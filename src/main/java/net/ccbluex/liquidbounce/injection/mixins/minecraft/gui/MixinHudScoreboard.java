/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Copyright (c) 2015 - 2026 CCBlueX
 *
 * Licensed under GPL-3.0
 */
package net.ccbluex.liquidbounce.injection.mixins.minecraft.gui;

import net.ccbluex.liquidbounce.render.clickgui.ScoreboardOffset;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 【NEW PojavBounceNew】计分板 (sidebar) 自定义位置。
 *
 * 26.3 的原版计分板渲染在 net.minecraft.client.gui.Hud#displayScoreboardSidebar
 * (右侧竖排, 垂直居中偏上)。这里在渲染前对 pose 平移 [ScoreboardOffset.dx/dy],
 * 偏移量由 ClickGUI 的 HUD 编辑界面 (Edit 模式) 拖拽写入并持久化。
 */
@Mixin(net.minecraft.client.gui.Hud.class)
public abstract class MixinHudScoreboard {

    /**
     * 【NEW】Scoreboard 模块接管。
     *
     * 模块开启时整段 cancel 原版渲染，改由 ModuleScoreboard 自绘（圆角 + 可调配色）。
     * 关闭时走下面原来的「pose 平移」分支，行为与之前完全一致。
     */
    @org.spongepowered.asm.mixin.injection.Inject(
            method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void pbnew$customScoreboardRender(GuiGraphicsExtractor graphics, Objective objective, CallbackInfo ci) {
        var module = net.ccbluex.liquidbounce.features.module.modules.render.ModuleScoreboard.INSTANCE;
        if (!module.shouldOverride()) return;
        try {
            module.renderSidebar(graphics, objective);
        } catch (Throwable ignored) {
            // 自绘失败就退回原版，绝不因为一个 HUD 把整个界面搞崩
            return;
        }
        ci.cancel();
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"))
    private void pbnew$pushScoreboardOffset(GuiGraphicsExtractor graphics, Objective objective, CallbackInfo ci) {
        var offset = ScoreboardOffset.INSTANCE;
        if (offset.getDx() != 0f || offset.getDy() != 0f) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(offset.getDx(), offset.getDy());
        }
    }

    @Inject(method = "displayScoreboardSidebar", at = @At("RETURN"))
    private void pbnew$popScoreboardOffset(GuiGraphicsExtractor graphics, Objective objective, CallbackInfo ci) {
        var offset = ScoreboardOffset.INSTANCE;
        if (offset.getDx() != 0f || offset.getDy() != 0f) {
            graphics.pose().popMatrix();
        }
    }
}
