package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.AttackEntityEvent
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.LightningBolt
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ThreadLocalRandom

object ModuleKillEffect : ClientModule("KillEffect", GPCategories.ADD_PLUS), EventListener {

    private val lightning by boolean("Lightning", true)
    private val explosion by boolean("Explosion", false)
    private val cloud by boolean("Cloud", false)
    private val totem by boolean("Totem", false)
    private val hearts by boolean("Hearts", false)
    private val firework by boolean("Firework", false)
    private val sound by boolean("Sound", true)

    private var lastAttacked: LivingEntity? = null
    private var ticksSinceLastAttack = 0

    private val attackHandler = handler<AttackEntityEvent> { event ->
        if (!enabled) {
            return@handler
        }

        val entity = event.entity
        if (entity is LivingEntity && entity !== Minecraft.getInstance().player) {
            lastAttacked = entity
            ticksSinceLastAttack = 0
        }
    }

    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            return@handler
        }

        val attacked = lastAttacked ?: return@handler
        ticksSinceLastAttack++
        if (!attacked.isAlive) {
            val pos = attacked.position()
            val fellIntoVoid = pos.y < -30.0 && ticksSinceLastAttack <= 200
            val recentKill = ticksSinceLastAttack <= 30
            if (recentKill || fellIntoVoid) {
                runCatching {
                    playEffects(pos.x, pos.y, pos.z)
                }.onFailure {
                    System.err.println("[KillEffect] 特效执行失败: $it")
                }
            }
            lastAttacked = null
        }
    }

    private fun playEffects(x: Double, y: Double, z: Double) {
        val player = Minecraft.getInstance().player ?: return
        val level = player.level() as? ClientLevel ?: return
        val playSound = sound

        if (lightning) {
            val bolt = LightningBolt(EntityTypes.LIGHTNING_BOLT, level)
            bolt.setPos(x, y, z)
            bolt.setVisualOnly(true)
            level.addFreshEntity(bolt)

            if (playSound) {
                level.playLocalSound(x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 3.0f, 1.0f, false)
                level.playLocalSound(x, y, z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 2.0f, 1.0f, false)
            }
        }

        if (explosion) {
            level.addParticle(ParticleTypes.EXPLOSION, x, y + 0.5, z, 0.0, 0.0, 0.0)
            repeat(30) {
                level.addParticle(
                    ParticleTypes.LARGE_SMOKE,
                    x + rnd(-0.5, 0.5),
                    y + 0.5 + rnd(-0.3, 1.0),
                    z + rnd(-0.5, 0.5),
                    rnd(-0.6, 0.6),
                    rnd(0.0, 0.8),
                    rnd(-0.6, 0.6),
                )
            }

            if (playSound) {
                level.playLocalSound(x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 3.0f, 1.0f, false)
            }
        }

        if (cloud) {
            repeat(24) {
                level.addParticle(
                    ParticleTypes.CLOUD,
                    x + rnd(-1.0, 1.0),
                    y + 0.2 + rnd(0.0, 1.6),
                    z + rnd(-1.0, 1.0),
                    rnd(-0.1, 0.1),
                    rnd(0.05, 0.25),
                    rnd(-0.1, 0.1),
                )
            }
        }

        if (totem) {
            repeat(40) {
                level.addParticle(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    x + rnd(-0.4, 0.4),
                    y + 0.5 + rnd(-0.3, 0.8),
                    z + rnd(-0.4, 0.4),
                    rnd(-0.15, 0.15),
                    rnd(0.15, 0.45),
                    rnd(-0.15, 0.15),
                )
            }
        }

        if (hearts) {
            repeat(16) {
                level.addParticle(
                    ParticleTypes.HEART,
                    x + rnd(-0.6, 0.6),
                    y + 0.3 + rnd(0.0, 1.4),
                    z + rnd(-0.6, 0.6),
                    0.0,
                    rnd(0.05, 0.2),
                    0.0,
                )
            }
        }

        if (firework) {
            repeat(40) {
                level.addParticle(
                    ParticleTypes.FIREWORK,
                    x,
                    y + 0.5,
                    z,
                    rnd(-0.35, 0.35),
                    rnd(-0.35, 0.35),
                    rnd(-0.35, 0.35),
                )
            }
        }
    }

    private fun rnd(min: Double, max: Double): Double =
        ThreadLocalRandom.current().nextDouble(min, max)

}
