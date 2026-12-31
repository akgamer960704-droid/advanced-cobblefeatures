package com.xoticstudioz.advancedcobblefeatures.client.pokedex;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import com.xoticstudioz.advancedcobblefeatures.data.FormBadgeType;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Docks seamlessly onto Cobblemon 1.8.4's 100% NATIVE blue PokedexGUI.
 */
public final class PokedexGuiHandler {
    private static final ResourceLocation PENCIL_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/pencil_edit.png"
    );

    private static final int DEX_W = 342;
    private static final int DEX_H = 219;

    private static final int DEX_OUTER_DARK = 0xFF0A243B;
    private static final int DEX_BORDER_LIGHT = 0xFF5DC4FA;
    private static final int DEX_BAR_BG = 0xFF175580;
    private static final int DEX_BAR_HOVER = 0xFF2474AB;
    private static final int DEX_PANEL_BG = 0xF5113C5C;

    private static final String[] FORM_FILTERS = {"All", "Base", "Regional", "Mega", "Gmax", "Battle", "Custom"};
    private static final String[] CLASS_FILTERS = {"All", "Legendary", "Mythical", "Ultra Beast", "Paradox", "Caught"};

    private static int formFilterIdx = 0;
    private static int classFilterIdx = 0;
    private static int addonFilterIdx = 0;

    private static boolean bioModalOpen = false;
    private static String editingEntryKey = "";
    private static String editingDisplayName = "";
    private static String bioDraft = "";

    private static int barLeft, barTop;
    private static int pencilX, pencilY;
    private static boolean pencilVisible = false;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onScreenInitPost);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onScreenRenderPost);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onMouseClickedPre);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onKeyPressedPre);
        NeoForge.EVENT_BUS.addListener(PokedexGuiHandler::onCharTypedPre);
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(event.getNewScreen())) return;
        NativePokedexMutator.prepareForNativePokedex();
        applyActiveFilters(null);
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(screen)) return;
        bioModalOpen = false;
        ACFClientState.setPokedexStateListener(() -> {
            NativePokedexMutator.syncClientViewUnlockAndCaughtState();
            Screen cur = Minecraft.getInstance().screen;
            if (CobblemonClientBridge.isCobblemonPokedexScreen(cur)) {
                CobblemonClientBridge.refreshNativePokedexGui(cur);
            }
        });
    }

    private static void applyActiveFilters(Screen screen) {
        List<String> addons = NativePokedexMutator.getDistinctAddons();
        if (addonFilterIdx >= addons.size()) addonFilterIdx = 0;
        String addon = addons.isEmpty() ? "All" : addons.get(addonFilterIdx);
        ResourceLocation activeDex = screen != null ? CobblemonClientBridge.getSelectedDexId(screen) : null;
        NativePokedexMutator.applyFiltersToDex(activeDex, FORM_FILTERS[formFilterIdx], CLASS_FILTERS[classFilterIdx], addon);
        if (screen != null) {
            CobblemonClientBridge.refreshNativePokedexGui(screen);
        }
    }

    private static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(screen)) return;

        GuiGraphics g = event.getGuiGraphics();
        Font font = Minecraft.getInstance().font;
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();

        int dexLeft = (screen.width - DEX_W) / 2;
        int dexTop = (screen.height - DEX_H) / 2;

        barLeft = dexLeft + 4;
        barTop = Math.max(3, dexTop - 20);
        pencilVisible = false;
        Component tooltip = null;

        g.pose().pushPose();
        g.pose().translate(0, 0, 320);

        List<String> addons = NativePokedexMutator.getDistinctAddons();
        String addonLabel = addons.isEmpty() ? "All" : addons.get(Math.min(addonFilterIdx, addons.size() - 1));

        drawDexPill(g, font, barLeft, barTop, 88, 16, "Form: " + FORM_FILTERS[formFilterIdx], mouseX, mouseY);
        drawDexPill(g, font, barLeft + 92, barTop, 92, 16, "Class: " + shorten(CLASS_FILTERS[classFilterIdx], 9), mouseX, mouseY);
        drawDexPill(g, font, barLeft + 188, barTop, 102, 16, "Mod: " + shorten(addonLabel, 11), mouseX, mouseY);
        drawDexPill(g, font, barLeft + 294, barTop, 40, 16, "Reset", mouseX, mouseY);

        Object selectedEntry = CobblemonClientBridge.getSelectedPokedexEntry(screen);
        Object selectedForm = CobblemonClientBridge.getSelectedPokedexForm(screen);
        String formName = selectedForm != null ? String.valueOf(CobblemonBridge.invokeNoArg(selectedForm, "getDisplayForm")) : "Normal";
        NativePokedexMutator.EntryMetadata meta = NativePokedexMutator.getMetadataForEntry(selectedEntry, formName);

        if (meta != null) {
            if (!meta.isBaseForm() && meta.displayDexNumber() != null) {
                int numX = dexLeft + 178;
                int numY = dexTop + 26;
                g.fill(numX, numY, numX + 34, numY + 11, 0xFF1A5B8A);
                g.renderOutline(numX, numY, 34, 11, DEX_BORDER_LIGHT);
                g.drawCenteredString(font, meta.displayDexNumber(), numX + 17, numY + 2, 0xFFFFFFFF);
            }

            int badgeX = dexLeft + 178;
            int badgeY = dexTop + 105;
            for (FormBadgeType badge : meta.badges()) {
                g.fill(badgeX - 1, badgeY - 1, badgeX + 13, badgeY + 13, 0xCC0D2E47);
                g.renderOutline(badgeX - 1, badgeY - 1, 14, 14, DEX_BORDER_LIGHT);
                g.blit(badge.getIconTexture(), badgeX, badgeY, 0, 0, 12, 12, 12, 12);
                if (!bioModalOpen && isInside(mouseX, mouseY, badgeX - 1, badgeY - 1, 14, 14)) {
                    tooltip = Component.translatable(badge.getTranslationKey());
                }
                badgeX += 15;
            }

            if (!meta.sourceAddonId().equalsIgnoreCase("Cobblemon")) {
                String modTag = shorten(meta.sourceAddonId(), 16);
                int mw = font.width(modTag) + 6;
                int mx = dexLeft + 177;
                int my = dexTop + 92;
                g.fill(mx, my, mx + mw, my + 10, 0xCC0F3452);
                g.drawString(font, modTag, mx + 3, my + 1, 0xFFCDEEFF, false);
            }

            if (CobblemonClientBridge.isEntryBioTabActive(screen)) {
                String customBio = ACFClientState.getCustomBio(meta.entryKey());
                if (customBio != null && !customBio.isBlank()) {
                    int bioX = dexLeft + 178;
                    int bioY = dexTop + 138;
                    int bioW = 148;
                    int bioH = 54;
                    g.fill(bioX, bioY, bioX + bioW, bioY + bioH, 0xFFF2F8FC);
                    List<FormattedCharSequence> lines = font.split(Component.literal(customBio), bioW - 6);
                    int maxLines = Math.min(lines.size(), bioH / 10);
                    for (int i = 0; i < maxLines; i++) {
                        g.drawString(font, lines.get(i), bioX + 3, bioY + 3 + i * 10, 0xFF283747, false);
                    }
                } else if (meta.isUnregistered()) {
                    int bioX = dexLeft + 178;
                    int bioY = dexTop + 138;
                    int bioW = 148;
                    int bioH = 54;
                    g.fill(bioX, bioY, bioX + bioW, bioY + bioH, 0xFFF2F8FC);
                    String hint = Component.translatable("acf.pokedex.bio.empty").getString();
                    List<FormattedCharSequence> lines = font.split(Component.literal(hint), bioW - 6);
                    for (int i = 0; i < Math.min(lines.size(), 5); i++) {
                        g.drawString(font, lines.get(i), bioX + 3, bioY + 3 + i * 10, 0xFF4A6278, false);
                    }
                }

                if (ACFClientState.canEditBios()) {
                    pencilX = dexLeft + 314;
                    pencilY = dexTop + 123;
                    pencilVisible = true;
                    boolean hoverPencil = !bioModalOpen && isInside(mouseX, mouseY, pencilX, pencilY, 13, 13);
                    g.fill(pencilX, pencilY, pencilX + 13, pencilY + 13, hoverPencil ? DEX_BAR_HOVER : DEX_BAR_BG);
                    g.renderOutline(pencilX, pencilY, 13, 13, DEX_BORDER_LIGHT);
                    g.blit(PENCIL_ICON, pencilX + 1, pencilY + 1, 0, 0, 11, 11, 12, 12);
                    if (hoverPencil) {
                        tooltip = Component.translatable("acf.pokedex.bio.edit");
                    }
                }
            }
        }

        if (bioModalOpen) {
            renderBioEditorModal(g, font, mouseX, mouseY, screen.width, screen.height);
        }

        g.pose().popPose();

        if (tooltip != null) {
            g.renderTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    private static void renderBioEditorModal(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
        g.fill(0, 0, screenW, screenH, 0x88000000);
        int mw = 250;
        int mh = 148;
        int mx = (screenW - mw) / 2;
        int my = (screenH - mh) / 2;

        g.fill(mx, my, mx + mw, my + mh, DEX_PANEL_BG);
        g.renderOutline(mx, my, mw, mh, DEX_BORDER_LIGHT);
        g.renderOutline(mx - 1, my - 1, mw + 2, mh + 2, DEX_OUTER_DARK);

        g.fill(mx + 2, my + 2, mx + mw - 2, my + 18, DEX_BAR_BG);
        g.drawCenteredString(font, "Edit Bio: " + shorten(editingDisplayName, 24), mx + mw / 2, my + 6, 0xFFFFFFFF);

        int tx = mx + 10;
        int ty = my + 24;
        int tw = mw - 20;
        int th = 86;
        g.fill(tx, ty, tx + tw, ty + th, 0xFFF2F8FC);
        g.renderOutline(tx, ty, tw, th, DEX_BORDER_LIGHT);

        String shown = bioDraft + "_";
        List<FormattedCharSequence> lines = font.split(Component.literal(shown), tw - 8);
        int startLine = Math.max(0, lines.size() - 8);
        for (int i = startLine; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), tx + 4, ty + 4 + (i - startLine) * 10, 0xFF1A2C3E, false);
        }

        int by = my + mh - 26;
        drawActionBtn(g, font, mx + 12, by, 70, 17, "Save", 0xFF237D54, mouseX, mouseY);
        drawActionBtn(g, font, mx + 90, by, 70, 17, "Reset", 0xFF8C6B23, mouseX, mouseY);
        drawActionBtn(g, font, mx + 168, by, 70, 17, "Cancel", 0xFF7D2A34, mouseX, mouseY);
    }

    private static void onMouseClickedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(screen)) return;
        if (event.getButton() != 0) return;

        int mx = (int) event.getMouseX();
        int my = (int) event.getMouseY();

        if (bioModalOpen) {
            int mw = 250, mh = 148;
            int left = (screen.width - mw) / 2;
            int top = (screen.height - mh) / 2;
            int by = top + mh - 26;
            if (!isInside(mx, my, left, top, mw, mh) || isInside(mx, my, left + 168, by, 70, 17)) {
                bioModalOpen = false;
                event.setCanceled(true);
                return;
            }
            if (isInside(mx, my, left + 12, by, 70, 17)) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SSaveCustomBioPayload(editingEntryKey, bioDraft));
                bioModalOpen = false;
                event.setCanceled(true);
                return;
            }
            if (isInside(mx, my, left + 90, by, 70, 17)) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SSaveCustomBioPayload(editingEntryKey, ""));
                bioModalOpen = false;
                event.setCanceled(true);
                return;
            }
            event.setCanceled(true);
            return;
        }

        if (isInside(mx, my, barLeft, barTop, 88, 16)) {
            formFilterIdx = (formFilterIdx + 1) % FORM_FILTERS.length;
            applyActiveFilters(screen);
            event.setCanceled(true);
            return;
        }
        if (isInside(mx, my, barLeft + 92, barTop, 92, 16)) {
            classFilterIdx = (classFilterIdx + 1) % CLASS_FILTERS.length;
            applyActiveFilters(screen);
            event.setCanceled(true);
            return;
        }
        if (isInside(mx, my, barLeft + 188, barTop, 102, 16)) {
            List<String> addons = NativePokedexMutator.getDistinctAddons();
            if (!addons.isEmpty()) addonFilterIdx = (addonFilterIdx + 1) % addons.size();
            applyActiveFilters(screen);
            event.setCanceled(true);
            return;
        }
        if (isInside(mx, my, barLeft + 294, barTop, 40, 16)) {
            formFilterIdx = 0;
            classFilterIdx = 0;
            addonFilterIdx = 0;
            applyActiveFilters(screen);
            event.setCanceled(true);
            return;
        }

        if (pencilVisible && ACFClientState.canEditBios() && isInside(mx, my, pencilX, pencilY, 13, 13)) {
            Object selectedEntry = CobblemonClientBridge.getSelectedPokedexEntry(screen);
            Object selectedForm = CobblemonClientBridge.getSelectedPokedexForm(screen);
            String formName = selectedForm != null ? String.valueOf(CobblemonBridge.invokeNoArg(selectedForm, "getDisplayForm")) : "Normal";
            NativePokedexMutator.EntryMetadata meta = NativePokedexMutator.getMetadataForEntry(selectedEntry, formName);
            if (meta != null) {
                editingEntryKey = meta.entryKey();
                editingDisplayName = CobblemonBridge.formatPrettyName(meta.speciesId().getPath())
                        + (meta.isBaseForm() ? "" : " (" + CobblemonBridge.formatPrettyName(meta.formName()) + ")");
                String existing = ACFClientState.getCustomBio(meta.entryKey());
                bioDraft = existing != null ? existing : "";
                bioModalOpen = true;
            }
            event.setCanceled(true);
        }
    }

    private static void onKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
        if (!bioModalOpen) return;
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(event.getScreen())) return;
        int code = event.getKeyCode();
        if (code == GLFW.GLFW_KEY_ESCAPE) {
            bioModalOpen = false;
        } else if (code == GLFW.GLFW_KEY_BACKSPACE && !bioDraft.isEmpty()) {
            bioDraft = bioDraft.substring(0, bioDraft.length() - 1);
        } else if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
            if (bioDraft.length() < 1000) bioDraft += " ";
        }
        event.setCanceled(true);
    }

    private static void onCharTypedPre(ScreenEvent.CharacterTyped.Pre event) {
        if (!bioModalOpen) return;
        if (!CobblemonClientBridge.isCobblemonPokedexScreen(event.getScreen())) return;
        char c = event.getCodePoint();
        if (c >= 32 && c < 127 && bioDraft.length() < 1000) {
            bioDraft += c;
        }
        event.setCanceled(true);
    }

    private static void drawDexPill(GuiGraphics g, Font font, int x, int y, int w, int h, String label, int mx, int my) {
        boolean hover = !bioModalOpen && isInside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? DEX_BAR_HOVER : DEX_BAR_BG);
        g.renderOutline(x, y, w, h, DEX_BORDER_LIGHT);
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, DEX_OUTER_DARK);
        g.drawCenteredString(font, label, x + w / 2, y + 4, 0xFFFFFFFF);
    }

    private static void drawActionBtn(GuiGraphics g, Font font, int x, int y, int w, int h, String label, int bg, int mx, int my) {
        boolean hover = isInside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? (bg + 0x00141414) : bg);
        g.renderOutline(x, y, w, h, 0xFFFFFFFF);
        g.drawCenteredString(font, label, x + w / 2, y + 5, 0xFFFFFFFF);
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String shorten(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen - 1) + ".";
    }

    private PokedexGuiHandler() {}
}
