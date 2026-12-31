package com.xoticstudioz.advancedcobblefeatures.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ACFConfig {
    public static final ModConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    public static final ModConfigSpec CLIENT_SPEC;
    public static final Client CLIENT;

    static {
        ModConfigSpec.Builder commonBuilder = new ModConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ModConfigSpec.Builder clientBuilder = new ModConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    public static final class Common {
        public final ModConfigSpec.IntValue maxBoxesPerChannel;
        public final ModConfigSpec.IntValue maxChannelsPerPlayer;
        public final ModConfigSpec.BooleanValue unlockAllPokedexByDefault;
        public final ModConfigSpec.BooleanValue requireOpForBioEditInMultiplayer;

        Common(ModConfigSpec.Builder builder) {
            builder.push("pc");
            maxBoxesPerChannel = builder
                    .comment("Maximum number of pages (boxes) allowed in each custom PC channel (1..50).")
                    .defineInRange("maxBoxesPerChannel", 50, 1, 50);
            maxChannelsPerPlayer = builder
                    .comment("Maximum number of custom PC channels a single player can create.")
                    .defineInRange("maxChannelsPerPlayer", 32, 1, 100);
            builder.pop();

            builder.push("pokedex");
            unlockAllPokedexByDefault = builder
                    .comment("If true, all Cobblemon & forms in the Pokedex are unlocked to view by default while keeping true Seen/Caught marks intact.")
                    .define("unlockAllPokedexByDefault", true);
            requireOpForBioEditInMultiplayer = builder
                    .comment("If true, only server admins (OP level 2+) can edit custom Pokedex bios on multiplayer servers.")
                    .define("requireOpForBioEditInMultiplayer", true);
            builder.pop();
        }
    }

    public static final class Client {
        public final ModConfigSpec.BooleanValue useAdvancedPokedexScreen;
        public final ModConfigSpec.BooleanValue restoreLastVisitedChannelOnOpen;
        public final ModConfigSpec.DoubleValue mainPcThemeOverlayOpacity;

        Client(ModConfigSpec.Builder builder) {
            builder.push("ui");
            useAdvancedPokedexScreen = builder
                    .comment("Open the Advanced CobbleFeatures Pokedex automatically (includes a 1-click toggle back to Vanilla Dex).")
                    .define("useAdvancedPokedexScreen", true);
            restoreLastVisitedChannelOnOpen = builder
                    .comment("Reopen the PC on the exact channel and page you last visited.")
                    .define("restoreLastVisitedChannelOnOpen", true);
            mainPcThemeOverlayOpacity = builder
                    .comment("Tint opacity applied over Cobblemon's Main PC frame when a custom color is selected (0.0 - 0.65).")
                    .defineInRange("mainPcThemeOverlayOpacity", 0.32, 0.0, 0.65);
            builder.pop();
        }
    }

    private ACFConfig() {}
}
