package com.xoticstudioz.advancedcobblefeatures.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server-authoritative storage for admin-edited custom Pokedex bios (shared with all players).
 */
public class CustomBioSavedData extends SavedData {
    private static final String DATA_NAME = "advancedcobblefeatures_custom_bios";
    private final Map<String, String> bios = new LinkedHashMap<>();

    public static CustomBioSavedData create() {
        return new CustomBioSavedData();
    }

    public static CustomBioSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(CustomBioSavedData::create, CustomBioSavedData::load),
                DATA_NAME
        );
    }

    public static CustomBioSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        CustomBioSavedData data = new CustomBioSavedData();
        CompoundTag mapTag = tag.getCompound("bios");
        for (String key : mapTag.getAllKeys()) {
            data.bios.put(key, mapTag.getString(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag mapTag = new CompoundTag();
        for (Map.Entry<String, String> e : bios.entrySet()) {
            mapTag.putString(e.getKey(), e.getValue());
        }
        tag.put("bios", mapTag);
        return tag;
    }

    public Map<String, String> getAllBios() {
        return Collections.unmodifiableMap(bios);
    }

    public void setBio(String entryKey, String bioText) {
        if (entryKey == null || entryKey.isBlank()) return;
        if (bioText == null || bioText.isBlank()) {
            bios.remove(entryKey);
        } else {
            String trimmed = bioText.trim();
            if (trimmed.length() > 1200) trimmed = trimmed.substring(0, 1200);
            bios.put(entryKey, trimmed);
        }
        setDirty();
    }
}
