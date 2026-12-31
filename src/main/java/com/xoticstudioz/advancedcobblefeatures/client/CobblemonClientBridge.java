package com.xoticstudioz.advancedcobblefeatures.client;

import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Client-only runtime bridge to Cobblemon 1.8.4+ native PCGUI, native PokedexGUI,
 * Dexes registry, ClientPokedexData, and dynamic source mod/datapack detection.
 */
public final class CobblemonClientBridge {

    public static boolean isCobblemonPCScreen(Screen screen) {
        if (screen == null) return false;
        String name = screen.getClass().getName();
        return name.equals("com.cobblemon.mod.common.client.gui.pc.PCGUI")
                || (name.startsWith("com.cobblemon.") && name.endsWith(".PCGUI"));
    }

    public static boolean isCobblemonPokedexScreen(Screen screen) {
        if (screen == null) return false;
        String name = screen.getClass().getName();
        return name.equals("com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI")
                || (name.startsWith("com.cobblemon.") && name.endsWith(".PokedexGUI"));
    }

    public static UUID getVanillaPCGuiStoreUuid(Screen pcGui) {
        try {
            Object pc = CobblemonBridge.getFieldValue(pcGui, "pc");
            if (pc == null) pc = CobblemonBridge.invokeNoArg(pcGui, "getPc");
            if (pc != null) {
                Object uuid = CobblemonBridge.invokeNoArg(pc, "getUuid");
                if (uuid instanceof UUID u) return u;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static int getVanillaPCGuiBoxIndex(Screen pcGui) {
        try {
            Object storage = CobblemonBridge.getFieldValue(pcGui, "storage");
            if (storage != null) {
                Object box = CobblemonBridge.invokeNoArg(storage, "getBox");
                if (box instanceof Integer i) return i;
                Object boxField = CobblemonBridge.getFieldValue(storage, "box");
                if (boxField instanceof Integer i) return i;
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    public static void setVanillaPCGuiBoxIndex(Screen pcGui, int boxIndex) {
        try {
            Object storage = CobblemonBridge.getFieldValue(pcGui, "storage");
            if (storage != null) {
                Method setter = CobblemonBridge.findMethod(storage.getClass(), "setBox", 1);
                if (setter != null) setter.invoke(storage, boxIndex);
            }
        } catch (Throwable ignored) {}
    }

    public static int[] getVanillaPCSelectedSlot(Screen pcGui) {
        try {
            Object preview = CobblemonBridge.invokeNoArg(pcGui, "getPreviewPokemon");
            if (preview == null) preview = CobblemonBridge.getFieldValue(pcGui, "previewPokemon");
            if (preview != null) {
                Object storeCoords = CobblemonBridge.invokeNoArg(preview, "getStoreCoordinates");
                if (storeCoords != null) {
                    Object coords = CobblemonBridge.invokeNoArg(storeCoords, "get");
                    if (coords != null) {
                        Object pos = CobblemonBridge.invokeNoArg(coords, "getPosition");
                        if (pos != null && pos.getClass().getSimpleName().contains("PC")) {
                            Object box = CobblemonBridge.invokeNoArg(pos, "getBox");
                            Object slot = CobblemonBridge.invokeNoArg(pos, "getSlot");
                            if (box instanceof Integer b && slot instanceof Integer s) {
                                return new int[]{b, s};
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Object getSelectedPokedexEntry(Screen pokedexGui) {
        if (pokedexGui == null) return null;
        Object entry = CobblemonBridge.invokeNoArg(pokedexGui, "getSelectedEntry");
        if (entry == null) entry = CobblemonBridge.getFieldValue(pokedexGui, "selectedEntry");
        return entry;
    }

    public static Object getSelectedPokedexForm(Screen pokedexGui) {
        if (pokedexGui == null) return null;
        Object form = CobblemonBridge.invokeNoArg(pokedexGui, "getSelectedForm");
        if (form == null) form = CobblemonBridge.getFieldValue(pokedexGui, "selectedForm");
        return form;
    }

    public static ResourceLocation getSelectedDexId(Screen pokedexGui) {
        if (pokedexGui == null) return null;
        try {
            Object selDex = CobblemonBridge.invokeNoArg(pokedexGui, "getSelectedDex");
            if (selDex == null) selDex = CobblemonBridge.getFieldValue(pokedexGui, "selectedDex");
            if (selDex instanceof ResourceLocation rl) return rl;
            if (selDex != null) {
                ResourceLocation id = CobblemonBridge.getResourceLocation(selDex, "getId");
                if (id != null) return id;
            }
        } catch (Throwable ignored) {}
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "national");
    }

    public static boolean isEntryBioTabActive(Screen pokedexGui) {
        if (pokedexGui == null) return true;
        try {
            Object tabIdx = CobblemonBridge.getFieldValue(pokedexGui, "tabInfoIndex");
            if (tabIdx instanceof Integer i) return i == 0;
            Object activeTab = CobblemonBridge.getFieldValue(pokedexGui, "activeInfoWidget");
            if (activeTab == null) activeTab = CobblemonBridge.getFieldValue(pokedexGui, "tabInfoElement");
            if (activeTab != null) {
                String cls = activeTab.getClass().getSimpleName().toLowerCase(Locale.ROOT);
                return cls.contains("description") || cls.contains("entry");
            }
        } catch (Throwable ignored) {}
        return true;
    }

    public static void refreshNativePokedexGui(Screen pokedexGui) {
        if (pokedexGui == null) return;
        try {
            for (String mName : List.of("updateFilters", "setSelectedDex", "displayEntries", "updateScrollScreen", "updateSelectedEntry")) {
                Method m0 = CobblemonBridge.findMethod(pokedexGui.getClass(), mName, 0);
                if (m0 != null) {
                    m0.invoke(pokedexGui);
                    return;
                }
            }
            Object scrollScreen = CobblemonBridge.getFieldValue(pokedexGui, "scrollScreen");
            if (scrollScreen != null) {
                for (String mName : List.of("setEntries", "updateEntries", "refresh")) {
                    Method m0 = CobblemonBridge.findMethod(scrollScreen.getClass(), mName, 0);
                    if (m0 != null) {
                        m0.invoke(scrollScreen);
                        return;
                    }
                }
            }
            pokedexGui.init(Minecraft.getInstance(), pokedexGui.width, pokedexGui.height);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("unchecked")
    public static Map<ResourceLocation, Object> getDexEntryMap() {
        try {
            Class<?> dexesCls = Class.forName("com.cobblemon.mod.common.api.pokedex.Dexes");
            Object inst = dexesCls.getField("INSTANCE").get(null);
            Object map = CobblemonBridge.invokeNoArg(inst, "getDexEntryMap");
            if (map instanceof Map<?, ?> m) {
                return (Map<ResourceLocation, Object>) m;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Iterable<?> getAllRegisteredSpecies() {
        try {
            Class<?> psCls = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object inst = psCls.getField("INSTANCE").get(null);
            Object col = CobblemonBridge.invokeNoArg(inst, "getSpecies");
            if (col instanceof Iterable<?> it) return it;
        } catch (Throwable ignored) {}
        return List.of();
    }

    public static Object findSpeciesById(ResourceLocation id) {
        if (id == null) return null;
        try {
            Class<?> psCls = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object inst = psCls.getField("INSTANCE").get(null);
            Method m = CobblemonBridge.findCompatibleMethod(psCls, "getByIdentifier", ResourceLocation.class);
            if (m != null) return m.invoke(inst, id);
        } catch (Throwable ignored) {}
        return null;
    }

    public static Object getClientPokedexData() {
        try {
            Class<?> clientCls = Class.forName("com.cobblemon.mod.common.client.CobblemonClient");
            Object inst = clientCls.getField("INSTANCE").get(null);
            return CobblemonBridge.invokeNoArg(inst, "getClientPokedexData");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int getClientKnowledgeLevel(ResourceLocation speciesId, String formName) {
        if (speciesId == null) return 0;
        try {
            Object dexData = getClientPokedexData();
            if (dexData == null) return 0;
            Object records = CobblemonBridge.invokeNoArg(dexData, "getSpeciesRecords");
            if (records instanceof Map<?, ?> map) {
                Object speciesRec = map.get(speciesId);
                if (speciesRec != null) {
                    Object formRecords = CobblemonBridge.invokeNoArg(speciesRec, "getFormRecords");
                    if (formRecords instanceof Map<?, ?> fMap && formName != null) {
                        Object formRec = fMap.get(formName);
                        if (formRec == null) {
                            for (Map.Entry<?, ?> e : fMap.entrySet()) {
                                if (String.valueOf(e.getKey()).equalsIgnoreCase(formName)) {
                                    formRec = e.getValue();
                                    break;
                                }
                            }
                        }
                        if (formRec != null) {
                            return progressEnumToLevel(CobblemonBridge.invokeNoArg(formRec, "getKnowledge"));
                        }
                    }
                }
            }
            Method getKnow = CobblemonBridge.findCompatibleMethod(dexData.getClass(), "getKnowledgeForSpecies", ResourceLocation.class);
            if (getKnow != null) {
                return progressEnumToLevel(getKnow.invoke(dexData, speciesId));
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static int progressEnumToLevel(Object progEnum) {
        if (progEnum == null) return 0;
        String name = progEnum.toString().toUpperCase(Locale.ROOT);
        if (name.contains("CAUGHT") || name.contains("OBTAINED")) return 2;
        if (name.contains("ENCOUNTERED") || name.contains("SEEN")) return 1;
        return 0;
    }

    public static Object createSingleFormPokedexEntry(
            ResourceLocation entryId,
            ResourceLocation speciesId,
            String displayFormName,
            Set<String> unlockForms,
            Set<String> displayAspects,
            Set<String> conditionAspects
    ) {
        try {
            Class<?> formCls = Class.forName("com.cobblemon.mod.common.api.pokedex.entry.PokedexForm");
            Object dexForm = null;
            for (Constructor<?> c : formCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 2 && pts[0] == String.class && Set.class.isAssignableFrom(pts[1])) {
                    dexForm = c.newInstance(displayFormName, unlockForms);
                    break;
                }
            }
            if (dexForm == null) {
                for (Constructor<?> c : formCls.getConstructors()) {
                    if (c.getParameterCount() == 0) {
                        dexForm = c.newInstance();
                        CobblemonBridge.setFieldValue(dexForm, "displayForm", displayFormName);
                        CobblemonBridge.setFieldValue(dexForm, "unlockForms", unlockForms);
                        break;
                    }
                }
            }
            if (dexForm == null) return null;

            List<Object> formsList = new ArrayList<>();
            formsList.add(dexForm);

            Class<?> entryCls = Class.forName("com.cobblemon.mod.common.api.pokedex.entry.PokedexEntry");
            for (Constructor<?> c : entryCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 6
                        && pts[0] == ResourceLocation.class
                        && pts[1] == ResourceLocation.class
                        && Set.class.isAssignableFrom(pts[2])
                        && Set.class.isAssignableFrom(pts[3])
                        && List.class.isAssignableFrom(pts[4])
                        && List.class.isAssignableFrom(pts[5])) {
                    return c.newInstance(entryId, speciesId, displayAspects, conditionAspects, formsList, new ArrayList<>());
                }
                if (pts.length == 5
                        && pts[0] == ResourceLocation.class
                        && pts[1] == ResourceLocation.class
                        && Set.class.isAssignableFrom(pts[2])
                        && List.class.isAssignableFrom(pts[3])
                        && List.class.isAssignableFrom(pts[4])) {
                    return c.newInstance(entryId, speciesId, displayAspects, formsList, new ArrayList<>());
                }
            }
            for (Constructor<?> c : entryCls.getConstructors()) {
                if (c.getParameterCount() == 0) {
                    Object entry = c.newInstance();
                    CobblemonBridge.setFieldValue(entry, "id", entryId);
                    CobblemonBridge.setFieldValue(entry, "speciesId", speciesId);
                    CobblemonBridge.setFieldValue(entry, "displayAspects", displayAspects);
                    CobblemonBridge.setFieldValue(entry, "conditionAspects", conditionAspects);
                    CobblemonBridge.setFieldValue(entry, "forms", formsList);
                    return entry;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Object createNativePokedexDef(ResourceLocation dexId, int sortOrder, List<Object> entries) {
        try {
            Class<?> defCls = Class.forName("com.cobblemon.mod.common.api.pokedex.def.SimplePokedexDef");
            for (Constructor<?> c : defCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 3 && pts[0] == ResourceLocation.class && pts[1] == int.class && List.class.isAssignableFrom(pts[2])) {
                    return c.newInstance(dexId, sortOrder, entries);
                }
                if (pts.length == 2 && pts[0] == ResourceLocation.class && List.class.isAssignableFrom(pts[1])) {
                    return c.newInstance(dexId, entries);
                }
            }
        } catch (Throwable ignored) {}
        try {
            Class<?> defCls = Class.forName("com.cobblemon.mod.common.api.pokedex.def.PokedexDef");
            for (Constructor<?> c : defCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 3 && pts[0] == ResourceLocation.class && pts[1] == int.class && List.class.isAssignableFrom(pts[2])) {
                    return c.newInstance(dexId, sortOrder, entries);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Map<ResourceLocation, String> detectSpeciesSourcePacks() {
        Map<ResourceLocation, String> map = new HashMap<>();
        try {
            ResourceManager rm = Minecraft.getInstance().getResourceManager();
            Map<ResourceLocation, Resource> found = rm.listResources("bedrock/pokemon/resolvers", rl -> rl.getPath().endsWith(".json"));
            for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
                ResourceLocation pathLoc = entry.getKey();
                String packId = cleanPackName(entry.getValue().sourcePackId());
                String path = pathLoc.getPath();
                String[] parts = path.split("/");
                if (parts.length >= 4) {
                    String folder = parts[3];
                    String speciesPath = folder.replaceFirst("^\\d+_", "");
                    if (!speciesPath.isBlank()) {
                        ResourceLocation spId = ResourceLocation.fromNamespaceAndPath(pathLoc.getNamespace(), speciesPath);
                        if (!map.containsKey(spId) || map.get(spId).equalsIgnoreCase("Cobblemon")) {
                            map.put(spId, packId);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return map;
    }

    private static String cleanPackName(String raw) {
        if (raw == null || raw.isBlank()) return "Cobblemon";
        String cleaned = raw.replace("mod/", "").replace("file/", "").replace(".jar", "").replace(".zip", "");
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.equals("cobblemon") || (lower.contains("cobblemon") && !lower.contains("addon") && !lower.contains("mega") && !lower.contains("mon"))) {
            return "Cobblemon";
        }
        return CobblemonBridge.formatPrettyName(cleaned);
    }

    private CobblemonClientBridge() {}
}
