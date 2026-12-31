package com.xoticstudioz.advancedcobblefeatures.network;

import com.xoticstudioz.advancedcobblefeatures.client.ACFClientState;
import com.xoticstudioz.advancedcobblefeatures.compat.CobblemonBridge;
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
        PayloadRegistrar registrar = event.registrar("1");

        // Server -> Client
        registrar.playToClient(
                ACFPayloads.S2CSyncPCStatePayload.TYPE,
                ACFPayloads.S2CSyncPCStatePayload.CODEC,
                ACFNetwork::handleS2CSyncPCState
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

        // Client -> Server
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
                ACFPayloads.C2SCustomSlotActionPayload.TYPE,
                ACFPayloads.C2SCustomSlotActionPayload.CODEC,
                ACFNetwork::handleC2SCustomSlotAction
        );
        registrar.playToServer(
                ACFPayloads.C2SSaveCustomBioPayload.TYPE,
                ACFPayloads.C2SSaveCustomBioPayload.CODEC,
                ACFNetwork::handleC2SSaveCustomBio
        );
    }

    // ---------------------------------------------------------
    // Client Handlers
    // ---------------------------------------------------------
    private static void handleS2CSyncPCState(ACFPayloads.S2CSyncPCStatePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyPCState(payload));
    }

    private static void handleS2CSyncCustomBios(ACFPayloads.S2CSyncCustomBiosPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyCustomBios(payload.canEditBios(), payload.bios()));
    }

    private static void handleS2CSyncCaughtRegistry(ACFPayloads.S2CSyncCaughtRegistryPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ACFClientState.applyCaughtOverride(payload.overrideActive(), payload.caughtEntryKeys()));
    }

    // ---------------------------------------------------------
    // Server Handlers
    // ---------------------------------------------------------
    private static void handleC2SChannelAction(ACFPayloads.C2SChannelActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PCChannelSavedData data = PCChannelSavedData.get(player.server);
            String toast = "";
            String targetChannel = data.getLastChannelId(player.getUUID());

            switch (payload.action()) {
                case "CREATE" -> {
                    PCChannelData created = data.createChannel(
                            player.getUUID(), payload.name(), payload.colorRgb(),
                            payload.useVanillaTheme(), payload.intParam()
                    );
                    if (created != null) {
                        data.setLastVisited(player.getUUID(), created.getId(), 0);
                        targetChannel = created.getId();
                        toast = "Created channel '" + created.getName() + "'";
                    } else {
                        toast = "Channel limit reached.";
                    }
                }
                case "UPDATE" -> {
                    if (data.updateChannel(player.getUUID(), payload.channelId(), payload.name(),
                            payload.colorRgb(), payload.useVanillaTheme(), payload.intParam())) {
                        targetChannel = payload.channelId();
                        toast = "Updated channel settings.";
                    }
                }
                case "DELETE" -> {
                    String err = data.deleteChannel(player.getUUID(), payload.channelId());
                    toast = (err == null) ? "Channel deleted." : err;
                    targetChannel = data.getLastChannelId(player.getUUID());
                }
                case "REORDER" -> {
                    data.reorderChannel(player.getUUID(), payload.channelId(), payload.intParam());
                }
                case "SWITCH" -> {
                    PCChannelData ch = data.getChannel(player.getUUID(), payload.channelId());
                    if (ch != null) {
                        data.setLastVisited(player.getUUID(), ch.getId(), ch.getLastBoxIndex());
                        targetChannel = ch.getId();
                        if (ch.isMainChannel() && payload.intParam() == 1) {
                            CobblemonBridge.openVanillaPCForPlayer(player);
                        }
                    }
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
            syncPlayerPCState(player, targetChannel, toast);
        });
    }

    private static void handleC2SMoveToChannel(ACFPayloads.C2SMovePokemonToChannelPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PCChannelSavedData data = PCChannelSavedData.get(player.server);
            String msg = data.movePokemonBetweenChannels(
                    player, payload.sourceChannelId(), payload.sourceBox(), payload.sourceSlot(), payload.destChannelId()
            );
            syncPlayerPCState(player, payload.sourceChannelId(), msg);
        });
    }

    private static void handleC2SCustomSlotAction(ACFPayloads.C2SCustomSlotActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            PCChannelSavedData data = PCChannelSavedData.get(player.server);
            if (payload.withParty()) {
                data.swapCustomSlotWithParty(player, payload.channelId(), payload.boxA(), payload.slotA(), payload.slotB());
            } else {
                data.swapCustomSlots(player.getUUID(), payload.channelId(), payload.boxA(), payload.slotA(), payload.boxB(), payload.slotB());
            }
            syncPlayerPCState(player, payload.channelId(), "");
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

    // ---------------------------------------------------------
    // Sync Utilities
    // ---------------------------------------------------------
    public static boolean canPlayerEditBios(ServerPlayer player) {
        MinecraftServer server = player.server;
        // Dedicated / multiplayer server: strictly admin (OP level 2+)
        if (server.isDedicatedServer() || server.getPlayerCount() > 1) {
            if (ACFConfig.COMMON.requireOpForBioEditInMultiplayer.get()) {
                return player.hasPermissions(2);
            }
        }
        // Singleplayer host is always allowed to edit their world's bios
        return true;
    }

    public static void syncPlayerOnLogin(ServerPlayer player) {
        PCChannelSavedData pcData = PCChannelSavedData.get(player.server);
        syncPlayerPCState(player, pcData.getLastChannelId(player.getUUID()), "");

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

    public static void syncPlayerPCState(ServerPlayer player, String activeChannelId, String toast) {
        PCChannelSavedData data = PCChannelSavedData.get(player.server);
        PCChannelData active = data.getChannel(player.getUUID(), activeChannelId);
        int activeBox = active != null ? active.getLastBoxIndex() : 0;

        PacketDistributor.sendToPlayer(player, new ACFPayloads.S2CSyncPCStatePayload(
                data.getLastChannelId(player.getUUID()),
                active != null ? active.getId() : PCChannelData.MAIN_CHANNEL_ID,
                activeBox,
                data.buildSummaries(player),
                active != null ? data.buildBoxViews(player, active.getId(), activeBox) : java.util.List.of(),
                CobblemonBridge.getPartySummaries(player),
                toast
        ));
    }

    private ACFNetwork() {}
}
