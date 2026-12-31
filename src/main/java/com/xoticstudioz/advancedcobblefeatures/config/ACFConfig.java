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
                    .comment("Maximum number of boxes (pages) allowed in each custom PC channel (1..50).")
                    .defineInRange("maxBoxesPerChannel", 50, 1, 50);
            maxChannelsPerPlayer = builder
                    .comment("Maximum number of custom PC channels a single player can create.")
                    .defineInRange("maxChannelsPerPlayer", 32, 1, 100);
            builder.pop();

            builder.push("pokedex");
            unlockAllPokedexByDefault = builder
                    .comment("If true, all Cobblemon & forms in the native Pokedex are unlocked to view by default while keeping true Caught Pokeball badges intact.")
                    .define("unlockAllPokedexByDefault", true);
            requireOpForBioEditInMultiplayer = builder
                    .comment("If true, only server admins (OP level 2+) can edit custom Pokedex bios on multiplayer servers.")
                    .define("requireOpForBioEditInMultiplayer", true);
            builder.pop();
        }
    }

    public static final class Client {
        public final ModConfigSpec.BooleanValue restoreLastVisitedChannelOnOpen;
        public final ModConfigSpec.BooleanValue flattenPokedexForms;

        Client(ModConfigSpec.Builder builder) {
            builder.push("ui");
            restoreLastVisitedChannelOnOpen = builder
                    .comment("Reopen the native PC on the exact channel and box page you last visited.")
                    .define("restoreLastVisitedChannelOnOpen", true);
            flattenPokedexForms = builder
                    .comment("Flatten all species forms (Regional, Mega, Gmax, Battle, Addon) into 0001a, 0001b... entries in the native Pokedex.")
                    .define("flattenPokedexForms", true);
            builder.pop();
        }
    }

    private ACFConfig() {}
}
