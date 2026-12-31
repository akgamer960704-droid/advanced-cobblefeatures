package com.xoticstudioz.advancedcobblefeatures.client.pokedex;

import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.client.CobblemonClientBridge;
import com.xoticstudioz.advancedcobblefeatures.data.FormBadgeType;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Expands every Cobblemon species and all its forms (Regional, Mega, Gmax, Battle, Custom Addon)
 * into individual sequential entries: 0001, 0001a, 0001b... right before 0002.
 * Separates species missing from Cobblemon's vanilla dexes into the Unregistered category.
 */
public final class DexEntryFlattener {

    public record FlattenedDexEntry(
            String displayDexNumber, // e.g., "0001", "0001a", "0006b"
            int baseDexNumber,
            int formOrdinal,
            String entryKey,         // e.g., "cobblemon:charizard#mega-x"
            ResourceLocation speciesId,
            String speciesName,
            String formName,
            String displayName,
            boolean isBaseForm,
            boolean isUnregistered,
            String sourceAddonId,
            List<String> types,
            Set<String> aspects,
            Map<String, Integer> baseStats,
            List<String> abilities,
            List<String> moves,
            String defaultBio,
            List<FormBadgeType> badges,
            Object rawSpeciesRef
    ) {
        public boolean isCaught() {
            if (ACFClientState.isCaughtOverrideActive()) {
                return ACFClientState.isKeyInCaughtOverride(entryKey);
            }
            return CobblemonClientBridge.getClientPokedexKnowledgeLevel(speciesId, formName) >= 2;
        }

        public boolean isSeen() {
            if (isCaught()) return true;
            if (ACFClientState.isCaughtOverrideActive()) return false;
            return CobblemonClientBridge.getClientPokedexKnowledgeLevel(speciesId, formName) >= 1;
        }

        public String resolvedBio() {
            String custom = ACFClientState.getCustomBio(entryKey);
            if (custom != null && !custom.isBlank()) return custom;
            return defaultBio == null ? "" : defaultBio;
        }

        public boolean hasBadge(FormBadgeType type) {
            return badges.contains(type);
        }
    }

    public static List<FlattenedDexEntry> buildFlattenedEntries() {
        List<CobblemonClientBridge.SpeciesFormSnapshot> raw = CobblemonClientBridge.collectAllSpeciesAndForms();

        // Group by species so base form is always 0001 and additional forms immediately follow as 0001a, 0001b...
        Map<ResourceLocation, List<CobblemonClientBridge.SpeciesFormSnapshot>> bySpecies = new LinkedHashMap<>();
        for (CobblemonClientBridge.SpeciesFormSnapshot snap : raw) {
            bySpecies.computeIfAbsent(snap.speciesId(), k -> new ArrayList<>()).add(snap);
        }

        // Sort species groups by National Dex number, then species name
        List<List<CobblemonClientBridge.SpeciesFormSnapshot>> groups = new ArrayList<>(bySpecies.values());
        groups.sort(Comparator
                .comparingInt((List<CobblemonClientBridge.SpeciesFormSnapshot> g) -> g.get(0).nationalDexNumber())
                .thenComparing(g -> g.get(0).speciesName(), String.CASE_INSENSITIVE_ORDER));

        List<FlattenedDexEntry> out = new ArrayList<>();
        for (List<CobblemonClientBridge.SpeciesFormSnapshot> group : groups) {
            // Base form first, then alphabetical forms
            group.sort(Comparator
                    .comparing((CobblemonClientBridge.SpeciesFormSnapshot s) -> !s.isBaseForm())
                    .thenComparing(s -> s.formName() == null ? "" : s.formName(), String.CASE_INSENSITIVE_ORDER));

            int suffixCounter = 0;
            for (CobblemonClientBridge.SpeciesFormSnapshot s : group) {
                String baseNum = String.format("%04d", Math.max(0, s.nationalDexNumber()));
                String displayNum;
                int ord;
                if (s.isBaseForm()) {
                    displayNum = baseNum;
                    ord = 0;
                } else {
                    ord = ++suffixCounter;
                    displayNum = baseNum + indexToLetters(ord);
                }

                List<FormBadgeType> badges = FormBadgeType.detectBadges(
                        s.formName(), s.isBaseForm(), s.labels(), s.aspects(),
                        s.sourceAddonId(), s.isUnregisteredInVanillaDex()
                );

                out.add(new FlattenedDexEntry(
                        displayNum, s.nationalDexNumber(), ord, s.entryKey(),
                        s.speciesId(), s.speciesName(), s.formName(), s.displayFormName(),
                        s.isBaseForm(), s.isUnregisteredInVanillaDex(), s.sourceAddonId(),
                        s.types(), s.aspects(), s.baseStats(), s.abilities(), s.sampleMoves(),
                        s.defaultBio(), badges, s.rawSpeciesRef()
                ));
            }
        }
        return out;
    }

    /** Converts 1 -> "a", 2 -> "b", ..., 26 -> "z", 27 -> "aa", 28 -> "ab". */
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

    public static List<String> collectDistinctAddons(List<FlattenedDexEntry> entries) {
        Set<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (FlattenedDexEntry e : entries) {
            if (e.sourceAddonId() != null && !e.sourceAddonId().isBlank()) {
                set.add(e.sourceAddonId());
            }
        }
        List<String> list = new ArrayList<>();
        list.add("All");
        list.addAll(set);
        return list;
    }

    private DexEntryFlattener() {}
}
