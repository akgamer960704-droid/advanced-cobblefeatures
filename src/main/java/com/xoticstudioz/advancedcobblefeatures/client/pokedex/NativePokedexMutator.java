package com.xoticstudioz.advancedcobblefeatures.client.pokedex;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import com.xoticstudioz.advancedcobblefeatures.data.FormBadgeType;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Enhances Cobblemon 1.8.4's live Dexes registry and ClientPokedexData in place so Cobblemon's
 * 100% NATIVE PokedexGUI renders:
 * - Flattened single-form entries (0001, 0001a, 0001b...) right after each base species,
 *   automatically removing the < [icon] > form-cycling arrows!
 * - A real "Unregistered" category inside Cobblemon's native National dropdown for addon/Fakemon
 *   species lacking a Pokédex entry.
 * - Live filtering by Form Type, Rarity/Class, and Source Mod/Datapack.
 * - Unlocked-to-view 3D models by default while keeping Pokéball badges strictly on CAUGHT entries.
 */
public final class NativePokedexMutator {
    public static final ResourceLocation UNREGISTERED_DEX_ID = ResourceLocation.fromNamespaceAndPath(
            AdvancedCobbleFeatures.MOD_ID, "unregistered"
    );

    public record EntryMetadata(
            ResourceLocation entryId,
            ResourceLocation speciesId,
            String displayDexNumber, // e.g., "0001", "0001a", "0006b"
            String formName,
            String entryKey,         // e.g., "cobblemon:charizard#mega-x"
            boolean isBaseForm,
            boolean isUnregistered,
            String sourceAddonId,
            List<FormBadgeType> badges
    ) {}

    private static boolean initialized = false;
    private static final Map<ResourceLocation, List<Object>> flattenedMasterByDex = new LinkedHashMap<>();
    private static final Map<ResourceLocation, EntryMetadata> metadataByEntryId = new HashMap<>();
    private static final Map<String, EntryMetadata> metadataByKey = new HashMap<>();
    private static final List<String> distinctAddons = new ArrayList<>(List.of("All"));
    private static int unregisteredCount = 0;

    /** Prepares flattened forms, Unregistered dex, metadata index, and client view-unlocks. */
    public static void prepareForNativePokedex() {
        if (!initialized) {
            rebuildMasterRegistry();
        }
        syncClientViewUnlockAndCaughtState();
    }

    public static void invalidateCache() {
        initialized = false;
    }

    public static int getUnregisteredCount() {
        return unregisteredCount;
    }

    public static List<String> getDistinctAddons() {
        return Collections.unmodifiableList(distinctAddons);
    }

    public static EntryMetadata getMetadataForEntry(Object nativePokedexEntry, String fallbackFormName) {
        if (nativePokedexEntry == null) return null;
        ResourceLocation entryId = CobblemonBridge.getResourceLocation(nativePokedexEntry, "getId");
        if (entryId != null && metadataByEntryId.containsKey(entryId)) {
            return metadataByEntryId.get(entryId);
        }
        ResourceLocation spId = CobblemonBridge.getResourceLocation(nativePokedexEntry, "getSpeciesId");
        if (spId != null) {
            String f = (fallbackFormName == null || fallbackFormName.isBlank()) ? "normal" : fallbackFormName.toLowerCase(Locale.ROOT);
            EntryMetadata byKey = metadataByKey.get(spId + "#" + f);
            if (byKey != null) return byKey;
            return metadataByKey.get(spId + "#normal");
        }
        return null;
    }

    private static void rebuildMasterRegistry() {
        Map<ResourceLocation, Object> dexMap = CobblemonClientBridge.getDexEntryMap();
        if (dexMap == null || dexMap.isEmpty()) return;

        Map<ResourceLocation, String> sourcePackMap = CobblemonClientBridge.detectSpeciesSourcePacks();
        Set<ResourceLocation> allRegisteredSpecies = new HashSet<>();
        Set<String> addonSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

        metadataByEntryId.clear();
        metadataByKey.clear();
        flattenedMasterByDex.clear();

        boolean shouldFlatten = ACFConfig.CLIENT.flattenPokedexForms.get();

        // 1. Snapshot and flatten every existing Cobblemon PokedexDef (National, Kanto, Johto, etc.)
        List<Map.Entry<ResourceLocation, Object>> existingDexes = new ArrayList<>(dexMap.entrySet());
        for (Map.Entry<ResourceLocation, Object> dexEntry : existingDexes) {
            ResourceLocation dexId = dexEntry.getKey();
            if (dexId.equals(UNREGISTERED_DEX_ID)) continue;
            Object dexDef = dexEntry.getValue();
            Object entriesObj = CobblemonBridge.invokeNoArg(dexDef, "getEntries");
            if (!(entriesObj instanceof List<?> rawEntries)) continue;

            List<Object> masterList = new ArrayList<>();
            for (Object origEntry : rawEntries) {
                ResourceLocation spId = CobblemonBridge.getResourceLocation(origEntry, "getSpeciesId");
                if (spId == null) continue;
                allRegisteredSpecies.add(spId);

                Object species = CobblemonClientBridge.findSpeciesById(spId);
                String addon = resolveSourceAddon(spId, sourcePackMap, false);
                addonSet.add(addon);

                if (shouldFlatten && species != null) {
                    List<Object> split = expandEntryIntoSingleForms(origEntry, species, spId, addon, false);
                    if (!split.isEmpty()) {
                        masterList.addAll(split);
                        continue;
                    }
                }
                // Fallback: keep original entry untouched and register metadata
                registerFallbackMetadata(origEntry, species, spId, addon, false);
                masterList.add(origEntry);
            }

            flattenedMasterByDex.put(dexId, masterList);
            replaceDexEntriesInPlace(dexDef, new ArrayList<>(masterList));
        }

        // 2. Discover any addon / Fakemon species NOT present in any vanilla PokedexDef -> "Unregistered" Dex!
        List<Object> unregisteredEntries = new ArrayList<>();
        List<Object> missingSpecies = new ArrayList<>();
        for (Object sp : CobblemonClientBridge.getAllRegisteredSpecies()) {
            ResourceLocation spId = CobblemonBridge.getResourceLocation(sp, "getResourceIdentifier");
            if (spId != null && !allRegisteredSpecies.contains(spId)) {
                missingSpecies.add(sp);
            }
        }
        missingSpecies.sort(Comparator
                .comparingInt(sp -> CobblemonBridge.getIntProperty(sp, "getNationalPokedexNumber", 9999))
                .thenComparing(sp -> String.valueOf(CobblemonBridge.invokeNoArg(sp, "getName")), String.CASE_INSENSITIVE_ORDER));

        for (Object sp : missingSpecies) {
            ResourceLocation spId = CobblemonBridge.getResourceLocation(sp, "getResourceIdentifier");
            if (spId == null) continue;
            String addon = resolveSourceAddon(spId, sourcePackMap, true);
            addonSet.add(addon);
            unregisteredEntries.addAll(expandEntryIntoSingleForms(null, sp, spId, addon, true));
        }

        unregisteredCount = unregisteredEntries.size();
        if (!unregisteredEntries.isEmpty()) {
            Object unregDef = CobblemonClientBridge.createNativePokedexDef(UNREGISTERED_DEX_ID, 999, new ArrayList<>(unregisteredEntries));
            if (unregDef != null) {
                dexMap.put(UNREGISTERED_DEX_ID, unregDef);
                flattenedMasterByDex.put(UNREGISTERED_DEX_ID, unregisteredEntries);
            }
        }

        distinctAddons.clear();
        distinctAddons.add("All");
        distinctAddons.addAll(addonSet);
        initialized = true;
    }

    /**
     * Expands a species into standalone single-form PokedexEntry items:
     * Base form -> 0001, Form 1 -> 0001a, Form 2 -> 0001b... right before 0002.
     */
    private static List<Object> expandEntryIntoSingleForms(
            Object originalEntry,
            Object species,
            ResourceLocation spId,
            String addonId,
            boolean isUnregistered
    ) {
        List<Object> result = new ArrayList<>();
        int dexNum = CobblemonBridge.getIntProperty(species, "getNationalPokedexNumber", 9999);
        String baseNumStr = String.format("%04d", Math.max(0, dexNum));

        Set<String> speciesLabels = new LinkedHashSet<>();
        CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(species, "getLabels"), speciesLabels);

        Object stdForm = CobblemonBridge.invokeNoArg(species, "getStandardForm");
        String stdFormName = stdForm != null ? String.valueOf(CobblemonBridge.invokeNoArg(stdForm, "getName")) : "Normal";
        if (stdFormName == null || stdFormName.isBlank()) stdFormName = "Normal";

        // Build base form entry first (0001)
        ResourceLocation baseEntryId = originalEntry != null
                ? CobblemonBridge.getResourceLocation(originalEntry, "getId")
                : spId;
        if (baseEntryId == null) baseEntryId = spId;

        Set<String> baseAspects = new LinkedHashSet<>();
        if (stdForm != null) CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(stdForm, "getAspects"), baseAspects);

        Object baseDexEntry = CobblemonClientBridge.createSingleFormPokedexEntry(
                baseEntryId, spId, stdFormName, Set.of(stdFormName), baseAspects, Set.of()
        );
        if (baseDexEntry != null) {
            result.add(baseDexEntry);
            registerMetadata(baseEntryId, spId, baseNumStr, stdFormName, true, isUnregistered, addonId, speciesLabels, baseAspects);
        }

        // Collect every additional form on the Species (Regional, Mega, Gmax, Battle, Custom Addon Forms)
        List<Object> extraForms = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        seenNames.add(stdFormName.toLowerCase(Locale.ROOT));
        seenNames.add("normal");

        Object formsObj = CobblemonBridge.invokeNoArg(species, "getForms");
        if (formsObj instanceof Iterable<?> it) {
            for (Object f : it) {
                if (f == null) continue;
                String fName = String.valueOf(CobblemonBridge.invokeNoArg(f, "getName"));
                if (fName == null || fName.isBlank()) continue;
                String lower = fName.toLowerCase(Locale.ROOT);
                if (seenNames.contains(lower)) continue;
                if (spId.getPath().equals("spinda") && lower.startsWith("spot")) continue;
                seenNames.add(lower);
                extraForms.add(f);
            }
        }
        extraForms.sort(Comparator.comparing(f -> String.valueOf(CobblemonBridge.invokeNoArg(f, "getName")), String.CASE_INSENSITIVE_ORDER));

        int suffixOrd = 0;
        for (Object formObj : extraForms) {
            String fName = String.valueOf(CobblemonBridge.invokeNoArg(formObj, "getName"));
            suffixOrd++;
            String suffixStr = indexToLetters(suffixOrd);
            String dispNum = baseNumStr + suffixStr;

            Set<String> formLabels = new LinkedHashSet<>(speciesLabels);
            CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(formObj, "getLabels"), formLabels);

            Set<String> formAspects = new LinkedHashSet<>();
            CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(formObj, "getAspects"), formAspects);

            String safePath = (spId.getPath() + "_" + fName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_"));
            ResourceLocation formEntryId = ResourceLocation.fromNamespaceAndPath(spId.getNamespace(), safePath);

            Object formDexEntry = CobblemonClientBridge.createSingleFormPokedexEntry(
                    formEntryId, spId, fName, Set.of(fName), formAspects, Set.of()
            );
            if (formDexEntry != null) {
                result.add(formDexEntry);
                registerMetadata(formEntryId, spId, dispNum, fName, false, isUnregistered, addonId, formLabels, formAspects);
            }
        }
        return result;
    }

    private static void registerFallbackMetadata(Object entry, Object species, ResourceLocation spId, String addonId, boolean isUnreg) {
        ResourceLocation id = CobblemonBridge.getResourceLocation(entry, "getId");
        if (id == null) id = spId;
        int dexNum = species != null ? CobblemonBridge.getIntProperty(species, "getNationalPokedexNumber", 9999) : 9999;
        Set<String> labels = new LinkedHashSet<>();
        if (species != null) CobblemonBridge.collectStrings(CobblemonBridge.invokeNoArg(species, "getLabels"), labels);
        registerMetadata(id, spId, String.format("%04d", Math.max(0, dexNum)), "Normal", true, isUnreg, addonId, labels, Set.of());
    }

    private static void registerMetadata(
            ResourceLocation entryId,
            ResourceLocation speciesId,
            String displayNum,
            String formName,
            boolean isBase,
            boolean isUnregistered,
            String addonId,
            Set<String> labels,
            Set<String> aspects
    ) {
        String key = speciesId.toString() + "#" + (formName == null || formName.isBlank() ? "normal" : formName.toLowerCase(Locale.ROOT));
        List<FormBadgeType> badges = FormBadgeType.detectBadges(formName, isBase, labels, aspects, addonId, isUnregistered);
        EntryMetadata meta = new EntryMetadata(entryId, speciesId, displayNum, formName, key, isBase, isUnregistered, addonId, badges);
        metadataByEntryId.put(entryId, meta);
        metadataByKey.put(key, meta);
    }

    /** Applies the docked Form / Class / Addon filter bar directly onto Cobblemon's native Dex entries list. */
    public static void applyFiltersToDex(ResourceLocation activeDexId, String formFilter, String classFilter, String addonFilter) {
        Map<ResourceLocation, Object> dexMap = CobblemonClientBridge.getDexEntryMap();
        if (dexMap == null) return;

        for (Map.Entry<ResourceLocation, List<Object>> e : flattenedMasterByDex.entrySet()) {
            Object dexDef = dexMap.get(e.getKey());
            if (dexDef == null) continue;
            List<Object> filtered = new ArrayList<>();
            for (Object entry : e.getValue()) {
                EntryMetadata meta = getMetadataForEntry(entry, "Normal");
                if (meta == null || matchesFilter(meta, formFilter, classFilter, addonFilter)) {
                    filtered.add(entry);
                }
            }
            replaceDexEntriesInPlace(dexDef, filtered);
        }
    }

    private static boolean matchesFilter(EntryMetadata meta, String formFilter, String classFilter, String addonFilter) {
        if (!"All".equals(formFilter)) {
            boolean ok = switch (formFilter) {
                case "Base" -> meta.isBaseForm();
                case "Regional" -> meta.badges().contains(FormBadgeType.REGIONAL);
                case "Mega" -> meta.badges().contains(FormBadgeType.MEGA);
                case "Gmax" -> meta.badges().contains(FormBadgeType.GMAX);
                case "Battle" -> meta.badges().contains(FormBadgeType.BATTLE);
                case "Custom" -> meta.badges().contains(FormBadgeType.CUSTOM)
                        || (!meta.isBaseForm() && meta.badges().contains(FormBadgeType.ADDON));
                default -> true;
            };
            if (!ok) return false;
        }
        if (!"All".equals(classFilter)) {
            boolean ok = switch (classFilter) {
                case "Legendary" -> meta.badges().contains(FormBadgeType.LEGENDARY);
                case "Mythical" -> meta.badges().contains(FormBadgeType.MYTHICAL);
                case "Ultra Beast" -> meta.badges().contains(FormBadgeType.ULTRA_BEAST);
                case "Paradox" -> meta.badges().contains(FormBadgeType.PARADOX);
                case "Caught" -> isEntryCaught(meta);
                default -> true;
            };
            if (!ok) return false;
        }
        if (!"All".equals(addonFilter) && !meta.sourceAddonId().equalsIgnoreCase(addonFilter)) {
            return false;
        }
        return true;
    }

    public static boolean isEntryCaught(EntryMetadata meta) {
        if (meta == null) return false;
        if (ACFClientState.isCaughtOverrideActive()) {
            return ACFClientState.isKeyInCaughtOverride(meta.entryKey());
        }
        return CobblemonClientBridge.getClientKnowledgeLevel(meta.speciesId(), meta.formName()) >= 2;
    }

    /**
     * Unlocks all Cobblemon species & forms to VIEW (ENCOUNTERED = full 3D model, no silhouette)
     * in ClientPokedexData while ensuring ONLY genuinely caught Pokemon have CAUGHT (Pokéball icon!).
     * Also enforces the authoritative caught set immediately after /acf pokedex reset or /acf pokedex scan.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void syncClientViewUnlockAndCaughtState() {
        try {
            Object clientDex = CobblemonClientBridge.getClientPokedexData();
            if (clientDex == null) return;
            Object recordsObj = CobblemonBridge.invokeNoArg(clientDex, "getSpeciesRecords");
            if (!(recordsObj instanceof Map rawSpeciesMap)) return;

            Class<?> progressCls = Class.forName("com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress");
            Object NONE = Enum.valueOf((Class<Enum>) progressCls, "NONE");
            Object ENCOUNTERED = Enum.valueOf((Class<Enum>) progressCls, "ENCOUNTERED");
            Object CAUGHT = Enum.valueOf((Class<Enum>) progressCls, "CAUGHT");

            Class<?> speciesRecCls = Class.forName("com.cobblemon.mod.common.api.pokedex.SpeciesDexRecord");
            Class<?> formRecCls = Class.forName("com.cobblemon.mod.common.api.pokedex.FormDexRecord");

            boolean unlockAll = ACFConfig.COMMON.unlockAllPokedexByDefault.get();
            boolean overrideActive = ACFClientState.isCaughtOverrideActive();

            for (EntryMetadata meta : metadataByEntryId.values()) {
                Object speciesRec = rawSpeciesMap.get(meta.speciesId());
                if (speciesRec == null && (unlockAll || overrideActive)) {
                    speciesRec = instantiateNoArg(speciesRecCls);
                    if (speciesRec != null) {
                        CobblemonBridge.setFieldValue(speciesRec, "id", meta.speciesId());
                        rawSpeciesMap.put(meta.speciesId(), speciesRec);
                    }
                }
                if (speciesRec == null) continue;

                Object formRecordsObj = CobblemonBridge.invokeNoArg(speciesRec, "getFormRecords");
                if (!(formRecordsObj instanceof Map rawFormMap)) continue;

                String formKey = (meta.formName() == null || meta.formName().isBlank()) ? "Normal" : meta.formName();
                Object formRec = rawFormMap.get(formKey);
                if (formRec == null) {
                    for (Object k : rawFormMap.keySet()) {
                        if (String.valueOf(k).equalsIgnoreCase(formKey)) {
                            formRec = rawFormMap.get(k);
                            break;
                        }
                    }
                }
                if (formRec == null && (unlockAll || overrideActive)) {
                    formRec = instantiateNoArg(formRecCls);
                    if (formRec != null) {
                        CobblemonBridge.setFieldValue(formRec, "formName", formKey);
                        rawFormMap.put(formKey, formRec);
                    }
                }
                if (formRec == null) continue;

                Object currentKnow = CobblemonBridge.invokeNoArg(formRec, "getKnowledge");
                Object targetKnow;
                if (overrideActive) {
                    boolean caught = ACFClientState.isKeyInCaughtOverride(meta.entryKey());
                    targetKnow = caught ? CAUGHT : (unlockAll ? ENCOUNTERED : NONE);
                } else {
                    boolean alreadyCaught = currentKnow != null && currentKnow.toString().toUpperCase(Locale.ROOT).contains("CAUGHT");
                    if (alreadyCaught) {
                        targetKnow = CAUGHT;
                    } else if (unlockAll) {
                        targetKnow = ENCOUNTERED;
                    } else {
                        targetKnow = currentKnow != null ? currentKnow : NONE;
                    }
                }

                Method setKnow = CobblemonBridge.findCompatibleMethod(formRec.getClass(), "setKnowledge", progressCls);
                if (setKnow != null) {
                    setKnow.invoke(formRec, targetKnow);
                } else {
                    CobblemonBridge.setFieldValue(formRec, "knowledge", targetKnow);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void replaceDexEntriesInPlace(Object dexDef, List<Object> newEntries) {
        try {
            Object existing = CobblemonBridge.invokeNoArg(dexDef, "getEntries");
            if (existing instanceof List<?> rawList) {
                try {
                    @SuppressWarnings("unchecked")
                    List<Object> mutable = (List<Object>) rawList;
                    mutable.clear();
                    mutable.addAll(newEntries);
                    return;
                } catch (UnsupportedOperationException ignored) {}
            }
            CobblemonBridge.setFieldValue(dexDef, "entries", new ArrayList<>(newEntries));
        } catch (Throwable ignored) {}
    }

    private static Object instantiateNoArg(Class<?> cls) {
        try {
            Constructor<?> c = cls.getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolveSourceAddon(ResourceLocation spId, Map<ResourceLocation, String> sourcePackMap, boolean isUnregistered) {
        String detected = sourcePackMap.get(spId);
        if (detected != null && !detected.isBlank()) return detected;
        if (spId.getNamespace().equals("cobblemon")) {
            return isUnregistered ? "Addon Pack" : "Cobblemon";
        }
        return CobblemonBridge.formatPrettyName(spId.getNamespace());
    }

    public static String indexToLetters(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n > 0) {
            n--;
            sb.append((char) ('a' + (n % 26)));
            n /= 26;
        }
        return sb.reverse().toString();
    }

    private NativePokedexMutator() {}
}
