package gp.pro

import net.ccbluex.liquidbounce.features.module.modules.player.invcleaner.InventoryCleanupPlan
import net.ccbluex.liquidbounce.features.module.modules.player.invcleaner.ModuleInventoryCleaner
import net.ccbluex.liquidbounce.utils.inventory.ItemSlot
import net.ccbluex.liquidbounce.utils.item.getEnchantment
import net.ccbluex.liquidbounce.utils.item.isAxe
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantments

object GpInvCleanerAxeKeep {

    @JvmStatic
    fun keepAxes(plan: InventoryCleanupPlan?, items: List<ItemSlot>?) {
        if (plan == null || items == null) {
            return
        }

        val axes = items.filter { it != null && !it.itemStack.isEmpty && it.itemStack.isAxe }
        if (axes.isEmpty()) {
            return
        }

        val sorted = axes.sortedByDescending { sharpness(it.itemStack) }
        val maximumAxes = getMaximumAxes()
        val keep = LinkedHashSet<ItemSlot>()
        sorted.take(maximumAxes).forEach { keep.add(it) }

        plan.usefulItems.addAll(keep)

        for (slot in sorted) {
            if (slot !in keep) {
                plan.usefulItems.remove(slot)
            }
        }
    }

    private fun getMaximumAxes(): Int = maxOf(0, ModuleInventoryCleaner.maxAxes)

    private fun sharpness(stack: ItemStack): Int = stack.getEnchantment(Enchantments.SHARPNESS)

}
