package com.xoticstudioz.advancedcobblefeatures.client.pc;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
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

import java.util.UUID;

/**
 * Docks directly onto Cobblemon's 100% NATIVE PCGUI for BOTH Main PC and EVERY Custom Channel!
 * - Zero replacement screens: native wallpapers, Box List, Filter bar, 3D models, Held Items,
 *   Nature/Ability/Moves, Party strip, and third-party IV sidebar mods all work 100% natively.
 * - Remembers last visited channel AND each channel's own last visited box across sessions.
 */
public final class PCGuiOverlayHandler {
    private static final ResourceLocation MOVE_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/move_channel.png"
    );

    private static ChannelDropdownWidget channelDropdown;
    private static int moveBtnX, moveBtnY;
    private static final int MOVE_BTN_W = 86;
    private static final int MOVE_BTN_H = 18;
    private static boolean awaitingChannelSwitch = false;
    private static long lastRedirectMs = 0L;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenInitPost);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenRenderPost);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onMouseClickedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onMouseScrolledPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onKeyPressedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onCharTypedPre);
        NeoForge.EVENT_BUS.addListener(PCGuiOverlayHandler::onScreenClosing);
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen)) return;

        // Detect which channel's real ClientPC is currently open inside Cobblemon's PCGUI
        UUID openStoreUuid = CobblemonClientBridge.getVanillaPCGuiStoreUuid(screen);
        PCChannelData.ChannelSummary matched = ACFClientState.getChannelByStoreUuid(openStoreUuid);
        String openChannelId = matched != null ? matched.id() : PCChannelData.MAIN_CHANNEL_ID;

        // If player just opened a PC block (which opens Main PC) and their last visited channel was a custom channel,
        // automatically switch to that channel's real PCStore and last visited box!
        long now = System.currentTimeMillis();
        if (!awaitingChannelSwitch
                && ACFConfig.CLIENT.restoreLastVisitedChannelOnOpen.get()
                && PCChannelData.MAIN_CHANNEL_ID.equals(openChannelId)
                && (now - lastRedirectMs) > 750L) {
            String lastId = ACFClientState.getLastChannelId();
            if (lastId != null && !lastId.equals(PCChannelData.MAIN_CHANNEL_ID)) {
                PCChannelData.ChannelSummary lastCh = ACFClientState.getChannelById(lastId);
                if (lastCh != null && !lastCh.mainChannel()) {
                    awaitingChannelSwitch = true;
                    lastRedirectMs = now;
                    PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                            "SWITCH", lastCh.id(), "", 0, 0
                    ));
                    return;
                }
            }
        }
        awaitingChannelSwitch = false;
        ACFClientState.setActiveChannelIdLocal(openChannelId);

        // Restore this channel's remembered box page natively inside PCGUI
        if (matched != null && matched.lastBoxIndex() > 0) {
            CobblemonClientBridge.setVanillaPCGuiBoxIndex(screen, matched.lastBoxIndex());
        }

        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "REQUEST_SYNC", openChannelId, "", 0, 0
        ));

        channelDropdown = new ChannelDropdownWidget(selected -> {
            String curId = ACFClientState.getActiveChannelId();
            if (selected.id().equals(curId)) return;
            int curBox = CobblemonClientBridge.getVanillaPCGuiBoxIndex(screen);
            awaitingChannelSwitch = true;
            lastRedirectMs = System.currentTimeMillis();
            // Send SWITCH with "prevChannelId:prevBox" so server saves previous page and opens target native PCStore
            PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                    "SWITCH", selected.id(), curId + ":" + curBox, 0, 0
            ));
        });
        layoutBar(screen);
    }

    private static void layoutBar(Screen screen) {
        if (channelDropdown == null) return;
        // Aligns directly over Cobblemon's native PCGUI center/top bezel (BASE_WIDTH = 349, BASE_HEIGHT = 205)
        int totalW = 349;
        int left = (screen.width - totalW) / 2;
        int top = Math.max(3, (screen.height - 205) / 2 - 22);
        channelDropdown.setBounds(left, top, totalW - MOVE_BTN_W - 6);
        moveBtnX = left + totalW - MOVE_BTN_W;
        moveBtnY = top;
    }

    private static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || channelDropdown == null) return;

        layoutBar(screen);
        GuiGraphics g = event.getGuiGraphics();
        Font font = Minecraft.getInstance().font;

        // Sleek Cobblemon-gray "Move Ch." button next to dropdown
        boolean hoverMove = event.getMouseX() >= moveBtnX && event.getMouseX() <= moveBtnX + MOVE_BTN_W
                && event.getMouseY() >= moveBtnY && event.getMouseY() <= moveBtnY + MOVE_BTN_H;

        g.pose().pushPose();
        g.pose().translate(0, 0, 340);
        ChannelDropdownWidget.drawCobbleBevel(g, moveBtnX, moveBtnY, MOVE_BTN_W, MOVE_BTN_H, hoverMove ? 0xFF60656F : 0xFF4F535B);
        g.blit(MOVE_ICON, moveBtnX + 4, moveBtnY + 3, 0, 0, 12, 12, 12, 12);
        g.drawString(font, "Move Ch.", moveBtnX + 19, moveBtnY + 5, 0xFFF2F6FC, true);
        g.pose().popPose();

        // Render Channel Dropdown bar, scrollable list, and Create/Edit/Move popups
        channelDropdown.render(g, event.getMouseX(), event.getMouseY(), screen.width, screen.height);
    }

    private static void onMouseClickedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || channelDropdown == null) return;

        if (channelDropdown.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton(), screen.width, screen.height)) {
            event.setCanceled(true);
            return;
        }

        if (event.getButton() == 0
                && event.getMouseX() >= moveBtnX && event.getMouseX() <= moveBtnX + MOVE_BTN_W
                && event.getMouseY() >= moveBtnY && event.getMouseY() <= moveBtnY + MOVE_BTN_H) {
            int[] selected = CobblemonClientBridge.getVanillaPCSelectedSlot(screen);
            if (selected != null) {
                channelDropdown.openMovePicker(ACFClientState.getActiveChannelId(), selected[0], selected[1]);
            } else {
                ACFClientState.showToast("Click a Pokémon in the PC first, then click Move Ch.", 3000);
            }
            event.setCanceled(true);
        }
    }

    private static void onMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || channelDropdown == null) return;
        if (channelDropdown.mouseScrolled(event.getMouseX(), event.getMouseY(), event.getScrollDeltaY())) {
            event.setCanceled(true);
        }
    }

    private static void onKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || channelDropdown == null) return;
        if (channelDropdown.keyPressed(event.getKeyCode())) {
            event.setCanceled(true);
        }
    }

    private static void onCharTypedPre(ScreenEvent.CharacterTyped.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen) || channelDropdown == null) return;
        if (channelDropdown.charTyped(event.getCodePoint())) {
            event.setCanceled(true);
        }
    }

    private static void onScreenClosing(ScreenEvent.Closing event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPCScreen(screen)) return;
        if (awaitingChannelSwitch) return; // Switching channels already persisted the previous box
        int currentBox = CobblemonClientBridge.getVanillaPCGuiBoxIndex(screen);
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SET_BOX", ACFClientState.getActiveChannelId(), "", 0, currentBox
        ));
    }

    private PCGuiOverlayHandler() {}
}
