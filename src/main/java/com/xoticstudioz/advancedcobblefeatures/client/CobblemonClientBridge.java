package com.xoticstudioz.advancedcobblefeatures.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Client-only runtime bridge to Cobblemon 1.8+ UI screens, 3D model rendering, client Pokedex data,
 * and dynamic source-mod/datapack detection.
 */
public final class CobblemonClientBridge {

    public record SpeciesFormSnapshot(
            ResourceLocation speciesId,
            int nationalDexNumber,
            String speciesName,
            String formName,
            String displayFormName,
            boolean isBaseForm,
            List<String> types,
            Set<String> labels,
            Set<String> aspects,
            Map<String, Integer> baseStats,
            List<String> abilities,
            List<String> sampleMoves,
            String defaultBio,
            String sourceAddonId,
            boolean isUnregisteredInVanillaDex,
            Object rawSpeciesRef
    ) {
        public String entryKey() {
            String f = (formName == null || formName.isBlank()) ? "normal" : formName.toLowerCase(Locale.ROOT);
            return speciesId.toString() + "#" + f;
        }
    }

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
                if (setter != null) {
                    setter.invoke(storage, boxIndex);
                }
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

    /**
     * Scans client resource packs (bedrock species resolvers & assets) to identify the true source
     * mod/datapack for species that register under the `cobblemon:` namespace.
     */
    public static Map<ResourceLocation, String> detectSpeciesSourcePacks() {
        Map<ResourceLocation, String> map = new HashMap<>();
        try {
            ResourceManager rm = Minecraft.getInstance().getResourceManager();
            Map<ResourceLocation, Resource> found = rm.listResources("bedrock/pokemon/resolvers", rl -> rl.getPath().endsWith(".json"));
            for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
                ResourceLocation pathLoc = entry.getKey();
                String packId = cleanPackName(entry.getValue().sourcePackId());
                String path = pathLoc.getPath();
                // Typical path: bedrock/pokemon/resolvers/0001_bulbasaur/0_bulbasaur_base.json
                String[] parts = path.split("/");
                if (parts.length >= 4) {
                    String folder = parts[3];
                    String speciesPath = folder.replaceFirst("^\\d+_", "");
                    if (!speciesPath.isBlank()) {
                        ResourceLocation spId = ResourceLocation.fromNamespaceAndPath(pathLoc.getNamespace(), speciesPath);
                        // Prefer non-vanilla cobblemon pack if overridden/added by an addon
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
        if (cleaned.toLowerCase(Locale.ROOT).contains("cobblemon")
                && !cleaned.toLowerCase(Locale.ROOT).contains("addon")
                && !cleaned.toLowerCase(Locale.ROOT).contains("mega")
                && !cleaned.toLowerCase(Locale.ROOT).contains("mon")) {
            return "Cobblemon";
        }
        return cleaned.equalsIgnoreCase("cobblemon") ? "Cobblemon" : CobblemonBridge.formatPrettyName(cleaned);
    }

    public static int getClientPokedexKnowledgeLevel(ResourceLocation speciesId, String formName) {
        try {
            Class<?> clientCls = Class.forName("com.cobblemon.mod.common.client.CobblemonClient");
            Object inst = clientCls.getField("INSTANCE").get(null);
            Object dexData = CobblemonBridge.invokeNoArg(inst, "getClientPokedexData");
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
                            Object prog = CobblemonBridge.invokeNoArg(formRec, "getKnowledge");
                            int lvl = progressEnumToLevel(prog);
                            if (lvl > 0) return lvl;
                        }
                    }
                }
            }

            Method getKnow = CobblemonBridge.findCompatibleMethod(dexData.getClass(), "getKnowledgeForSpecies", ResourceLocation.class);
            if (getKnow != null) {
                Object prog = getKnow.invoke(dexData, speciesId);
                return progressEnumToLevel(prog);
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

    public static Set<ResourceLocation> getRegisteredVanillaDexSpecies() {
        Set<ResourceLocation> registered = new HashSet<>();
        try {
            Class<?> dexesCls = Class.forName("com.cobblemon.mod.common.api.pokedex.Dexes");
            Object inst = dexesCls.getField("INSTANCE").get(null);
            Object map = CobblemonBridge.invokeNoArg(inst, "getDexEntryMap");
            if (map instanceof Map<?, ?> dexMap) {
                for (Object dexDef : dexMap.values()) {
                    Object entries = CobblemonBridge.invokeNoArg(dexDef, "getEntries");
                    if (entries instanceof Iterable<?> it) {
                        for (Object entry : it) {
                            ResourceLocation spId = CobblemonBridge.getResourceLocation(entry, "getSpeciesId");
                            if (spId != null) registered.add(spId);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            Class<?> entriesCls = Class.forName("com.cobblemon.mod.common.api.pokedex.entry.PokedexEntries");
            Object inst = entriesCls.getField("INSTANCE").get(null);
            Object map = CobblemonBridge.invokeNoArg(inst, "getEntries");
            if (map instanceof Map<?, ?> m) {
                for (Object entry : m.values()) {
                    ResourceLocation spId = CobblemonBridge.getResourceLocation(entry, "getSpeciesId");
                    if (spId != null) registered.add(spId);
                }
            }
        } catch (Throwable ignored) {}

        return registered;
    }

    public static List<SpeciesFormSnapshot> collectAllSpeciesAndForms() {
        List<SpeciesFormSnapshot> list = new ArrayList<>();
        Set<ResourceLocation> registeredDexSpecies = getRegisteredVanillaDexSpecies();
        Map<ResourceLocation, String> sourcePackMap = detectSpeciesSourcePacks();

        try {
            Class<?> psCls = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object inst = psCls.getField("INSTANCE").get(null);
            Object speciesCollection = CobblemonBridge.invokeNoArg(inst, "getSpecies");
            if (!(speciesCollection instanceof Iterable<?> allSpecies)) return list;

            for (Object sp : allSpecies) {
                if (sp == null) continue;
                ResourceLocation spId = CobblemonBridge.getResourceLocation(sp, "getResourceIdentifier");
                if (spId == null) continue;
                int dexNum = CobblemonBridge.getIntProperty(sp, "getNationalPokedexNumber", 9999);
                String spName = extractSpeciesDisplayName(sp, spId);
                boolean unregistered = !registeredDexSpecies.isEmpty() && !registeredDexSpecies.contains(spId);

                String detectedAddon = sourcePackMap.get(spId);
                if (detectedAddon == null || detectedAddon.isBlank()) {
                    detectedAddon = spId.getNamespace().equals("cobblemon")
                            ? (unregistered ? "Addon Pack" : "Cobblemon")
                            : CobblemonBridge.formatPrettyName(spId.getNamespace());
                }

                Object standardForm = CobblemonBridge.invokeNoArg(sp, "getStandardForm");
                String standardFormName = standardForm != null
                        ? String.valueOf(CobblemonBridge.invokeNoArg(standardForm, "getName"))
                        : "Normal";

                // Base form
                list.add(buildFormSnapshot(sp, standardForm, spId, dexNum, spName, standardFormName, true, detectedAddon, unregistered));

                // Expand all additional forms (Regional, Mega, Gmax, Battle, Custom Addon Forms)
                Object formsObj = CobblemonBridge.invokeNoArg(sp, "getForms");
                if (formsObj instanceof Iterable<?> forms) {
                    Set<String> seenFormNames = new HashSet<>();
                    seenFormNames.add(standardFormName.toLowerCase(Locale.ROOT));
                    for (Object f : forms) {
                        if (f == null) continue;
                        String fName = String.valueOf(CobblemonBridge.invokeNoArg(f, "getName"));
                        if (fName == null || fName.isBlank()) continue;
                        if (fName.equalsIgnoreCase("normal") || seenFormNames.contains(fName.toLowerCase(Locale.ROOT))) {
                            continue;
                        }
                        if (spId.getPath().equals("spinda") && fName.toLowerCase(Locale.ROOT).startsWith("spot")) {
                            continue;
                        }
                        seenFormNames.add(fName.toLowerCase(Locale.ROOT));
                        list.add(buildFormSnapshot(sp, f, spId, dexNum, spName, fName, false, detectedAddon, unregistered));
                    }
                }
            }
        } catch (Throwable ignored) {}
        return list;
    }

    private static SpeciesFormSnapshot buildFormSnapshot(
            Object sp,
            Object form,
            ResourceLocation spId,
            int dexNum,
            String spName,
            String formName,
            boolean isBase,
            String addonId,
            boolean unregistered
    ) {
        Object target = form != null ? form : sp;

        List<String> types = new ArrayList<>();
        Object primary = CobblemonBridge.invokeNoArg(target, "getPrimaryType");
        if (primary != null) types.add(String.valueOf(CobblemonBridge.invokeNoArg(primary, "getName")));
        Object secondary = CobblemonBridge.invokeNoArg(target, "getSecondaryType");
        if (secondary != null) {
            String secName = String.valueOf(CobblemonBridge.invokeNoArg(secondary, "getName"));
            if (!secName.equals("null") && !types.contains(secName)) types.add(secName);
        }

        Set<String> labels = new LinkedHashSet<>();
        CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(sp, "getLabels"), labels);
        if (form != null) CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(form, "getLabels"), labels);

        Set<String> aspects = new LinkedHashSet<>();
        if (form != null) CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(form, "getAspects"), aspects);

        Map<String, Integer> stats = new LinkedHashMap<>();
        Object baseStatsObj = CobblemonBridge.invokeNoArg(target, "getBaseStats");
        if (baseStatsObj instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = e.getKey() != null ? e.getKey().toString() : "";
                if (e.getValue() instanceof Number n) {
                    stats.put(k, n.intValue());
                }
            }
        }

        List<String> abilities = new ArrayList<>();
        Object abObj = CobblemonBridge.invokeNoArg(target, "getAbilities");
        if (abObj instanceof Iterable<?> it) {
            for (Object pot : it) {
                Object template = CobblemonBridge.invokeNoArg(pot, "getTemplate");
                if (template != null) {
                    Object name = CobblemonBridge.invokeNoArg(template, "getName");
                    if (name != null) abilities.add(CobblemonBridge.formatPrettyName(name.toString()));
                }
            }
        }

        List<String> moves = new ArrayList<>();
        Object movePool = CobblemonBridge.invokeNoArg(target, "getMoves");
        if (movePool != null) {
            Object lvlMoves = CobblemonBridge.invokeNoArg(movePool, "getLevelUpMoves");
            if (lvlMoves instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    if (e.getValue() instanceof Iterable<?> mtList) {
                        for (Object mt : mtList) {
                            Object mn = CobblemonBridge.invokeNoArg(mt, "getName");
                            if (mn != null && moves.size() < 24) {
                                moves.add("Lv." + e.getKey() + " " + CobblemonBridge.formatPrettyName(mn.toString()));
                            }
                        }
                    }
                }
            }
        }

        String defaultBio = extractDefaultBio(sp, form);
        String dispForm = isBase ? spName : (spName + " (" + CobblemonBridge.formatPrettyName(formName) + ")");

        return new SpeciesFormSnapshot(
                spId, dexNum, spName, formName, dispForm, isBase,
                types, labels, aspects, stats, abilities, moves,
                defaultBio, addonId, unregistered, sp
        );
    }

    private static String extractSpeciesDisplayName(Object sp, ResourceLocation spId) {
        Object translated = CobblemonBridge.invokeNoArg(sp, "getTranslatedName");
        if (translated != null) {
            Object s = CobblemonBridge.invokeNoArg(translated, "getString");
            if (s != null && !s.toString().isBlank()) return s.toString();
        }
        Object name = CobblemonBridge.invokeNoArg(sp, "getName");
        if (name != null && !name.toString().isBlank()) return name.toString();
        return CobblemonBridge.formatPrettyName(spId.getPath());
    }

    private static String extractDefaultBio(Object sp, Object form) {
        List<String> lines = new ArrayList<>();
        Object target = form != null ? form : sp;
        Object dexLines = CobblemonBridge.invokeNoArg(target, "getPokedex");
        if (!(dexLines instanceof Iterable<?>)) {
            dexLines = CobblemonBridge.invokeNoArg(sp, "getPokedex");
        }
        if (dexLines instanceof Iterable<?> it) {
            for (Object line : it) {
                if (line != null) {
                    String s = line.toString();
                    String resolved = I18n.exists(s) ? I18n.get(s) : s;
                    if (!resolved.isBlank()) lines.add(resolved);
                }
            }
        }
        return String.join(" ", lines);
    }

    public static Object findSpeciesById(String speciesIdStr) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(speciesIdStr);
            if (rl == null) return null;
            Class<?> psCls = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object inst = psCls.getField("INSTANCE").get(null);
            Method m = CobblemonBridge.findCompatibleMethod(psCls, "getByIdentifier", ResourceLocation.class);
            if (m != null) return m.invoke(inst, rl);
        } catch (Throwable ignored) {}
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean renderPokemonProfile(
            Object speciesObj,
            Set<String> aspects,
            PoseStack poseStack,
            float scale,
            float partialTicks,
            float yawDegrees
    ) {
        if (speciesObj == null) return false;
        try {
            Class<?> renderableCls = Class.forName("com.cobblemon.mod.common.pokemon.RenderablePokemon");
            Object renderable = null;
            for (Constructor<?> c : renderableCls.getConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 3 && pts[0].isAssignableFrom(speciesObj.getClass())) {
                    renderable = c.newInstance(speciesObj, aspects, ItemStack.EMPTY);
                    break;
                } else if (pts.length == 2 && pts[0].isAssignableFrom(speciesObj.getClass())) {
                    renderable = c.newInstance(speciesObj, aspects);
                    break;
                }
            }
            if (renderable == null) return false;

            Class<?> poseTypeCls = Class.forName("com.cobblemon.mod.common.entity.PoseType");
            Object profilePose = Enum.valueOf((Class<Enum>) poseTypeCls, "PROFILE");
            Class<?> floatingStateCls = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState");
            Object state = floatingStateCls.getDeclaredConstructor().newInstance();

            Quaternionf rotation = new Quaternionf().rotationXYZ(
                    (float) Math.toRadians(13.0),
                    (float) Math.toRadians(yawDegrees),
                    0.0f
            );

            for (String utilClassName : List.of(
                    "com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt",
                    "com.cobblemon.mod.common.client.gui.CobblemonRenderableKt"
            )) {
                try {
                    Class<?> cls = Class.forName(utilClassName);
                    for (Method m : cls.getMethods()) {
                        if (m.getName().equals("drawProfilePokemon")
                                && m.getParameterCount() >= 6
                                && m.getParameterTypes()[0].isAssignableFrom(renderableCls)) {
                            Object[] args = buildDrawArgs(m.getParameterTypes(), renderable, poseStack, rotation, profilePose, state, partialTicks, scale);
                            if (args != null) {
                                m.invoke(null, args);
                                return true;
                            }
                        }
                    }
                } catch (ClassNotFoundException ignored) {}
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static Object[] buildDrawArgs(
            Class<?>[] pts,
            Object renderable,
            PoseStack poseStack,
            Quaternionf rotation,
            Object poseType,
            Object state,
            float partialTicks,
            float scale
    ) {
        Object[] args = new Object[pts.length];
        int floatIdx = 0;
        for (int i = 0; i < pts.length; i++) {
            Class<?> t = pts[i];
            if (t.isAssignableFrom(renderable.getClass())) args[i] = renderable;
            else if (t.isAssignableFrom(PoseStack.class)) args[i] = poseStack;
            else if (t.isAssignableFrom(Quaternionf.class)) args[i] = rotation;
            else if (t.isAssignableFrom(poseType.getClass())) args[i] = poseType;
            else if (t.isAssignableFrom(state.getClass())) args[i] = state;
            else if (t == float.class || t == Float.class) {
                args[i] = switch (floatIdx++) {
                    case 0 -> partialTicks;
                    case 1 -> scale;
                    case 2, 3, 4, 5 -> 1.0f;
                    default -> 0.0f;
                };
            } else if (t == boolean.class || t == Boolean.class) {
                args[i] = (i <= 8);
            } else {
                args[i] = null;
            }
        }
        return args;
    }

    private CobblemonClientBridge() {}
}
