package gp.pro

import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.KeyboardKeyEvent
import net.ccbluex.liquidbounce.event.events.MouseScrollEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.AnvilScreen
import net.minecraft.client.gui.screens.inventory.BeaconScreen
import net.minecraft.client.gui.screens.inventory.BlastFurnaceScreen
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.CraftingScreen
import net.minecraft.client.gui.screens.inventory.DispenserScreen
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen
import net.minecraft.client.gui.screens.inventory.FurnaceScreen
import net.minecraft.client.gui.screens.inventory.HopperScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.gui.screens.inventory.LoomScreen
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen
import net.minecraft.client.gui.screens.inventory.SmokerScreen
import net.minecraft.client.gui.screens.inventory.StonecutterScreen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.level.block.entity.BarrelBlockEntity

/**
 * GuiController：隐藏容器界面，鼠标可自由转动视角，无法点击界面内物品（各容器可独立勾选）。
 */
object ModuleNoGui : ClientModule("GuiController", GPCategories.ADD_PLUS) {

    private val playerInventory by boolean("PlayerInventory", true)
    private val chest by boolean("Chest", true)
    private val barrel by boolean("Barrel", true)
    private val enderChest by boolean("EnderChest", true)
    private val shulker by boolean("ShulkerBox", true)
    private val furnace by boolean("Furnace", true)
    private val smoker by boolean("Smoker", true)
    private val blastFurnace by boolean("BlastFurnace", true)
    private val hopper by boolean("Hopper", true)
    private val dispenser by boolean("Dispenser", true)
    private val crafting by boolean("CraftingTable", true)
    private val anvil by boolean("Anvil", true)
    private val enchanting by boolean("Enchanting", true)
    private val brewing by boolean("BrewingStand", true)
    private val cartography by boolean("CartographyTable", true)
    private val loom by boolean("Loom", true)
    private val stonecutter by boolean("Stonecutter", true)
    private val beacon by boolean("Beacon", true)

    private var lastForced: Screen? = null

    private val tickHandler = handler<GameTickEvent> {
        val mc = Minecraft.getInstance()

        if (player?.isDeadOrDying == true && enabled) {
            enabled = false
            lastForced = null
        }

        if (!enabled) {
            val screen = mc.gui.screen()
            if (screen != null && mc.mouseHandler.isMouseGrabbed) {
                mc.mouseHandler.releaseMouse()
            }
            if (lastForced != null && screen != null) {
                mc.gui.setScreen(screen)
            }
            lastForced = null
            return@handler
        }

        val current = mc.gui.screen()
        if (current is AbstractContainerScreen<*> && shouldHide(current)) {
            mc.mouseHandler.grabMouse()
            if (lastForced !== current) {
                mc.gui.setScreen(current)
                lastForced = current
            }
        } else {
            lastForced = null
        }
    }

    private val keyHandler = handler<KeyboardKeyEvent> { event ->
        if (event.isPressed && bind.matchesKeyPress(event)) {
            enabled = !enabled
            lastForced = null
        }
    }

    private val scrollHandler = handler<MouseScrollEvent> { event ->
        if (!enabled) {
            return@handler
        }
        val mc = Minecraft.getInstance()
        val screen = mc.gui.screen()
        if (screen is AbstractContainerScreen<*> && shouldHide(screen)) {
            val player: LocalPlayer = mc.player ?: return@handler
            val vertical = event.vertical
            if (vertical != 0.0) {
                val direction = if (vertical > 0.0) -1 else 1
                player.inventory.setSelectedSlot(
                    Math.floorMod(player.inventory.selectedSlot + direction, 9)
                )
            }
        }
    }

    @JvmStatic
    fun shouldLock(): Boolean {
        if (!enabled) {
            return false
        }
        val screen = Minecraft.getInstance().gui.screen() ?: return false
        return screen is AbstractContainerScreen<*> && shouldHide(screen)
    }

    @JvmStatic
    fun isActive(): Boolean = enabled

    fun shouldHide(screen: Screen): Boolean {
        if (!enabled) {
            return false
        }
        if (screen !is AbstractContainerScreen<*>) {
            return false
        }
        return when (screen) {
            is InventoryScreen -> playerInventory
            is ShulkerBoxScreen -> shulker
            is ContainerScreen -> {
                val menu = screen.menu
                if (menu is ChestMenu) {
                    val container = menu.container
                    when (container) {
                        is net.minecraft.world.inventory.PlayerEnderChestContainer -> enderChest
                        is BarrelBlockEntity -> barrel
                        else -> chest
                    }
                } else {
                    chest
                }
            }
            is FurnaceScreen -> furnace
            is SmokerScreen -> smoker
            is BlastFurnaceScreen -> blastFurnace
            is HopperScreen -> hopper
            is DispenserScreen -> dispenser
            is CraftingScreen -> crafting
            is AnvilScreen -> anvil
            is EnchantmentScreen -> enchanting
            is BrewingStandScreen -> brewing
            is CartographyTableScreen -> cartography
            is LoomScreen -> loom
            is StonecutterScreen -> stonecutter
            is BeaconScreen -> beacon
            else -> false
        }
    }

}
