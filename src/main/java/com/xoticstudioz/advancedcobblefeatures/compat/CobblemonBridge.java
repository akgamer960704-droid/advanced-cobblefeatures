package com.xoticstudioz.advancedcobblefeatures.compat;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * 100% server-safe runtime bridge to Cobblemon 1.8.4+ (and future 1.8/1.9 updates).
 * Creates, persists, resizes, links, and opens REAL Cobblemon PCStore instances so every
 * PC Channel uses Cobblemon's 100% native PCGUI, wallpapers, Box List, Filter bar, and addons.
 */
public final class CobblemonBridge {
    private static boolean loggedErrorOnce = false;

    public record OwnedFormKey(ResourceLocation speciesId, String formName) {
        public String normalizedKey() {
            String f = (formName == null || formName.isBlank()) ? "normal" : formName.toLowerCase(Locale.ROOT);
            return speciesId.toString() + "#" + f;
        }
    }

    // ---------------------------------------------------------
    // Real Cobblemon PCStore Lifecycle (Create, Resize, Save, Load, Link, Open!)
    // ---------------------------------------------------------
    public static Object createNativePCStore(UUID storeUuid, int boxCount) {
        try {
            Class<?> pcStoreCls = Class.forName("com.cobblemon.mod.common.api.storage.pc.PCStore");
            Object store = null;

            // Try PCStore(UUID) first (standard Cobblemon constructor)
            for (Constructor<?> c : pcStoreCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 1 && pts[0] == UUID.class) {
                    store = c.newInstance(storeUuid);
                    break;
                }
            }
            // Fallback: PCStore(UUID, int) or PCStore(UUID, boolean)
            if (store == null) {
                for (Constructor<?> c : pcStoreCls.getConstructors()) {
                    Class<?>[] pts = c.getParameterTypes();
                    if (pts.length == 2 && pts[0] == UUID.class) {
                        if (pts[1] == int.class) {
                            store = c.newInstance(storeUuid, boxCount);
                            break;
                        } else if (pts[1] == boolean.class) {
                            store = c.newInstance(storeUuid, false);
                            break;
                        }
                    }
                }
            }

            if (store != null) {
                invokeNoArg(store, "initialize");
                resizePCStore(store, boxCount);
            }
            return store;
        } catch (Throwable t) {
            logOnce("Failed creating native PCStore", t);
            return null;
        }
    }

    public static void resizePCStore(Object pcStore, int targetBoxes) {
        if (pcStore == null || targetBoxes < 1) return;
        try {
            // Try PCStore.resize(newSize, ...)
            for (Method m : pcStore.getClass().getMethods()) {
                if (m.getName().equals("resize")) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 1 && pts[0] == int.class) {
                        m.invoke(pcStore, targetBoxes);
                        return;
                    } else if (pts.length == 2 && pts[0] == int.class && pts[1] == boolean.class) {
                        m.invoke(pcStore, targetBoxes, false);
                        return;
                    }
                }
            }
            // Fallback: manipulate boxes list directly with PCBox(pcStore)
            Object boxesObj = invokeNoArg(pcStore, "getBoxes");
            if (boxesObj instanceof List<?> rawList) {
                @SuppressWarnings("unchecked")
                List<Object> boxes = (List<Object>) rawList;
                Class<?> pcBoxCls = Class.forName("com.cobblemon.mod.common.api.storage.pc.PCBox");
                Constructor<?> boxCtor = null;
                for (Constructor<?> c : pcBoxCls.getConstructors()) {
                    if (c.getParameterCount() == 1 && c.getParameterTypes()[0].isAssignableFrom(pcStore.getClass())) {
                        boxCtor = c;
                        break;
                    }
                }
                while (boxes.size() < targetBoxes && boxCtor != null) {
                    boxes.add(boxCtor.newInstance(pcStore));
                }
                // Only trim trailing empty boxes if user lowered page count
                while (boxes.size() > targetBoxes) {
                    Object last = boxes.get(boxes.size() - 1);
                    if (isBoxEmpty(last)) {
                        boxes.remove(boxes.size() - 1);
                    } else {
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed resizing PCStore", t);
        }
    }

    private static boolean isBoxEmpty(Object pcBox) {
        if (pcBox instanceof Iterable<?> it) {
            for (Object p : it) {
                if (p != null) return false;
            }
        }
        return true;
    }

    public static CompoundTag savePCStoreToNbt(Object pcStore, HolderLookup.Provider registries) {
        if (pcStore == null) return new CompoundTag();
        try {
            CompoundTag nbt = new CompoundTag();
            for (Method m : pcStore.getClass().getMethods()) {
                if (m.getName().equals("saveToNBT")) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 2) {
                        if (pts[0] == CompoundTag.class && pts[1].isAssignableFrom(registries.getClass())) {
                            Object res = m.invoke(pcStore, nbt, registries);
                            return (res instanceof CompoundTag ct) ? ct : nbt;
                        } else if (pts[1] == CompoundTag.class && pts[0].isAssignableFrom(registries.getClass())) {
                            Object res = m.invoke(pcStore, registries, nbt);
                            return (res instanceof CompoundTag ct) ? ct : nbt;
                        }
                    } else if (pts.length == 1 && pts[0].isAssignableFrom(registries.getClass())) {
                        Object res = m.invoke(pcStore, registries);
                        if (res instanceof CompoundTag ct) return ct;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed saving PCStore to NBT", t);
        }
        return new CompoundTag();
    }

    public static void loadPCStoreFromNbt(Object pcStore, CompoundTag nbt, HolderLookup.Provider registries) {
        if (pcStore == null || nbt == null || nbt.isEmpty()) return;
        try {
            for (Method m : pcStore.getClass().getMethods()) {
                if (m.getName().equals("loadFromNBT")) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length == 2) {
                        if (pts[0] == CompoundTag.class && pts[1].isAssignableFrom(registries.getClass())) {
                            m.invoke(pcStore, nbt.copy(), registries);
                            return;
                        } else if (pts[1] == CompoundTag.class && pts[0].isAssignableFrom(registries.getClass())) {
                            m.invoke(pcStore, registries, nbt.copy());
                            return;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed loading PCStore from NBT", t);
        }
    }

    /**
     * Links the player to ANY real Cobblemon PCStore (Main PC or a Custom Channel's PCStore),
     * sends all its boxes/Pokemon/wallpapers to the client, and opens Cobblemon's 100% NATIVE PCGUI!
     */
    public static boolean openNativePCStoreForPlayer(ServerPlayer player, Object pcStore, int openBoxIndex) {
        if (player == null || pcStore == null) return false;
        try {
            // 1. Register PCLink so all Cobblemon server PC packets (move/swap/wallpaper/sort/release) target THIS PCStore!
            Class<?> pcLinkCls = Class.forName("com.cobblemon.mod.common.api.storage.pc.link.PCLink");
            Object link = null;
            for (Constructor<?> c : pcLinkCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 2 && pts[0].isAssignableFrom(pcStore.getClass()) && pts[1] == UUID.class) {
                    link = c.newInstance(pcStore, player.getUUID());
                    break;
                }
            }
            if (link != null) {
                Class<?> linkMgrCls = Class.forName("com.cobblemon.mod.common.api.storage.pc.link.PCLinkManager");
                Object linkMgr = linkMgrCls.getField("INSTANCE").get(null);
                Method addLink = findCompatibleMethod(linkMgrCls, "addLink", link.getClass());
                if (addLink != null) {
                    addLink.invoke(linkMgr, link);
                }
            }

            // 2. Sync this PCStore (boxes, Pokemon, box names, built-in wallpapers) to the player's client!
            Method sendTo = findCompatibleMethod(pcStore.getClass(), "sendTo", ServerPlayer.class);
            if (sendTo != null) {
                sendTo.invoke(pcStore, player);
            }

            // 3. Send OpenPCPacket(pcUuid, boxIndex) so Cobblemon opens its real native PCGUI!
            UUID storeUuid = getPCStoreUuid(pcStore);
            int boxCount = getPCStoreBoxCount(pcStore);
            int clampedBox = Math.max(0, Math.min(Math.max(0, boxCount - 1), openBoxIndex));

            Class<?> openPacketCls = Class.forName("com.cobblemon.mod.common.net.messages.client.storage.pc.OpenPCPacket");
            Object pkt = null;
            for (Constructor<?> c : openPacketCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 2 && pts[0] == UUID.class && pts[1] == int.class) {
                    pkt = c.newInstance(storeUuid, clampedBox);
                    break;
                }
            }
            if (pkt == null) {
                for (Constructor<?> c : openPacketCls.getConstructors()) {
                    if (c.getParameterCount() == 1 && c.getParameterTypes()[0] == UUID.class) {
                        pkt = c.newInstance(storeUuid);
                        break;
                    }
                }
            }
            if (pkt != null) {
                Class<?> netCls = Class.forName("com.cobblemon.mod.common.CobblemonNetwork");
                Object netInst = netCls.getField("INSTANCE").get(null);
                for (Method m : netCls.getMethods()) {
                    if (m.getName().equals("sendPacketToPlayer") && m.getParameterCount() == 2) {
                        m.invoke(netInst, player, pkt);
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed opening native PCStore for player", t);
        }
        return false;
    }

    public static UUID getPCStoreUuid(Object pcStore) {
        Object res = invokeNoArg(pcStore, "getUuid");
        return (res instanceof UUID u) ? u : new UUID(0L, 0L);
    }

    public static int getPCStoreUsedCount(Object pcStore) {
        int count = 0;
        if (pcStore instanceof Iterable<?> it) {
            for (Object p : it) {
                if (p != null) count++;
            }
        }
        return count;
    }

    public static int getPCStoreBoxCount(Object pcStore) {
        try {
            Object boxes = invokeNoArg(pcStore, "getBoxes");
            if (boxes instanceof Collection<?> c) return c.size();
        } catch (Throwable ignored) {}
        return 30;
    }

    public static Object getPokemonFromPCStore(Object pcStore, int box, int slot) {
        if (pcStore == null) return null;
        try {
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                Method get = findCompatibleMethod(pcStore.getClass(), "get", pos.getClass());
                if (get != null) return get.invoke(pcStore, pos);
            }
            Object boxes = invokeNoArg(pcStore, "getBoxes");
            if (boxes instanceof List<?> list && box >= 0 && box < list.size()) {
                Object boxObj = list.get(box);
                Method get = findMethod(boxObj.getClass(), "get", 1);
                if (get != null) return get.invoke(boxObj, slot);
            }
        } catch (Throwable t) {
            logOnce("Failed reading slot from PCStore", t);
        }
        return null;
    }

    public static boolean setPokemonInPCStore(Object pcStore, int box, int slot, Object pokemon) {
        if (pcStore == null) return false;
        try {
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                for (Method m : pcStore.getClass().getMethods()) {
                    if (m.getName().equals("set") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0].isAssignableFrom(pos.getClass())) {
                        m.invoke(pcStore, pos, pokemon);
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed setting slot in PCStore", t);
        }
        return false;
    }

    public static boolean removePokemonFromPCStore(Object pcStore, int box, int slot) {
        if (pcStore == null) return false;
        try {
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                Method rem = findCompatibleMethod(pcStore.getClass(), "remove", pos.getClass());
                if (rem != null) {
                    rem.invoke(pcStore, pos);
                    return true;
                }
            }
        } catch (Throwable t) {
            logOnce("Failed removing slot from PCStore", t);
        }
        return false;
    }

    /**
     * Places a Pokemon into the first empty slot of a PCStore, starting from startBox and wrapping around.
     * Returns int[]{box, slot} or null if the store is completely full.
     */
    public static int[] addPokemonToPCStoreFirstEmpty(Object pcStore, Object pokemon, int startBox) {
        if (pcStore == null || pokemon == null) return null;
        int boxCount = getPCStoreBoxCount(pcStore);
        if (boxCount <= 0) return null;
        int safeStart = Math.max(0, Math.min(boxCount - 1, startBox));
        for (int offset = 0; offset < boxCount; offset++) {
            int b = (safeStart + offset) % boxCount;
            for (int s = 0; s < 30; s++) {
                if (getPokemonFromPCStore(pcStore, b, s) == null) {
                    if (setPokemonInPCStore(pcStore, b, s, pokemon)) {
                        return new int[]{b, s};
                    }
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------
    // Cobblemon Native Player Party & Native Main PC
    // ---------------------------------------------------------
    public static Object getCobblemonStorage() {
        try {
            Class<?> cobblemonCls = Class.forName("com.cobblemon.mod.common.Cobblemon");
            Object instance = cobblemonCls.getField("INSTANCE").get(null);
            return invokeNoArg(instance, "getStorage");
        } catch (Throwable t) {
            logOnce("Unable to access Cobblemon.INSTANCE.getStorage()", t);
            return null;
        }
    }

    public static Object getPlayerParty(ServerPlayer player) {
        try {
            Object storage = getCobblemonStorage();
            if (storage == null) return null;
            Method m = findCompatibleMethod(storage.getClass(), "getParty", ServerPlayer.class);
            if (m != null) return m.invoke(storage, player);
            m = findCompatibleMethod(storage.getClass(), "getParty", UUID.class);
            if (m != null) return m.invoke(storage, player.getUUID());
        } catch (Throwable t) {
            logOnce("Failed to get player party", t);
        }
        return null;
    }

    public static Object getPlayerVanillaPC(ServerPlayer player) {
        try {
            Object storage = getCobblemonStorage();
            if (storage == null) return null;
            Method m = findCompatibleMethod(storage.getClass(), "getPC", ServerPlayer.class);
            if (m != null) return m.invoke(storage, player);
            m = findCompatibleMethod(storage.getClass(), "getPC", UUID.class);
            if (m != null) return m.invoke(storage, player.getUUID());
        } catch (Throwable t) {
            logOnce("Failed to get player PCStore", t);
        }
        return null;
    }

    public static Object getPokemonFromParty(ServerPlayer player, int slot) {
        try {
            Object party = getPlayerParty(player);
            if (party == null) return null;
            Method get = findMethod(party.getClass(), "get", 1);
            if (get != null) return get.invoke(party, slot);
        } catch (Throwable ignored) {}
        return null;
    }

    public static String getPokemonDisplayName(Object pokemon) {
        if (pokemon == null) return "Pokémon";
        try {
            Object dispComp = invokeNoArg(pokemon, "getDisplayName");
            if (dispComp != null) {
                Object str = invokeNoArg(dispComp, "getString");
                if (str != null && !str.toString().isBlank()) return str.toString();
            }
            Object species = invokeNoArg(pokemon, "getSpecies");
            ResourceLocation id = getResourceLocation(species, "getResourceIdentifier");
            if (id != null) return formatPrettyName(id.getPath());
        } catch (Throwable ignored) {}
        return "Pokémon";
    }

    public static CompoundTag savePokemonToNbt(Object pokemon, RegistryAccess registryAccess) {
        if (pokemon == null) return new CompoundTag();
        try {
            for (Method m : pokemon.getClass().getMethods()) {
                if (m.getName().equals("saveToNBT")) {
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 2 && params[0].isAssignableFrom(registryAccess.getClass())) {
                        Object res = m.invoke(pokemon, registryAccess, new CompoundTag());
                        if (res instanceof CompoundTag ct) return ct;
                    } else if (params.length == 1 && params[0].isAssignableFrom(registryAccess.getClass())) {
                        Object res = m.invoke(pokemon, registryAccess);
                        if (res instanceof CompoundTag ct) return ct;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed saving Pokemon to NBT", t);
        }
        return new CompoundTag();
    }

    public static Object loadPokemonFromNbt(CompoundTag tag, RegistryAccess registryAccess) {
        if (tag == null || tag.isEmpty()) return null;
        try {
            Class<?> pokemonCls = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
            Object companion = null;
            try {
                companion = pokemonCls.getField("Companion").get(null);
            } catch (NoSuchFieldException ignored) {}

            if (companion != null) {
                for (Method m : companion.getClass().getMethods()) {
                    if (m.getName().equals("loadFromNBT") && m.getParameterCount() == 2) {
                        return m.invoke(companion, registryAccess, tag.copy());
                    }
                }
            }
            Object blank = pokemonCls.getDeclaredConstructor().newInstance();
            for (Method m : pokemonCls.getMethods()) {
                if (m.getName().equals("loadFromNBT") && m.getParameterCount() == 2) {
                    return m.invoke(blank, registryAccess, tag.copy());
                }
            }
        } catch (Throwable t) {
            logOnce("Failed loading Pokemon from NBT", t);
        }
        return null;
    }

    public static OwnedFormKey extractOwnedKeyFromPokemon(Object pokemon) {
        if (pokemon == null) return null;
        try {
            Object species = invokeNoArg(pokemon, "getSpecies");
            ResourceLocation id = getResourceLocation(species, "getResourceIdentifier");
            if (id == null) return null;
            Object form = invokeNoArg(pokemon, "getForm");
            String formName = form != null ? String.valueOf(invokeNoArg(form, "getName")) : "Normal";
            return new OwnedFormKey(id, formName);
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---------------------------------------------------------
    // Server Pokedex Management (Reset & Ownership Sync)
    // ---------------------------------------------------------
    public static Object getServerPokedexManager(ServerPlayer player) {
        try {
            Class<?> cobblemonCls = Class.forName("com.cobblemon.mod.common.Cobblemon");
            Object inst = cobblemonCls.getField("INSTANCE").get(null);
            Object pdm = invokeNoArg(inst, "getPlayerDataManager");
            if (pdm != null) {
                Method m = findCompatibleMethod(pdm.getClass(), "getPokedexData", ServerPlayer.class);
                if (m != null) return m.invoke(pdm, player);
                m = findCompatibleMethod(pdm.getClass(), "getPokedexData", UUID.class);
                if (m != null) return m.invoke(pdm, player.getUUID());
            }
        } catch (Throwable t) {
            logOnce("Failed getting server PokedexManager", t);
        }
        return null;
    }

    public static void clearServerPokedexRecords(ServerPlayer player) {
        try {
            Object dex = getServerPokedexManager(player);
            if (dex == null) return;
            Method clearMethod = findMethod(dex.getClass(), "clearAllKnowledge", 0);
            if (clearMethod != null) {
                clearMethod.invoke(dex);
            } else {
                Object records = invokeNoArg(dex, "getSpeciesRecords");
                if (records instanceof Map<?, ?> map) {
                    map.clear();
                }
            }
            invokeNoArg(dex, "markDirty");
            for (Method m : dex.getClass().getMethods()) {
                if ((m.getName().equals("syncAll") || m.getName().equals("sendUpdate")) && m.getParameterCount() == 1) {
                    try { m.invoke(dex, player); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable t) {
            logOnce("Failed clearing Cobblemon server Pokedex records", t);
        }
    }

    public static void markServerPokedexObtained(ServerPlayer player, Object pokemon) {
        if (pokemon == null) return;
        try {
            Object dex = getServerPokedexManager(player);
            if (dex == null) return;
            Method obtain = findCompatibleMethod(dex.getClass(), "obtain", pokemon.getClass());
            if (obtain != null) {
                obtain.invoke(dex, pokemon);
                return;
            }
            Method catchM = findCompatibleMethod(dex.getClass(), "catch", pokemon.getClass());
            if (catchM != null) {
                catchM.invoke(dex, pokemon);
                return;
            }
            Method catchP = findCompatibleMethod(dex.getClass(), "catchPokemon", pokemon.getClass());
            if (catchP != null) {
                catchP.invoke(dex, pokemon);
            }
        } catch (Throwable t) {
            logOnce("Failed marking server Pokedex obtained", t);
        }
    }

    // ---------------------------------------------------------
    // Reflection Helpers
    // ---------------------------------------------------------
    public static Object createPCPosition(int box, int slot) {
        try {
            Class<?> cls = Class.forName("com.cobblemon.mod.common.api.storage.pc.PCPosition");
            return cls.getConstructor(int.class, int.class).newInstance(box, slot);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object invokeNoArg(Object target, String methodName) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object getFieldValue(Object target, String fieldName) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(target);
            } catch (Throwable ignored) {}
            cls = cls.getSuperclass();
        }
        return null;
    }

    public static boolean setFieldValue(Object target, String fieldName, Object value) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return true;
            } catch (Throwable ignored) {}
            cls = cls.getSuperclass();
        }
        return false;
    }

    public static Method findMethod(Class<?> cls, String name, int paramCount) {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount) return m;
        }
        return null;
    }

    public static Method findCompatibleMethod(Class<?> cls, String name, Class<?> argType) {
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(argType)) {
                return m;
            }
        }
        return null;
    }

    public static ResourceLocation getResourceLocation(Object obj, String getter) {
        Object res = invokeNoArg(obj, getter);
        return (res instanceof ResourceLocation rl) ? rl : null;
    }

    public static int getIntProperty(Object obj, String getter, int fallback) {
        Object res = invokeNoArg(obj, getter);
        return (res instanceof Number n) ? n.intValue() : fallback;
    }

    public static boolean getBoolProperty(Object obj, String getter, boolean fallback) {
        Object res = invokeNoArg(obj, getter);
        return (res instanceof Boolean b) ? b : fallback;
    }

    public static void collectStrings(Object iterableObj, Set<String> out) {
        if (iterableObj instanceof Iterable<?> it) {
            for (Object o : it) {
                if (o != null) out.add(o.toString());
            }
        }
    }

    public static String formatPrettyName(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String cleaned = raw.contains(":") ? raw.substring(raw.indexOf(':') + 1) : raw;
        String[] parts = cleaned.replace('-', '_').split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static void logOnce(String msg, Throwable t) {
        if (!loggedErrorOnce) {
            loggedErrorOnce = true;
            AdvancedCobbleFeatures.LOGGER.warn("[CobblemonBridge] {}: {}", msg, t.getMessage());
        }
    }

    private CobblemonBridge() {}
}
