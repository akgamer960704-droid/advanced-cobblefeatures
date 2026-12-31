package com.xoticstudioz.advancedcobblefeatures.data;

import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/**
 * Handles Pokedex reset (without deleting any Pokemon) and full Party + Main PC + Custom Channel PCStore
 * ownership scanning so ONLY currently owned Pokemon display the Pokeball caught badge.
 */
public final class PokedexSyncService {
    public record ScanReport(int totalPokemonScanned, int uniqueFormsMarked) {}

    public static void resetPokedex(ServerPlayer player) {
        CobblemonBridge.clearServerPokedexRecords(player);
        PacketDistributor.sendToPlayer(player, new ACFPayloads.S2CSyncCaughtRegistryPayload(true, List.of()));
    }

    public static ScanReport scanOwnedAndSync(ServerPlayer player) {
        CobblemonBridge.clearServerPokedexRecords(player);

        int scanned = 0;
        Set<String> ownedKeys = new LinkedHashSet<>();

        // 1. Scan Party (hand/team)
        for (int i = 0; i < 6; i++) {
            Object poke = CobblemonBridge.getPokemonFromParty(player, i);
            if (poke != null) {
                scanned++;
                registerOwnedPokemon(player, poke, ownedKeys);
            }
        }

        // 2. Scan Main PC + EVERY Custom PC Channel (all real PCStores!)
        PCChannelSavedData channelData = PCChannelSavedData.get(player.server);
        for (PCChannelData ch : channelData.getChannels(player.getUUID())) {
            Object store = channelData.getOrLoadPCStore(player, ch);
            if (store instanceof Iterable<?> it) {
                for (Object poke : it) {
                    if (poke != null) {
                        scanned++;
                        registerOwnedPokemon(player, poke, ownedKeys);
                    }
                }
            }
        }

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
