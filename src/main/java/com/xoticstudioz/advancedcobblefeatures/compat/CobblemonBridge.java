package com.xoticstudioz.advancedcobblefeatures.compat;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * 100% server-safe, version-resilient runtime bridge to Cobblemon 1.8.0+ storage, NBT, and Pokedex APIs.
 */
public final class CobblemonBridge {
    private static boolean loggedErrorOnce = false;

    public record OwnedFormKey(ResourceLocation speciesId, String formName) {
        public String normalizedKey() {
            String f = (formName == null || formName.isBlank()) ? "normal" : formName.toLowerCase(Locale.ROOT);
            return speciesId.toString() + "#" + f;
        }
    }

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

    public static int getVanillaPCUsedCount(ServerPlayer player) {
        int count = 0;
        Object pc = getPlayerVanillaPC(player);
        if (pc instanceof Iterable<?> it) {
            for (Object p : it) {
                if (p != null) count++;
            }
        }
        return count;
    }

    public static int getVanillaPCBoxCount(ServerPlayer player) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc != null) {
                Object boxes = invokeNoArg(pc, "getBoxes");
                if (boxes instanceof Collection<?> c) return c.size();
            }
        } catch (Throwable ignored) {}
        return 30;
    }

    public static List<PCChannelData.PokemonSlotView> getPartySummaries(ServerPlayer player) {
        List<PCChannelData.PokemonSlotView> out = new ArrayList<>();
        try {
            Object party = getPlayerParty(player);
            if (party == null) return out;
            Method getMethod = findMethod(party.getClass(), "get", 1);
            for (int i = 0; i < 6; i++) {
                Object poke = getMethod != null ? getMethod.invoke(party, i) : null;
                if (poke != null) {
                    out.add(toSlotView(i, poke));
                }
            }
        } catch (Throwable t) {
            logOnce("Failed reading party summaries", t);
        }
        return out;
    }

    public static Object getPokemonFromVanillaPC(ServerPlayer player, int box, int slot) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc == null) return null;
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                Method get = findCompatibleMethod(pc.getClass(), "get", pos.getClass());
                if (get != null) return get.invoke(pc, pos);
            }
            Object boxes = invokeNoArg(pc, "getBoxes");
            if (boxes instanceof List<?> list && box >= 0 && box < list.size()) {
                Object boxObj = list.get(box);
                Method get = findMethod(boxObj.getClass(), "get", 1);
                if (get != null) return get.invoke(boxObj, slot);
            }
        } catch (Throwable t) {
            logOnce("Failed reading vanilla PC slot", t);
        }
        return null;
    }

    public static boolean setPokemonInVanillaPC(ServerPlayer player, int box, int slot, Object pokemon) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc == null) return false;
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                for (Method m : pc.getClass().getMethods()) {
                    if (m.getName().equals("set") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0].isAssignableFrom(pos.getClass())) {
                        m.invoke(pc, pos, pokemon);
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed setting vanilla PC slot", t);
        }
        return false;
    }

    public static boolean removePokemonFromVanillaPC(ServerPlayer player, int box, int slot) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc == null) return false;
            Object pos = createPCPosition(box, slot);
            if (pos != null) {
                Method rem = findCompatibleMethod(pc.getClass(), "remove", pos.getClass());
                if (rem != null) {
                    rem.invoke(pc, pos);
                    return true;
                }
            }
        } catch (Throwable t) {
            logOnce("Failed removing from vanilla PC", t);
        }
        return false;
    }

    public static int[] addPokemonToVanillaPCFirstEmpty(ServerPlayer player, Object pokemon) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc == null) return null;
            Object boxes = invokeNoArg(pc, "getBoxes");
            int boxCount = (boxes instanceof List<?> list) ? list.size() : 30;
            for (int b = 0; b < boxCount; b++) {
                for (int s = 0; s < 30; s++) {
                    if (getPokemonFromVanillaPC(player, b, s) == null) {
                        if (setPokemonInVanillaPC(player, b, s, pokemon)) {
                            return new int[]{b, s};
                        }
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed adding pokemon to vanilla PC", t);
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

    public static boolean setPokemonInParty(ServerPlayer player, int slot, Object pokemon) {
        try {
            Object party = getPlayerParty(player);
            if (party == null) return false;
            Object partyPos = createPartyPosition(slot);
            if (partyPos == null) return false;
            if (pokemon == null) {
                Method rem = findCompatibleMethod(party.getClass(), "remove", partyPos.getClass());
                if (rem != null) {
                    rem.invoke(party, partyPos);
                    return true;
                }
            } else {
                for (Method m : party.getClass().getMethods()) {
                    if (m.getName().equals("set") && m.getParameterCount() == 2
                            && m.getParameterTypes()[0].isAssignableFrom(partyPos.getClass())) {
                        m.invoke(party, partyPos, pokemon);
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed setting party slot", t);
        }
        return false;
    }

    public static void openVanillaPCForPlayer(ServerPlayer player) {
        try {
            Object pc = getPlayerVanillaPC(player);
            if (pc == null) return;
            Class<?> openPacketCls = Class.forName("com.cobblemon.mod.common.net.messages.client.storage.pc.OpenPCPacket");
            Object uuid = invokeNoArg(pc, "getUuid");
            Object pkt = null;
            for (Constructor<?> c : openPacketCls.getConstructors()) {
                if (c.getParameterCount() == 2) {
                    pkt = c.newInstance(uuid, 0);
                    break;
                } else if (c.getParameterCount() == 1) {
                    pkt = c.newInstance(uuid);
                    break;
                }
            }
            if (pkt != null) {
                Class<?> netCls = Class.forName("com.cobblemon.mod.common.CobblemonNetwork");
                Object netInst = netCls.getField("INSTANCE").get(null);
                for (Method m : netCls.getMethods()) {
                    if (m.getName().equals("sendPacketToPlayer") && m.getParameterCount() == 2) {
                        m.invoke(netInst, player, pkt);
                        return;
                    }
                }
            }
        } catch (Throwable t) {
            logOnce("Failed opening vanilla PC packet", t);
        }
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

    public static PCChannelData.PokemonSlotView toSlotView(int slotIndex, Object pokemon) {
        try {
            Object species = invokeNoArg(pokemon, "getSpecies");
            ResourceLocation speciesId = getResourceLocation(species, "getResourceIdentifier");
            if (speciesId == null) speciesId = ResourceLocation.fromNamespaceAndPath("cobblemon", "bulbasaur");
            int dexNum = getIntProperty(species, "getNationalPokedexNumber", 0);

            Object form = invokeNoArg(pokemon, "getForm");
            String formName = form != null ? String.valueOf(invokeNoArg(form, "getName")) : "Normal";

            String displayName = formatPrettyName(speciesId.getPath());
            Object dispComp = invokeNoArg(pokemon, "getDisplayName");
            if (dispComp != null) {
                Object str = invokeNoArg(dispComp, "getString");
                if (str != null && !str.toString().isBlank()) displayName = str.toString();
            }

            int level = getIntProperty(pokemon, "getLevel", 1);
            boolean shiny = getBoolProperty(pokemon, "getShiny", false);
            Object genderObj = invokeNoArg(pokemon, "getGender");
            String gender = genderObj != null ? genderObj.toString() : "GENDERLESS";

            StringBuilder aspectsCsv = new StringBuilder();
            Object aspects = invokeNoArg(pokemon, "getAspects");
            if (aspects instanceof Iterable<?> it) {
                for (Object a : it) {
                    if (!aspectsCsv.isEmpty()) aspectsCsv.append(',');
                    aspectsCsv.append(a);
                }
            }

            return new PCChannelData.PokemonSlotView(
                    slotIndex, speciesId.toString(), formName, displayName, level, shiny, gender, aspectsCsv.toString(), dexNum
            );
        } catch (Throwable t) {
            return new PCChannelData.PokemonSlotView(slotIndex, "cobblemon:unknown", "Normal", "Pokemon", 1, false, "GENDERLESS", "", 0);
        }
    }

    public static PCChannelData.PokemonSlotView toSlotViewFromNbt(int slotIndex, CompoundTag tag, RegistryAccess access) {
        Object poke = loadPokemonFromNbt(tag, access);
        if (poke != null) {
            return toSlotView(slotIndex, poke);
        }
        String species = tag.getString("Species");
        if (species.isBlank()) species = "cobblemon:unknown";
        String form = tag.getString("FormId");
        if (form.isBlank()) form = "Normal";
        int level = Math.max(1, tag.getInt("Level"));
        boolean shiny = tag.getBoolean("Shiny");
        String nickname = tag.contains("Nickname") ? tag.getString("Nickname") : formatPrettyName(species);
        return new PCChannelData.PokemonSlotView(slotIndex, species, form, nickname, level, shiny, "GENDERLESS", "", 0);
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

    public static Object createPCPosition(int box, int slot) {
        try {
            Class<?> cls = Class.forName("com.cobblemon.mod.common.api.storage.pc.PCPosition");
            return cls.getConstructor(int.class, int.class).newInstance(box, slot);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object createPartyPosition(int slot) {
        try {
            Class<?> cls = Class.forName("com.cobblemon.mod.common.api.storage.party.PartyPosition");
            return cls.getConstructor(int.class).newInstance(slot);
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
