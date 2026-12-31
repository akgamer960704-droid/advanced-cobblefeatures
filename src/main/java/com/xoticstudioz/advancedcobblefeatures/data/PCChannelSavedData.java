package com.xoticstudioz.advancedcobblefeatures.data;

import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * Server-authoritative multi-channel PC storage.
 * Every custom channel owns a real Cobblemon PCStore (up to 50 boxes) that is opened directly
 * inside Cobblemon's native PCGUI, automatically preserving built-in wallpapers, box names, and Pokemon.
 */
public class PCChannelSavedData extends SavedData {
    private static final String DATA_NAME = "advancedcobblefeatures_pc_channels";

    private static final class PlayerPCProfile {
        String lastChannelId = PCChannelData.MAIN_CHANNEL_ID;
        final Map<String, PCChannelData> channels = new LinkedHashMap<>();

        void ensureMain() {
            channels.computeIfAbsent(PCChannelData.MAIN_CHANNEL_ID, k -> PCChannelData.createMain());
        }

        List<PCChannelData> orderedChannels() {
            ensureMain();
            List<PCChannelData> list = new ArrayList<>(channels.values());
            list.sort(Comparator.comparingInt(PCChannelData::getOrderIndex));
            return list;
        }
    }

    private final Map<UUID, PlayerPCProfile> profiles = new HashMap<>();
    private boolean hasLoadedLiveStores = false;

    public static PCChannelSavedData create() {
        return new PCChannelSavedData();
    }

    public static PCChannelSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PCChannelSavedData::create, PCChannelSavedData::load),
                DATA_NAME
        );
    }

    public static PCChannelSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        PCChannelSavedData data = new PCChannelSavedData();
        ListTag playerList = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < playerList.size(); i++) {
            CompoundTag pTag = playerList.getCompound(i);
            UUID uuid = pTag.getUUID("uuid");
            PlayerPCProfile profile = new PlayerPCProfile();
            profile.lastChannelId = pTag.getString("lastChannelId");
            if (profile.lastChannelId.isBlank()) profile.lastChannelId = PCChannelData.MAIN_CHANNEL_ID;

            ListTag chList = pTag.getList("channels", Tag.TAG_COMPOUND);
            for (int j = 0; j < chList.size(); j++) {
                PCChannelData ch = PCChannelData.loadFromTag(chList.getCompound(j));
                profile.channels.put(ch.getId(), ch);
            }
            profile.ensureMain();
            data.profiles.put(uuid, profile);
        }
        return data;
    }

    @Override
    public boolean isDirty() {
        // Any live custom PCStore can be modified directly by Cobblemon's native PC packets
        // (moves, swaps, releases, wallpaper changes, box renames), so always flush on world save!
        return super.isDirty() || hasLoadedLiveStores;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag playerList = new ListTag();
        for (Map.Entry<UUID, PlayerPCProfile> entry : profiles.entrySet()) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("uuid", entry.getKey());
            pTag.putString("lastChannelId", entry.getValue().lastChannelId);
            ListTag chList = new ListTag();
            for (PCChannelData ch : entry.getValue().orderedChannels()) {
                if (!ch.isMainChannel() && ch.getLivePcStore() != null) {
                    CompoundTag storeNbt = CobblemonBridge.savePCStoreToNbt(ch.getLivePcStore(), registries);
                    ch.setSerializedStoreNbt(storeNbt);
                }
                chList.add(ch.saveToTag());
            }
            pTag.put("channels", chList);
            playerList.add(pTag);
        }
        tag.put("players", playerList);
        return tag;
    }

    private PlayerPCProfile getOrCreateProfile(UUID playerId) {
        return profiles.computeIfAbsent(playerId, id -> {
            PlayerPCProfile p = new PlayerPCProfile();
            p.ensureMain();
            setDirty();
            return p;
        });
    }

    /**
     * Resolves the real Cobblemon PCStore for a given channel (Main PC or Custom Channel).
     * Lazily hydrates a custom channel's PCStore from NBT the first time it is accessed.
     */
    public Object getOrLoadPCStore(ServerPlayer player, PCChannelData channel) {
        if (channel == null || channel.isMainChannel()) {
            return CobblemonBridge.getPlayerVanillaPC(player);
        }
        Object live = channel.getLivePcStore();
        if (live == null) {
            live = CobblemonBridge.createNativePCStore(channel.getStoreUuid(), channel.getMaxBoxes());
            if (live != null) {
                CompoundTag saved = channel.getSerializedStoreNbt();
                if (saved != null && !saved.isEmpty()) {
                    CobblemonBridge.loadPCStoreFromNbt(live, saved, player.registryAccess());
                }
                CobblemonBridge.resizePCStore(live, channel.getMaxBoxes());
                channel.setLivePcStore(live);
                hasLoadedLiveStores = true;
            }
        }
        return live;
    }

    public String getLastChannelId(UUID playerId) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        if (!p.channels.containsKey(p.lastChannelId)) {
            p.lastChannelId = PCChannelData.MAIN_CHANNEL_ID;
        }
        return p.lastChannelId;
    }

    public List<PCChannelData> getChannels(UUID playerId) {
        return getOrCreateProfile(playerId).orderedChannels();
    }

    public PCChannelData getChannel(UUID playerId, String channelId) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        p.ensureMain();
        return p.channels.getOrDefault(channelId, p.channels.get(PCChannelData.MAIN_CHANNEL_ID));
    }

    public PCChannelData createChannel(ServerPlayer player, String name, int nameColorRgb, int maxBoxes) {
        PlayerPCProfile p = getOrCreateProfile(player.getUUID());
        p.ensureMain();
        if (p.channels.size() >= ACFConfig.COMMON.maxChannelsPerPlayer.get() + 1) {
            return null;
        }
        int clampedBoxes = Math.max(1, Math.min(ACFConfig.COMMON.maxBoxesPerChannel.get(), maxBoxes));
        String cleanName = (name == null || name.isBlank()) ? ("Channel " + p.channels.size()) : name.trim();
        if (cleanName.length() > 28) cleanName = cleanName.substring(0, 28);

        String id = "ch_" + UUID.randomUUID().toString().substring(0, 8);
        int order = p.channels.size();
        PCChannelData ch = new PCChannelData(id, UUID.randomUUID(), cleanName, nameColorRgb, clampedBoxes, 0, order, false);
        p.channels.put(id, ch);
        getOrLoadPCStore(player, ch);
        setDirty();
        return ch;
    }

    public boolean updateChannel(ServerPlayer player, String channelId, String name, int nameColorRgb, int maxBoxes) {
        PlayerPCProfile p = getOrCreateProfile(player.getUUID());
        PCChannelData ch = p.channels.get(channelId);
        if (ch == null) return false;
        if (name != null && !name.isBlank()) {
            String trimmed = name.trim();
            ch.setName(trimmed.length() > 28 ? trimmed.substring(0, 28) : trimmed);
        }
        ch.setNameColorRgb(nameColorRgb);
        if (!ch.isMainChannel()) {
            int limit = Math.max(1, Math.min(ACFConfig.COMMON.maxBoxesPerChannel.get(), maxBoxes));
            Object store = getOrLoadPCStore(player, ch);
            CobblemonBridge.resizePCStore(store, limit);
            int actualBoxes = CobblemonBridge.getPCStoreBoxCount(store);
            ch.setMaxBoxes(Math.max(1, Math.min(PCChannelData.MAX_BOXES, actualBoxes)));
        }
        setDirty();
        return true;
    }

    public String deleteChannel(ServerPlayer player, String channelId) {
        PlayerPCProfile p = getOrCreateProfile(player.getUUID());
        PCChannelData ch = p.channels.get(channelId);
        if (ch == null) return "Channel not found.";
        if (ch.isMainChannel()) return "Main PC cannot be deleted.";
        Object store = getOrLoadPCStore(player, ch);
        int used = CobblemonBridge.getPCStoreUsedCount(store);
        if (used > 0) return "Empty this channel (" + used + " Pokémon) before deleting.";
        p.channels.remove(channelId);
        if (p.lastChannelId.equals(channelId)) {
            p.lastChannelId = PCChannelData.MAIN_CHANNEL_ID;
        }
        reindexOrder(p);
        setDirty();
        return null;
    }

    public void reorderChannel(UUID playerId, String channelId, int delta) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        List<PCChannelData> ordered = p.orderedChannels();
        int idx = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).getId().equals(channelId)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        int target = Math.max(0, Math.min(ordered.size() - 1, idx + delta));
        if (target == idx) return;
        PCChannelData moved = ordered.remove(idx);
        ordered.add(target, moved);
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setOrderIndex(i);
        }
        setDirty();
    }

    public void setLastVisited(UUID playerId, String channelId, int boxIndex) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        PCChannelData ch = p.channels.get(channelId);
        if (ch == null) return;
        p.lastChannelId = channelId;
        if (boxIndex >= 0) {
            ch.setLastBoxIndex(boxIndex);
        }
        setDirty();
    }

    public boolean openChannelNative(ServerPlayer player, String channelId) {
        PCChannelData ch = getChannel(player.getUUID(), channelId);
        if (ch == null) return false;
        Object store = getOrLoadPCStore(player, ch);
        if (store == null) return false;
        setLastVisited(player.getUUID(), ch.getId(), ch.getLastBoxIndex());
        return CobblemonBridge.openNativePCStoreForPlayer(player, store, ch.getLastBoxIndex());
    }

    /**
     * Atomic transfer of a Pokemon between ANY two real Cobblemon PCStores (Main PC <-> Custom, or Custom <-> Custom).
     * Re-syncs the source store to the player so Cobblemon's live PCGUI updates immediately!
     */
    public String movePokemonBetweenChannels(
            ServerPlayer player,
            String sourceChannelId,
            int sourceBox,
            int sourceSlot,
            String destChannelId
    ) {
        if (sourceChannelId.equals(destChannelId)) {
            return "Source and destination channel are the same.";
        }
        PCChannelData src = getChannel(player.getUUID(), sourceChannelId);
        PCChannelData dst = getChannel(player.getUUID(), destChannelId);
        if (src == null || dst == null) return "Invalid channel.";

        Object srcStore = getOrLoadPCStore(player, src);
        Object dstStore = getOrLoadPCStore(player, dst);
        if (srcStore == null || dstStore == null) return "Unable to access PC storage.";

        Object pokemon = CobblemonBridge.getPokemonFromPCStore(srcStore, sourceBox, sourceSlot);
        if (pokemon == null) return "No Pokémon found in selected slot.";

        String pokeName = CobblemonBridge.getPokemonDisplayName(pokemon);
        // Serialize & reload a clean copy for destination so store coordinates never collide
        CompoundTag copyNbt = CobblemonBridge.savePokemonToNbt(pokemon, player.registryAccess());
        Object cleanCopy = CobblemonBridge.loadPokemonFromNbt(copyNbt, player.registryAccess());
        if (cleanCopy == null) return "Could not transfer Pokémon safely.";

        int[] placed = CobblemonBridge.addPokemonToPCStoreFirstEmpty(dstStore, cleanCopy, dst.getLastBoxIndex());
        if (placed == null) {
            return "Channel '" + dst.getName() + "' is full!";
        }

        // Remove from source ONLY after destination succeeded
        CobblemonBridge.removePokemonFromPCStore(srcStore, sourceBox, sourceSlot);
        setDirty();

        return "Moved " + pokeName + " to '" + dst.getName() + "' (Box " + (placed[0] + 1) + ").";
    }

    public List<PCChannelData.ChannelSummary> buildSummaries(ServerPlayer player) {
        List<PCChannelData> ordered = getChannels(player.getUUID());
        List<PCChannelData.ChannelSummary> list = new ArrayList<>(ordered.size());
        for (PCChannelData ch : ordered) {
            Object store = getOrLoadPCStore(player, ch);
            int used = CobblemonBridge.getPCStoreUsedCount(store);
            int boxes = ch.isMainChannel() ? CobblemonBridge.getPCStoreBoxCount(store) : ch.getMaxBoxes();
            int total = boxes * PCChannelData.SLOTS_PER_BOX;
            UUID storeId = store != null ? CobblemonBridge.getPCStoreUuid(store) : ch.getStoreUuid();
            list.add(new PCChannelData.ChannelSummary(
                    ch.getId(), storeId.toString(), ch.getName(), ch.getNameColorRgb(),
                    boxes, ch.getLastBoxIndex(), ch.getOrderIndex(), ch.isMainChannel(),
                    used, total
            ));
        }
        return list;
    }

    private void reindexOrder(PlayerPCProfile p) {
        List<PCChannelData> ordered = p.orderedChannels();
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setOrderIndex(i);
        }
    }
}
