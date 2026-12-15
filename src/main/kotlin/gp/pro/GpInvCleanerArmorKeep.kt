package gp.pro

import net.ccbluex.liquidbounce.features.module.modules.player.invcleaner.InventoryCleanupPlan
import net.ccbluex.liquidbounce.utils.inventory.ItemSlot
import net.ccbluex.liquidbounce.utils.item.armor.ArmorEvaluation
import net.minecraft.world.entity.EquipmentSlot

object GpInvCleanerArmorKeep {

    private val SLOTS = arrayOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET,
    )

    @JvmStatic
    fun keepArmor(plan: InventoryCleanupPlan?, items: List<ItemSlot>?) {
        if (plan == null || items == null) {
            return
        }

        val keepCounts = IntArray(SLOTS.size)
        var anyKeep = false
        var maxCount = 0
        for (i in SLOTS.indices) {
            keepCounts[i] = ModuleSaveArmor.getKeepCount(SLOTS[i])
            if (keepCounts[i] > 0) {
                anyKeep = true
                maxCount = maxOf(maxCount, keepCounts[i])
            }
        }

        if (!anyKeep) {
            return
        }

        val candidates = ArrayList(items)
        val kept = IntArray(SLOTS.size)

        repeat(maxCount) {
            val bestPieces = ArmorEvaluation.findBestArmorPieces(candidates, Int.MIN_VALUE)
            var changed = false

            for (i in SLOTS.indices) {
                if (kept[i] < keepCounts[i]) {
                    val piece = bestPieces[SLOTS[i]] ?: continue
                    val slot = piece.itemSlot ?: continue
                    if (plan.usefulItems.add(slot)) {
                        candidates.remove(slot)
                        kept[i]++
                        changed = true
                    } else if (candidates.remove(slot)) {
                        kept[i]++
                        changed = true
                    }
                }
            }

            if (!changed) {
                return
            }
        }
    }

}
