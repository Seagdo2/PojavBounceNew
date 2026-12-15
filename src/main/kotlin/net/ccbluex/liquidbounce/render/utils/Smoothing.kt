package net.ccbluex.liquidbounce.render.utils

import kotlin.math.exp

/**
 * 帧率无关的平滑系数: speed 越大收敛越快, dt 为帧间隔(秒)。
 */
fun smoothingFactor(speed: Float, frameTime: Float): Float =
    (1f - exp(-speed * frameTime)).coerceIn(0f, 1f)

/**
 * 向目标平滑靠近, 但单帧步长不超过 [maxStep] — 比纯指数插值更平稳流畅
 * (ModuleArrayList 动画采用的旧版更流畅实现)。
 */
fun smoothToward(current: Float, target: Float, smoothing: Float, maxStep: Float): Float {
    val delta = target - current
    if (abs(delta) <= maxStep) return current + delta * smoothing
    val step = delta * smoothing
    val clamped = step.coerceIn(-maxStep, maxStep)
    return current + clamped
}

private fun abs(v: Float): Float = if (v < 0f) -v else v
