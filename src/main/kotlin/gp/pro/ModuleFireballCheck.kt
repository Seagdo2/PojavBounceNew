package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.movement.ModuleNoPush
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball
import net.minecraft.world.phys.AABB
import java.util.function.Predicate

object ModuleFireballCheck : ClientModule("FireballCheck", GPCategories.ADD_PLUS), EventListener {

    private val radius by int("Range", 8, 2..32)

    private var noPushWasEnabled = false

    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            if (noPushWasEnabled) {
                ModuleNoPush.enabled = true
                noPushWasEnabled = false
            }
            return@handler
        }

        val player: LocalPlayer = Minecraft.getInstance().player ?: return@handler
        val level = player.level() ?: return@handler

        val searchBox = player.boundingBox.inflate(radius.toDouble())
        val predicate = Predicate<Entity> { it is Fireball }
        val fireballs = level.getEntities(player, searchBox, predicate)
        val hasFireball = fireballs.isNotEmpty()

        if (hasFireball) {
            if (ModuleNoPush.enabled) {
                noPushWasEnabled = true
                ModuleNoPush.enabled = false
            }
        } else if (noPushWasEnabled) {
            ModuleNoPush.enabled = true
            noPushWasEnabled = false
        }
    }

}
