package net.mario.mario_overworld.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sauvegarde (par dimension) de toutes les formations de Blocs Mario générées,
 * pour pouvoir les supprimer / régénérer quand les joueurs s'en éloignent.
 */
public class MarioFormationData extends SavedData {
    public static final String DATA_NAME = "mario_overworld_formations";

    public static final class Formation {
        public final BlockPos ground;
        public List<BlockPos> blocks;
        public final int radius;
        /** Un joueur est venu dans le rayon depuis la dernière (re)génération. */
        public boolean visited;
        /** Tous les joueurs sont sortis du rayon : la régénération est en attente (chunk chargé requis). */
        public boolean pendingRegen;

        public Formation(BlockPos ground, List<BlockPos> blocks, int radius) {
            this.ground = ground;
            this.blocks = blocks;
            this.radius = radius;
        }
    }

    private final List<Formation> formations = new ArrayList<>();
    private final Set<BlockPos> groundIndex = new HashSet<>();

    public static MarioFormationData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(MarioFormationData::load, MarioFormationData::new, DATA_NAME);
    }

    public List<Formation> getFormations() {
        return this.formations;
    }

    public void add(BlockPos ground, List<BlockPos> blocks, int radius) {
        BlockPos key = ground.immutable();
        if (!this.groundIndex.add(key)) {
            return;
        }
        this.formations.add(new Formation(key, new ArrayList<>(blocks), radius));
        this.setDirty();
    }

    public void unindexGround(BlockPos ground) {
        if (this.groundIndex.remove(ground)) {
            this.setDirty();
        }
    }

    public static MarioFormationData load(CompoundTag tag) {
        MarioFormationData data = new MarioFormationData();
        ListTag list = tag.getList("Formations", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            List<BlockPos> blocks = new ArrayList<>();
            for (long packed : entry.getLongArray("Blocks")) {
                blocks.add(BlockPos.of(packed));
            }
            BlockPos ground = BlockPos.of(entry.getLong("Ground")).immutable();
            if (data.groundIndex.add(ground)) {
                Formation formation = new Formation(ground, blocks, entry.getInt("Radius"));
                formation.visited = entry.getBoolean("Visited");
                formation.pendingRegen = entry.getBoolean("PendingRegen");
                data.formations.add(formation);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Formation formation : this.formations) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Ground", formation.ground.asLong());
            long[] packed = new long[formation.blocks.size()];
            for (int i = 0; i < packed.length; i++) {
                packed[i] = formation.blocks.get(i).asLong();
            }
            entry.putLongArray("Blocks", packed);
            entry.putInt("Radius", formation.radius);
            entry.putBoolean("Visited", formation.visited);
            entry.putBoolean("PendingRegen", formation.pendingRegen);
            list.add(entry);
        }
        tag.put("Formations", list);
        return tag;
    }
}
