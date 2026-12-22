package com.terrainlab.difficulty;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.terrainlab.TerrainLab;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Marks worlds created with the new-world spawn ramp; worlds without the mark spawn at full strength. */
public class NewWorldSpawnRampData extends SavedData {

    public static final SavedDataType<NewWorldSpawnRampData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(TerrainLab.MODID, "new_world_spawn_ramp"),
            NewWorldSpawnRampData::new,
            level -> RecordCodecBuilder.create(instance -> instance.group(
                    Codec.BOOL.fieldOf("ramping").forGetter(data -> data.ramping)
            ).apply(instance, ramping -> {
                NewWorldSpawnRampData data = new NewWorldSpawnRampData();
                data.ramping = ramping;
                return data;
            }))
    );

    private boolean ramping;

    public NewWorldSpawnRampData() {
    }

    public NewWorldSpawnRampData(ServerLevel level) {
        // Required by SavedDataType.Factory, which passes the level.
    }

    public static NewWorldSpawnRampData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean isRamping() {
        return ramping;
    }

    public void start() {
        ramping = true;
        setDirty();
    }
}
