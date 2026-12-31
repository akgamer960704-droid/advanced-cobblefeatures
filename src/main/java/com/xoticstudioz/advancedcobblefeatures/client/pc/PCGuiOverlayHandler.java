package com.xoticstudioz.advancedcobblefeatures.client.pc;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.client.ThemePalette;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Integrates seamlessly with Cobblemon's native PCGUI (Main PC):
 * - Restores the player's last visited channel (opening ChannelPCScreen if they were in a custom channel)
 *   and restores Main PC's last visited page.
 * - Renders the top-anchored Channel Dropdown bar + Quick "Move to Channel..." button on Main PC.
 * - Applies the Main PC's custom UI color theme when Vanilla/Resource Pack mode is off.
 */
public final class PCGuiOverlayHandler {
    private static final ResourceLocation MOVE_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/move_channel.png"
    );

    private static boolean bypassAutoRedirectOnce = false;
    private static ChannelDropdownWidget mainDropdown;
    private static int moveBtnX, moveBtnY, moveBtnW = 92, moveBtnH = 20;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenInitPost);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenRenderPost);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onMouseClickedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onMouseScrolledPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onKeyPressedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onCharTypedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenClosing);
    }

    public static void switchToMainPC() {
        bypassAutoRedirectOnce = true;
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SWITCH", PCChannelData.MAIN_CHANNEL_ID, "", 0, false, 1
        ));
    }

    public static void switchToCustomChannel(PCChannelData.ChannelSummary ch) {
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SWITCH", ch.id(), "", 0, false, 0
        ));
        Minecraft.getInstance().setScreen(new ChannelPCScreen(ch.id()));
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        Screen next = event.getNewScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(next)) return;

        if (bypassAutoRedirectOnce) {
            bypassAutoRedirectOnce = false;
            return;
        }

        if (ACFConfig.CLIENT.restoreLastVisitedChannelOnOpen.get()) {
            String lastId = ACFClientState.getLastChannelId();
            if (lastId != null && !lastId.equals(PCChannelData.MAIN_CHANNEL_ID)) {
                PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(lastId);
                if (ch != null && !ch.mainChannel()) {
                    PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                            "REQUEST_SYNC", ch.id(), "", 0, false, 0
                    ));
                    event.setNewScreen(new ChannelPCScreen(ch.id()));
                }
            }
        }
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen)) return;

        // Restore Main PC's last visited page
        PCChannelData.ChannelSummary mainCh = ACFClientState.getChannelById(PCChannelData.MAIN_CHANNEL_ID);
        if (mainCh != null && mainCh.lastBoxIndex() > 0) {
            CobblemonClientBridge.setVanillaPCGuiBoxIndex(screen, mainCh.lastBoxIndex());
        }

        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "REQUEST_SYNC", PCChannelData.MAIN_CHANNEL_ID, "", 0, false, 0
        ));

        mainDropdown = new ChannelDropdownWidget(selected -> {
            if (!selected.mainChannel()) {
                // Persist current Main PC box before switching
                int box = CobblemonClientBridge.getVanillaPCGuiBoxIndex(screen);
                PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                        "SET_BOX", PCChannelData.MAIN_CHANNEL_ID, "", 0, false, box
                ));
                switchToCustomChannel(selected);
            }
        });
        layoutMainBar(screen);
    }

    private static void layoutMainBar(Screen screen) {
        if (mainDropdown == null) return;
        int totalW = 340;
        int left = (screen.width - totalW) / 2;
        int top = Math.max(4, (screen.height - 205) / 2 - 26);
        mainDropdown.setBounds(left, top, 242);
        moveBtnX = left + 248;
        moveBtnY = top;
    }

    private static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || mainDropdown == null) return;

        layoutMainBar(screen);
        GuiGraphics g = event.getGuiGraphics();
        Font font = Minecraft.getInstance().font;
        PCChannelData.ChannelSummary mainCh = ACFClientState.getChannelById(PCChannelData.MAIN_CHANNEL_ID);

        // Apply subtle custom UI color theme frame around Main PC when Vanilla mode is disabled
        if (mainCh != null && !mainCh.useVanillaTheme()) {
            ThemePalette pal = ThemePalette.fromRgb(mainCh.colorRgb());
            int frameW = 349;
            int frameH = 205;
            int fx = (screen.width - frameW) / 2;
            int fy = (screen.height - frameH) / 2;
            int alpha = (int) Math.round(ACFConfig.CLIENT.mainPcThemeOverlayOpacity.get() * 255.0);
            int tint = (Math.max(0, Math.min(180, alpha)) << 24) | (mainCh.colorRgb() & 0xFFFFFF);
            g.fill(fx, fy, fx + frameW, fy + frameH, tint);
            g.renderOutline(fx - 1, fy - 1, frameW + 2, frameH + 2, pal.frameBorderLight());
            g.renderOutline(fx - 2, fy - 2, frameW + 4, frameH + 4, pal.frameBorderDark());
        }

        // Quick "Move to Channel..." button next to dropdown
        ThemePalette pal = ThemePalette.fromRgb(mainCh != null ? mainCh.colorRgb() : 0x2B84C8);
        boolean hoverMove = event.getMouseX() >= moveBtnX && event.getMouseX() <= moveBtnX + moveBtnW
                && event.getMouseY() >= moveBtnY && event.getMouseY() <= moveBtnY + moveBtnH;

        g.pose().pushPose();
        g.pose().translate(0, 0, 310);
        g.fill(moveBtnX, moveBtnY, moveBtnX + moveBtnW, moveBtnY + moveBtnH, hoverMove ? pal.slotHover() : pal.headerBg());
        g.renderOutline(moveBtnX, moveBtnY, moveBtnW, moveBtnH, pal.frameBorderLight());
        g.blit(MOVE_ICON, moveBtnX + 4, moveBtnY + 4, 0, 0, 12, 12, 12, 12);
        g.drawString(font, "Move Ch...", moveBtnX + 20, moveBtnY + 6, pal.textPrimary(), true);
        g.pose().popPose();

        // Render top channel dropdown & modals
        mainDropdown.render(g, event.getMouseX(), event.getMouseY(), screen.width, screen.height);
    }

    private static void onMouseClickedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || mainDropdown == null) return;

        if (mainDropdown.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton(), screen.width, screen.height)) {
            event.setCanceled(true);
            return;
        }

        // Click on "Move Ch..." button
        if (event.getButton() == 0
                && event.getMouseX() >= moveBtnX && event.getMouseX() <= moveBtnX + moveBtnW
                && event.getMouseY() >= moveBtnY && event.getMouseY() <= moveBtnY + moveBtnH) {
            int[] selected = CobblemonClientBridge.getVanillaPCSelectedSlot(screen);
            if (selected != null) {
                mainDropdown.openMovePicker(PCChannelData.MAIN_CHANNEL_ID, selected[0], selected[1]);
            } else {
                ACFClientState.showToast("Select a Pokémon in the PC first!", 2800);
            }
            event.setCanceled(true);
        }
    }

    private static void onMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || mainDropdown == null) return;
        if (mainDropdown.mouseScrolled(event.getMouseX(), event.getMouseY(), event.getScrollDeltaY())) {
            event.setCanceled(true);
        }
    }

    private static void onKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || mainDropdown == null) return;
        if (mainDropdown.keyPressed(event.getKeyCode())) {
            event.setCanceled(true);
        }
    }

    private static void onCharTypedPre(ScreenEvent.CharacterTyped.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || mainDropdown == null) return;
        if (mainDropdown.charTyped(event.getCodePoint())) {
            event.setCanceled(true);
        }
    }

    private static void onScreenClosing(ScreenEvent.Closing event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen)) return;
        int currentBox = CobblemonClientBridge.getVanillaPCGuiBoxIndex(screen);
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SET_BOX", PCChannelData.MAIN_CHANNEL_ID, "", 0, false, currentBox
        ));
    }

    private PCGuiOverlayHandler() {}
}
