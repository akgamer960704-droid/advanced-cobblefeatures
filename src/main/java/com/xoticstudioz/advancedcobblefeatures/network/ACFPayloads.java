package com.xoticstudioz.advancedcobblefeatures.network;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.data.PCChannelData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ACFPayloads {

    // 1. S2C: Channel Directory & Active Channel Metadata (Cobblemon itself syncs the actual PCStore!)
    public record S2CSyncPCChannelsPayload(
            String lastChannelId,
            String activeChannelId,
            List<PCChannelData.ChannelSummary> channels,
            String statusToast
    ) implements CustomPacketPayload {
        public static final Type<S2CSyncPCChannelsPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "s2c_sync_pc_channels")
        );

        public static final StreamCodec<FriendlyByteBuf, S2CSyncPCChannelsPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.lastChannelId);
                    buf.writeUtf(p.activeChannelId);
                    buf.writeVarInt(p.channels.size());
                    for (PCChannelData.ChannelSummary c : p.channels) {
                        buf.writeUtf(c.id());
                        buf.writeUtf(c.storeUuidStr());
                        buf.writeUtf(c.name());
                        buf.writeInt(c.nameColorRgb());
                        buf.writeVarInt(c.maxBoxes());
                        buf.writeVarInt(c.lastBoxIndex());
                        buf.writeVarInt(c.orderIndex());
                        buf.writeBoolean(c.mainChannel());
                        buf.writeVarInt(c.usedSlots());
                        buf.writeVarInt(c.totalSlots());
                    }
                    buf.writeUtf(p.statusToast == null ? "" : p.statusToast);
                },
                buf -> {
                    String lastId = buf.readUtf();
                    String activeId = buf.readUtf();
                    int chCount = buf.readVarInt();
                    List<PCChannelData.ChannelSummary> channels = new ArrayList<>(chCount);
                    for (int i = 0; i < chCount; i++) {
                        channels.add(new PCChannelData.ChannelSummary(
                                buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readInt(),
                                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                                buf.readVarInt(), buf.readVarInt()
                        ));
                    }
                    String toast = buf.readUtf();
                    return new S2CSyncPCChannelsPayload(lastId, activeId, channels, toast);
                }
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // 2. C2S: Channel CRUD / Reorder / Native Switch / Remember Last Box
    public record C2SChannelActionPayload(
            String action, // CREATE, UPDATE, DELETE, REORDER, SWITCH, SET_BOX, REQUEST_SYNC
            String channelId,
            String name,
            int nameColorRgb,
            int intParam
    ) implements CustomPacketPayload {
        public static final Type<C2SChannelActionPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "c2s_channel_action")
        );

        public static final StreamCodec<FriendlyByteBuf, C2SChannelActionPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.action);
                    buf.writeUtf(p.channelId == null ? "" : p.channelId);
                    buf.writeUtf(p.name == null ? "" : p.name);
                    buf.writeInt(p.nameColorRgb);
                    buf.writeVarInt(p.intParam);
                },
                buf -> new C2SChannelActionPayload(
                        buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readInt(), buf.readVarInt()
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // 3. C2S: Quick "Move to Channel..." Atomic Transfer
    public record C2SMovePokemonToChannelPayload(
            String sourceChannelId,
            int sourceBox,
            int sourceSlot,
            String destChannelId
    ) implements CustomPacketPayload {
        public static final Type<C2SMovePokemonToChannelPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "c2s_move_to_channel")
        );

        public static final StreamCodec<FriendlyByteBuf, C2SMovePokemonToChannelPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.sourceChannelId);
                    buf.writeVarInt(p.sourceBox);
                    buf.writeVarInt(p.sourceSlot);
                    buf.writeUtf(p.destChannelId);
                },
                buf -> new C2SMovePokemonToChannelPayload(
                        buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readUtf()
                )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // 4. S2C: Sync Custom Pokedex Bios + Admin Permission Flag
    public record S2CSyncCustomBiosPayload(
            boolean canEditBios,
            Map<String, String> bios
    ) implements CustomPacketPayload {
        public static final Type<S2CSyncCustomBiosPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "s2c_sync_custom_bios")
        );

        public static final StreamCodec<FriendlyByteBuf, S2CSyncCustomBiosPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.canEditBios);
                    buf.writeVarInt(p.bios.size());
                    for (Map.Entry<String, String> e : p.bios.entrySet()) {
                        buf.writeUtf(e.getKey());
                        buf.writeUtf(e.getValue(), 2048);
                    }
                },
                buf -> {
                    boolean canEdit = buf.readBoolean();
                    int size = buf.readVarInt();
                    Map<String, String> map = new LinkedHashMap<>(size);
                    for (int i = 0; i < size; i++) {
                        map.put(buf.readUtf(), buf.readUtf(2048));
                    }
                    return new S2CSyncCustomBiosPayload(canEdit, map);
                }
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // 5. C2S: Save Custom Pokedex Bio (Admin-Only on Multiplayer)
    public record C2SSaveCustomBioPayload(
            String entryKey,
            String bioText
    ) implements CustomPacketPayload {
        public static final Type<C2SSaveCustomBioPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "c2s_save_custom_bio")
        );

        public static final StreamCodec<FriendlyByteBuf, C2SSaveCustomBioPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.entryKey);
                    buf.writeUtf(p.bioText == null ? "" : p.bioText, 2048);
                },
                buf -> new C2SSaveCustomBioPayload(buf.readUtf(), buf.readUtf(2048))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // 6. S2C: Sync Authoritative Caught Set (Post Reset / Scan)
    public record S2CSyncCaughtRegistryPayload(
            boolean overrideActive,
            List<String> caughtEntryKeys
    ) implements CustomPacketPayload {
        public static final Type<S2CSyncCaughtRegistryPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(AdvancedCobbleFeatures.MOD_ID, "s2c_sync_caught_registry")
        );

        public static final StreamCodec<FriendlyByteBuf, S2CSyncCaughtRegistryPayload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.overrideActive);
                    buf.writeVarInt(p.caughtEntryKeys.size());
                    for (String k : p.caughtEntryKeys) {
                        buf.writeUtf(k);
                    }
                },
                buf -> {
                    boolean active = buf.readBoolean();
                    int size = buf.readVarInt();
                    List<String> keys = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        keys.add(buf.readUtf());
                    }
                    return new S2CSyncCaughtRegistryPayload(active, keys);
                }
        );

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private ACFPayloads() {}
}
