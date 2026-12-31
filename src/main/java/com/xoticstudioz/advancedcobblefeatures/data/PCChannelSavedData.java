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
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag playerList = new ListTag();
        for (Map.Entry<UUID, PlayerPCProfile> entry : profiles.entrySet()) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("uuid", entry.getKey());
            pTag.putString("lastChannelId", entry.getValue().lastChannelId);
            ListTag chList = new ListTag();
            for (PCChannelData ch : entry.getValue().orderedChannels()) {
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

    public PCChannelData createChannel(UUID playerId, String name, int colorRgb, boolean useVanillaTheme, int maxBoxes) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        p.ensureMain();
        if (p.channels.size() >= ACFConfig.COMMON.maxChannelsPerPlayer.get() + 1) {
            return null;
        }
        int clampedBoxes = Math.max(1, Math.min(ACFConfig.COMMON.maxBoxesPerChannel.get(), maxBoxes));
        String cleanName = (name == null || name.isBlank()) ? ("Channel " + p.channels.size()) : name.trim();
        if (cleanName.length() > 28) cleanName = cleanName.substring(0, 28);

        String id = "ch_" + UUID.randomUUID().toString().substring(0, 8);
        int order = p.channels.size();
        PCChannelData ch = new PCChannelData(id, cleanName, colorRgb, useVanillaTheme, clampedBoxes, 0, order, false);
        p.channels.put(id, ch);
        setDirty();
        return ch;
    }

    public boolean updateChannel(UUID playerId, String channelId, String name, int colorRgb, boolean useVanillaTheme, int maxBoxes) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        PCChannelData ch = p.channels.get(channelId);
        if (ch == null) return false;
        if (name != null && !name.isBlank()) {
            String trimmed = name.trim();
            ch.setName(trimmed.length() > 28 ? trimmed.substring(0, 28) : trimmed);
        }
        ch.setColorRgb(colorRgb);
        ch.setUseVanillaTheme(useVanillaTheme);
        if (!ch.isMainChannel()) {
            int limit = Math.max(1, Math.min(ACFConfig.COMMON.maxBoxesPerChannel.get(), maxBoxes));
            // Do not shrink below highest occupied box
            int highestOccupiedBox = 0;
            for (int key : ch.getStoredPokemon().keySet()) {
                highestOccupiedBox = Math.max(highestOccupiedBox, key / PCChannelData.SLOTS_PER_BOX);
            }
            ch.setMaxBoxes(Math.max(limit, highestOccupiedBox + 1));
        }
        setDirty();
        return true;
    }

    public String deleteChannel(UUID playerId, String channelId) {
        PlayerPCProfile p = getOrCreateProfile(playerId);
        PCChannelData ch = p.channels.get(channelId);
        if (ch == null) return "Channel not found.";
        if (ch.isMainChannel()) return "Main PC cannot be deleted.";
        if (ch.getPokemonCount() > 0) return "Empty this channel (" + ch.getPokemonCount() + " Pokémon) before deleting.";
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

    public List<PCChannelData.ChannelSummary> buildSummaries(ServerPlayer player) {
        List<PCChannelData> ordered = getChannels(player.getUUID());
        List<PCChannelData.ChannelSummary> list = new ArrayList<>(ordered.size());
        for (PCChannelData ch : ordered) {
            int used = ch.isMainChannel() ? CobblemonBridge.getVanillaPCUsedCount(player) : ch.getPokemonCount();
            int boxes = ch.isMainChannel() ? CobblemonBridge.getVanillaPCBoxCount(player) : ch.getMaxBoxes();
            int total = boxes * PCChannelData.SLOTS_PER_BOX;
            list.add(new PCChannelData.ChannelSummary(
                    ch.getId(), ch.getName(), ch.getColorRgb(), ch.isUseVanillaTheme(),
                    boxes, ch.getLastBoxIndex(), ch.getOrderIndex(), ch.isMainChannel(),
                    used, total
            ));
        }
        return list;
    }

    public List<PCChannelData.PokemonSlotView> buildBoxViews(ServerPlayer player, String channelId, int boxIndex) {
        List<PCChannelData.PokemonSlotView> list = new ArrayList<>();
        PCChannelData ch = getChannel(player.getUUID(), channelId);
        if (ch == null || ch.isMainChannel()) return list;
        int safeBox = Math.max(0, Math.min(ch.getMaxBoxes() - 1, boxIndex));
        for (int slot = 0; slot < PCChannelData.SLOTS_PER_BOX; slot++) {
            CompoundTag nbt = ch.getPokemonAt(safeBox, slot);
            if (nbt != null && !nbt.isEmpty()) {
                list.add(CobblemonBridge.toSlotViewFromNbt(slot, nbt, player.registryAccess()));
            }
        }
        return list;
    }

    /**
     * Atomic transfer of a Pokemon between any two channels (Main PC <-> Custom, or Custom <-> Custom).
     * Returns status message string.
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

        // 1. Read source Pokemon
        Object livePokemon;
        CompoundTag serialized;
        if (src.isMainChannel()) {
            livePokemon = CobblemonBridge.getPokemonFromVanillaPC(player, sourceBox, sourceSlot);
            if (livePokemon == null) return "No Pokémon found in selected slot.";
            serialized = CobblemonBridge.savePokemonToNbt(livePokemon, player.registryAccess());
            if (serialized.isEmpty()) return "Could not serialize Pokémon safely.";
        } else {
            serialized = src.getPokemonAt(sourceBox, sourceSlot);
            if (serialized == null || serialized.isEmpty()) return "No Pokémon found in selected slot.";
            livePokemon = CobblemonBridge.loadPokemonFromNbt(serialized, player.registryAccess());
            if (livePokemon == null) return "Could not load Pokémon data safely.";
        }

        // 2. Place in destination atomically
        int placedBox;
        if (dst.isMainChannel()) {
            int[] placed = CobblemonBridge.addPokemonToVanillaPCFirstEmpty(player, livePokemon);
            if (placed == null) return "Channel '" + dst.getName() + "' is full!";
            placedBox = placed[0];
        } else {
            int[] free = dst.findFirstEmptySlot();
            if (free == null) return "Channel '" + dst.getName() + "' is full!";
            dst.setPokemonAt(free[0], free[1], serialized);
            placedBox = free[0];
        }

        // 3. Remove from source ONLY after destination succeeded
        if (src.isMainChannel()) {
            CobblemonBridge.removePokemonFromVanillaPC(player, sourceBox, sourceSlot);
        } else {
            src.setPokemonAt(sourceBox, sourceSlot, null);
        }

        setDirty();
        PCChannelData.PokemonSlotView view = CobblemonBridge.toSlotView(0, livePokemon);
        return "Moved " + view.displayName() + " to '" + dst.getName() + "' (Page " + (placedBox + 1) + ").";
    }

    /** Swap/move two slots inside a custom channel (supports moving across pages too). */
    public boolean swapCustomSlots(UUID playerId, String channelId, int boxA, int slotA, int boxB, int slotB) {
        PCChannelData ch = getChannel(playerId, channelId);
        if (ch == null || ch.isMainChannel()) return false;
        if (boxA < 0 || boxA >= ch.getMaxBoxes() || boxB < 0 || boxB >= ch.getMaxBoxes()) return false;
        if (slotA < 0 || slotA >= 30 || slotB < 0 || slotB >= 30) return false;
        CompoundTag tagA = ch.getPokemonAt(boxA, slotA);
        CompoundTag tagB = ch.getPokemonAt(boxB, slotB);
        ch.setPokemonAt(boxA, slotA, tagB);
        ch.setPokemonAt(boxB, slotB, tagA);
        setDirty();
        return true;
    }

    /** Swap a custom channel slot with one of the player's 6 live party slots safely. */
    public boolean swapCustomSlotWithParty(ServerPlayer player, String channelId, int box, int slot, int partySlot) {
        PCChannelData ch = getChannel(player.getUUID(), channelId);
        if (ch == null || ch.isMainChannel()) return false;
        if (box < 0 || box >= ch.getMaxBoxes() || slot < 0 || slot >= 30 || partySlot < 0 || partySlot >= 6) return false;

        CompoundTag boxNbt = ch.getPokemonAt(box, slot);
        Object partyPoke = CobblemonBridge.getPokemonFromParty(player, partySlot);

        if ((boxNbt == null || boxNbt.isEmpty()) && partyPoke == null) return false;

        // Prevent emptying the player's last party Pokemon if box slot is empty
        if (boxNbt == null || boxNbt.isEmpty()) {
            int partyCount = CobblemonBridge.getPartySummaries(player).size();
            if (partyCount <= 1) return false;
        }

        Object fromBox = (boxNbt != null && !boxNbt.isEmpty())
                ? CobblemonBridge.loadPokemonFromNbt(boxNbt, player.registryAccess())
                : null;
        CompoundTag fromPartyNbt = partyPoke != null
                ? CobblemonBridge.savePokemonToNbt(partyPoke, player.registryAccess())
                : null;

        if (!CobblemonBridge.setPokemonInParty(player, partySlot, fromBox)) {
            return false;
        }
        ch.setPokemonAt(box, slot, fromPartyNbt);
        setDirty();
        return true;
    }

    private void reindexOrder(PlayerPCProfile p) {
        List<PCChannelData> ordered = p.orderedChannels();
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setOrderIndex(i);
        }
    }
}
