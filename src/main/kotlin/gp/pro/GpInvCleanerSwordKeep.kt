package gp.pro

import net.ccbluex.liquidbounce.features.module.modules.player.invcleaner.InventoryCleanupPlan
import net.ccbluex.liquidbounce.utils.inventory.ItemSlot
import net.ccbluex.liquidbounce.utils.item.attackDamage
import net.ccbluex.liquidbounce.utils.item.getEnchantment
import net.ccbluex.liquidbounce.utils.item.getSharpnessDamage
import net.ccbluex.liquidbounce.utils.item.isSword
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantments

object GpInvCleanerSwordKeep {

    @JvmStatic
    fun keepTwoSwords(enabled: Boolean, plan: InventoryCleanupPlan?, items: List<ItemSlot>?) {
        if (!enabled || plan == null || items == null) {
            return
        }

        val swords = items.filter { !it.itemStack.isEmpty && it.itemStack.isSword }
        if (swords.isEmpty()) {
            return
        }

        val keep = LinkedHashSet<ItemSlot>()

        maxOfOrNull(swords) { a, b ->
            compareValuesBy(a, b, { baseDamage(it.itemStack) }, { sharpness(it.itemStack) })
        }?.let { keep.add(it) }

        maxOfOrNull(swords) { a, b -> sharpness(a.itemStack) - sharpness(b.itemStack) }?.let { keep.add(it) }

        if (keep.size < 2) {
            val rest = swords.filter { it !in keep }
            maxOfOrNull(rest) { a, b ->
                compareValuesBy(a, b, { baseDamage(it.itemStack) }, { sharpness(it.itemStack) })
            }?.let { keep.add(it) }
        }

        plan.usefulItems.addAll(keep)
    }

    private fun <T> maxOfOrNull(list: List<T>, compare: (T, T) -> Int): T? {
        var best: T? = null
        for (element in list) {
            if (best == null || compare(element, best) > 0) {
                best = element
            }
        }
        return best
    }

    private fun baseDamage(stack: ItemStack): Double = stack.attackDamage - stack.getSharpnessDamage()

    private fun sharpness(stack: ItemStack): Int = stack.getEnchantment(Enchantments.SHARPNESS)

}
