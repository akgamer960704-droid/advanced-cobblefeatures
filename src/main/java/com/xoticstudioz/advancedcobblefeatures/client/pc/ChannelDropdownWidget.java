package com.xoticstudioz.advancedcobblefeatures.client.pc;

import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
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
 * Native Cobblemon-styled metallic slate PC Channel dropdown bar docked directly above PCGUI.
 * - Matches Cobblemon's exact gray metallic PC bezel (#555961 / #3B3E45 / #26292E / #9EA4AE).
 * - Only the channel name text and swatch dot use the custom color; Cobblemon's built-in wallpapers
 *   and native PCGUI remain 100% untouched!
 */
public class ChannelDropdownWidget {
    private static final int BAR_HEIGHT = 18;
    private static final int ROW_HEIGHT = 19;
    private static final int MAX_VISIBLE_ROWS = 6;

    // Exact Cobblemon PC metallic slate palette (sampled from native PCGUI)
    private static final int COL_OUTER_DARK = 0xFF1C1E22;
    private static final int COL_BEVEL_LIGHT = 0xFF9EA3AC;
    private static final int COL_BAR_MID = 0xFF4F535B;
    private static final int COL_BAR_HOVER = 0xFF60656F;
    private static final int COL_PANEL_BG = 0xF52A2D33;
    private static final int COL_ROW_BG = 0xE6343840;
    private static final int COL_ROW_ACTIVE = 0xF0444954;
    private static final int COL_ROW_HOVER = 0xF04E5461;
    private static final int COL_INPUT_BG = 0xFF1E2025;

    public static final int[] NAME_COLOR_SWATCHES = {
            0xE6F2FF, // Crisp White-Blue
            0xFF6B78, // Crimson Rose
            0x5AE08E, // Emerald Mint
            0xC084FC, // Royal Violet
            0xFFD15C, // Legendary Gold
            0xFF8EC7, // Mythical Pink
            0x4EE8E8, // Cyber Cyan
            0xFFA057, // Ember Orange
            0x8CE660, // Viridian Lime
            0x78B4FF  // Sky Cobalt
    };

    private int x, y, width;
    private boolean expanded = false;
    private int scrollOffset = 0;

    // Inline Create/Edit Modal state
    private boolean modalOpen = false;
    private boolean editingExisting = false;
    private String editingChannelId = "";
    private String inputName = "";
    private String inputHex = "FFD15C";
    private String inputBoxes = "50";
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
        this.inputName = "Legendaries";
        this.inputHex = "FFD15C";
        this.inputBoxes = "50";
        this.focusedField = 0;
    }

    public void openEditModal(PCChannelData.ChannelSummary ch) {
        this.expanded = false;
        this.movePickerOpen = false;
        this.modalOpen = true;
        this.editingExisting = true;
        this.editingChannelId = ch.id();
        this.inputName = ch.name();
        this.inputHex = String.format("%06X", ch.nameColorRgb());
        this.inputBoxes = String.valueOf(ch.maxBoxes());
        this.focusedField = 0;
    }

    public void render(GuiGraphics g, int mouseX, int mouseY, int screenW, int screenH) {
        Font font = Minecraft.getInstance().font;
        PCChannelData.ChannelSummary active = ACFClientState.getActiveChannel();
        int nameColor = 0xFF000000 | (active != null ? active.nameColorRgb() : 0xE6F2FF);

        g.pose().pushPose();
        g.pose().translate(0, 0, 350);

        // Sleek Cobblemon Metallic Header Bar
        boolean hoverBar = isInside(mouseX, mouseY, x, y, width - 34, BAR_HEIGHT);
        drawCobbleBevel(g, x, y, width, BAR_HEIGHT, hoverBar ? COL_BAR_HOVER : COL_BAR_MID);

        // Small Color Swatch Square
        g.fill(x + 5, y + 5, x + 13, y + 13, nameColor);
        g.renderOutline(x + 5, y + 5, 8, 8, COL_OUTER_DARK);

        // Channel Name (in its custom color!) + muted slot count
        String title = active != null ? active.name() : "Main PC";
        String countText = active != null ? (" [" + active.usedSlots() + "/" + active.totalSlots() + "]") : "";
        int maxNameW = Math.max(40, width - 76 - font.width(countText));
        String trimmedName = trimToWidth(font, title, maxNameW);
        g.drawString(font, trimmedName, x + 17, y + 5, nameColor, true);
        g.drawString(font, countText, x + 17 + font.width(trimmedName), y + 5, 0xFFB8C0CC, false);

        // Dropdown Caret
        g.drawString(font, expanded ? "▲" : "▼", x + width - 45, y + 5, 0xFFDCE2EB, false);

        // Compact "+New" metallic button
        int newBtnX = x + width - 32;
        boolean hoverNew = isInside(mouseX, mouseY, newBtnX, y + 2, 29, BAR_HEIGHT - 4);
        g.fill(newBtnX, y + 2, newBtnX + 29, y + BAR_HEIGHT - 2, hoverNew ? 0xFF6B717D : 0xFF393C44);
        g.renderOutline(newBtnX, y + 2, 29, BAR_HEIGHT - 4, COL_BEVEL_LIGHT);
        g.drawCenteredString(font, "+New", newBtnX + 15, y + 5, 0xFFFFFFFF);

        if (expanded) {
            renderDropdownList(g, font, mouseX, mouseY);
        }
        if (modalOpen) {
            renderChannelModal(g, font, mouseX, mouseY, screenW, screenH);
        }
        if (movePickerOpen) {
            renderMovePicker(g, font, mouseX, mouseY, screenW, screenH);
        }

        // Toast Feedback Banner
        String toast = ACFClientState.getActiveToast();
        if (!toast.isBlank()) {
            int tw = font.width(toast) + 14;
            int tx = (screenW - tw) / 2;
            int ty = Math.max(2, y - 18);
            drawCobbleBevel(g, tx, ty, tw, 14, 0xF025282E);
            g.drawCenteredString(font, toast, tx + tw / 2, ty + 3, 0xFFE6F4FF);
        }

        g.pose().popPose();
    }

    private void renderDropdownList(GuiGraphics g, Font font, int mouseX, int mouseY) {
        List<PCChannelData.ChannelSummary> list = ACFClientState.getChannels();
        int visible = Math.min(MAX_VISIBLE_ROWS, Math.max(1, list.size()));
        int listH = visible * ROW_HEIGHT + 22;
        int listY = y + BAR_HEIGHT + 2;

        drawCobbleBevel(g, x, listY, width, listH, COL_PANEL_BG);

        int maxScroll = Math.max(0, list.size() - MAX_VISIBLE_ROWS);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));

        for (int i = 0; i < visible && (i + scrollOffset) < list.size(); i++) {
            int idx = i + scrollOffset;
            PCChannelData.ChannelSummary ch = list.get(idx);
            int ry = listY + 2 + i * ROW_HEIGHT;
            boolean isActive = ch.id().equals(ACFClientState.getActiveChannelId());
            boolean hovered = isInside(mouseX, mouseY, x + 2, ry, width - 10, ROW_HEIGHT - 1);

            int bg = isActive ? COL_ROW_ACTIVE : (hovered ? COL_ROW_HOVER : COL_ROW_BG);
            g.fill(x + 2, ry, x + width - 9, ry + ROW_HEIGHT - 1, bg);
            if (isActive) {
                g.renderOutline(x + 2, ry, width - 11, ROW_HEIGHT - 1, COL_BEVEL_LIGHT);
            }

            // Custom Color Swatch & Custom Colored Channel Name
            int col = 0xFF000000 | ch.nameColorRgb();
            g.fill(x + 6, ry + 5, x + 14, ry + 13, col);
            g.renderOutline(x + 6, ry + 5, 8, 8, COL_OUTER_DARK);

            String countStr = " (" + ch.usedSlots() + "/" + ch.totalSlots() + ")";
            int maxNameW = Math.max(36, width - 86 - font.width(countStr));
            String trimmedName = trimToWidth(font, ch.name(), maxNameW);
            g.drawString(font, trimmedName, x + 18, ry + 5, col, true);
            g.drawString(font, countStr, x + 18 + font.width(trimmedName), ry + 5, 0xFFA8B0BC, false);

            // Row Action Buttons: Up, Down, Edit, Safe Delete
            int bx = x + width - 68;
            drawMiniBtn(g, font, bx, ry + 3, 13, 12, "↑", mouseX, mouseY, idx > 0);
            drawMiniBtn(g, font, bx + 15, ry + 3, 13, 12, "↓", mouseX, mouseY, idx < list.size() - 1);
            drawMiniBtn(g, font, bx + 30, ry + 3, 13, 12, "✎", mouseX, mouseY, true);
            drawMiniBtn(g, font, bx + 45, ry + 3, 13, 12, "✕", mouseX, mouseY, !ch.mainChannel());
        }

        // Scrollbar
        if (list.size() > MAX_VISIBLE_ROWS) {
            int trackX = x + width - 7;
            int trackY = listY + 2;
            int trackH = visible * ROW_HEIGHT - 2;
            g.fill(trackX, trackY, trackX + 5, trackY + trackH, COL_INPUT_BG);
            int thumbH = Math.max(14, (int) ((double) MAX_VISIBLE_ROWS / list.size() * trackH));
            int thumbY = trackY + (int) ((double) scrollOffset / maxScroll * (trackH - thumbH));
            g.fill(trackX, thumbY, trackX + 5, thumbY + thumbH, COL_BEVEL_LIGHT);
        }

        // Footer "+ Create New Channel" bar
        int footerY = listY + visible * ROW_HEIGHT + 3;
        boolean hoverAdd = isInside(mouseX, mouseY, x + 3, footerY, width - 6, 16);
        g.fill(x + 3, footerY, x + width - 3, footerY + 16, hoverAdd ? COL_BAR_HOVER : COL_BAR_MID);
        g.renderOutline(x + 3, footerY, width - 6, 16, COL_BEVEL_LIGHT);
        g.drawCenteredString(font, "+ Add New PC Channel (Up to 50 Boxes)", x + width / 2, footerY + 4, 0xFFFFFFFF);
    }

    private void renderChannelModal(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
        g.fill(0, 0, screenW, screenH, 0x88000000);
        int mw = 232;
        int mh = 158;
        int mx = (screenW - mw) / 2;
        int my = (screenH - mh) / 2;

        int previewRgb = parseHex(inputHex, 0xFFD15C);
        drawCobbleBevel(g, mx, my, mw, mh, COL_PANEL_BG);

        // Header
        g.fill(mx + 2, my + 2, mx + mw - 2, my + 18, COL_BAR_MID);
        String headerTitle = editingExisting ? "Edit Channel" : "New PC Channel";
        g.drawCenteredString(font, headerTitle, mx + mw / 2, my + 6, 0xFFFFFFFF);

        // Channel Name Field (previewed live in its chosen custom color!)
        g.drawString(font, "Channel Name:", mx + 10, my + 24, 0xFFD0D6E0, false);
        drawTextField(g, font, mx + 10, my + 34, mw - 20, 16, inputName, focusedField == 0, 0xFF000000 | previewRgb);

        // Name Color Swatches
        g.drawString(font, "Channel Name Color:", mx + 10, my + 56, 0xFFD0D6E0, false);
        for (int i = 0; i < NAME_COLOR_SWATCHES.length; i++) {
            int sx = mx + 10 + i * 21;
            int sy = my + 67;
            int sw = NAME_COLOR_SWATCHES[i];
            g.fill(sx, sy, sx + 17, sy + 14, 0xFF000000 | sw);
            g.renderOutline(sx, sy, 17, 14, sw == previewRgb ? 0xFFFFFFFF : COL_OUTER_DARK);
        }

        // Hex + Boxes (1-50)
        g.drawString(font, "Hex Color:", mx + 10, my + 87, 0xFFD0D6E0, false);
        drawTextField(g, font, mx + 10, my + 97, 96, 16, "#" + inputHex, focusedField == 1, 0xFFFFFFFF);

        boolean isMain = PCChannelData.MAIN_CHANNEL_ID.equals(editingChannelId);
        g.drawString(font, isMain ? "Boxes (Native):" : "Boxes (1-50):", mx + 116, my + 87, 0xFFD0D6E0, false);
        drawTextField(g, font, mx + 116, my + 97, 106, 16, isMain ? "Cobblemon" : inputBoxes, focusedField == 2 && !isMain, 0xFFFFFFFF);

        // Save / Cancel Buttons
        int btnY = my + mh - 26;
        boolean hoverSave = isInside(mouseX, mouseY, mx + 22, btnY, 88, 17);
        boolean hoverCancel = isInside(mouseX, mouseY, mx + mw - 110, btnY, 88, 17);

        drawCobbleBevel(g, mx + 22, btnY, 88, 17, hoverSave ? 0xFF426B54 : 0xFF2E4D3C);
        g.drawCenteredString(font, "Save", mx + 66, btnY + 5, 0xFFFFFFFF);

        drawCobbleBevel(g, mx + mw - 110, btnY, 88, 17, hoverCancel ? 0xFF6B383E : 0xFF4D292D);
        g.drawCenteredString(font, "Cancel", mx + mw - 66, btnY + 5, 0xFFFFFFFF);
    }

    private void renderMovePicker(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
        g.fill(0, 0, screenW, screenH, 0x77000000);
        List<PCChannelData.ChannelSummary> destinations = ACFClientState.getChannels().stream()
                .filter(c -> !c.id().equals(moveSourceChannelId))
                .toList();

        int pw = 212;
        int visible = Math.min(6, Math.max(1, destinations.size()));
        int ph = 46 + visible * ROW_HEIGHT;
        int px = (screenW - pw) / 2;
        int py = (screenH - ph) / 2;

        drawCobbleBevel(g, px, py, pw, ph, COL_PANEL_BG);
        g.fill(px + 2, py + 2, px + pw - 2, py + 18, COL_BAR_MID);
        g.drawCenteredString(font, "Move Pokémon to Channel...", px + pw / 2, py + 6, 0xFFFFFFFF);

        if (destinations.isEmpty()) {
            g.drawCenteredString(font, "Create another channel first!", px + pw / 2, py + 26, 0xFFFFD15C);
        } else {
            int maxScroll = Math.max(0, destinations.size() - 6);
            movePickerScroll = Math.max(0, Math.min(maxScroll, movePickerScroll));
            for (int i = 0; i < visible && (i + movePickerScroll) < destinations.size(); i++) {
                PCChannelData.ChannelSummary dest = destinations.get(i + movePickerScroll);
                int ry = py + 21 + i * ROW_HEIGHT;
                boolean hover = isInside(mouseX, mouseY, px + 5, ry, pw - 10, ROW_HEIGHT - 2);
                g.fill(px + 5, ry, px + pw - 5, ry + ROW_HEIGHT - 2, hover ? COL_ROW_HOVER : COL_ROW_BG);
                int col = 0xFF000000 | dest.nameColorRgb();
                g.fill(px + 9, ry + 5, px + 17, ry + 13, col);
                g.renderOutline(px + 9, ry + 5, 8, 8, COL_OUTER_DARK);

                String countStr = " (" + dest.usedSlots() + "/" + dest.totalSlots() + ")";
                String name = trimToWidth(font, dest.name(), pw - 36 - font.width(countStr));
                g.drawString(font, name, px + 21, ry + 5, col, true);
                g.drawString(font, countStr, px + 21 + font.width(name), ry + 5, 0xFFB0B8C4, false);
            }
        }

        int cancelY = py + ph - 20;
        boolean hoverClose = isInside(mouseX, mouseY, px + pw / 2 - 36, cancelY, 72, 15);
        drawCobbleBevel(g, px + pw / 2 - 36, cancelY, 72, 15, hoverClose ? 0xFF6B383E : 0xFF4D292D);
        g.drawCenteredString(font, "Cancel", px + pw / 2, cancelY + 4, 0xFFFFFFFF);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
        if (button != 0) return false;
        int mx = (int) mouseX;
        int my = (int) mouseY;

        if (modalOpen) return handleModalClick(mx, my, screenW, screenH);
        if (movePickerOpen) return handleMovePickerClick(mx, my, screenW, screenH);

        int newBtnX = x + width - 32;
        if (isInside(mx, my, newBtnX, y + 2, 29, BAR_HEIGHT - 4)) {
            openCreateModal();
            return true;
        }
        if (isInside(mx, my, x, y, width, BAR_HEIGHT)) {
            expanded = !expanded;
            return true;
        }

        if (expanded) {
            List<PCChannelData.ChannelSummary> list = ACFClientState.getChannels();
            int visible = Math.min(MAX_VISIBLE_ROWS, Math.max(1, list.size()));
            int listH = visible * ROW_HEIGHT + 22;
            int listY = y + BAR_HEIGHT + 2;

            if (!isInside(mx, my, x, listY, width, listH)) {
                expanded = false;
                return false;
            }

            int footerY = listY + visible * ROW_HEIGHT + 3;
            if (isInside(mx, my, x + 3, footerY, width - 6, 16)) {
                openCreateModal();
                return true;
            }

            for (int i = 0; i < visible && (i + scrollOffset) < list.size(); i++) {
                int idx = i + scrollOffset;
                PCChannelData.ChannelSummary ch = list.get(idx);
                int ry = listY + 2 + i * ROW_HEIGHT;
                if (isInside(mx, my, x + 2, ry, width - 10, ROW_HEIGHT - 1)) {
                    int bx = x + width - 68;
                    if (isInside(mx, my, bx, ry + 3, 13, 12) && idx > 0) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload("REORDER", ch.id(), "", 0, -1));
                        return true;
                    }
                    if (isInside(mx, my, bx + 15, ry + 3, 13, 12) && idx < list.size() - 1) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload("REORDER", ch.id(), "", 0, 1));
                        return true;
                    }
                    if (isInside(mx, my, bx + 30, ry + 3, 13, 12)) {
                        openEditModal(ch);
                        return true;
                    }
                    if (isInside(mx, my, bx + 45, ry + 3, 13, 12) && !ch.mainChannel()) {
                        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload("DELETE", ch.id(), "", 0, 0));
                        return true;
                    }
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
        int mw = 232;
        int mh = 158;
        int left = (screenW - mw) / 2;
        int top = (screenH - mh) / 2;

        if (!isInside(mx, my, left, top, mw, mh)) {
            modalOpen = false;
            return true;
        }
        if (isInside(mx, my, left + 10, top + 34, mw - 20, 16)) { focusedField = 0; return true; }
        if (isInside(mx, my, left + 10, top + 97, 96, 16)) { focusedField = 1; return true; }
        if (isInside(mx, my, left + 116, top + 97, 106, 16) && !PCChannelData.MAIN_CHANNEL_ID.equals(editingChannelId)) {
            focusedField = 2;
            return true;
        }
        for (int i = 0; i < NAME_COLOR_SWATCHES.length; i++) {
            int sx = left + 10 + i * 21;
            int sy = top + 67;
            if (isInside(mx, my, sx, sy, 17, 14)) {
                inputHex = String.format("%06X", NAME_COLOR_SWATCHES[i]);
                return true;
            }
        }
        int btnY = top + mh - 26;
        if (isInside(mx, my, left + 22, btnY, 88, 17)) {
            submitModal();
            return true;
        }
        if (isInside(mx, my, left + mw - 110, btnY, 88, 17)) {
            modalOpen = false;
            return true;
        }
        return true;
    }

    private void submitModal() {
        int rgb = parseHex(inputHex, 0xE6F2FF);
        int boxes = 50;
        try {
            boxes = Math.max(1, Math.min(50, Integer.parseInt(inputBoxes.trim())));
        } catch (Exception ignored) {}
        String cleanName = inputName.isBlank() ? "Custom PC" : inputName.trim();

        if (editingExisting) {
            PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                    "UPDATE", editingChannelId, cleanName, rgb, boxes
            ));
        } else {
            PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                    "CREATE", "", cleanName, rgb, boxes
            ));
        }
        modalOpen = false;
    }

    private boolean handleMovePickerClick(int mx, int my, int screenW, int screenH) {
        List<PCChannelData.ChannelSummary> destinations = ACFClientState.getChannels().stream()
                .filter(c -> !c.id().equals(moveSourceChannelId))
                .toList();
        int pw = 212;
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
            }
        } else if (focusedField == 2) {
            if (inputBoxes.length() < 2 && Character.isDigit(ch)) {
                inputBoxes += ch;
            }
        }
        return true;
    }

    public static void drawCobbleBevel(GuiGraphics g, int x, int y, int w, int h, int fillColor) {
        g.fill(x, y, x + w, y + h, fillColor);
        g.renderOutline(x, y, w, h, COL_BEVEL_LIGHT);
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, COL_OUTER_DARK);
    }

    private void drawTextField(GuiGraphics g, Font font, int fx, int fy, int fw, int fh, String text, boolean focused, int textColor) {
        g.fill(fx, fy, fx + fw, fy + fh, COL_INPUT_BG);
        g.renderOutline(fx, fy, fw, fh, focused ? 0xFFFFFFFF : COL_BEVEL_LIGHT);
        String shown = focused ? (text + "_") : text;
        g.drawString(font, trimToWidth(font, shown, fw - 8), fx + 4, fy + 4, textColor, false);
    }

    private void drawMiniBtn(GuiGraphics g, Font font, int bx, int by, int bw, int bh, String label, int mx, int my, boolean enabled) {
        boolean hover = enabled && isInside(mx, my, bx, by, bw, bh);
        int bg = !enabled ? 0x5522252A : (hover ? 0xFF666D7A : 0xFF3E424B);
        g.fill(bx, by, bx + bw, by + bh, bg);
        g.renderOutline(bx, by, bw, bh, enabled ? COL_BEVEL_LIGHT : 0xFF42464F);
        g.drawCenteredString(font, label, bx + bw / 2, by + 2, enabled ? 0xFFFFFFFF : 0xFF6A707C);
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
