package com.xoticstudioz.advancedcobblefeatures.client.pokedex;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import com.xoticstudioz.advancedcobblefeatures.data.FormBadgeType;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Advanced CobbleFeatures Pokédex Screen matching Cobblemon's dual-pane blue Pokédex design:
 * - Flattened entries (0001, 0001a, 0001b...) with form-cycling arrows removed
 * - National + dedicated "Unregistered" category for addon species lacking dex entries
 * - Form Type, Rarity/Class, and Source Addon filter pills + live search
 * - All entries unlocked to view by default, with Caught-Only Pokéball badges
 * - Pixel-art Form & Rarity badge icons with hover tooltips
 * - Admin-only Pencil Icon bio editor synced live to all players
 * - 1-click "Vanilla Dex" toggle for seamless compatibility
 */
public class AdvancedPokedexScreen extends Screen {
    private static final ResourceLocation POKEBALL_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/pokeball_caught.png"
    );
    private static final ResourceLocation PENCIL_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/pencil_edit.png"
    );

    private static final int DEX_W = 430;
    private static final int DEX_H = 248;
    private static final int GRID_COLS = 5;
    private static final int GRID_VISIBLE_ROWS = 4;
    private static final int TILE_W = 36;
    private static final int TILE_H = 36;
    private static final int TILE_GAP = 3;

    private static final String[] FORM_FILTERS = {"All", "Base", "Regional", "Mega", "Gmax", "Battle", "Custom"};
    private static final String[] RARITY_FILTERS = {"All", "Legendary", "Mythical", "Ultra Beast", "Paradox", "Caught"};
    private static final String[] INFO_TABS = {"Entry", "Stats", "Abilities", "Moves"};

    private final Screen vanillaScreenRef;
    private List<DexEntryFlattener.FlattenedDexEntry> allEntries = new ArrayList<>();
    private List<DexEntryFlattener.FlattenedDexEntry> filteredEntries = new ArrayList<>();
    private List<String> addonFilters = new ArrayList<>(List.of("All"));

    private boolean showUnregisteredPage = false;
    private int formFilterIdx = 0;
    private int rarityFilterIdx = 0;
    private int addonFilterIdx = 0;
    private int infoTabIdx = 0;

    private int scrollRow = 0;
    private int selectedIdx = 0;
    private boolean shinyPreview = false;
    private float previewYaw = -30.0f;

    private EditBox searchBox;

    // Inline Admin Bio Editor state
    private boolean editingBio = false;
    private MultiLineEditBox bioEditor;

    // Hover tooltip capture
    private Component pendingTooltip = null;

    public AdvancedPokedexScreen(Screen vanillaScreenRef) {
        super(Component.translatable("acf.pokedex.title"));
        this.vanillaScreenRef = vanillaScreenRef;
    }

    @Override
    protected void init() {
        super.init();
        allEntries = DexEntryFlattener.buildFlattenedEntries();
        addonFilters = DexEntryFlattener.collectDistinctAddons(allEntries);

        int left = (this.width - DEX_W) / 2;
        int top = (this.height - DEX_H) / 2;

        String prevQuery = searchBox != null ? searchBox.getValue() : "";
        searchBox = new EditBox(this.font, left + 12, top + 27, 192, 14, Component.translatable("acf.pokedex.search"));
        searchBox.setHint(Component.literal("Search name, 0001a, form, mod..."));
        searchBox.setValue(prevQuery);
        searchBox.setResponder(s -> {
            scrollRow = 0;
            applyFilters();
        });
        this.addRenderableWidget(searchBox);

        bioEditor = new MultiLineEditBox(
                this.font, left + 225, top + 148, 192, 56,
                Component.literal("Write custom Pokédex bio..."),
                Component.literal("Custom Bio")
        );
        bioEditor.visible = false;
        this.addRenderableWidget(bioEditor);

        ACFClientState.setPokedexStateListener(this::applyFilters);
        applyFilters();
    }

    private void applyFilters() {
        String q = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        String formFilter = FORM_FILTERS[formFilterIdx];
        String rarityFilter = RARITY_FILTERS[rarityFilterIdx];
        String addonFilter = addonFilters.get(Math.min(addonFilterIdx, addonFilters.size() - 1));

        List<DexEntryFlattener.FlattenedDexEntry> next = new ArrayList<>();
        for (DexEntryFlattener.FlattenedDexEntry e : allEntries) {
            if (showUnregisteredPage && !e.isUnregistered()) continue;
            if (!showUnregisteredPage && e.isUnregistered()) continue;

            // Form filter
            if (!formFilter.equals("All")) {
                boolean matchForm = switch (formFilter) {
                    case "Base" -> e.isBaseForm();
                    case "Regional" -> e.hasBadge(FormBadgeType.REGIONAL);
                    case "Mega" -> e.hasBadge(FormBadgeType.MEGA);
                    case "Gmax" -> e.hasBadge(FormBadgeType.GMAX);
                    case "Battle" -> e.hasBadge(FormBadgeType.BATTLE);
                    case "Custom" -> e.hasBadge(FormBadgeType.CUSTOM) || (!e.isBaseForm() && e.hasBadge(FormBadgeType.ADDON));
                    default -> true;
                };
                if (!matchForm) continue;
            }

            // Rarity / Caught filter
            if (!rarityFilter.equals("All")) {
                boolean matchRarity = switch (rarityFilter) {
                    case "Legendary" -> e.hasBadge(FormBadgeType.LEGENDARY);
                    case "Mythical" -> e.hasBadge(FormBadgeType.MYTHICAL);
                    case "Ultra Beast" -> e.hasBadge(FormBadgeType.ULTRA_BEAST);
                    case "Paradox" -> e.hasBadge(FormBadgeType.PARADOX);
                    case "Caught" -> e.isCaught();
                    default -> true;
                };
                if (!matchRarity) continue;
            }

            // Addon filter
            if (!addonFilter.equals("All") && !e.sourceAddonId().equalsIgnoreCase(addonFilter)) {
                continue;
            }

            // Text search
            if (!q.isEmpty()) {
                boolean matches = e.displayName().toLowerCase(Locale.ROOT).contains(q)
                        || e.displayDexNumber().toLowerCase(Locale.ROOT).contains(q)
                        || e.speciesId().toString().toLowerCase(Locale.ROOT).contains(q)
                        || (e.formName() != null && e.formName().toLowerCase(Locale.ROOT).contains(q))
                        || e.sourceAddonId().toLowerCase(Locale.ROOT).contains(q);
                if (!matches) continue;
            }
            next.add(e);
        }

        filteredEntries = next;
        if (selectedIdx >= filteredEntries.size()) {
            selectedIdx = Math.max(0, filteredEntries.size() - 1);
        }
        int totalRows = (int) Math.ceil(filteredEntries.size() / (double) GRID_COLS);
        int maxScroll = Math.max(0, totalRows - GRID_VISIBLE_ROWS);
        scrollRow = Math.max(0, Math.min(maxScroll, scrollRow));
    }

    private DexEntryFlattener.FlattenedDexEntry getSelectedEntry() {
        if (filteredEntries.isEmpty() || selectedIdx < 0 || selectedIdx >= filteredEntries.size()) return null;
        return filteredEntries.get(selectedIdx);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xAA060B14);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        pendingTooltip = null;

        int left = (this.width - DEX_W) / 2;
        int top = (this.height - DEX_H) / 2;

        // Outer Classic Cobblemon Blue Pokédex Shell (matching screenshot)
        g.fill(left, top, left + DEX_W, top + DEX_H, 0xFF1A5E8F);
        g.fill(left + 4, top + 4, left + DEX_W - 4, top + DEX_H - 4, 0xFF288CC4);
        g.renderOutline(left, top, DEX_W, DEX_H, 0xFF0A243B);
        g.renderOutline(left + 1, top + 1, DEX_W - 2, DEX_H - 2, 0xFF56C3FA);
        // Center spine divider
        g.fill(left + 214, top + 4, left + 218, top + DEX_H - 4, 0xFF123F66);

        // Top Bar Left: Category Switcher (National <-> Unregistered)
        long unregCount = allEntries.stream().filter(DexEntryFlattener.FlattenedDexEntry::isUnregistered).count();
        boolean hoverCat = isInside(mouseX, mouseY, left + 10, top + 7, 134, 16);
        g.fill(left + 10, top + 7, left + 144, top + 23, hoverCat ? 0xFF1F6DA3 : 0xFF144B73);
        g.renderOutline(left + 10, top + 7, 134, 16, 0xFF69CEFF);
        String catLabel = showUnregisteredPage
                ? ("Unregistered (" + unregCount + ") ↕")
                : ("National (" + (allEntries.size() - unregCount) + ") ↕");
        g.drawString(this.font, catLabel, left + 15, top + 11, 0xFFFFFFFF, true);

        // Vanilla Dex 1-click button
        boolean hoverVanilla = isInside(mouseX, mouseY, left + 148, top + 7, 58, 16);
        g.fill(left + 148, top + 7, left + 206, top + 23, hoverVanilla ? 0xFF285C87 : 0xFF163D5E);
        g.renderOutline(left + 148, top + 7, 58, 16, 0xFF69CEFF);
        g.drawCenteredString(this.font, "Vanilla", left + 177, top + 11, 0xFFE5F6FF);

        // Top Bar Right: Seen & Caught Counters (exact caught count with Pokeball icon)
        int seenCount = 0;
        int caughtCount = 0;
        for (DexEntryFlattener.FlattenedDexEntry e : allEntries) {
            if (e.isSeen()) seenCount++;
            if (e.isCaught()) caughtCount++;
        }
        g.drawString(this.font, "Seen " + seenCount, left + 226, top + 11, 0xFFCDEEFF, true);
        g.blit(POKEBALL_ICON, left + 312, top + 9, 0, 0, 12, 12, 12, 12);
        g.drawString(this.font, String.valueOf(caughtCount), left + 327, top + 11, 0xFFFFFFFF, true);

        // Left Pane: 3 Compact Filter Pills (Form, Class, Addon)
        int pillY = top + 45;
        drawFilterPill(g, left + 10, pillY, 63, 14, "F:" + FORM_FILTERS[formFilterIdx], mouseX, mouseY);
        drawFilterPill(g, left + 75, pillY, 64, 14, "C:" + shorten(RARITY_FILTERS[rarityFilterIdx], 7), mouseX, mouseY);
        String addonLabel = addonFilters.get(Math.min(addonFilterIdx, addonFilters.size() - 1));
        drawFilterPill(g, left + 141, pillY, 65, 14, "M:" + shorten(addonLabel, 7), mouseX, mouseY);

        // Left Pane: Flattened 5x4 Entry Grid (0001, 0001a, 0001b...)
        renderLeftGrid(g, left + 10, top + 63, mouseX, mouseY, partialTick);

        // Left Pane Footer: Entry count & Filter Reset
        int footY = top + DEX_H - 22;
        g.fill(left + 10, footY, left + 206, footY + 15, 0xFF144B73);
        g.renderOutline(left + 10, footY, 196, 15, 0xFF69CEFF);
        g.drawString(this.font, "Showing: " + filteredEntries.size() + " forms", left + 15, footY + 4, 0xFFE5F6FF, false);
        boolean hoverResetF = isInside(mouseX, mouseY, left + 160, footY + 1, 44, 13);
        g.fill(left + 160, footY + 1, left + 204, footY + 14, hoverResetF ? 0xFF337EB0 : 0xFF1D5885);
        g.drawCenteredString(this.font, "Reset", left + 182, footY + 4, 0xFFFFFFFF);

        // Right Pane: Selected Entry Details (NO Form-Cycling Arrows!)
        renderRightDetails(g, left + 222, top + 25, mouseX, mouseY, partialTick);

        // Render Minecraft native EditBox / MultiLineEditBox widgets
        super.render(g, mouseX, mouseY, partialTick);

        // Render badge hover tooltips on top
        if (pendingTooltip != null) {
            g.renderTooltip(this.font, pendingTooltip, mouseX, mouseY);
        }
    }

    private void renderLeftGrid(GuiGraphics g, int gx, int gy, int mouseX, int mouseY, float partialTick) {
        int gridW = GRID_COLS * TILE_W + (GRID_COLS - 1) * TILE_GAP;
        int gridH = GRID_VISIBLE_ROWS * TILE_H + (GRID_VISIBLE_ROWS - 1) * TILE_GAP;

        g.fill(gx - 2, gy - 2, gx + gridW + 7, gy + gridH + 2, 0xFF14486E);
        g.renderOutline(gx - 2, gy - 2, gridW + 9, gridH + 4, 0xFF5DC4FA);

        if (filteredEntries.isEmpty()) {
            g.drawCenteredString(this.font, "No matching entries", gx + gridW / 2, gy + gridH / 2 - 4, 0xFFD4EEFF);
            return;
        }

        boolean unlockAll = ACFConfig.COMMON.unlockAllPokedexByDefault.get();
        int startIdx = scrollRow * GRID_COLS;

        for (int r = 0; r < GRID_VISIBLE_ROWS; r++) {
            for (int c = 0; c < GRID_COLS; c++) {
                int idx = startIdx + r * GRID_COLS + c;
                if (idx >= filteredEntries.size()) break;
                DexEntryFlattener.FlattenedDexEntry entry = filteredEntries.get(idx);

                int tx = gx + c * (TILE_W + TILE_GAP);
                int ty = gy + r * (TILE_H + TILE_GAP);
                boolean selected = (idx == selectedIdx);
                boolean hovered = isInside(mouseX, mouseY, tx, ty, TILE_W, TILE_H);

                int bg = selected ? 0xFF58B9EE : (hovered ? 0xFF42A1D6 : 0xFF348EC2);
                g.fill(tx, ty, tx + TILE_W, ty + TILE_H, bg);
                g.renderOutline(tx, ty, TILE_W, TILE_H, selected ? 0xFFFFFFFF : 0xFF83D6FF);

                // Top-left sequential form number (0001, 0001a, 0001b...)
                g.pose().pushPose();
                g.pose().translate(tx + 2, ty + 2, 10);
                g.pose().scale(0.60f, 0.60f, 1.0f);
                g.drawString(this.font, entry.displayDexNumber(), 0, 0, 0xFFFFFFFF, true);
                g.pose().popPose();

                // Top-right Pokeball icon ONLY when actually caught!
                if (entry.isCaught()) {
                    g.pose().pushPose();
                    g.pose().translate(tx + TILE_W - 10, ty + 1, 20);
                    g.pose().scale(0.75f, 0.75f, 1.0f);
                    g.blit(POKEBALL_ICON, 0, 0, 0, 0, 12, 12, 12, 12);
                    g.pose().popPose();
                }

                // Bottom-left tiny form/rarity accent dot if special form or rare
                if (!entry.badges().isEmpty()) {
                    int dotCol = entry.badges().get(0).getAccentColor();
                    g.fill(tx + 2, ty + TILE_H - 5, tx + 5, ty + TILE_H - 2, dotCol);
                }

                // 3D Model Preview (All unlocked to view by default!)
                if (unlockAll || entry.isSeen()) {
                    g.pose().pushPose();
                    g.pose().translate(tx + TILE_W / 2.0f, ty + TILE_H - 4, 30);
                    boolean drew = CobblemonClientBridge.renderPokemonProfile(
                            entry.rawSpeciesRef(), entry.aspects(), g.pose(), 12.5f, partialTick, -32.0f
                    );
                    g.pose().popPose();
                    if (!drew) {
                        g.drawCenteredString(this.font, shorten(entry.speciesName(), 4), tx + TILE_W / 2, ty + 15, 0xFFFFFFFF);
                    }
                } else {
                    g.drawCenteredString(this.font, "???", tx + TILE_W / 2, ty + 15, 0xFF153752);
                }

                if (hovered) {
                    pendingTooltip = Component.literal("#" + entry.displayDexNumber() + " " + entry.displayName()
                            + " [" + entry.sourceAddonId() + "]");
                }
            }
        }

        // Scrollbar
        int totalRows = (int) Math.ceil(filteredEntries.size() / (double) GRID_COLS);
        if (totalRows > GRID_VISIBLE_ROWS) {
            int maxScroll = totalRows - GRID_VISIBLE_ROWS;
            int sbX = gx + gridW + 2;
            g.fill(sbX, gy, sbX + 4, gy + gridH, 0xFF0E314D);
            int thumbH = Math.max(14, (int) ((double) GRID_VISIBLE_ROWS / totalRows * gridH));
            int thumbY = gy + (int) ((double) scrollRow / maxScroll * (gridH - thumbH));
            g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF7AD6FF);
        }
    }

    private void renderRightDetails(GuiGraphics g, int rx, int ry, int mouseX, int mouseY, float partialTick) {
        int rw = 198;
        DexEntryFlattener.FlattenedDexEntry entry = getSelectedEntry();
        if (entry == null) return;

        // Top Title Plate (matches screenshot: #0001a Name + top-right Caught Pokeball)
        g.fill(rx, ry, rx + rw, ry + 18, 0xFFEDF7FF);
        g.renderOutline(rx, ry, rw, 18, 0xFF164A72);
        g.fill(rx, ry, rx + 38, ry + 18, 0xFF1A5B8A);
        g.drawCenteredString(this.font, entry.displayDexNumber(), rx + 19, ry + 5, 0xFFFFFFFF);
        g.drawString(this.font, trim(entry.displayName(), rw - 56), rx + 43, ry + 5, 0xFF18304A, false);

        if (entry.isCaught()) {
            g.blit(POKEBALL_ICON, rx + rw - 15, ry + 3, 0, 0, 12, 12, 12, 12);
        }

        // 3D Model Showcase Box (NO form-cycling arrow buttons!)
        int stageY = ry + 21;
        int stageH = 96;
        g.fill(rx, stageY, rx + rw, stageY + stageH, 0xFF5FB0DF);
        g.fill(rx + 2, stageY + 2, rx + rw - 2, stageY + stageH - 2, 0xFF81C7ED);
        g.renderOutline(rx, stageY, rw, stageH, 0xFF164A72);

        // Soft platform ellipse bar at bottom of showcase
        g.fill(rx + 46, stageY + stageH - 18, rx + rw - 46, stageY + stageH - 6, 0x55FFFFFF);

        // Types Row (top-left of showcase)
        int typeX = rx + 5;
        for (String t : entry.types()) {
            int tw = this.font.width(t) + 8;
            g.fill(typeX, stageY + 5, typeX + tw, stageY + 16, typeColor(t));
            g.renderOutline(typeX, stageY + 5, tw, 11, 0xAA0A1624);
            g.drawString(this.font, t.toUpperCase(Locale.ROOT), typeX + 4, stageY + 7, 0xFFFFFFFF, true);
            typeX += tw + 3;
        }

        // Shiny Toggle Icon (top-right of showcase)
        int shX = rx + rw - 18;
        int shY = stageY + 5;
        boolean hoverShiny = isInside(mouseX, mouseY, shX, shY, 13, 13);
        g.fill(shX, shY, shX + 13, shY + 13, shinyPreview ? 0xFFE5B429 : (hoverShiny ? 0xFF2F7EB0 : 0xFF1C5A85));
        g.renderOutline(shX, shY, 13, 13, 0xFFFFFFFF);
        g.drawCenteredString(this.font, "★", shX + 7, shY + 3, shinyPreview ? 0xFFFFFFFF : 0xFFD9EEFF);
        if (hoverShiny) {
            pendingTooltip = Component.literal(shinyPreview ? "Showing Shiny Model" : "Toggle Shiny Preview");
        }

        // Form & Rarity Badges Row (bottom-left of showcase, crisp pixel-art icons + hover tooltips)
        int bx = rx + 5;
        int by = stageY + stageH - 16;
        for (FormBadgeType badge : entry.badges()) {
            g.fill(bx - 1, by - 1, bx + 13, by + 13, 0xBB102236);
            g.blit(badge.getIconTexture(), bx, by, 0, 0, 12, 12, 12, 12);
            if (isInside(mouseX, mouseY, bx - 1, by - 1, 14, 14)) {
                pendingTooltip = Component.translatable(badge.getTranslationKey());
            }
            bx += 15;
        }

        // Source Mod / Pack pill (bottom-right of showcase)
        String modTag = trim(entry.sourceAddonId(), 68);
        int mw = this.font.width(modTag) + 6;
        g.fill(rx + rw - mw - 4, stageY + stageH - 15, rx + rw - 4, stageY + stageH - 4, 0xBB123552);
        g.drawString(this.font, modTag, rx + rw - mw - 1, stageY + stageH - 13, 0xFFD6F1FF, false);

        // Render Live Rotating 3D Pokémon Model
        previewYaw = (previewYaw + partialTick * 0.55f) % 360.0f;
        Set<String> renderAspects = new LinkedHashSet<>(entry.aspects());
        if (shinyPreview) renderAspects.add("shiny");

        g.pose().pushPose();
        g.pose().translate(rx + rw / 2.0f, stageY + stageH - 16, 45);
        boolean rendered = CobblemonClientBridge.renderPokemonProfile(
                entry.rawSpeciesRef(), renderAspects, g.pose(), 34.0f, partialTick, previewYaw
        );
        g.pose().popPose();
        if (!rendered) {
            g.drawCenteredString(this.font, entry.displayName(), rx + rw / 2, stageY + stageH / 2 - 4, 0xFFFFFFFF);
        }

        // Info Panel (Entry Bio / Stats / Abilities / Moves)
        int infoY = stageY + stageH + 4;
        int infoH = 82;
        g.fill(rx, infoY, rx + rw, infoY + infoH, 0xFFF2F9FF);
        g.renderOutline(rx, infoY, rw, infoH, 0xFF164A72);
        g.fill(rx, infoY, rx + rw, infoY + 15, 0xFF1C6291);
        g.drawString(this.font, INFO_TABS[infoTabIdx], rx + 6, infoY + 4, 0xFFFFFFFF, true);

        // Pencil Edit Icon on Entry Tab (visible ONLY if player has permission: Admin/OP2 in multiplayer or Singleplayer host)
        if (infoTabIdx == 0 && ACFClientState.canEditBios() && !editingBio) {
            int px = rx + rw - 16;
            int py = infoY + 2;
            boolean hoverPencil = isInside(mouseX, mouseY, px, py, 13, 12);
            g.fill(px, py, px + 13, py + 12, hoverPencil ? 0xFF429AD1 : 0xFF15496E);
            g.blit(PENCIL_ICON, px + 1, py, 0, 0, 11, 11, 12, 12);
            if (hoverPencil) {
                pendingTooltip = Component.translatable("acf.pokedex.bio.edit");
            }
        }

        if (editingBio && infoTabIdx == 0) {
            bioEditor.visible = true;
            // Save / Reset / Cancel mini buttons at bottom of bio panel
            int byRow = infoY + infoH - 16;
            drawMiniActionBtn(g, rx + 4, byRow, 56, 13, "Save", 0xFF237D54, mouseX, mouseY);
            drawMiniActionBtn(g, rx + 66, byRow, 56, 13, "Reset", 0xFF7D6023, mouseX, mouseY);
            drawMiniActionBtn(g, rx + 128, byRow, 64, 13, "Cancel", 0xFF7D2A34, mouseX, mouseY);
        } else {
            bioEditor.visible = false;
            renderInfoTabBody(g, entry, rx + 5, infoY + 19, rw - 10, infoH - 22);
        }

        // Bottom 4 Info Tab Buttons
        int tabY = infoY + infoH + 3;
        int tabW = (rw - 9) / 4;
        for (int i = 0; i < INFO_TABS.length; i++) {
            int tx = rx + i * (tabW + 3);
            boolean active = (i == infoTabIdx);
            boolean hover = isInside(mouseX, mouseY, tx, tabY, tabW, 15);
            g.fill(tx, tabY, tx + tabW, tabY + 15, active ? 0xFF49B2EB : (hover ? 0xFF2571A3 : 0xFF154C73));
            g.renderOutline(tx, tabY, tabW, 15, active ? 0xFFFFFFFF : 0xFF69CEFF);
            g.drawCenteredString(this.font, INFO_TABS[i], tx + tabW / 2, tabY + 4, 0xFFFFFFFF);
        }
    }

    private void renderInfoTabBody(GuiGraphics g, DexEntryFlattener.FlattenedDexEntry entry, int x, int y, int w, int h) {
        switch (infoTabIdx) {
            case 0 -> {
                String bio = entry.resolvedBio();
                if (bio.isBlank()) {
                    bio = Component.translatable("acf.pokedex.bio.empty").getString();
                }
                List<FormattedCharSequence> lines = this.font.split(Component.literal(bio), w);
                int maxLines = Math.min(lines.size(), h / 10);
                for (int i = 0; i < maxLines; i++) {
                    g.drawString(this.font, lines.get(i), x, y + i * 10, 0xFF1F344A, false);
                }
            }
            case 1 -> {
                int row = 0;
                for (Map.Entry<String, Integer> st : entry.baseStats().entrySet()) {
                    if (row >= 6) break;
                    int sy = y + row * 10;
                    String key = shorten(st.getKey().replace("minecraft:", "").replace("cobblemon:", "").toUpperCase(Locale.ROOT), 10);
                    int val = st.getValue();
                    g.drawString(this.font, key, x, sy, 0xFF1E3750, false);
                    g.drawString(this.font, String.valueOf(val), x + 64, sy, 0xFF124670, false);
                    int barW = Math.min(w - 92, (int) (val / 255.0 * (w - 92)));
                    g.fill(x + 88, sy + 2, x + 88 + Math.max(4, barW), sy + 8, val >= 100 ? 0xFF28A866 : 0xFF2B84C8);
                    row++;
                }
                if (row == 0) {
                    g.drawString(this.font, "Base stats unavailable.", x, y, 0xFF4F6B85, false);
                }
            }
            case 2 -> {
                List<String> abs = entry.abilities();
                if (abs.isEmpty()) {
                    g.drawString(this.font, "No abilities listed.", x, y, 0xFF4F6B85, false);
                } else {
                    for (int i = 0; i < Math.min(5, abs.size()); i++) {
                        g.drawString(this.font, "• " + abs.get(i), x, y + i * 11, 0xFF1D354D, false);
                    }
                }
            }
            case 3 -> {
                List<String> moves = entry.moves();
                if (moves.isEmpty()) {
                    g.drawString(this.font, "No level-up moves listed.", x, y, 0xFF4F6B85, false);
                } else {
                    int colW = w / 2;
                    for (int i = 0; i < Math.min(10, moves.size()); i++) {
                        int cx = x + (i / 5) * colW;
                        int cy = y + (i % 5) * 11;
                        g.drawString(this.font, trim(moves.get(i), colW - 4), cx, cy, 0xFF1D354D, false);
                    }
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) return false;

        int mx = (int) mouseX;
        int my = (int) mouseY;
        int left = (this.width - DEX_W) / 2;
        int top = (this.height - DEX_H) / 2;

        // Category Switcher (National <-> Unregistered)
        if (isInside(mx, my, left + 10, top + 7, 134, 16)) {
            showUnregisteredPage = !showUnregisteredPage;
            scrollRow = 0;
            selectedIdx = 0;
            editingBio = false;
            applyFilters();
            return true;
        }

        // 1-Click Vanilla Dex Button
        if (isInside(mx, my, left + 148, top + 7, 58, 16)) {
            PokedexGuiHandler.openVanillaScreenBypass(vanillaScreenRef);
            return true;
        }

        // 3 Filter Pills
        int pillY = top + 45;
        if (isInside(mx, my, left + 10, pillY, 63, 14)) {
            formFilterIdx = (formFilterIdx + 1) % FORM_FILTERS.length;
            scrollRow = 0;
            applyFilters();
            return true;
        }
        if (isInside(mx, my, left + 75, pillY, 64, 14)) {
            rarityFilterIdx = (rarityFilterIdx + 1) % RARITY_FILTERS.length;
            scrollRow = 0;
            applyFilters();
            return true;
        }
        if (isInside(mx, my, left + 141, pillY, 65, 14)) {
            addonFilterIdx = (addonFilterIdx + 1) % addonFilters.size();
            scrollRow = 0;
            applyFilters();
            return true;
        }

        // Reset Filters Button
        int footY = top + DEX_H - 22;
        if (isInside(mx, my, left + 160, footY + 1, 44, 13)) {
            formFilterIdx = 0;
            rarityFilterIdx = 0;
            addonFilterIdx = 0;
            if (searchBox != null) searchBox.setValue("");
            scrollRow = 0;
            applyFilters();
            return true;
        }

        // Left Grid Selection
        int gx = left + 10;
        int gy = top + 63;
        int startIdx = scrollRow * GRID_COLS;
        for (int r = 0; r < GRID_VISIBLE_ROWS; r++) {
            for (int c = 0; c < GRID_COLS; c++) {
                int idx = startIdx + r * GRID_COLS + c;
                if (idx >= filteredEntries.size()) break;
                int tx = gx + c * (TILE_W + TILE_GAP);
                int ty = gy + r * (TILE_H + TILE_GAP);
                if (isInside(mx, my, tx, ty, TILE_W, TILE_H)) {
                    selectedIdx = idx;
                    editingBio = false;
                    return true;
                }
            }
        }

        // Right Pane Controls
        int rx = left + 222;
        int ry = top + 25;
        int rw = 198;
        int stageY = ry + 21;
        int stageH = 96;
        int infoY = stageY + stageH + 4;
        int infoH = 82;

        // Shiny Toggle
        if (isInside(mx, my, rx + rw - 18, stageY + 5, 13, 13)) {
            shinyPreview = !shinyPreview;
            return true;
        }

        // Pencil Edit Bio Button (Admin-Only on Multiplayer)
        DexEntryFlattener.FlattenedDexEntry selected = getSelectedEntry();
        if (selected != null && infoTabIdx == 0 && ACFClientState.canEditBios() && !editingBio) {
            if (isInside(mx, my, rx + rw - 16, infoY + 2, 13, 12)) {
                editingBio = true;
                bioEditor.setPosition(rx + 4, infoY + 18);
                bioEditor.setWidth(rw - 8);
                bioEditor.setHeight(infoH - 36);
                bioEditor.setValue(selected.resolvedBio());
                bioEditor.visible = true;
                this.setFocused(bioEditor);
                return true;
            }
        }

        // Bio Editor Save / Reset / Cancel buttons
        if (editingBio && selected != null) {
            int byRow = infoY + infoH - 16;
            if (isInside(mx, my, rx + 4, byRow, 56, 13)) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SSaveCustomBioPayload(
                        selected.entryKey(), bioEditor.getValue()
                ));
                editingBio = false;
                bioEditor.visible = false;
                return true;
            }
            if (isInside(mx, my, rx + 66, byRow, 56, 13)) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SSaveCustomBioPayload(
                        selected.entryKey(), ""
                ));
                editingBio = false;
                bioEditor.visible = false;
                return true;
            }
            if (isInside(mx, my, rx + 128, byRow, 64, 13)) {
                editingBio = false;
                bioEditor.visible = false;
                return true;
            }
        }

        // Bottom 4 Info Tabs
        int tabY = infoY + infoH + 3;
        int tabW = (rw - 9) / 4;
        for (int i = 0; i < INFO_TABS.length; i++) {
            int tx = rx + i * (tabW + 3);
            if (isInside(mx, my, tx, tabY, tabW, 15)) {
                infoTabIdx = i;
                if (i != 0) {
                    editingBio = false;
                    bioEditor.visible = false;
                }
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (editingBio && bioEditor.isMouseOver(mouseX, mouseY)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        int totalRows = (int) Math.ceil(filteredEntries.size() / (double) GRID_COLS);
        int maxScroll = Math.max(0, totalRows - GRID_VISIBLE_ROWS);
        if (maxScroll > 0 && scrollY != 0) {
            scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - (scrollY > 0 ? 1 : -1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && editingBio) {
            editingBio = false;
            bioEditor.visible = false;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        ACFClientState.setPokedexStateListener(null);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void drawFilterPill(GuiGraphics g, int x, int y, int w, int h, String label, int mx, int my) {
        boolean hover = isInside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? 0xFF287DB3 : 0xFF16507A);
        g.renderOutline(x, y, w, h, 0xFF72D2FF);
        g.drawCenteredString(this.font, label, x + w / 2, y + 3, 0xFFFFFFFF);
    }

    private void drawMiniActionBtn(GuiGraphics g, int x, int y, int w, int h, String label, int bg, int mx, int my) {
        boolean hover = isInside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? (bg + 0x00151515) : bg);
        g.renderOutline(x, y, w, h, 0xFFFFFFFF);
        g.drawCenteredString(this.font, label, x + w / 2, y + 3, 0xFFFFFFFF);
    }

    private static int typeColor(String typeName) {
        if (typeName == null) return 0xFF6A7885;
        return switch (typeName.toLowerCase(Locale.ROOT)) {
            case "fire" -> 0xFFE65C2E;
            case "water" -> 0xFF3388E6;
            case "grass" -> 0xFF4CAF50;
            case "electric" -> 0xFFE0B422;
            case "ice" -> 0xFF56C8DB;
            case "fighting" -> 0xFFC2382B;
            case "poison" -> 0xFF9C42B8;
            case "ground" -> 0xFFC99D4E;
            case "flying" -> 0xFF7E96E6;
            case "psychic" -> 0xFFE84F88;
            case "bug" -> 0xFF8EA827;
            case "rock" -> 0xFFA68B4B;
            case "ghost" -> 0xFF664D99;
            case "dragon" -> 0xFF5C4CE6;
            case "dark" -> 0xFF5C493D;
            case "steel" -> 0xFF7F91A8;
            case "fairy" -> 0xFFE884BA;
            default -> 0xFF8E9187;
        };
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String shorten(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen - 1) + ".";
    }

    private String trim(String s, int maxW) {
        if (s == null) return "";
        if (this.font.width(s) <= maxW) return s;
        String out = s;
        while (out.length() > 1 && this.font.width(out + "..") > maxW) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "..";
    }
}
