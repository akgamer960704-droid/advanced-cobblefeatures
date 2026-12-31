package com.xoticstudioz.advancedcobblefeatures.data;

import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/**
 * Handles Pokedex reset (without deleting any Pokemon) and full Party + Vanilla PC + Custom PC Channel
 * ownership scanning so ONLY currently owned Pokemon show the Pokeball caught badge.
 */
public final class PokedexSyncService {
    public record ScanReport(int totalPokemonScanned, int uniqueFormsMarked) {}

    /**
     * Resets all Seen & Captured records in the player's Pokedex without deleting or altering
     * any Pokemon in their party or PC channels.
     */
    public static void resetPokedex(ServerPlayer player) {
        CobblemonBridge.clearServerPokedexRecords(player);
        // Push authoritative empty caught override to client immediately
        PacketDistributor.sendToPlayer(player, new ACFPayloads.S2CSyncCaughtRegistryPayload(true, List.of()));
    }

    /**
     * Clears caught markers and scans:
     *  1. Player's Party (hand/team)
     *  2. Cobblemon Native Main PC
     *  3. All Advanced CobbleFeatures Custom PC Channels
     * Marks every currently owned species/form with the Pokeball caught icon; anything not owned loses it.
     */
    public static ScanReport scanOwnedAndSync(ServerPlayer player) {
        CobblemonBridge.clearServerPokedexRecords(player);

        int scanned = 0;
        Set<String> ownedKeys = new LinkedHashSet<>();

        // 1. Scan Party (6 slots)
        for (int i = 0; i < 6; i++) {
            Object poke = CobblemonBridge.getPokemonFromParty(player, i);
            if (poke != null) {
                scanned++;
                registerOwnedPokemon(player, poke, ownedKeys);
            }
        }

        // 2. Scan Native Cobblemon Main PC
        Object vanillaPc = CobblemonBridge.getPlayerVanillaPC(player);
        if (vanillaPc instanceof Iterable<?> it) {
            for (Object poke : it) {
                if (poke != null) {
                    scanned++;
                    registerOwnedPokemon(player, poke, ownedKeys);
                }
            }
        }

        // 3. Scan All Custom PC Channels (up to 50 boxes each)
        PCChannelSavedData channelData = PCChannelSavedData.get(player.server);
        for (PCChannelData ch : channelData.getChannels(player.getUUID())) {
            if (ch.isMainChannel()) continue;
            for (CompoundTag nbt : ch.getStoredPokemon().values()) {
                if (nbt == null || nbt.isEmpty()) continue;
                Object poke = CobblemonBridge.loadPokemonFromNbt(nbt, player.registryAccess());
                if (poke != null) {
                    scanned++;
                    registerOwnedPokemon(player, poke, ownedKeys);
                }
            }
        }

        // Push authoritative caught set to client so UI reflects the scan immediately
        PacketDistributor.sendToPlayer(
                player,
                new ACFPayloads.S2CSyncCaughtRegistryPayload(true, new ArrayList<>(ownedKeys))
        );

        return new ScanReport(scanned, ownedKeys.size());
    }

    private static void registerOwnedPokemon(ServerPlayer player, Object pokemon, Set<String> ownedKeys) {
        CobblemonBridge.markServerPokedexObtained(player, pokemon);
        CobblemonBridge.OwnedFormKey key = CobblemonBridge.extractOwnedKeyFromPokemon(pokemon);
        if (key != null) {
            ownedKeys.add(key.normalizedKey());
        }
    }

    private PokedexSyncService() {}
}
