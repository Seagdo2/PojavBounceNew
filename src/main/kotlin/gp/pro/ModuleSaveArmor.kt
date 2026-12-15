package gp.pro

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.combat.autoarmor.AutoArmorSaveArmor
import net.ccbluex.liquidbounce.features.module.modules.combat.autoarmor.AutoArmorSaveArmor.durabilityThreshold
import net.ccbluex.liquidbounce.utils.inventory.ArmorItemSlot
import net.ccbluex.liquidbounce.utils.inventory.HotbarItemSlot
import net.ccbluex.liquidbounce.utils.inventory.ItemSlot
import net.ccbluex.liquidbounce.utils.inventory.PlayerInventoryConstraints
import net.ccbluex.liquidbounce.utils.inventory.Slots
import net.ccbluex.liquidbounce.utils.inventory.InventoryAction.Click
import net.ccbluex.liquidbounce.utils.inventory.hasInventorySpace
import net.ccbluex.liquidbounce.utils.inventory.inventoryPlan
import net.ccbluex.liquidbounce.utils.item.durability
import net.ccbluex.liquidbounce.utils.item.armor.ArmorEvaluation
import net.ccbluex.liquidbounce.utils.kotlin.Priority
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * GP (Add+): SaveArmor — 已适配 0.43 inventoryPlan 协程调度体系。
 * 穿戴护甲耐久过低时自动换上背包中更好的护甲(或卸下)。
 */
object ModuleSaveArmor : ClientModule("SaveArmor", GPCategories.ADD_PLUS) {

    private val inventoryConstraints = tree(PlayerInventoryConstraints())

    private val head by int("Head", 1, 0..10)
    private val chest by int("Chest", 1, 0..10)
    private val legs by int("Legs", 1, 0..10)
    private val feet by int("Feet", 1, 0..10)

    private var cooldown = 0

    private fun durabilityOf(stack: ItemStack): Int {
        if (stack.isEmpty) return 0
        return if (stack.maxDamage <= 0) Int.MAX_VALUE else stack.durability
    }

    fun getKeepCount(slot: EquipmentSlot?): Int {
        if (slot == null || !enabled) {
            return 0
        }
        return when (slot) {
            EquipmentSlot.HEAD -> head
            EquipmentSlot.CHEST -> chest
            EquipmentSlot.LEGS -> legs
            EquipmentSlot.FEET -> feet
            else -> 0
        }
    }

    @Suppress("unused")
    private val savePlan = inventoryPlan(inventoryConstraints) {
        if (cooldown > 0) {
            cooldown--
            return@inventoryPlan
        }

        val player: LocalPlayer = mc.player ?: return@inventoryPlan
        if (player.isSpectator) {
            return@inventoryPlan
        }

        val threshold =
            if (AutoArmorSaveArmor.enabled) durabilityThreshold else Int.MIN_VALUE

        val bestPieces = ArmorEvaluation.findBestArmorPieces(Slots.All, threshold)

        for (armorSlot in ArmorItemSlot.entries) {
            val best = bestPieces[armorSlot.equipmentSlot]?.itemSlot ?: continue
            if (best === armorSlot) continue
            if (best is HotbarItemSlot && best.isOffHand) continue

            val currentStack = armorSlot.itemStack
            val bestStack = best.itemStack
            if (bestStack.isEmpty || bestStack.item == Items.ELYTRA) continue
            if (!currentStack.isEmpty && currentStack.item == Items.ELYTRA) continue

            if (currentStack.isEmpty) {
                perform(Click.performQuickMove(null, best), priority = Priority.IMPORTANT_FOR_PLAYER_LIFE)
                cooldown = 2
                return@inventoryPlan
            }

            if (!ItemStack.isSameItemSameComponents(currentStack, bestStack)) {
                val currentDurability = durabilityOf(currentStack)
                val bestDurability = durabilityOf(bestStack)
                if (currentDurability > threshold || bestDurability > threshold) {
                    val click = if (hasInventorySpace()) {
                        Click.performQuickMove(null, armorSlot)
                    } else {
                        Click.performThrow(null, armorSlot)
                    }
                    perform(click, priority = Priority.IMPORTANT_FOR_PLAYER_LIFE)
                    cooldown = 2
                    return@inventoryPlan
                }
            }
        }
    }

}
