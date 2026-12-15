package gp.pro

import net.ccbluex.liquidbounce.utils.network.sendPacketSilently
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

object GpArmorBreakFix {

    private var lastSwitchOk = false

    @JvmStatic
    fun doIt(target: LivingEntity?) {
        if (target == null) {
            return
        }

        val player = Minecraft.getInstance().player ?: return

        if (net.ccbluex.liquidbounce.features.module.modules.player.ModuleGapple.enabled &&
            !ModuleArmorBreak.onGap &&
            isUsingGapple(player)
        ) {
            val slot = ModuleArmorBreak.findBestSword()
            if (slot != -1) {
                sendSwitchPacket(slot, player)
            }
            return
        }

        val switchSlot = ModuleArmorBreak.getSwitchSlot(target.hurtTime)
        if (switchSlot == -1) {
            return
        }

        lastSwitchOk = false
        sendSwitchPacket(switchSlot, player)
        if (lastSwitchOk) {
            ModuleArmorBreak.sendMultiHit(target)
        }
    }

    @JvmStatic
    fun sendSwitchPacket(slot: Int, player: Player?) {
        lastSwitchOk = false
        val mc = Minecraft.getInstance()
        if (mc.gameMode == null || player == null) {
            return
        }

        if (mc.gui.screen() != null || player.containerMenu !== player.inventoryMenu) {
            return
        }

        if (slot < 9 || slot > 44) {
            return
        }

        val selectedSlot = player.inventory.selectedSlot
        val gameMode = mc.gameMode ?: return

        if (ModuleArmorBreak.clickMode == ModuleArmorBreak.ClickMode.SendPacket && slot >= 36) {
            val hotbarSlot = slot - 36
            player.inventory.setSelectedSlot(hotbarSlot)
            sendPacketSilently(ServerboundSetCarriedItemPacket(hotbarSlot))
            lastSwitchOk = true
            return
        }

        gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, selectedSlot, ContainerInput.SWAP, player)
        lastSwitchOk = true
    }

    private fun isUsingGapple(player: LocalPlayer): Boolean {
        if (!player.isUsingItem) {
            return false
        }
        val stack: ItemStack = player.useItem
        return stack.`is`(Items.GOLDEN_APPLE) || stack.`is`(Items.ENCHANTED_GOLDEN_APPLE)
    }

}
