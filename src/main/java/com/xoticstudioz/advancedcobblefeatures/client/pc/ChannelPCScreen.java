package com.xoticstudioz.advancedcobblefeatures.client.pc;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.client.ThemePalette;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Full interactive PC screen for any custom channel (up to 50 pages / 1,500 Pokémon).
 * Follows Cobblemon's PC layout (Left preview, Center 6x5 box grid, Right 6-slot Party bar)
 * and automatically themes the entire interface to the active channel's chosen color.
 */
public class ChannelPCScreen extends Screen {
    private static final ResourceLocation MOVE_ICON = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "textures/gui/move_channel.png"
    );

    private static final int GUI_W = 356;
    private static final int GUI_H = 212;
    private static final int SLOT_SIZE = 28;
    private static final int SLOT_GAP = 3;

    private String channelId;
    private int currentBox = 0;
    private ChannelDropdownWidget dropdown;

    // Selection & Pickup state (supports cross-page moving inside channel & swapping with Party)
    private int selectedSlot = -1;
    private boolean holdingPokemon = false;
    private boolean holdingFromParty = false;
    private int heldSourceBox = 0;
    private int heldSourceSlot = -1;
    private PCChannelData.PokemonSlotView previewPokemon = null;
    private float previewYaw = -30.0f;

    public ChannelPCScreen(String channelId) {
        super(Component.translatable("acf.pc.channels"));
        this.channelId = channelId;
    }

    @Override
    protected void init() {
        super.init();
        PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(channelId);
        if (ch != null) {
            this.currentBox = ch.lastBoxIndex();
        }
        dropdown = new ChannelDropdownWidget(selected -> {
            if (selected.mainChannel()) {
                PCGuiOverlayHandler.switchToMainPC();
            } else {
                this.channelId = selected.id();
                this.currentBox = selected.lastBoxIndex();
                clearSelection();
                PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                        "SWITCH", selected.id(), "", 0, false, 0
                ));
            }
        });
        ACFClientState.setPcStateListener(() -> {
            PCChannelData.ChannelSummary active = ACFClientState.getActiveChannel();
            if (active != null && !active.mainChannel()) {
                this.channelId = active.id();
                this.currentBox = ACFClientState.getActiveBoxIndex();
            }
        });
        layoutDropdown();
    }

    private void layoutDropdown() {
        if (dropdown == null) return;
        int left = (this.width - GUI_W) / 2;
        int top = (this.height - GUI_H) / 2 - 24;
        dropdown.setBounds(left, Math.max(4, top), 248);
    }

    private void clearSelection() {
        selectedSlot = -1;
        holdingPokemon = false;
        holdingFromParty = false;
        heldSourceSlot = -1;
        previewPokemon = null;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xAA070B12);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layoutDropdown();

        PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(channelId);
        int themeRgb = (ch == null || ch.useVanillaTheme()) ? 0x2B84C8 : ch.colorRgb();
        ThemePalette pal = ThemePalette.fromRgb(themeRgb);
        int maxBoxes = ch != null ? ch.maxBoxes() : 50;

        int left = (this.width - GUI_W) / 2;
        int top = (this.height - GUI_H) / 2 + 4;

        // Outer PC Frame
        g.fill(left, top, left + GUI_W, top + GUI_H, pal.frameOuter());
        g.fill(left + 3, top + 3, left + GUI_W - 3, top + GUI_H - 3, pal.frameInner());
        g.renderOutline(left, top, GUI_W, GUI_H, pal.frameBorderLight());
        g.renderOutline(left - 1, top - 1, GUI_W + 2, GUI_H + 2, pal.frameBorderDark());

        // Left Panel: Live 3D Pokemon Preview & Quick Move Button
        int prevX = left + 8;
        int prevY = top + 8;
        int prevW = 92;
        int prevH = GUI_H - 16;
        g.fill(prevX, prevY, prevX + prevW, prevY + prevH, pal.slotBg());
        g.renderOutline(prevX, prevY, prevW, prevH, pal.frameBorderLight());

        g.fill(prevX + 1, prevY + 1, prevX + prevW - 1, prevY + 16, pal.headerBg());
        String pTitle = previewPokemon != null ? trim(previewPokemon.displayName(), prevW - 8) : "Preview";
        g.drawCenteredString(this.font, pTitle, prevX + prevW / 2, prevY + 4, pal.textPrimary());

        if (previewPokemon != null) {
            previewYaw = (previewYaw + partialTick * 0.65f) % 360.0f;
            renderMiniPokemon(g, previewPokemon, prevX + prevW / 2, prevY + 86, 26.0f, partialTick, previewYaw);
            g.drawCenteredString(this.font, "Lv. " + previewPokemon.level(), prevX + prevW / 2, prevY + 104, pal.textSecondary());
            if (previewPokemon.shiny()) {
                g.drawCenteredString(this.font, "★ Shiny", prevX + prevW / 2, prevY + 116, 0xFFFFDF55);
            }
            String formStr = previewPokemon.formName() != null ? previewPokemon.formName() : "Normal";
            g.drawCenteredString(this.font, trim(formStr, prevW - 8), prevX + prevW / 2, prevY + 128, 0xFFB8D4F0);
        } else {
            g.drawCenteredString(this.font, "Click a slot", prevX + prevW / 2, prevY + 62, 0xFF7D92AD);
            g.drawCenteredString(this.font, "Right-Click", prevX + prevW / 2, prevY + 76, 0xFF7D92AD);
            g.drawCenteredString(this.font, "to Move Ch.", prevX + prevW / 2, prevY + 88, 0xFF7D92AD);
        }

        // Quick "Move to Channel..." Button inside preview panel
        int mBtnX = prevX + 5;
        int mBtnY = prevY + prevH - 24;
        int mBtnW = prevW - 10;
        boolean canMove = selectedSlot >= 0 && findBoxSlot(selectedSlot) != null;
        boolean hoverMove = canMove && isInside(mouseX, mouseY, mBtnX, mBtnY, mBtnW, 18);
        g.fill(mBtnX, mBtnY, mBtnX + mBtnW, mBtnY + 18, !canMove ? 0x66151E2A : (hoverMove ? pal.slotHover() : pal.headerBg()));
        g.renderOutline(mBtnX, mBtnY, mBtnW, 18, canMove ? pal.frameBorderLight() : 0xFF334154);
        g.blit(MOVE_ICON, mBtnX + 4, mBtnY + 3, 0, 0, 12, 12, 12, 12);
        g.drawString(this.font, "Move Ch.", mBtnX + 20, mBtnY + 5, canMove ? 0xFFFFFFFF : 0xFF66788E, true);

        // Center Panel: Page Header (< Box X / 50 >) + 6x5 Slot Grid (30 Slots)
        int gridX = left + 106;
        int gridY = top + 8;
        int gridW = 6 * SLOT_SIZE + 5 * SLOT_GAP;

        // Page Nav Header
        g.fill(gridX, gridY, gridX + gridW, gridY + 18, pal.headerBg());
        g.renderOutline(gridX, gridY, gridW, 18, pal.frameBorderLight());
        drawNavBtn(g, gridX + 2, gridY + 2, 18, 14, "<", mouseX, mouseY, pal);
        drawNavBtn(g, gridX + gridW - 20, gridY + 2, 18, 14, ">", mouseX, mouseY, pal);
        String pageTitle = "Page " + (currentBox + 1) + " / " + maxBoxes;
        g.drawCenteredString(this.font, pageTitle, gridX + gridW / 2, gridY + 5, pal.textPrimary());

        // 30 Box Slots (6 cols x 5 rows)
        Map<Integer, PCChannelData.PokemonSlotView> boxMap = buildSlotMap(ACFClientState.getActiveBoxSlots());
        PCChannelData.PokemonSlotView hoveredView = null;

        int slotsTop = gridY + 23;
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 6; col++) {
                int slotIdx = row * 6 + col;
                int sx = gridX + col * (SLOT_SIZE + SLOT_GAP);
                int sy = slotsTop + row * (SLOT_SIZE + SLOT_GAP);
                boolean hovered = isInside(mouseX, mouseY, sx, sy, SLOT_SIZE, SLOT_SIZE);
                boolean selected = (slotIdx == selectedSlot)
                        || (holdingPokemon && !holdingFromParty && heldSourceBox == currentBox && heldSourceSlot == slotIdx);

                int bg = selected ? pal.slotSelected() : (hovered ? pal.slotHover() : pal.slotBg());
                g.fill(sx, sy, sx + SLOT_SIZE, sy + SLOT_SIZE, bg);
                g.renderOutline(sx, sy, SLOT_SIZE, SLOT_SIZE, selected ? 0xFFFFFFFF : pal.frameBorderLight());

                PCChannelData.PokemonSlotView pv = boxMap.get(slotIdx);
                if (pv != null) {
                    renderSlotContent(g, pv, sx, sy, partialTick);
                    if (hovered) hoveredView = pv;
                }
            }
        }

        // Bottom hint strip
        String holdHint = holdingPokemon
                ? "Holding Pokémon — click any slot (even another page or Party) to swap!"
                : "Scroll to flip pages • Left-Click to pick up/swap • Right-Click to Move Channel";
        g.drawCenteredString(this.font, trim(holdHint, gridW + 8), gridX + gridW / 2, top + GUI_H - 13, pal.textSecondary());

        // Right Panel: 6-Slot Live Party Strip
        int partyX = gridX + gridW + 10;
        int partyY = top + 8;
        int partyW = GUI_W - (partyX - left) - 8;
        g.fill(partyX, partyY, partyX + partyW, partyY + 18, pal.headerBg());
        g.renderOutline(partyX, partyY, partyW, 18, pal.frameBorderLight());
        g.drawCenteredString(this.font, "Party", partyX + partyW / 2, partyY + 5, pal.textPrimary());

        Map<Integer, PCChannelData.PokemonSlotView> partyMap = buildSlotMap(ACFClientState.getPartySlots());
        for (int i = 0; i < 6; i++) {
            int sy = partyY + 22 + i * 29;
            int sx = partyX + (partyW - SLOT_SIZE) / 2;
            boolean hovered = isInside(mouseX, mouseY, sx, sy, SLOT_SIZE, SLOT_SIZE);
            boolean selected = holdingPokemon && holdingFromParty && heldSourceSlot == i;
            g.fill(sx, sy, sx + SLOT_SIZE, sy + SLOT_SIZE, selected ? pal.slotSelected() : (hovered ? pal.slotHover() : pal.slotBg()));
            g.renderOutline(sx, sy, SLOT_SIZE, SLOT_SIZE, selected ? 0xFFFFFFFF : pal.frameBorderLight());
            PCChannelData.PokemonSlotView pv = partyMap.get(i);
            if (pv != null) {
                renderSlotContent(g, pv, sx, sy, partialTick);
                if (hovered) hoveredView = pv;
            }
        }

        // Top-right "Move Ch..." bar button matching Main PC layout
        int topMoveX = left + 254;
        int topMoveY = Math.max(4, (this.height - GUI_H) / 2 - 24);
        boolean hoverTopMove = canMove && isInside(mouseX, mouseY, topMoveX, topMoveY, 102, 20);
        g.fill(topMoveX, topMoveY, topMoveX + 102, topMoveY + 20, !canMove ? 0x88182230 : (hoverTopMove ? pal.slotHover() : pal.headerBg()));
        g.renderOutline(topMoveX, topMoveY, 102, 20, pal.frameBorderLight());
        g.blit(MOVE_ICON, topMoveX + 4, topMoveY + 4, 0, 0, 12, 12, 12, 12);
        g.drawString(this.font, "Move Ch...", topMoveX + 20, topMoveY + 6, canMove ? 0xFFFFFFFF : 0xFF8AA0B8, true);

        // Tooltip for hovered slot when dropdown isn't covering it
        if (hoveredView != null && !dropdown.isOverlayActive()) {
            String tip = hoveredView.displayName() + "  Lv." + hoveredView.level()
                    + (hoveredView.shiny() ? " ★" : "")
                    + " (" + hoveredView.formName() + ")";
            g.renderTooltip(this.font, Component.literal(tip), mouseX, mouseY);
        }

        // Top Channel Dropdown + Modals (highest Z-layer)
        dropdown.render(g, mouseX, mouseY, this.width, this.height);
    }

    private void renderSlotContent(GuiGraphics g, PCChannelData.PokemonSlotView pv, int sx, int sy, float partialTick) {
        boolean drew3d = renderMiniPokemon(g, pv, sx + SLOT_SIZE / 2, sy + SLOT_SIZE - 4, 12.0f, partialTick, -35.0f);
        if (!drew3d) {
            String initials = pv.displayName().length() >= 3 ? pv.displayName().substring(0, 3) : pv.displayName();
            g.drawCenteredString(this.font, initials, sx + SLOT_SIZE / 2, sy + 7, 0xFFFFFFFF);
        }
        // Small level tag
        g.pose().pushPose();
        g.pose().translate(sx + 2, sy + SLOT_SIZE - 7, 60);
        g.pose().scale(0.65f, 0.65f, 1.0f);
        g.drawString(this.font, "L" + pv.level(), 0, 0, pv.shiny() ? 0xFFFFE45C : 0xFFD9EEFF, true);
        g.pose().popPose();
    }

    private boolean renderMiniPokemon(GuiGraphics g, PCChannelData.PokemonSlotView pv, int cx, int cy, float scale, float partialTick, float yaw) {
        Object species = CobblemonClientBridge.findSpeciesById(pv.speciesId());
        if (species == null) return false;
        Set<String> aspects = new LinkedHashSet<>();
        if (pv.aspectsCsv() != null && !pv.aspectsCsv().isBlank()) {
            for (String a : pv.aspectsCsv().split(",")) {
                if (!a.isBlank()) aspects.add(a.trim());
            }
        }
        if (pv.shiny()) aspects.add("shiny");
        g.pose().pushPose();
        g.pose().translate(cx, cy, 40);
        boolean ok = CobblemonClientBridge.renderPokemonProfile(species, aspects, g.pose(), scale, partialTick, yaw);
        g.pose().popPose();
        return ok;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dropdown.mouseClicked(mouseX, mouseY, button, this.width, this.height)) {
            return true;
        }

        int mx = (int) mouseX;
        int my = (int) mouseY;
        int left = (this.width - GUI_W) / 2;
        int top = (this.height - GUI_H) / 2 + 4;
        int gridX = left + 106;
        int gridY = top + 8;
        int gridW = 6 * SLOT_SIZE + 5 * SLOT_GAP;

        PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(channelId);
        int maxBoxes = ch != null ? ch.maxBoxes() : 50;

        // Top Move Ch button OR Preview Panel Move Ch button
        int topMoveX = left + 254;
        int topMoveY = Math.max(4, (this.height - GUI_H) / 2 - 24);
        int prevMoveX = left + 13;
        int prevMoveY = top + GUI_H - 32;
        if (button == 0 && (isInside(mx, my, topMoveX, topMoveY, 102, 20) || isInside(mx, my, prevMoveX, prevMoveY, 82, 18))) {
            if (selectedSlot >= 0 && findBoxSlot(selectedSlot) != null) {
                dropdown.openMovePicker(channelId, currentBox, selectedSlot);
            } else {
                ACFClientState.showToast("Select a Pokémon in this channel first!", 2600);
            }
            return true;
        }

        // Page Navigation Arrows (< / >)
        if (button == 0 && isInside(mx, my, gridX + 2, gridY + 2, 18, 14)) {
            changePage((currentBox - 1 + maxBoxes) % maxBoxes);
            return true;
        }
        if (button == 0 && isInside(mx, my, gridX + gridW - 20, gridY + 2, 18, 14)) {
            changePage((currentBox + 1) % maxBoxes);
            return true;
        }

        // 30 Box Slots interaction
        int slotsTop = gridY + 23;
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 6; col++) {
                int slotIdx = row * 6 + col;
                int sx = gridX + col * (SLOT_SIZE + SLOT_GAP);
                int sy = slotsTop + row * (SLOT_SIZE + SLOT_GAP);
                if (isInside(mx, my, sx, sy, SLOT_SIZE, SLOT_SIZE)) {
                    PCChannelData.PokemonSlotView clicked = findBoxSlot(slotIdx);
                    if (button == 1 && clicked != null) {
                        // Quick Right-Click -> Move to Channel picker!
                        selectedSlot = slotIdx;
                        previewPokemon = clicked;
                        dropdown.openMovePicker(channelId, currentBox, slotIdx);
                        return true;
                    }
                    if (button == 0) {
                        handleBoxSlotLeftClick(slotIdx, clicked);
                        return true;
                    }
                }
            }
        }

        // 6 Party Slots interaction
        int partyX = gridX + gridW + 10;
        int partyY = top + 8;
        int partyW = GUI_W - (partyX - left) - 8;
        for (int i = 0; i < 6; i++) {
            int sy = partyY + 22 + i * 29;
            int sx = partyX + (partyW - SLOT_SIZE) / 2;
            if (isInside(mx, my, sx, sy, SLOT_SIZE, SLOT_SIZE) && button == 0) {
                handlePartySlotLeftClick(i);
                return true;
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void handleBoxSlotLeftClick(int slotIdx, PCChannelData.PokemonSlotView clicked) {
        if (!holdingPokemon) {
            selectedSlot = slotIdx;
            previewPokemon = clicked;
            if (clicked != null) {
                holdingPokemon = true;
                holdingFromParty = false;
                heldSourceBox = currentBox;
                heldSourceSlot = slotIdx;
            }
        } else {
            if (holdingFromParty) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SCustomSlotActionPayload(
                        channelId, true, currentBox, slotIdx, 0, heldSourceSlot
                ));
            } else if (heldSourceBox != currentBox || heldSourceSlot != slotIdx) {
                PacketDistributor.sendToServer(new ACFPayloads.C2SCustomSlotActionPayload(
                        channelId, false, heldSourceBox, heldSourceSlot, currentBox, slotIdx
                ));
            }
            selectedSlot = slotIdx;
            holdingPokemon = false;
            holdingFromParty = false;
            heldSourceSlot = -1;
        }
    }

    private void handlePartySlotLeftClick(int partySlot) {
        if (!holdingPokemon) {
            for (PCChannelData.PokemonSlotView pv : ACFClientState.getPartySlots()) {
                if (pv.slotIndex() == partySlot) {
                    previewPokemon = pv;
                    holdingPokemon = true;
                    holdingFromParty = true;
                    heldSourceSlot = partySlot;
                    break;
                }
            }
        } else if (!holdingFromParty) {
            PacketDistributor.sendToServer(new ACFPayloads.C2SCustomSlotActionPayload(
                    channelId, true, heldSourceBox, heldSourceSlot, 0, partySlot
            ));
            holdingPokemon = false;
            holdingFromParty = false;
            heldSourceSlot = -1;
        } else {
            holdingPokemon = false;
            holdingFromParty = false;
            heldSourceSlot = -1;
        }
    }

    private void changePage(int newBox) {
        this.currentBox = newBox;
        this.selectedSlot = -1;
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SET_BOX", channelId, "", 0, false, newBox
        ));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dropdown.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(channelId);
        int maxBoxes = ch != null ? ch.maxBoxes() : 50;
        if (scrollY != 0) {
            int next = (currentBox + (scrollY > 0 ? -1 : 1) + maxBoxes) % maxBoxes;
            changePage(next);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dropdown.keyPressed(keyCode)) return true;
        PCChannelData.ChannelSummary ch = ACFClientState.getChannelById(channelId);
        int maxBoxes = ch != null ? ch.maxBoxes() : 50;
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_A) {
            changePage((currentBox - 1 + maxBoxes) % maxBoxes);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_D) {
            changePage((currentBox + 1) % maxBoxes);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (dropdown.charTyped(codePoint)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new ACFPayloads.C2SChannelActionPayload(
                "SET_BOX", channelId, "", 0, false, currentBox
        ));
        ACFClientState.setPcStateListener(null);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private PCChannelData.PokemonSlotView findBoxSlot(int slotIdx) {
        for (PCChannelData.PokemonSlotView v : ACFClientState.getActiveBoxSlots()) {
            if (v.slotIndex() == slotIdx) return v;
        }
        return null;
    }

    private static Map<Integer, PCChannelData.PokemonSlotView> buildSlotMap(List<PCChannelData.PokemonSlotView> list) {
        Map<Integer, PCChannelData.PokemonSlotView> map = new HashMap<>();
        for (PCChannelData.PokemonSlotView v : list) {
            map.put(v.slotIndex(), v);
        }
        return map;
    }

    private void drawNavBtn(GuiGraphics g, int x, int y, int w, int h, String txt, int mx, int my, ThemePalette pal) {
        boolean hover = isInside(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? pal.slotHover() : pal.frameOuter());
        g.renderOutline(x, y, w, h, pal.frameBorderLight());
        g.drawCenteredString(this.font, txt, x + w / 2, y + 3, 0xFFFFFFFF);
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private String trim(String s, int maxW) {
        if (this.font.width(s) <= maxW) return s;
        String out = s;
        while (out.length() > 1 && this.font.width(out + "..") > maxW) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "..";
    }
}
