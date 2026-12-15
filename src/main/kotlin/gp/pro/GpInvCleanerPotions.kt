package gp.pro

import net.ccbluex.liquidbounce.features.module.modules.player.invcleaner.ModuleInventoryCleaner
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import java.util.SortedSet
import java.util.TreeSet

object GpInvCleanerPotions {

    @JvmStatic
    fun effectiveBlacklist(blacklist: SortedSet<Item>): SortedSet<Item> {
        if (!ModuleInventoryCleaner.removePotions) {
            return blacklist
        }
        val copy = TreeSet(blacklist.comparator())
        copy.addAll(blacklist)
        copy.add(Items.POTION)
        copy.add(Items.SPLASH_POTION)
        copy.add(Items.LINGERING_POTION)
        return copy
    }

}
