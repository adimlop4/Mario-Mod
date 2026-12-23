package net.mario.mario_overworld.block.entity;

import dev.architectury.utils.Env;
import dev.architectury.utils.EnvExecutor;
import net.mario.mario_overworld.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * BlockEntity de la Boombox : stocke la cassette insérée (id de piste de {@code boombox/tracks.json}) et pilote
 * les animations GeckoLib (chargement de cassette, puis 3 danses aléatoires) et l'audio 3D en boucle côté client.
 */
public class BoomboxBlockEntity extends BlockEntity implements GeoBlockEntity {
    private static final int LOADING_TICKS = 9;
    private static final RawAnimation[] LOAD_AND_DANCE_ANIMS = {
            RawAnimation.begin().thenPlay("animation.boombox.loading_casset").thenLoop("animation.boombox.dance"),
            RawAnimation.begin().thenPlay("animation.boombox.loading_casset").thenLoop("animation.boombox.dance2"),
            RawAnimation.begin().thenPlay("animation.boombox.loading_casset").thenLoop("animation.boombox.dance3")
    };
    private boolean playLoadChain = false;
    private static final RawAnimation[] DANCE_ANIMS = {
            RawAnimation.begin().thenLoop("animation.boombox.dance"),
            RawAnimation.begin().thenLoop("animation.boombox.dance2"),
            RawAnimation.begin().thenLoop("animation.boombox.dance3")
    };

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // État sauvegardé / synchronisé
    private String trackId = "";
    private int insertSequence = 0;
    private int danceIndex = 0;

    // État purement client
    private boolean clientInitialized = false;
    private int lastClientInsertSequence = 0;
    private int clientLoadingTicks = 0;

    public BoomboxBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BOOMBOX.get(), pos, state);
    }

    public boolean hasCassette() {
        return !this.trackId.isEmpty();
    }

    public String getTrackId() {
        return this.trackId;
    }

    /** Vrai quand la musique tourne réellement (cassette insérée et animation de chargement terminée). */
    public boolean isMusicActive() {
        return hasCassette() && this.clientLoadingTicks <= 0;
    }

    /** Insère une cassette (serveur). Retourne l'id de l'ancienne cassette éjectée, ou null. */
    public @Nullable String insertCassette(String newTrackId) {
        String old = this.trackId.isEmpty() ? null : this.trackId;
        this.trackId = newTrackId;
        this.insertSequence++;
        this.danceIndex = this.level != null ? this.level.getRandom().nextInt(DANCE_ANIMS.length) : 0;
        syncToClient();
        return old;
    }

    /** Éjecte la cassette (serveur). Retourne son id, ou null s'il n'y en avait pas. */
    public @Nullable String ejectCassette() {
        if (this.trackId.isEmpty()) {
            return null;
        }
        String old = this.trackId;
        this.trackId = "";
        syncToClient();
        return old;
    }

    private void syncToClient() {
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 3);
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, BoomboxBlockEntity be) {
        // Premier tick après chargement du monde/chunk : synchronise sans rejouer l'animation d'insertion
        if (!be.clientInitialized) {
            be.clientInitialized = true;
            be.lastClientInsertSequence = be.insertSequence;
        }
        // Nouvelle cassette insérée : joue l'animation de chargement puis boucle l'unique danse tirée pour cette cassette
        if (be.insertSequence != be.lastClientInsertSequence) {
            be.lastClientInsertSequence = be.insertSequence;
            if (be.hasCassette()) {
                be.clientLoadingTicks = LOADING_TICKS;
                be.playLoadChain = true;
            }
        }
        if (!be.hasCassette()) {
            be.clientLoadingTicks = 0;
            be.playLoadChain = false;
        } else if (be.clientLoadingTicks > 0) {
            be.clientLoadingTicks--;
        }

        final String track = be.trackId;
        final boolean active = be.isMusicActive();
        EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                net.mario.mario_overworld.client.soundbox.BoomboxAudioManager.syncBoomboxState(pos, track, active));
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level != null && this.level.isClientSide()) {
            final BlockPos pos = this.worldPosition;
            EnvExecutor.runInEnv(Env.CLIENT, () -> () ->
                    net.mario.mario_overworld.client.soundbox.BoomboxAudioManager.stopBoombox(pos));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("TrackId", this.trackId);
        tag.putInt("InsertSequence", this.insertSequence);
        tag.putInt("DanceIndex", this.danceIndex);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        String newTrack = tag.getString("TrackId");
        int newSeq = tag.getInt("InsertSequence");
        if (this.clientInitialized && newSeq != this.insertSequence && !newTrack.isEmpty()) {
            this.clientLoadingTicks = LOADING_TICKS;
            this.playLoadChain = true;
            this.lastClientInsertSequence = newSeq;
        }
        this.trackId = newTrack;
        this.insertSequence = newSeq;
        this.danceIndex = Math.floorMod(tag.getInt("DanceIndex"), DANCE_ANIMS.length);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        this.saveAdditional(tag);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, this::predicate));
    }

    private PlayState predicate(AnimationState<BoomboxBlockEntity> state) {
        if (!hasCassette()) {
            this.playLoadChain = false;
            return PlayState.STOP;
        }
        int idx = Math.floorMod(this.danceIndex, DANCE_ANIMS.length);
        if (this.playLoadChain) {
            return state.setAndContinue(LOAD_AND_DANCE_ANIMS[idx]);
        }
        return state.setAndContinue(DANCE_ANIMS[idx]);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
