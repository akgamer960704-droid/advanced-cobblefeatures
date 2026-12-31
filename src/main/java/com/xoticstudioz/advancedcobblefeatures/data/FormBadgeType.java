package com.xoticstudioz.advancedcobblefeatures.data;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum FormBadgeType {
    MEGA("mega", "Mega", "acf.badge.mega", 0xFFD966FF, true),
    GMAX("gmax", "Gmax", "acf.badge.gmax", 0xFFFF4D73, true),
    REGIONAL("regional", "Regional", "acf.badge.regional", 0xFF39B5E0, true),
    BATTLE("battle", "Battle", "acf.badge.battle", 0xFFE6B84C, true),
    CUSTOM("custom", "Custom", "acf.badge.custom", 0xFF3CE0B0, true),

    LEGENDARY("legendary", "Legendary", "acf.badge.legendary", 0xFFFFC933, false),
    MYTHICAL("mythical", "Mythical", "acf.badge.mythical", 0xFFFF7AE6, false),
    ULTRA_BEAST("ultrabeast", "Ultra Beast", "acf.badge.ultrabeast", 0xFFA666FF, false),
    PARADOX("paradox", "Paradox", "acf.badge.paradox", 0xFFFF9640, false),
    ADDON("addon", "Addon", "acf.badge.addon", 0xFF5C9BFF, false);

    private final String id;
    private final String shortLabel;
    private final String translationKey;
    private final int accentColor;
    private final boolean formCategory;
    private final ResourceLocation iconTexture;

    FormBadgeType(String id, String shortLabel, String translationKey, int accentColor, boolean formCategory) {
        this.id = id;
        this.shortLabel = shortLabel;
        this.translationKey = translationKey;
        this.accentColor = accentColor;
        this.formCategory = formCategory;
        this.iconTexture = ResourceLocation.fromNamespaceAndPath(
                AdvancedCobbleFeatures.MOD_ID, "textures/gui/badge_" + id + ".png"
        );
    }

    public String getId() {
        return id;
    }

    public String getShortLabel() {
        return shortLabel;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public int getAccentColor() {
        return accentColor;
    }

    public boolean isFormCategory() {
        return formCategory;
    }

    public ResourceLocation getIconTexture() {
        return iconTexture;
    }

    public static List<FormBadgeType> detectBadges(
            String formName,
            boolean isBaseForm,
            Set<String> labels,
            Set<String> aspects,
            String sourceAddonId,
            boolean isUnregistered
    ) {
        List<FormBadgeType> result = new ArrayList<>();
        String fn = formName == null ? "" : formName.toLowerCase(Locale.ROOT);

        boolean mega = containsAny(labels, "mega", "primal")
                || containsAny(aspects, "mega", "mega_x", "mega_y", "primal")
                || fn.contains("mega") || fn.contains("primal");
        boolean gmax = containsAny(labels, "gmax", "gigantamax", "eternamax")
                || containsAny(aspects, "gmax", "gigantamax")
                || fn.contains("gmax") || fn.contains("gigantamax");
        boolean regional = containsAny(labels, "alolan", "alola", "galarian", "galar", "hisuian", "hisui", "paldean", "paldea", "regional")
                || containsAny(aspects, "alolan", "galarian", "hisuian", "paldean")
                || fn.contains("alola") || fn.contains("galar") || fn.contains("hisui") || fn.contains("paldea");
        boolean battle = containsAny(labels, "battle", "totem", "ash", "crowned", "origin", "therian", "zen", "blade", "school", "busted", "complete", "hero", "noice", "hangry", "stellar", "terastal")
                || fn.contains("battle") || fn.contains("crowned") || fn.contains("origin")
                || fn.contains("therian") || fn.contains("zen") || fn.contains("complete")
                || fn.contains("blade") || fn.contains("ash") || fn.contains("unbound")
                || fn.contains("black") || fn.contains("white") || fn.contains("dusk")
                || fn.contains("dawn") || fn.contains("ultra") || fn.contains("apex");

        if (mega) result.add(MEGA);
        if (gmax) result.add(GMAX);
        if (regional) result.add(REGIONAL);
        if (battle && !mega && !gmax) result.add(BATTLE);

        if (!isBaseForm && !mega && !gmax && !regional && !battle) {
            result.add(CUSTOM);
        }

        if (containsAny(labels, "legendary", "restricted")) {
            result.add(LEGENDARY);
        }
        if (containsAny(labels, "mythical")) {
            result.add(MYTHICAL);
        }
        if (containsAny(labels, "ultra_beast", "ultrabeast")) {
            result.add(ULTRA_BEAST);
        }
        if (containsAny(labels, "paradox")) {
            result.add(PARADOX);
        }

        boolean isAddon = isUnregistered
                || containsAny(labels, "custom", "fakemon")
                || (sourceAddonId != null && !sourceAddonId.equalsIgnoreCase("cobblemon") && !sourceAddonId.equalsIgnoreCase("minecraft"));
        if (isAddon) {
            result.add(ADDON);
        }

        return result;
    }

    private static boolean containsAny(Set<String> set, String... keys) {
        if (set == null || set.isEmpty()) return false;
        for (String item : set) {
            if (item == null) continue;
            String lower = item.toLowerCase(Locale.ROOT);
            for (String k : keys) {
                if (lower.equals(k) || lower.contains(k)) {
                    return true;
                }
            }
        }
        return false;
    }
}
