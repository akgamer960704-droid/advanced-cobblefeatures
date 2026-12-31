package com.xoticstudioz.advancedcobblefeatures.client;

/**
 * Generates a cohesive Cobblemon PC UI palette from any channel's chosen RGB color,
 * preserving crisp pixel outlines, highlights, and automatic text contrast.
 */
public record ThemePalette(
        int accentRgb,
        int frameOuter,
        int frameMid,
        int frameInner,
        int frameBorderLight,
        int frameBorderDark,
        int slotBg,
        int slotHover,
        int slotSelected,
        int headerBg,
        int textPrimary,
        int textSecondary
) {
    public static final int[] PRESET_SWATCHES = {
            0x2B84C8, // Classic Cobblemon Blue
            0xD63E4B, // Crimson Red
            0x2FA86E, // Emerald Green
            0x8E4FE0, // Royal Purple
            0xE0A832, // Legendary Gold
            0xE86FA8, // Rose Pink
            0x2AB8B8, // Cyber Cyan
            0xEB7234, // Ember Orange
            0x3B4254, // Obsidian Slate
            0x78C850  // Viridian Lime
    };

    public static ThemePalette fromRgb(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;

        int outer = argb(255, scale(r, 0.36), scale(g, 0.36), scale(b, 0.36));
        int mid = argb(255, scale(r, 0.58), scale(g, 0.58), scale(b, 0.58));
        int inner = argb(255, mix(r, 14, 0.72), mix(g, 20, 0.72), mix(b, 30, 0.72));
        int borderLight = argb(255, mix(r, 255, 0.42), mix(g, 255, 0.42), mix(b, 255, 0.42));
        int borderDark = argb(255, scale(r, 0.20), scale(g, 0.20), scale(b, 0.20));
        int slotBg = argb(235, mix(r, 18, 0.78), mix(g, 26, 0.78), mix(b, 38, 0.78));
        int slotHover = argb(245, mix(r, 220, 0.22), mix(g, 220, 0.22), mix(b, 220, 0.22));
        int slotSel = argb(255, mix(r, 255, 0.50), mix(g, 255, 0.50), mix(b, 255, 0.50));
        int headerBg = argb(255, scale(r, 0.45), scale(g, 0.45), scale(b, 0.45));

        int textPrimary = luminance > 0.78 ? 0xFF141A24 : 0xFFF7FAFF;
        int textSecondary = luminance > 0.78 ? 0xFF2B384A : 0xFFCDE6FF;

        return new ThemePalette(
                rgb & 0xFFFFFF, outer, mid, inner, borderLight, borderDark,
                slotBg, slotHover, slotSel, headerBg, textPrimary, textSecondary
        );
    }

    public static int argb(int a, int r, int g, int b) {
        return ((clamp(a) & 0xFF) << 24)
                | ((clamp(r) & 0xFF) << 16)
                | ((clamp(g) & 0xFF) << 8)
                | (clamp(b) & 0xFF);
    }

    private static int scale(int c, double factor) {
        return clamp((int) Math.round(c * factor));
    }

    private static int mix(int a, int b, double t) {
        return clamp((int) Math.round(a * (1.0 - t) + b * t));
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
