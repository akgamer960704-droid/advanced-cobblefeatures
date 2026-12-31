package com.xoticstudioz.advancedcobblefeatures;

import com.mojang.logging.LogUtils;
import com.xoticstudioz.advancedcobblefeatures.client.pc.PCGuiOverlayHandler;
import com.xoticstudioz.advancedcobblefeatures.client.pokedex.PokedexGuiHandler;
import com.xoticstudioz.advancedcobblefeatures.command.ACFCommands;
import com.xoticstudioz.advancedcobblefeatures.config.ACFConfig;
import com.xoticstudioz.advancedcobblefeatures.network.ACFNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

@Mod(AdvancedCobbleFeatures.MOD_ID)
public class AdvancedCobbleFeatures {
    public static final String MOD_ID = "advancedcobblefeatures";
    public static final Logger LOGGER = LogUtils.getLogger();

    public AdvancedCobbleFeatures(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, ACFConfig.COMMON_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, ACFConfig.CLIENT_SPEC);

        modEventBus.addListener(ACFNetwork::registerPayloads);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);

        if (FMLEnvironment.dist.isClient()) {
            PCGuiOverlayHandler.register();
            PokedexGuiHandler.register();
        }

        LOGGER.info("Advanced CobbleFeatures by Xotic Studioz initialized for Cobblemon 1.8+ (NeoForge 1.21.1)");
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        ACFCommands.register(event.getDispatcher());
    }

    private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            ACFNetwork.syncPlayerOnLogin(serverPlayer);
        }
    }
}
