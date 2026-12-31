package com.xoticstudioz.advancedcobblefeatures.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.xoticstudioz.advancedcobblefeatures.data.CustomBioSavedData;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelSavedData;
import com.xoticstudioz.advancedcobblefeatures.data.PokedexSyncService;
import com.xoticstudioz.advancedcobblefeatures.network.ACFNetwork;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class ACFCommands {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = buildRoot("acf");
        dispatcher.register(root);
        dispatcher.register(buildRoot("cobblefeatures"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildRoot(String literal) {
        return Commands.literal(literal)
                .then(Commands.literal("pokedex")
                        // /acf pokedex reset [player]
                        .then(Commands.literal("reset")
                                .executes(ctx -> executeReset(ctx.getSource(), ctx.getSource().getPlayerOrException()))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .requires(src -> src.hasPermission(2))
                                        .executes(ctx -> executeReset(ctx.getSource(), EntityArgument.getPlayer(ctx, "target")))
                                )
                        )
                        // /acf pokedex scan [player]
                        .then(Commands.literal("scan")
                                .executes(ctx -> executeScan(ctx.getSource(), ctx.getSource().getPlayerOrException()))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .requires(src -> src.hasPermission(2))
                                        .executes(ctx -> executeScan(ctx.getSource(), EntityArgument.getPlayer(ctx, "target")))
                                )
                        )
                        // /acf pokedex setbio <entryKey> <text> (Admin only)
                        .then(Commands.literal("setbio")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("entryKey", StringArgumentType.string())
                                        .then(Commands.argument("bio", StringArgumentType.greedyString())
                                                .executes(ctx -> {
                                                    String key = StringArgumentType.getString(ctx, "entryKey");
                                                    String bio = StringArgumentType.getString(ctx, "bio");
                                                    CustomBioSavedData.get(ctx.getSource().getServer()).setBio(key, bio);
                                                    ACFNetwork.broadcastCustomBios(ctx.getSource().getServer());
                                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                                            "§a[Advanced CobbleFeatures]§r Updated custom Pokédex bio for §b" + key), true);
                                                    return 1;
                                                })
                                        )
                                )
                        )
                )
                .then(Commands.literal("pc")
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PCChannelSavedData data = PCChannelSavedData.get(player.server);
                                    List<PCChannelData.ChannelSummary> list = data.buildSummaries(player);
                                    player.sendSystemMessage(Component.literal("§b[Advanced CobbleFeatures] Your PC Channels:"));
                                    for (PCChannelData.ChannelSummary ch : list) {
                                        String hex = String.format("#%06X", ch.colorRgb());
                                        player.sendSystemMessage(Component.literal(
                                                " §7• §f" + ch.name() + " §8(" + hex + ") §7— "
                                                        + ch.usedSlots() + "/" + ch.totalSlots()
                                                        + " Pokémon (" + ch.maxBoxes() + " pages)"
                                        ));
                                    }
                                    return 1;
                                })
                        )
                        .then(Commands.literal("channel")
                                .then(Commands.literal("create")
                                        .then(Commands.argument("name", StringArgumentType.string())
                                                .executes(ctx -> createChannelCmd(
                                                        ctx.getSource().getPlayerOrException(),
                                                        StringArgumentType.getString(ctx, "name"),
                                                        "#2B84C8", 50))
                                                .then(Commands.argument("colorHex", StringArgumentType.string())
                                                        .executes(ctx -> createChannelCmd(
                                                                ctx.getSource().getPlayerOrException(),
                                                                StringArgumentType.getString(ctx, "name"),
                                                                StringArgumentType.getString(ctx, "colorHex"), 50))
                                                        .then(Commands.argument("boxes", IntegerArgumentType.integer(1, 50))
                                                                .executes(ctx -> createChannelCmd(
                                                                        ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "name"),
                                                                        StringArgumentType.getString(ctx, "colorHex"),
                                                                        IntegerArgumentType.getInteger(ctx, "boxes")))
                                                        )
                                                )
                                        )
                                )
                        )
                );
    }

    private static int executeReset(CommandSourceStack source, ServerPlayer target) {
        PokedexSyncService.resetPokedex(target);
        source.sendSuccess(() -> Component.literal(
                "§a[Advanced CobbleFeatures]§r Reset all Seen & Captured Pokédex entries for §e"
                        + target.getGameProfile().getName()
                        + "§r. All Pokémon in party and PC channels remain untouched."
        ), true);
        return 1;
    }

    private static int executeScan(CommandSourceStack source, ServerPlayer target) {
        PokedexSyncService.ScanReport report = PokedexSyncService.scanOwnedAndSync(target);
        source.sendSuccess(() -> Component.literal(
                "§a[Advanced CobbleFeatures]§r Scanned §b" + report.totalPokemonScanned()
                        + "§r Pokémon across Party, Main PC & Custom PC Channels for §e"
                        + target.getGameProfile().getName()
                        + "§r. Marked §6" + report.uniqueFormsMarked()
                        + "§r owned entries with the Pokéball badge (unowned entries cleared)."
        ), true);
        return 1;
    }

    private static int createChannelCmd(ServerPlayer player, String name, String colorHex, int boxes) {
        int rgb = parseHex(colorHex, 0x2B84C8);
        PCChannelSavedData data = PCChannelSavedData.get(player.server);
        PCChannelData created = data.createChannel(player.getUUID(), name, rgb, false, boxes);
        if (created == null) {
            player.sendSystemMessage(Component.literal("§c[Advanced CobbleFeatures]§r Maximum PC channel limit reached."));
            return 0;
        }
        ACFNetwork.syncPlayerPCState(player, created.getId(), "Created channel '" + created.getName() + "'");
        player.sendSystemMessage(Component.literal(
                "§a[Advanced CobbleFeatures]§r Created PC channel §b" + created.getName()
                        + "§r (" + created.getMaxBoxes() + " pages)."
        ));
        return 1;
    }

    private static int parseHex(String hex, int fallback) {
        try {
            String clean = hex.trim().replace("#", "");
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (Exception e) {
            return fallback;
        }
    }

    private ACFCommands() {}
}
