package com.xoticstudioz.advancedcobblefeatures.client.pokedex;

import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Intercepts Cobblemon's PokedexGUI cleanly via NeoForge ScreenEvent.Opening so players immediately
 * get AdvancedPokedexScreen while preserving a 1-click button to toggle back and forth with Vanilla Dex.
 */
public final class PokedexGuiHandler {
    private static boolean bypassOnce = false;
    private static int toggleX, toggleY, toggleW = 68, toggleH = 16;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onScreenRenderPost);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onMouseClickedPre);
    }

    public static void openVanillaScreenBypass(Screen vanillaScreen) {
        if (vanillaScreen == null) {
            Minecraft.getInstance().setScreen(null);
            return;
        }
        bypassOnce = true;
        Minecraft.getInstance().setScreen(vanillaScreen);
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        Screen next = event.getNewScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(next)) return;

        if (bypassOnce) {
            bypassOnce = false;
            return;
        }

        if (ACFConfig.CLIENT.useAdvancedPokedexScreen.get()) {
            event.setNewScreen(new AdvancedPokedexScreen(next));
        }
    }

    private static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(screen)) return;

        toggleX = (screen.width - 340) / 2;
        toggleY = Math.max(4, (screen.height - 220) / 2 - 20);

        GuiGraphics g = event.getGuiGraphics();
        Font font = Minecraft.getInstance().font;
        boolean hover = event.getMouseX() >= toggleX && event.getMouseX() <= toggleX + toggleW
                && event.getMouseY() >= toggleY && event.getMouseY() <= toggleY + toggleH;

        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(toggleX, toggleY, toggleX + toggleW, toggleY + toggleH, hover ? 0xFF288CC4 : 0xFF154E78);
        g.renderOutline(toggleX, toggleY, toggleW, toggleH, 0xFF69CEFF);
        g.drawCenteredString(font, "Adv. Dex", toggleX + toggleW / 2, toggleY + 4, 0xFFFFFFFF);
        g.pose().popPose();
    }

    private static void onMouseClickedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(screen)) return;
        if (event.getButton() == 0
                && event.getMouseX() >= toggleX && event.getMouseX() <= toggleX + toggleW
                && event.getMouseY() >= toggleY && event.getMouseY() <= toggleY + toggleH) {
            Minecraft.getInstance().setScreen(new AdvancedPokedexScreen(screen));
            event.setCanceled(true);
        }
    }

    private PokedexGuiHandler() {}
}
