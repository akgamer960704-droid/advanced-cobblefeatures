package com.xoticstudioz.advancedcobblefeatures.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;

public class PCChannelData {
    public static final String MAIN_CHANNEL_ID = "main";
    public static final int SLOTS_PER_BOX = 30;
    public static final int MAX_BOXES = 50;

    private String id;
    private String name;
    private int colorRgb;
    private boolean useVanillaTheme;
    private int maxBoxes;
    private int lastBoxIndex;
    private int orderIndex;
    private boolean mainChannel;
    // Key: boxIndex * 30 + slotIndex -> serialized Cobblemon Pokemon CompoundTag
    private final Map<Integer, CompoundTag> storedPokemon = new HashMap<>();

    public PCChannelData(
            String id,
            String name,
            int colorRgb,
            boolean useVanillaTheme,
            int maxBoxes,
            int lastBoxIndex,
            int orderIndex,
            boolean mainChannel
    ) {
        this.id = id;
        this.name = name;
        this.colorRgb = colorRgb & 0xFFFFFF;
        this.useVanillaTheme = useVanillaTheme;
        this.maxBoxes = Math.max(1, Math.min(MAX_BOXES, maxBoxes));
        this.lastBoxIndex = Math.max(0, Math.min(this.maxBoxes - 1, lastBoxIndex));
        this.orderIndex = orderIndex;
        this.mainChannel = mainChannel;
    }

    public static PCChannelData createMain() {
        return new PCChannelData(MAIN_CHANNEL_ID, "Main PC", 0x2B84C8, true, 30, 0, 0, true);
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getColorRgb() { return colorRgb; }
    public void setColorRgb(int colorRgb) { this.colorRgb = colorRgb & 0xFFFFFF; }
    public boolean isUseVanillaTheme() { return useVanillaTheme; }
    public void setUseVanillaTheme(boolean useVanillaTheme) { this.useVanillaTheme = useVanillaTheme; }
    public int getMaxBoxes() { return maxBoxes; }
    public void setMaxBoxes(int maxBoxes) {
        this.maxBoxes = Math.max(1, Math.min(MAX_BOXES, maxBoxes));
        if (this.lastBoxIndex >= this.maxBoxes) {
            this.lastBoxIndex = this.maxBoxes - 1;
        }
    }
    public int getLastBoxIndex() { return lastBoxIndex; }
    public void setLastBoxIndex(int boxIndex) {
        this.lastBoxIndex = Math.max(0, Math.min(this.maxBoxes - 1, boxIndex));
    }
    public int getOrderIndex() { return orderIndex; }
    public void setOrderIndex(int orderIndex) { this.orderIndex = orderIndex; }
    public boolean isMainChannel() { return mainChannel; }

    public Map<Integer, CompoundTag> getStoredPokemon() {
        return storedPokemon;
    }

    public int getPokemonCount() {
        return storedPokemon.size();
    }

    public int getTotalCapacity() {
        return maxBoxes * SLOTS_PER_BOX;
    }

    public static int slotKey(int box, int slot) {
        return box * SLOTS_PER_BOX + slot;
    }

    public CompoundTag getPokemonAt(int box, int slot) {
        return storedPokemon.get(slotKey(box, slot));
    }

    public void setPokemonAt(int box, int slot, CompoundTag tag) {
        int key = slotKey(box, slot);
        if (tag == null || tag.isEmpty()) {
            storedPokemon.remove(key);
        } else {
            storedPokemon.put(key, tag.copy());
        }
    }

    /**
     * Finds the first free slot starting from lastBoxIndex and wrapping through all boxes.
     * Returns int[]{box, slot} or null if full.
     */
    public int[] findFirstEmptySlot() {
        for (int offset = 0; offset < maxBoxes; offset++) {
            int box = (lastBoxIndex + offset) % maxBoxes;
            for (int slot = 0; slot < SLOTS_PER_BOX; slot++) {
                if (!storedPokemon.containsKey(slotKey(box, slot))) {
                    return new int[]{box, slot};
                }
            }
        }
        return null;
    }

    public CompoundTag saveToTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("name", name);
        tag.putInt("colorRgb", colorRgb);
        tag.putBoolean("useVanillaTheme", useVanillaTheme);
        tag.putInt("maxBoxes", maxBoxes);
        tag.putInt("lastBoxIndex", lastBoxIndex);
        tag.putInt("orderIndex", orderIndex);
        tag.putBoolean("mainChannel", mainChannel);

        ListTag list = new ListTag();
        for (Map.Entry<Integer, CompoundTag> entry : storedPokemon.entrySet()) {
            CompoundTag slotTag = new CompoundTag();
            slotTag.putInt("k", entry.getKey());
            slotTag.put("p", entry.getValue().copy());
            list.add(slotTag);
        }
        tag.put("pokemon", list);
        return tag;
    }

    public static PCChannelData loadFromTag(CompoundTag tag) {
        PCChannelData data = new PCChannelData(
                tag.getString("id"),
                tag.getString("name"),
                tag.getInt("colorRgb"),
                tag.getBoolean("useVanillaTheme"),
                Math.max(1, tag.getInt("maxBoxes")),
                tag.getInt("lastBoxIndex"),
                tag.getInt("orderIndex"),
                tag.getBoolean("mainChannel")
        );
        ListTag list = tag.getList("pokemon", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag slotTag = list.getCompound(i);
            int key = slotTag.getInt("k");
            CompoundTag poke = slotTag.getCompound("p");
            if (!poke.isEmpty()) {
                data.storedPokemon.put(key, poke);
            }
        }
        return data;
    }

    /** Lightweight metadata synced to client for channel dropdown & pickers. */
    public record ChannelSummary(
            String id,
            String name,
            int colorRgb,
            boolean useVanillaTheme,
            int maxBoxes,
            int lastBoxIndex,
            int orderIndex,
            boolean mainChannel,
            int usedSlots,
            int totalSlots
    ) {}

    /** Lightweight Pokémon display summary synced for the active box and party. */
    public record PokemonSlotView(
            int slotIndex,
            String speciesId,
            String formName,
            String displayName,
            int level,
            boolean shiny,
            String gender,
            String aspectsCsv,
            int dexNumber
    ) {}
}
