package gp.pro

import net.ccbluex.liquidbounce.additions.realSelectedSlot
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.features.module.modules.player.ModuleGapple
import net.ccbluex.liquidbounce.utils.item.attackDamage
import net.ccbluex.liquidbounce.utils.item.getEnchantment
import net.ccbluex.liquidbounce.utils.item.isAxe
import net.ccbluex.liquidbounce.utils.item.isSword
import net.ccbluex.liquidbounce.utils.network.sendPacketSilently
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantments

object GpMoreDamageFix {

    @JvmStatic
    fun handle(event: PacketEvent) {
        if (event.origin != TransferOrigin.OUTGOING || event.isCancelled) {
            return
        }

        val player = Minecraft.getInstance().player ?: return
        if (!ModuleMoreDamage.onGap && (!ModuleGapple.enabled || !isUsingGapple(player))) {
            val packet = event.packet
            if (packet is ServerboundAttackPacket) {
                val sharpnessSlot = findSharpnessSlot(player)
                if (sharpnessSlot != null) {
                    val realSlot = player.inventory.realSelectedSlot
                    if (sharpnessSlot != realSlot) {
                        event.cancelEvent()
                        try {
                            safeSend(ServerboundSetCarriedItemPacket(sharpnessSlot))
                            safeSend(packet)
                        } finally {
                            safeSend(ServerboundSetCarriedItemPacket(realSlot))
                        }
                    }
                }
            }
        }
    }

    @JvmStatic
    fun findSharpnessSlot(): Int? = findSharpnessSlot(Minecraft.getInstance().player)

    private fun findSharpnessSlot(player: LocalPlayer?): Int? {
        if (player == null) {
            return null
        }

        val minSharpness = ModuleMoreDamage.minSharp
        var currentSlot = player.inventory.realSelectedSlot
        var bestDamage = if (isWeapon(player.inventory.getItem(currentSlot))) {
            player.inventory.getItem(currentSlot).attackDamage
        } else {
            -1.0
        }

        var bestSlot = -1
        for (slot in 0..8) {
            val stack = player.inventory.getItem(slot)
            if (isWeapon(stack) && stack.getEnchantment(Enchantments.SHARPNESS) >= minSharpness) {
                val damage = stack.attackDamage
                if (damage > bestDamage + 1.0E-6) {
                    bestDamage = damage
                    bestSlot = slot
                }
            }
        }

        return if (bestSlot == -1) null else bestSlot
    }

    private fun isWeapon(stack: ItemStack?): Boolean {
        if (stack == null || stack.isEmpty) {
            return false
        }
        return stack.item.builtInRegistryHolder().`is`(net.minecraft.tags.ItemTags.SWORDS) ||
            stack.item.builtInRegistryHolder().`is`(net.minecraft.tags.ItemTags.AXES)
    }

    private fun isUsingGapple(player: LocalPlayer): Boolean {
        if (!player.isUsingItem) {
            return false
        }
        val stack = player.useItem
        return stack.`is`(Items.GOLDEN_APPLE) || stack.`is`(Items.ENCHANTED_GOLDEN_APPLE)
    }

    private fun safeSend(packet: net.minecraft.network.protocol.Packet<*>) {
        try {
            sendPacketSilently(packet)
        } catch (ignored: Throwable) {
        }
    }

}
