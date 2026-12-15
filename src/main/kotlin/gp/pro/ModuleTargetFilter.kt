package gp.pro

import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.features.global.GlobalSettingsTarget
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura
import net.ccbluex.liquidbounce.utils.combat.Targets
import java.util.EnumSet

/**
 * TargetFilter：杀戮光环开启时，按勾选类型过滤可攻击目标（玩家/敌对/被动/可激怒/水生/隐身/朋友）。
 */
object ModuleTargetFilter : ClientModule("TargetFilter", GPCategories.ADD_PLUS) {

    private val players by boolean("Players", true)
    private val hostile by boolean("Hostile", false)
    private val passive by boolean("Passive", false)
    private val angerable by boolean("Angerable", false)
    private val water by boolean("WaterCreature", false)
    private val invisible by boolean("Invisible", false)
    private val friends by boolean("Friends", false)

    private var backup: MutableSet<Targets>? = null

    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            return@handler
        }

        val choices = GlobalSettingsTarget.combatChoices

        if (ModuleKillAura.enabled) {
            if (backup == null) {
                backup = HashSet(choices.get())
            }

            val selected = EnumSet.noneOf(Targets::class.java)
            if (players) selected.add(Targets.PLAYERS)
            if (hostile) selected.add(Targets.HOSTILE)
            if (passive) selected.add(Targets.PASSIVE)
            if (angerable) selected.add(Targets.ANGERABLE)
            if (water) selected.add(Targets.WATER_CREATURE)
            if (invisible) selected.add(Targets.INVISIBLE)
            if (friends) selected.add(Targets.FRIENDS)

            choices.set(selected)
        } else {
            restore(choices)
        }
    }

    private fun restore(choices: net.ccbluex.liquidbounce.config.types.list.MultiChoiceListValue<Targets>) {
        backup?.let {
            choices.set(it)
            backup = null
        }
    }

    override fun onDisabled() {
        restore(GlobalSettingsTarget.combatChoices)
        super.onDisabled()
    }

}
