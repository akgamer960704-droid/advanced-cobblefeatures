package com.xoticstudioz.advancedcobblefeatures.network;

import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import com.xoticstudioz.advancedcobblefeatures.data.CustomBioSavedData;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelSavedData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ACFNetwork {

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");

        registrar.playToClient(
                ACFPayloads.S2CSyncPCChannelsPayload.TYPE,
                ACFPayloads.S2CSyncPCChannelsPayload.CODEC,
                ACFNetwork::handleS2CSyncPCChannels
        );
        registrar.playToClient(
                ACFPayloads.S2CSyncCustomBiosPayload.TYPE,
                ACFPayloads.S2CSyncCustomBiosPayload.CODEC,
                ACFNetwork::handleS2CSyncCustomBios
        );
        registrar.playToClient(
                ACFPayloads.S2CSyncCaughtRegistryPayload.TYPE,
                ACFPayloads.S2CSyncCaughtRegistryPayload.CODEC,
                ACFNetwork::handleS2CSyncCaughtRegistry
        );

        registrar.playToServer(
                ACFPayloads.C2SChannelActionPayload.TYPE,
                ACFPayloads.C2SChannelActionPayload.CODEC,
                ACFNetwork::handleC2SChannelAction
        );
        registrar.playToServer(
                ACFPayloads.C2SMovePokemonToChannelPayload.TYPE,
                ACFPayloads.C2SMovePokemonToChannelPayload.CODEC,
                ACFNetwork::handleC2SMoveToChannel
        );
        registrar.playToServer(
                ACFPayloads.C2SSaveCustomBioPayload.TYPE,
                ACFPayloads.C2SSaveCustomBioPayload.CODEC,
                ACFNetwork::handleC2SSaveCustomBio
        );
    }

    private static void handleS2CSyncPCChannels(ACFPayloads.S2CSyncPCChannelsPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyPCChannels(payload));
    }

    private static void handleS2CSyncCustomBios(ACFPayloads.S2CSyncCustomBiosPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyCustomBios(payload.canEditBios(), payload.bios()));
    }

    private static void handleS2CSyncCaughtRegistry(ACFPayloads.S2CSyncCaughtRegistryPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyCaughtOverride(payload.overrideActive(), payload.caughtEntryKeys()));
    }

    private static void handleC2SChannelAction(ACFPayloads.C2SChannelActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PCChannelSavedData data = PCChannelSavedData.get(player.server);
            String toast = "";
            String targetChannel = data.getLastChannelId(player.getUUID());
            boolean openNativeNow = false;

            switch (payload.action()) {
                case "CREATE" -> {
                    PCChannelData created = data.createChannel(
                            player, payload.name(), payload.nameColorRgb(), payload.intParam()
                    );
                    if (created != null) {
                        targetChannel = created.getId();
                        toast = "Created channel '" + created.getName() + "'";
                        openNativeNow = true;
                    } else {
                        toast = "Channel limit reached.";
                    }
                }
                case "UPDATE" -> {
                    if (data.updateChannel(player, payload.channelId(), payload.name(),
                            payload.nameColorRgb(), payload.intParam())) {
                        targetChannel = payload.channelId();
                        toast = "Updated channel.";
                        // If updating the active custom channel box count, reopen native PCStore so box count updates
                        if (targetChannel.equals(data.getLastChannelId(player.getUUID()))
                                && !PCChannelData.MAIN_CHANNEL_ID.equals(targetChannel)) {
                            openNativeNow = true;
                        }
                    }
                }
                case "DELETE" -> {
                    boolean wasActive = payload.channelId().equals(data.getLastChannelId(player.getUUID()));
                    String err = data.deleteChannel(player, payload.channelId());
                    toast = (err == null) ? "Channel deleted." : err;
                    targetChannel = data.getLastChannelId(player.getUUID());
                    if (err == null && wasActive) {
                        openNativeNow = true;
                    }
                }
                case "REORDER" -> {
                    data.reorderChannel(player.getUUID(), payload.channelId(), payload.intParam());
                }
                case "SWITCH" -> {
                    // Save previous channel's box index if supplied in payload.name as "prevId:prevBox"
                    if (payload.name() != null && payload.name().contains(":")) {
                        String[] parts = payload.name().split(":", 2);
                        try {
                            data.setLastVisited(player.getUUID(), parts[0], Integer.parseInt(parts[1]));
                        } catch (NumberFormatException ignored) {}
                    }
                    targetChannel = payload.channelId();
                    openNativeNow = true;
                }
                case "SET_BOX" -> {
                    data.setLastVisited(player.getUUID(), payload.channelId(), payload.intParam());
                    targetChannel = payload.channelId();
                }
                case "REQUEST_SYNC" -> {
                    if (!payload.channelId().isBlank()) {
                        targetChannel = payload.channelId();
                    }
                }
                default -> {}
            }

            // Always push updated channel list first, then open native Cobblemon PCGUI if switching
            syncPlayerPCChannels(player, targetChannel, toast);
            if (openNativeNow) {
                data.openChannelNative(player, targetChannel);
            }
        });
    }

    private static void handleC2SMoveToChannel(ACFPayloads.C2SMovePokemonToChannelPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PCChannelSavedData data = PCChannelSavedData.get(player.server);
            String msg = data.movePokemonBetweenChannels(
                    player, payload.sourceChannelId(), payload.sourceBox(), payload.sourceSlot(), payload.destChannelId()
            );
            syncPlayerPCChannels(player, payload.sourceChannelId(), msg);
        });
    }

    private static void handleC2SSaveCustomBio(ACFPayloads.C2SSaveCustomBioPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (!canPlayerEditBios(player)) {
                player.sendSystemMessage(Component.translatable("acf.pokedex.bio.no_permission"));
                return;
            }
            CustomBioSavedData bioData = CustomBioSavedData.get(player.server);
            bioData.setBio(payload.entryKey(), payload.bioText());
            broadcastCustomBios(player.server);
        });
    }

    public static boolean canPlayerEditBios(ServerPlayer player) {
        MinecraftServer server = player.server;
        if (server.isDedicatedServer() || server.getPlayerCount() > 1) {
            if (ACFConfig.COMMON.requireOpForBioEditInMultiplayer.get()) {
                return player.hasPermissions(2);
            }
        }
        return true;
    }

    public static void syncPlayerOnLogin(ServerPlayer player) {
        PCChannelSavedData pcData = PCChannelSavedData.get(player.server);
        syncPlayerPCChannels(player, pcData.getLastChannelId(player.getUUID()), "");

        CustomBioSavedData bioData = CustomBioSavedData.get(player.server);
        PacketDistributor.sendToPlayer(
                player,
                new ACFPayloads.S2CSyncCustomBiosPayload(canPlayerEditBios(player), bioData.getAllBios())
        );
    }

    public static void broadcastCustomBios(MinecraftServer server) {
        CustomBioSavedData bioData = CustomBioSavedData.get(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PacketDistributor.sendToPlayer(
                    p,
                    new ACFPayloads.S2CSyncCustomBiosPayload(canPlayerEditBios(p), bioData.getAllBios())
            );
        }
    }

    public static void syncPlayerPCChannels(ServerPlayer player, String activeChannelId, String toast) {
        PCChannelSavedData data = PCChannelSavedData.get(player.server);
        PacketDistributor.sendToPlayer(player, new ACFPayloads.S2CSyncPCChannelsPayload(
                data.getLastChannelId(player.getUUID()),
                activeChannelId,
                data.buildSummaries(player),
                toast
        ));
    }

    private ACFNetwork() {}
}
