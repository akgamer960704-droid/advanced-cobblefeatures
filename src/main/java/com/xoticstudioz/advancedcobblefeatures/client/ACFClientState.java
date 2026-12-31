package com.xoticstudioz.advancedcobblefeatures.client;

import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;

import java.util.*;

/**
 * Holds synced PC channel state, custom Pokedex bios, admin permission flag, and caught registry.
 * Intentionally references zero client rendering classes so ACFNetwork can safely call it.
 */
public final class ACFClientState {
    private static String lastChannelId = PCChannelData.MAIN_CHANNEL_ID;
    private static String activeChannelId = PCChannelData.MAIN_CHANNEL_ID;
    private static int activeBoxIndex = 0;
    private static List<PCChannelData.ChannelSummary> channels = new ArrayList<>();
    private static List<PCChannelData.PokemonSlotView> activeBoxSlots = new ArrayList<>();
    private static List<PCChannelData.PokemonSlotView> partySlots = new ArrayList<>();

    private static String statusToast = "";
    private static long toastExpireMs = 0L;

    private static boolean canEditBios = false;
    private static final Map<String, String> customBios = new LinkedHashMap<>();

    private static boolean caughtOverrideActive = false;
    private static final Set<String> caughtOverrideKeys = new HashSet<>();

    private static Runnable pcStateListener;
    private static Runnable pokedexStateListener;

    static {
        channels.add(new PCChannelData.ChannelSummary(
                PCChannelData.MAIN_CHANNEL_ID, "Main PC", 0x2B84C8, true, 30, 0, 0, true, 0, 900
        ));
    }

    public static void setPcStateListener(Runnable listener) {
        pcStateListener = listener;
    }

    public static void setPokedexStateListener(Runnable listener) {
        pokedexStateListener = listener;
    }

    public static void applyPCState(ACFPayloads.S2CSyncPCStatePayload payload) {
        lastChannelId = payload.lastChannelId();
        activeChannelId = payload.activeChannelId();
        activeBoxIndex = payload.activeBoxIndex();
        channels = new ArrayList<>(payload.channels());
        activeBoxSlots = new ArrayList<>(payload.activeBoxSlots());
        partySlots = new ArrayList<>(payload.partySlots());
        if (payload.statusToast() != null && !payload.statusToast().isBlank()) {
            showToast(payload.statusToast(), 3800);
        }
        if (pcStateListener != null) {
            pcStateListener.run();
        }
    }

    public static void applyCustomBios(boolean canEdit, Map<String, String> bios) {
        canEditBios = canEdit;
        customBios.clear();
        customBios.putAll(bios);
        if (pokedexStateListener != null) {
            pokedexStateListener.run();
        }
    }

    public static void applyCaughtOverride(boolean active, List<String> keys) {
        caughtOverrideActive = active;
        caughtOverrideKeys.clear();
        for (String k : keys) {
            caughtOverrideKeys.add(k.toLowerCase(Locale.ROOT));
        }
        if (pokedexStateListener != null) {
            pokedexStateListener.run();
        }
    }

    public static void showToast(String message, long durationMs) {
        statusToast = message;
        toastExpireMs = System.currentTimeMillis() + durationMs;
    }

    public static String getActiveToast() {
        if (statusToast == null || statusToast.isBlank()) return "";
        if (System.currentTimeMillis() > toastExpireMs) {
            statusToast = "";
            return "";
        }
        return statusToast;
    }

    public static String getLastChannelId() { return lastChannelId; }
    public static String getActiveChannelId() { return activeChannelId; }
    public static int getActiveBoxIndex() { return activeBoxIndex; }
    public static List<PCChannelData.ChannelSummary> getChannels() { return Collections.unmodifiableList(channels); }
    public static List<PCChannelData.PokemonSlotView> getActiveBoxSlots() { return Collections.unmodifiableList(activeBoxSlots); }
    public static List<PCChannelData.PokemonSlotView> getPartySlots() { return Collections.unmodifiableList(partySlots); }

    public static PCChannelData.ChannelSummary getChannelById(String id) {
        for (PCChannelData.ChannelSummary c : channels) {
            if (c.id().equals(id)) return c;
        }
        return channels.isEmpty() ? null : channels.get(0);
    }

    public static PCChannelData.ChannelSummary getActiveChannel() {
        return getChannelById(activeChannelId);
    }

    public static boolean canEditBios() { return canEditBios; }

    public static String getCustomBio(String entryKey) {
        return customBios.get(entryKey);
    }

    public static boolean isCaughtOverrideActive() { return caughtOverrideActive; }

    public static boolean isKeyInCaughtOverride(String entryKey) {
        return caughtOverrideKeys.contains(entryKey.toLowerCase(Locale.ROOT));
    }

    private ACFClientState() {}
}
