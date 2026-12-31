package com.xoticstudioz.advancedcobblefeatures.client;

import com.xoticstudioz.advancedcobblefeatures.AdvancedCobbleFeatures;
import com.xoticstudioz.advancedcobblefeatures.client.pc.PCGuiOverlayHandler;
import com.xoticstudioz.advancedcobblefeatures.client.pokedex.PokedexGuiHandler;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = AdvancedCobbleFeatures.MOD_ID, dist = Dist.CLIENT)
public class AdvancedCobbleFeaturesClient {
    public AdvancedCobbleFeaturesClient() {
        PCGuiOverlayHandler.register();
        PokedexGuiHandler.register();
        AdvancedCobbleFeatures.LOGGER.info("Advanced CobbleFeatures client UI hooks registered.");
    }
}
