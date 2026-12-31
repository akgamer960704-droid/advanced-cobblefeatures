package com.xoticstudioz.advancedcobblefeatures.client.pc;

import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.ThemePalette;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.Consumer;

/**
 * Reusable Cobblemon-styled top-anchored PC Channel dropdown bar.
 * Supports:
 * - Scrollable color-coded channel list (with Up/Down reorder, Edit, and safe Delete)
 * - Inline Create / Edit Channel modal (Name, Preset Swatches + Hex RGB, Vanilla theme toggle, 1-50 Pages)
 * - Quick "Move to Channel..." scrollable destination picker
 */
public class ChannelDropdownWidget {
    private static final int BAR_HEIGHT = 20;
    private static final int ROW_HEIGHT = 20;
    private static final int MAX_VISIBLE_ROWS = 6;

    private int x, y, width;
    private boolean expanded = false;
    private int scrollOffset = 0;

    // Inline Create/Edit Modal state
    private boolean modalOpen = false;
    private boolean editingExisting = false;
    private String editingChannelId = "";
    private String inputName = "";
    private String inputHex = "2B84C8";
    private String inputBoxes = "50";
    private boolean inputVanillaTheme = false;
    private int focusedField = 0; // 0 = name, 1 = hex, 2 = boxes

    // Quick "Move to Channel..." Popover state
    private boolean movePickerOpen = false;
    private int movePickerScroll = 0;
    private String moveSourceChannelId = "";
    private int moveSourceBox = 0;
    private int moveSourceSlot = -1;

    private final Consumer<PCChannelData.ChannelSummary> onSelectChannel;

    public ChannelDropdownWidget(Consumer<PCChannelData.ChannelSummary> onSelectChannel) {
        this.onSelectChannel = onSelectChannel;
    }

    public void setBounds(int x, int y, int width) {
        this.x = x;
        this.y = y;
        this.width = width;
    }

    public boolean isOverlayActive() {
        return expanded || modalOpen || movePickerOpen;
    }

    public void closeAllPopups() {
        expanded = false;
        modalOpen = false;
        movePickerOpen = false;
    }

    public void openMovePicker(String sourceChannelId, int sourceBox, int sourceSlot) {
        this.expanded = false;
        this.modalOpen = false;
        this.movePickerOpen = true;
        this.movePickerScroll = 0;
        this.moveSourceChannelId = sourceChannelId;
        this.moveSourceBox = sourceBox;
        this.moveSourceSlot = sourceSlot;
    }

    public void openCreateModal() {
        this.expanded = false;
        this.movePickerOpen = false;
        this.modalOpen = true;
        this.editingExisting = false;
        this.editingChannelId = "";
        this.inputName = "New Channel";
        this.inputHex = "8E4FE0";
        this.inputBoxes = "50";
        this.inputVanillaTheme = false;
        this.focusedField = 0;
    }

    public void openEditModal(PCChannelData.ChannelSummary ch) {
        this.expanded = false;
        this.movePickerOpen = false;
        this.modalOpen = true;
        this.editingExisting = true;
        this.editingChannelId = ch.id();
        this.inputName = ch.name();
        this.inputHex = String.format("%06X", ch.colorRgb());
        this.inputBoxes = String.valueOf(ch.maxBoxes());
        this.inputVanillaTheme = ch.useVanillaTheme();
        this.focusedField = 0;
    }

    public void render(GuiGraphics g, int mouseX, int mouseY, int screenW, int screenH) {
        Font font = Minecraft.getInstance().font;
        PCChannelData.ChannelSummary active = ACFClientState.getActiveChannel();
        int activeRgb = active != null ? active.colorRgb() : 0x2B84C8;
        ThemePalette pal = ThemePalette.fromRgb(activeRgb);

        g.pose().pushPose();
        g.pose().translate(0, 0, 320);

        // Top Bar Container (Cobblemon beveled pixel frame)
        g.fill(x, y, x + width, y + BAR_HEIGHT, pal.headerBg());
        g.renderOutline(x, y, width, BAR_HEIGHT, pal.frameBorderLight());
        g.renderOutline(x - 1, y - 1, width + 2, BAR_HEIGHT + 2, pal.frameBorderDark());

        // Color Swatch Dot
        int swatchColor = 0xFF000000 | activeRgb;
        g.fill(x + 5, y + 5, x + 15, y + 15, swatchColor);
        g.renderOutline(x + 5, y + 5, 10, 10, 0xFFFFFFFF);

        // Active Channel Label + Slot Counter
        String title = active != null ? active.name() : "Main PC";
        String countText = active != null ? (" [" + active.usedSlots() + "/" + active.totalSlots() + "]") : "";
        String display = trimToWidth(font, title + countText, width - 80);
        g.drawString(font, display, x + 20, y + 6, pal.textPrimary(), true);

        // Dropdown arrow
        String arrow = expanded ? "▲" : "▼";
        g.drawString(font, arrow, x + width - 52, y + 6, pal.textSecondary(), false);

        // Quick "+ New" button on right edge of bar
        int newBtnX = x + width - 38;
        boolean hoverNew = isInside(mouseX, mouseY, newBtnX, y + 2, 35, BAR_HEIGHT - 4);
        g.fill(newBtnX, y + 2, newBtnX + 35, y + BAR_HEIGHT - 2, hoverNew ? pal.slotHover() : pal.frameOuter());
        g.renderOutline(newBtnX, y + 2, 35, BAR_HEIGHT - 4, pal.frameBorderLight());
        g.drawCenteredString(font, "+New", newBtnX + 17, y + 6, 0xFFFFFFFF);

        // Expanded Scrollable Channel Dropdown List
        if (expanded) {
            renderDropdownList(g, font, mouseX, mouseY, pal);
        }

        // Inline Create/Edit Modal
        if (modalOpen) {
            renderChannelModal(g, font, mouseX, mouseY, screenW, screenH);
        }

        // Quick "Move to Channel..." Popover
        if (movePickerOpen) {
            renderMovePicker(g, font, mouseX, mouseY, screenW, screenH, pal);
        }

        // Status Toast Notification
        String toast = ACFClientState.getActiveToast();
        if (!toast.isBlank()) {
            int tw = font.width(toast) + 16;
            int tx = (screenW - tw) / 2;
            int ty = Math.max(4, y - 20);
            g.fill(tx, ty, tx + tw, ty + 15, 0xE6121A26);
            g.renderOutline(tx, ty, tw, 15, pal.frameBorderLight());
            g.drawCenteredString(font, toast, tx + tw / 2, ty + 4, 0xFF9DF0FF);
        }

        g.pose().popPose();
    }

    private void renderDropdownList(GuiGraphics g, Font font, int mouseX, int mouseY, ThemePalette pal) {
        List<PCChannelData.ChannelSummary> list = ACFClientState.getChannels();
        int visible = Math.min(MAX_VISIBLE_ROWS, Math.max(1, list.size()));
        int listH = visible * ROW_HEIGHT + 24;
        int listY = y + BAR_HEIGHT + 2;

        g.fill(x, listY, x + width, listY + listH, 0xF4101722);
        g.renderOutline(x, listY, width, listH, pal.frameBorderLight());

        int maxScroll = Math.max(0, list.size() - MAX_VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));

        for (int i = 0; i < visible && (i + scrollOffset) < list.size(); i++) {
            int idx = i + scrollOffset;
            PCChannelData.ChannelSummary ch = list.get(idx);
            int ry = listY + 2 + i * ROW_HEIGHT;
            boolean active = ch.id().equals(ACFClientState.getActiveChannelId());
            boolean hovered = isInside(mouseX, mouseY, x + 2, ry, width - 10, ROW_HEIGHT - 1);

            ThemePalette rowPal = ThemePalette.fromRgb(ch.colorRgb());
            int bg = active ? rowPal.headerBg() : (hovered ? 0xCC24344D : 0xAA162030);
            g.fill(x + 2, ry, x + width - 9, ry + ROW_HEIGHT - 1, bg);
            if (active) {
                g.renderOutline(x + 2, ry, width - 11, ROW_HEIGHT - 1, rowPal.frameBorderLight());
            }

            // Color Dot
            g.fill(x + 6, ry + 5, x + 15, ry + 14, 0xFF000000 | ch.colorRgb());
            g.renderOutline(x + 6, ry + 5, 9, 9, 0xFFFFFFFF);

            // Channel Name + Pages/Count
            String label = trimToWidth(font, ch.name() + " (" + ch.usedSlots() + "/" + ch.totalSlots() + ")", width - 92);
            g.drawString(font, label, x + 19, ry + 6, 0xFFF4F8FF, true);

            // Action Mini-Buttons: Up, Down, Edit, Delete
            int bx = x + width - 70;
            drawMiniBtn(g, font, bx, ry + 3, 13, 13, "↑", mouseX, mouseY, idx > 0);
            drawMiniBtn(g, font, bx + 15, ry + 3, 13, 13, "↓", mouseX, mouseY, idx < list.size() - 1);
            drawMiniBtn(g, font, bx + 30, ry + 3, 13, 13, "✎", mouseX, mouseY, true);
            drawMiniBtn(g, font, bx + 45, ry + 3, 13, 13, "✕", mouseX, mouseY, !ch.mainChannel());
        }

        // Scrollbar track & thumb
        if (list.size() > MAX_VISIBLE_ROWS) {
            int trackX = x + width - 7;
            int trackY = listY + 2;
            int trackH = visible * ROW_HEIGHT - 2;
            g.fill(trackX, trackY, trackX + 5, trackY + trackH, 0xFF0B1018);
            int thumbH = Math.max(14, (int) ((double) MAX_VISIBLE_ROWS / list.size() * trackH));
            int thumbY = trackY + (int) ((double) scrollOffset / maxScroll * (trackH - thumbH));
            g.fill(trackX, thumbY, trackX + 5, thumbY + thumbH, pal.frameBorderLight());
        }

        // Footer "+ Create New Channel" bar
        int footerY = listY + visible * ROW_HEIGHT + 3;
        boolean hoverAdd = isInside(mouseX, mouseY, x + 3, footerY, width - 6, 18);
        g.fill(x + 3, footerY, x + width - 3, footerY + 18, hoverAdd ? pal.headerBg() : 0xFF1A283D);
        g.renderOutline(x + 3, footerY, width - 6, 18, pal.frameBorderLight());
        g.drawCenteredString(font, "+ New PC Channel (Up to 50 Pages)", x + width / 2, footerY + 5, 0xFFFFFFFF);
    }

    private void renderChannelModal(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
        g.fill(0, 0, screenW, screenH, 0x88000000);
        int mw = 236;
        int mh = 182;
        int mx = (screenW - mw) / 2;
        int my = (screenH - mh) / 2;

        int previewRgb = parseHex(inputHex, 0x2B84C8);
        ThemePalette pal = ThemePalette.fromRgb(previewRgb);

        g.fill(mx, my, mx + mw, my + mh, pal.frameInner());
        g.renderOutline(mx, my, mw, mh, pal.frameBorderLight());
        g.renderOutline(mx - 1, my - 1, mw + 2, mh + 2, pal.frameBorderDark());

        // Header
        g.fill(mx + 1, my + 1, mx + mw - 1, my + 18, pal.headerBg());
        String headerTitle = editingExisting ? "Edit Channel Theme & Settings" : "Create New PC Channel";
        g.drawCenteredString(font, headerTitle, mx + mw / 2, my + 5, pal.textPrimary());

        // Field 0: Channel Name
        g.drawString(font, "Channel Name:", mx + 10, my + 24, 0xFFDCEBFF, false);
        drawTextField(g, font, mx + 10, my + 34, mw - 20, 16, inputName, focusedField == 0, pal);

        // Preset Color Swatches (10 colors)
        g.drawString(font, "Channel & UI Theme Color:", mx + 10, my + 55, 0xFFDCEBFF, false);
        for (int i = 0; i < ThemePalette.PRESET_SWATCHES.length; i++) {
            int sx = mx + 10 + i * 21;
            int sy = my + 66;
            int sw = ThemePalette.PRESET_SWATCHES[i];
            g.fill(sx, sy, sx + 17, sy + 15, 0xFF000000 | sw);
            boolean selected = !inputVanillaTheme && (sw == previewRgb);
            g.renderOutline(sx, sy, 17, 15, selected ? 0xFFFFFFFF : 0xFF101820);
        }

        // Field 1: Custom Hex + Field 2: Pages (1-50)
        g.drawString(font, "Hex (#RRGGBB):", mx + 10, my + 87, 0xFFDCEBFF, false);
        drawTextField(g, font, mx + 10, my + 97, 98, 16, "#" + inputHex, focusedField == 1, pal);

        boolean isMain = PCChannelData.MAIN_CHANNEL_ID.equals(editingChannelId);
        g.drawString(font, isMain ? "Pages (Native):" : "Pages (1-50):", mx + 118, my + 87, 0xFFDCEBFF, false);
        drawTextField(g, font, mx + 118, my + 97, 108, 16, isMain ? "Cobblemon" : inputBoxes, focusedField == 2 && !isMain, pal);

        // Vanilla / Resource Pack Theme Checkbox
        int cbX = mx + 10;
        int cbY = my + 121;
        g.fill(cbX, cbY, cbX + 12, cbY + 12, 0xFF0E1520);
        g.renderOutline(cbX, cbY, 12, 12, pal.frameBorderLight());
        if (inputVanillaTheme) {
            g.fill(cbX + 3, cbY + 3, cbX + 9, cbY + 9, 0xFF55E6A5);
        }
        g.drawString(font, "Use Vanilla / Resource Pack Textures", cbX + 17, cbY + 2, 0xFFE6F0FF, false);

        // Save & Cancel buttons
        int btnY = my + mh - 28;
        boolean hoverSave = isInside(mouseX, mouseY, mx + 24, btnY, 88, 18);
        boolean hoverCancel = isInside(mouseX, mouseY, mx + mw - 112, btnY, 88, 18);

        g.fill(mx + 24, btnY, mx + 112, btnY + 18, hoverSave ? pal.slotHover() : pal.headerBg());
        g.renderOutline(mx + 24, btnY, 88, 18, pal.frameBorderLight());
        g.drawCenteredString(font, "Save Channel", mx + 68, btnY + 5, 0xFFFFFFFF);

        g.fill(mx + mw - 112, btnY, mx + mw - 24, btnY + 18, hoverCancel ? 0xFF6B2832 : 0xFF3A1F26);
        g.renderOutline(mx + mw - 112, btnY, 88, 18, 0xFFE07A85);
        g.drawCenteredString(font, "Cancel", mx + mw - 68, btnY + 5, 0xFFFFFFFF);
    }

    private void renderMovePicker(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH, ThemePalette pal) {
        g.fill(0, 0, screenW, screenH, 0x77000000);
        List<PCChannelData.ChannelSummary> destinations = ACFClientState.getChannels().stream()
                .filter(c -> !c.id().equals(moveSourceChannelId))
                .toList();

        int pw = 210;
        int visible = Math.min(6, Math.max(1, destinations.size()));
        int ph = 46 + visible * ROW_HEIGHT;
        int px = (screenW - pw) / 2;
        int py = (screenH - ph) / 2;

        g.fill(px, py, px + pw, py + ph, 0xF5101824);
        g.renderOutline(px, py, pw, ph, pal.frameBorderLight());
        g.fill(px + 1, py + 1, px + pw - 1, py + 18, pal.headerBg());
        g.drawCenteredString(font, "Move Pokémon to Channel...", px + pw / 2, py + 5, 0xFFFFFFFF);

        if (destinations.isEmpty()) {
            g.drawCenteredString(font, "Create another channel first!", px + pw / 2, py + 26, 0xFFFFC080);
        } else {
            int maxScroll = Math.max(0, destinations.size() - 6);
            movePickerScroll = Math.max(0, Math.min(maxScroll, movePickerScroll));
            for (int i = 0; i < visible && (i + movePickerScroll) < destinations.size(); i++) {
                PCChannelData.ChannelSummary dest = destinations.get(i + movePickerScroll);
                int ry = py + 21 + i * ROW_HEIGHT;
                boolean hover = isInside(mouseX, mouseY, px + 5, ry, pw - 10, ROW_HEIGHT - 2);
                g.fill(px + 5, ry, px + pw - 5, ry + ROW_HEIGHT - 2, hover ? 0xDD274060 : 0xAA172335);
                g.fill(px + 9, ry + 5, px + 18, ry + 14, 0xFF000000 | dest.colorRgb());
                g.renderOutline(px + 9, ry + 5, 9, 9, 0xFFFFFFFF);
                String text = trimToWidth(font, dest.name() + " (" + dest.usedSlots() + "/" + dest.totalSlots() + ")", pw - 32);
                g.drawString(font, text, px + 23, ry + 5, 0xFFFFFFFF, true);
            }
        }

        int cancelY = py + ph - 20;
        boolean hoverClose = isInside(mouseX, mouseY, px + pw / 2 - 36, cancelY, 72, 15);
        g.fill(px + pw / 2 - 36, cancelY, px + pw / 2 + 36, cancelY + 15, hoverClose ? 0xFF6B2832 : 0xFF3A1F26);
        g.renderOutline(px + pw / 2 - 36, cancelY, 72, 15, 0xFFE07A85);
        g.drawCenteredString(font, "Cancel", px + pw / 2, cancelY + 4, 0xFFFFFFFF);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
        if (button != 0) return false;
        int mx = (int) mouseX;
        int my = (int) mouseY;

        if (modalOpen) {
            return handleModalClick(mx, my, screenW, screenH);
        }
        if (movePickerOpen) {
            return handleMovePickerClick(mx, my, screenW, screenH);
        }

        // "+New" button on top bar
        int newBtnX = x + width - 38;
        if (isInside(mx, my, newBtnX, y + 2, 35, BAR_HEIGHT - 4)) {
            openCreateModal();
            return true;
        }

        // Main bar toggles dropdown
        if (isInside(mx, my, x, y, width, BAR_HEIGHT)) {
            expanded = !expanded;
            return true;
        }

        // Expanded dropdown interaction
        if (expanded) {
            List<PCChannelData.ChannelSummary> list = ACFClientState.getChannels();
            int visible = Math.min(MAX_VISIBLE_ROWS, Math.max(1, list.size()));
            int listH = visible * ROW_HEIGHT + 24;
            int listY = y + BAR_HEIGHT + 2;

            if (!isInside(mx, my, x, listY, width, listH)) {
                expanded = false;
                return false;
            }

            // Footer create button
            int footerY = listY + visible * ROW_HEIGHT + 3;
            if (isInside(mx, my, x + 3, footerY, width - 6, 18)) {
                openCreateModal();
                return true;
            }

            // Row buttons or select channel
            for (int i = 0; i < visible && (i + scrollOffset) < list.size(); i++) {
                int idx = i + scrollOffset;
                PCChannelData.ChannelSummary ch = list.get(idx);
                int ry = listY + 2 + i * ROW_HEIGHT;
                if (isInside(mx, my, x + 2, ry, width - 10, ROW_HEIGHT - 1)) {
                    int bx = x + width - 70;
                    if (isInside(mx, my, bx, ry + 3, 13, 13) && idx > 0) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                                "REORDER", ch.id(), "", 0, false, -1));
                        return true;
                    }
                    if (isInside(mx, my, bx + 15, ry + 3, 13, 13) && idx < list.size() - 1) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                                "REORDER", ch.id(), "", 0, false, 1));
                        return true;
                    }
                    if (isInside(mx, my, bx + 30, ry + 3, 13, 13)) {
                        openEditModal(ch);
                        return true;
                    }
                    if (isInside(mx, my, bx + 45, ry + 3, 13, 13) && !ch.mainChannel()) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                                "DELETE", ch.id(), "", 0, false, 0));
                        return true;
                    }
                    // Switch channel
                    expanded = false;
                    onSelectChannel.accept(ch);
                    return true;
                }
            }
            return true;
        }
        return false;
    }

    private boolean handleModalClick(int mx, int my, int screenW, int screenH) {
        int mw = 236;
        int mh = 182;
        int left = (screenW - mw) / 2;
        int top = (screenH - mh) / 2;

        if (!isInside(mx, my, left, top, mw, mh)) {
            modalOpen = false;
            return true;
        }
        // Field focus
        if (isInside(mx, my, left + 10, top + 34, mw - 20, 16)) { focusedField = 0; return true; }
        if (isInside(mx, my, left + 10, top + 97, 98, 16)) { focusedField = 1; return true; }
        if (isInside(mx, my, left + 118, top + 97, 108, 16) && !PCChannelData.MAIN_CHANNEL_ID.equals(editingChannelId)) {
            focusedField = 2;
            return true;
        }

        // Swatch clicks
        for (int i = 0; i < ThemePalette.PRESET_SWATCHES.length; i++) {
            int sx = left + 10 + i * 21;
            int sy = top + 66;
            if (isInside(mx, my, sx, sy, 17, 15)) {
                inputHex = String.format("%06X", ThemePalette.PRESET_SWATCHES[i]);
                inputVanillaTheme = false;
                return true;
            }
        }

        // Vanilla checkbox
        if (isInside(mx, my, left + 10, top + 120, mw - 20, 15)) {
            inputVanillaTheme = !inputVanillaTheme;
            return true;
        }

        int btnY = top + mh - 28;
        if (isInside(mx, my, left + 24, btnY, 88, 18)) {
            submitModal();
            return true;
        }
        if (isInside(mx, my, left + mw - 112, btnY, 88, 18)) {
            modalOpen = false;
            return true;
        }
        return true;
    }

    private void submitModal() {
        int rgb = parseHex(inputHex, 0x2B84C8);
        int boxes = 50;
        try {
            boxes = Math.max(1, Math.min(50, Integer.parseInt(inputBoxes.trim())));
        } catch (Exception ignored) {}

        String cleanName = inputName.isBlank() ? "Custom PC" : inputName.trim();
        if (editingExisting) {
            PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                    "UPDATE", editingChannelId, cleanName, rgb, inputVanillaTheme, boxes
            ));
        } else {
            PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                    "CREATE", "", cleanName, rgb, inputVanillaTheme, boxes
            ));
        }
        modalOpen = false;
    }

    private boolean handleMovePickerClick(int mx, int my, int screenW, int screenH) {
        List<PCChannelData.ChannelSummary> destinations = ACFClientState.getChannels().stream()
                .filter(c -> !c.id().equals(moveSourceChannelId))
                .toList();
        int pw = 210;
        int visible = Math.min(6, Math.max(1, destinations.size()));
        int ph = 46 + visible * ROW_HEIGHT;
        int px = (screenW - pw) / 2;
        int py = (screenH - ph) / 2;

        int cancelY = py + ph - 20;
        if (!isInside(mx, my, px, py, pw, ph) || isInside(mx, my, px + pw / 2 - 36, cancelY, 72, 15)) {
            movePickerOpen = false;
            return true;
        }

        for (int i = 0; i < visible && (i + movePickerScroll) < destinations.size(); i++) {
            int ry = py + 21 + i * ROW_HEIGHT;
            if (isInside(mx, my, px + 5, ry, pw - 10, ROW_HEIGHT - 2)) {
                PCChannelData.ChannelSummary dest = destinations.get(i + movePickerScroll);
                PacketDistributor.sendToServer(new ACFPayloads.C2SMovePokemonToChannelPayload(
                        moveSourceChannelId, moveSourceBox, moveSourceSlot, dest.id()
                ));
                movePickerOpen = false;
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double deltaY) {
        if (movePickerOpen) {
            movePickerScroll = Math.max(0, movePickerScroll - (deltaY > 0 ? 1 : -1));
            return true;
        }
        if (expanded) {
            List<PCChannelData.ChannelSummary> list = ACFClientState.getChannels();
            int maxScroll = Math.max(0, list.size() - MAX_VISIBLE_ROWS);
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (deltaY > 0 ? 1 : -1)));
            return true;
        }
        return modalOpen;
    }

    public boolean keyPressed(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && isOverlayActive()) {
            closeAllPopups();
            return true;
        }
        if (!modalOpen) return false;
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            submitModal();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            focusedField = (focusedField + 1) % 3;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (focusedField == 0 && !inputName.isEmpty()) inputName = inputName.substring(0, inputName.length() - 1);
            else if (focusedField == 1 && !inputHex.isEmpty()) inputHex = inputHex.substring(0, inputHex.length() - 1);
            else if (focusedField == 2 && !inputBoxes.isEmpty()) inputBoxes = inputBoxes.substring(0, inputBoxes.length() - 1);
            return true;
        }
        return true;
    }

    public boolean charTyped(char ch) {
        if (!modalOpen) return false;
        if (focusedField == 0) {
            if (inputName.length() < 26 && ch >= 32 && ch < 127) inputName += ch;
        } else if (focusedField == 1) {
            char up = Character.toUpperCase(ch);
            if (inputHex.length() < 6 && ((up >= '0' && up <= '9') || (up >= 'A' && up <= 'F'))) {
                inputHex += up;
                inputVanillaTheme = false;
            }
        } else if (focusedField == 2) {
            if (inputBoxes.length() < 2 && Character.isDigit(ch)) {
                inputBoxes += ch;
            }
        }
        return true;
    }

    private void drawTextField(GuiGraphics g, Font font, int fx, int fy, int fw, int fh, String text, boolean focused, ThemePalette pal) {
        g.fill(fx, fy, fx + fw, fy + fh, 0xFF0B111C);
        g.renderOutline(fx, fy, fw, fh, focused ? 0xFFFFFFFF : pal.frameBorderLight());
        String shown = focused ? (text + "_") : text;
        g.drawString(font, trimToWidth(font, shown, fw - 8), fx + 4, fy + 4, 0xFFFFFFFF, false);
    }

    private void drawMiniBtn(GuiGraphics g, Font font, int bx, int by, int bw, int bh, String label, int mx, int my, boolean enabled) {
        boolean hover = enabled && isInside(mx, my, bx, by, bw, bh);
        int bg = !enabled ? 0x55181F29 : (hover ? 0xFF395B82 : 0xFF1F2D42);
        g.fill(bx, by, bx + bw, by + bh, bg);
        g.renderOutline(bx, by, bw, bh, enabled ? 0xFF6B8FB5 : 0xFF303A4A);
        g.drawCenteredString(font, label, bx + bw / 2, by + 3, enabled ? 0xFFFFFFFF : 0xFF5A6578);
    }

    private static boolean isInside(int mx, int my, int rx, int ry, int rw, int rh) {
        return mx >= rx && mx <= rx + rw && my >= ry && my <= ry + rh;
    }

    private static int parseHex(String hex, int fallback) {
        try {
            String clean = hex.trim().replace("#", "");
            if (clean.isEmpty()) return fallback;
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String trimToWidth(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String t = text;
        while (t.length() > 1 && font.width(t + "...") > maxWidth) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "...";
    }
}
