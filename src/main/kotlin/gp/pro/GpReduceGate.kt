package gp.pro

import net.ccbluex.liquidbounce.config.types.Value
import net.ccbluex.liquidbounce.features.module.modules.combat.velocity.ModuleVelocity
import net.ccbluex.liquidbounce.features.module.modules.combat.velocity.mode.VelocityReduce
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ThreadLocalRandom
import kotlin.random.Random

/**
 * Velocity Reduce 的"门控"：按几率与是否被瞄准来决定本次是否减免击退。
 * 设置项(OnlyWhenTargeted/Chance)注册在 VelocityReduce 模式上（见 VelocityReduce.kt 补丁）。
 */
object GpReduceGate {

    internal fun allow(): Boolean {
        val chanceValue = VelocityReduce.chance
        if (chanceValue < 100 && ThreadLocalRandom.current().nextInt(100) >= chanceValue) {
            return false
        }
        return !VelocityReduce.onlyWhenTargeted || isBeingTargeted()
    }

    internal fun decide(range: IntRange): Int {
        return if (!allow()) 0 else range.random(Random.Default)
    }

    /** 把 Velocity 相关设置切换为 GP 预设（保留原 GP 的 applyScript 能力）。 */
    fun applyScript(enabled: Boolean) {
        if (enabled) {
            setNamed(VelocityReduce, "Horizontal", 0.92f)
            setNamed(VelocityReduce, "Vertical", 0.98f)
            setNamed(VelocityReduce, "AttackCount", 1..1)
            setNamed(VelocityReduce, "LagTargetRange", 0.0f)
            setNamed(VelocityReduce, "LagMaxDelay", 0)
            setNamed(VelocityReduce, "LagRequireKillAura", false)
            setNamed(ModuleVelocity, "Delay", 3..3)
            setNamed(VelocityReduce, "Chance", 45)
            setNamed(VelocityReduce, "OnlyWhenTargeted", true)
        } else {
            setNamed(VelocityReduce, "Horizontal", 0.9f)
            setNamed(VelocityReduce, "Vertical", 0.97f)
            setNamed(ModuleVelocity, "Delay", 3..3)
            setNamed(VelocityReduce, "Chance", 45)
            setNamed(VelocityReduce, "OnlyWhenTargeted", true)
        }
    }

    private fun setNamed(group: net.ccbluex.liquidbounce.config.types.group.ValueGroup, name: String, newValue: Any) {
        for (value in group.containedValues) {
            if (name == value.name) {
                @Suppress("UNCHECKED_CAST")
                runCatching { (value as net.ccbluex.liquidbounce.config.types.Value<Any>).set(newValue) }
                    .onFailure { System.err.println("GpReduceGate.setNamed failed: $name -> $it") }
                return
            }
        }
        System.err.println("GpReduceGate.setNamed: 未找到设置 $name")
    }

    private fun isBeingTargeted(): Boolean {
        val localPlayer = Minecraft.getInstance().player ?: return true
        val level = localPlayer.level() ?: return true
        val box = localPlayer.boundingBox.inflate(0.15)
        if (level is ClientLevel) {
            for (entity in level.entitiesForRendering()) {
                if (entity !== localPlayer && entity is LivingEntity && entity.isAlive) {
                    if (entity.distanceToSqr(localPlayer) > 81.0) {
                        continue
                    }
                    val viewVector = entity.getViewVector(1.0f)
                    if (intersects(entity.eyePosition, viewVector, box)) {
                        return true
                    }
                }
            }
            return false
        }
        return true
    }

    private fun intersects(origin: Vec3, direction: Vec3, box: AABB): Boolean {
        var tMin = 0.0
        var tMax = Double.MAX_VALUE

        var ox = origin.x
        var dx = direction.x
        var minX = box.minX
        var maxX = box.maxX
        if (Math.abs(dx) < 1.0E-6) {
            if (ox < minX || ox > maxX) return false
        } else {
            var t1 = (minX - ox) / dx
            var t2 = (maxX - ox) / dx
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        ox = origin.y
        dx = direction.y
        minX = box.minY
        maxX = box.maxY
        if (Math.abs(dx) < 1.0E-6) {
            if (ox < minX || ox > maxX) return false
        } else {
            var t1 = (minX - ox) / dx
            var t2 = (maxX - ox) / dx
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        ox = origin.z
        dx = direction.z
        minX = box.minZ
        maxX = box.maxZ
        if (Math.abs(dx) < 1.0E-6) {
            if (ox < minX || ox > maxX) return false
        } else {
            var t1 = (minX - ox) / dx
            var t2 = (maxX - ox) / dx
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        return true
    }

}
