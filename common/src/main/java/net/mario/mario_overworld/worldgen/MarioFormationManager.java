package net.mario.mario_overworld.worldgen;

import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.TickEvent;
import net.mario.mario_overworld.block.EmptyBlock;
import net.mario.mario_overworld.block.MarioBrickBlock;
import net.mario.mario_overworld.block.PowBlock;
import net.mario.mario_overworld.block.QuestionBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Supprime et régénère les formations de Blocs Mario (nouvelle forme + nouveaux contenus)
 * dès que plus aucun joueur ne se trouve dans leur rayon (tiré au sort entre 100 et 200 blocs).
 */
public final class MarioFormationManager {
    private static final int CHECK_INTERVAL_TICKS = 40;
    private static final int MIN_RADIUS = 100;
    private static final int MAX_RADIUS = 200;
    /** Ne régénère jamais une formation sous les yeux d'un joueur (sécurité si le chunk se charge tard). */
    private static final double SAFE_REGEN_DISTANCE = 32.0D;

    private record PendingFormation(ResourceKey<Level> dimension, BlockPos ground, List<BlockPos> blocks) {
    }

    private static final ConcurrentLinkedQueue<PendingFormation> PENDING = new ConcurrentLinkedQueue<>();

    private MarioFormationManager() {
    }

    public static void init() {
        TickEvent.SERVER_POST.register(MarioFormationManager::onServerTick);
        LifecycleEvent.SERVER_STOPPED.register(server -> PENDING.clear());
    }

    /**
     * Appelé depuis la génération du monde (thread de worldgen) : on met la formation en file d'attente,
     * elle sera enregistrée sur le thread serveur au prochain tick.
     */
    public static void queueFromWorldgen(ResourceKey<Level> dimension, BlockPos ground, List<BlockPos> blocks) {
        PENDING.add(new PendingFormation(dimension, ground.immutable(), List.copyOf(blocks)));
    }

    private static void onServerTick(MinecraftServer server) {
        PendingFormation pending;
        while ((pending = PENDING.poll()) != null) {
            ServerLevel level = server.getLevel(pending.dimension());
            if (level != null) {
                int radius = MIN_RADIUS + level.random.nextInt(MAX_RADIUS - MIN_RADIUS + 1);
                MarioFormationData.get(level).add(pending.ground(), pending.blocks(), radius);
            }
        }

        if (server.getTickCount() % CHECK_INTERVAL_TICKS != 0) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            MarioFormationData data = MarioFormationData.get(level);
            if (data.getFormations().isEmpty()) {
                continue;
            }
            tickLevel(level, data);
        }
    }

    private static void tickLevel(ServerLevel level, MarioFormationData data) {
        List<ServerPlayer> players = level.players();
        Iterator<MarioFormationData.Formation> iterator = data.getFormations().iterator();
        boolean dirty = false;

        while (iterator.hasNext()) {
            MarioFormationData.Formation formation = iterator.next();
            if (!level.isLoaded(formation.ground)) {
                continue;
            }
            double nearestSq = nearestPlayerDistanceSq(players, formation.ground);
            double radiusSq = (double) formation.radius * formation.radius;

            if (nearestSq <= radiusSq) {
                if (!formation.visited) {
                    formation.visited = true;
                    dirty = true;
                }
            } else if (formation.visited) {
                // Tous les joueurs sont sortis du rayon : régénération programmée
                formation.visited = false;
                formation.pendingRegen = true;
                dirty = true;
            }

            if (formation.pendingRegen
                    && nearestSq > SAFE_REGEN_DISTANCE * SAFE_REGEN_DISTANCE
                    && level.hasChunksAt(formation.ground.offset(-3, 0, -3), formation.ground.offset(3, 8, 3))) {
                formation.pendingRegen = false;
                dirty = true;
                if (!regenerate(level, formation)) {
                    // Le terrain a été modifié (construction du joueur...) : on arrête de suivre cette formation
                    data.unindexGround(formation.ground);
                    iterator.remove();
                }
            }
        }

        if (dirty) {
            data.setDirty();
        }
    }

    private static double nearestPlayerDistanceSq(List<ServerPlayer> players, BlockPos pos) {
        double best = Double.MAX_VALUE;
        double cx = pos.getX() + 0.5D;
        double cz = pos.getZ() + 0.5D;
        for (ServerPlayer player : players) {
            double dx = player.getX() - cx;
            double dz = player.getZ() - cz;
            double distSq = dx * dx + dz * dz;
            if (distSq < best) {
                best = distSq;
            }
        }
        return best;
    }

    /**
     * Supprime les blocs restants de l'ancienne formation et en génère une nouvelle au même endroit.
     *
     * @return false si l'emplacement n'est plus valide.
     */
    private static boolean regenerate(ServerLevel level, MarioFormationData.Formation formation) {
        for (BlockPos pos : formation.blocks) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (block instanceof QuestionBlock || block instanceof MarioBrickBlock || block instanceof EmptyBlock || block instanceof PowBlock) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }

        if (!MarioBlockFormationFeature.canPlaceAt(level, formation.ground)) {
            return false;
        }

        List<BlockPos> placed = MarioBlockFormationFeature.placeAt(level, formation.ground, level.random, Block.UPDATE_ALL);
        if (placed.isEmpty()) {
            return false;
        }
        formation.blocks = placed;
        return true;
    }
}
