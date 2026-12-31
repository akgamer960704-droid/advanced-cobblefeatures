package com.xoticstudioz.advancedcobblefeatures.data;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * Metadata + serialized native Cobblemon PCStore state for a single PC channel.
 * - Main PC ("main") maps directly to Cobblemon's native player PCStore.
 * - Custom channels each own a real Cobblemon PCStore instance (identified by storeUuid)
 *   holding up to 50 boxes, including native Cobblemon wallpapers, box names, and Pokemon!
 */
public class PCChannelData {
    public static final String MAIN_CHANNEL_ID = "main";
    public static final int SLOTS_PER_BOX = 30;
    public static final int MAX_BOXES = 50;

    private final String id;
    private final UUID storeUuid;
    private String name;
    private int nameColorRgb;
    private int maxBoxes;
    private int lastBoxIndex;
    private int orderIndex;
    private final boolean mainChannel;

    // Raw serialized native Cobblemon PCStore NBT (preserved until/between live PCStore loads)
    private CompoundTag serializedStoreNbt = new CompoundTag();
    // Transient live com.cobblemon.mod.common.api.storage.pc.PCStore reference on server
    private transient Object livePcStore = null;

    public PCChannelData(
            String id,
            UUID storeUuid,
            String name,
            int nameColorRgb,
            int maxBoxes,
            int lastBoxIndex,
            int orderIndex,
            boolean mainChannel
    ) {
        this.id = id;
        this.storeUuid = storeUuid != null ? storeUuid : UUID.randomUUID();
        this.name = name;
        this.nameColorRgb = nameColorRgb & 0xFFFFFF;
        this.maxBoxes = Math.max(1, Math.min(MAX_BOXES, maxBoxes));
        this.lastBoxIndex = Math.max(0, Math.min(this.maxBoxes - 1, lastBoxIndex));
        this.orderIndex = orderIndex;
        this.mainChannel = mainChannel;
    }

    public static PCChannelData createMain() {
        return new PCChannelData(
                MAIN_CHANNEL_ID,
                new UUID(0L, 0L),
                "Main PC",
                0xE6F2FF,
                30,
                0,
                0,
                true
        );
    }

    public String getId() { return id; }
    public UUID getStoreUuid() { return storeUuid; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getNameColorRgb() { return nameColorRgb; }
    public void setNameColorRgb(int nameColorRgb) { this.nameColorRgb = nameColorRgb & 0xFFFFFF; }
    public int getMaxBoxes() { return maxBoxes; }
    public void setMaxBoxes(int maxBoxes) {
        this.maxBoxes = Math.max(1, Math.min(MAX_BOXES, maxBoxes));
        if (this.lastBoxIndex >= this.maxBoxes) {
            this.lastBoxIndex = this.maxBoxes - 1;
        }
    }
    public int getLastBoxIndex() { return lastBoxIndex; }
    public void setLastBoxIndex(int boxIndex) {
        if (mainChannel) {
            this.lastBoxIndex = Math.max(0, boxIndex);
        } else {
            this.lastBoxIndex = Math.max(0, Math.min(this.maxBoxes - 1, boxIndex));
        }
    }
    public int getOrderIndex() { return orderIndex; }
    public void setOrderIndex(int orderIndex) { this.orderIndex = orderIndex; }
    public boolean isMainChannel() { return mainChannel; }

    public Object getLivePcStore() { return livePcStore; }
    public void setLivePcStore(Object livePcStore) { this.livePcStore = livePcStore; }

    public CompoundTag getSerializedStoreNbt() { return serializedStoreNbt; }
    public void setSerializedStoreNbt(CompoundTag nbt) {
        this.serializedStoreNbt = nbt != null ? nbt.copy() : new CompoundTag();
    }

    public CompoundTag saveToTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putUUID("storeUuid", storeUuid);
        tag.putString("name", name);
        tag.putInt("nameColorRgb", nameColorRgb);
        tag.putInt("maxBoxes", maxBoxes);
        tag.putInt("lastBoxIndex", lastBoxIndex);
        tag.putInt("orderIndex", orderIndex);
        tag.putBoolean("mainChannel", mainChannel);
        if (!mainChannel && serializedStoreNbt != null && !serializedStoreNbt.isEmpty()) {
            tag.put("pcStoreNbt", serializedStoreNbt.copy());
        }
        return tag;
    }

    public static PCChannelData loadFromTag(CompoundTag tag) {
        UUID uuid = tag.hasUUID("storeUuid") ? tag.getUUID("storeUuid") : UUID.randomUUID();
        int rgb = tag.contains("nameColorRgb") ? tag.getInt("nameColorRgb") : tag.getInt("colorRgb");
        PCChannelData data = new PCChannelData(
                tag.getString("id"),
                uuid,
                tag.getString("name"),
                rgb == 0 ? 0xE6F2FF : rgb,
                Math.max(1, tag.getInt("maxBoxes")),
                tag.getInt("lastBoxIndex"),
                tag.getInt("orderIndex"),
                tag.getBoolean("mainChannel")
        );
        if (tag.contains("pcStoreNbt")) {
            data.setSerializedStoreNbt(tag.getCompound("pcStoreNbt"));
        }
        return data;
    }

    /** Lightweight channel summary synced to the client for the native PCGUI dropdown bar. */
    public record ChannelSummary(
            String id,
            String storeUuidStr,
            String name,
            int nameColorRgb,
            int maxBoxes,
            int lastBoxIndex,
            int orderIndex,
            boolean mainChannel,
            int usedSlots,
            int totalSlots
    ) {}
}
