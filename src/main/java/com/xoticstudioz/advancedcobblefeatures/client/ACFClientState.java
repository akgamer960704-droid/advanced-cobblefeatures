package com.xoticstudioz.advancedcobblefeatures.client;

import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.network.ACFPayloads;

import java.util.*;

/**
 * Pure data holder for synced PC channels, custom Pokedex bios, admin permission flag, and caught registry.
 */
public final class ACFClientState {
    private static String lastChannelId = PCChannelData.MAIN_CHANNEL_ID;
    private static String activeChannelId = PCChannelData.MAIN_CHANNEL_ID;
    private static List<PCChannelData.ChannelSummary> channels = new ArrayList<>();

    private static String statusToast = "";
    private static long toastExpireMs = 0L;

    private static boolean canEditBios = false;
    private static final Map<String, String> customBios = new LinkedHashMap<>();

    private static boolean caughtOverrideActive = false;
    private static final Set<String> caughtOverrideKeys = new HashSet<>();

    private static Runnable pokedexStateListener;

    static {
        channels.add(new PCChannelData.ChannelSummary(
                PCChannelData.MAIN_CHANNEL_ID, "", "Main PC", 0xE6F2FF, 30, 0, 0, true, 0, 900
        ));
    }

    public static void setPokedexStateListener(Runnable listener) {
        pokedexStateListener = listener;
    }

    public static void applyPCChannels(ACFPayloads.S2CSyncPCChannelsPayload payload) {
        lastChannelId = payload.lastChannelId();
        activeChannelId = payload.activeChannelId();
        channels = new ArrayList<>(payload.channels());
        if (payload.statusToast() != null && !payload.statusToast().isBlank()) {
            showToast(payload.statusToast(), 3600);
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
    public static void setActiveChannelIdLocal(String id) { activeChannelId = id; }
    public static List<PCChannelData.ChannelSummary> getChannels() { return Collections.unmodifiableList(channels); }

    public static PCChannelData.ChannelSummary getChannelById(String id) {
        for (PCChannelData.ChannelSummary c : channels) {
            if (c.id().equals(id)) return c;
        }
        return channels.isEmpty() ? null : channels.get(0);
    }

    public static PCChannelData.ChannelSummary getChannelByStoreUuid(UUID storeUuid) {
        if (storeUuid == null) return getChannelById(activeChannelId);
        String target = storeUuid.toString();
        for (PCChannelData.ChannelSummary c : channels) {
            if (target.equalsIgnoreCase(c.storeUuidStr())) return c;
        }
        return getChannelById(activeChannelId);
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
