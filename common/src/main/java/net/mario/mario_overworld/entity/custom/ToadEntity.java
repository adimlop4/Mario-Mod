package net.mario.mario_overworld.entity.custom;

import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.MobDefinition;
import net.mario.mario_overworld.entity.base.BaseMarioGeoEntity;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;

import java.util.List;
import java.util.Locale;

/**
 * Toad du Royaume Champignon :
 * - 5 variantes de couleur (Classic, Red, Blue, Green, Purple)
 * - Mode Toad Trader (avec sac à dos superposé toad_backpack.png) qui échange des Pièces Mario contre des objets du mod
 * - Fuit les ennemis (Goombas, monstres hostiles) avec l'animation "flee" + gouttes de sueur (sweat.png + Snowstorm)
 * - Lorsqu'il est pourchassé mais bloqué / sur place (aucune issue), remplace "idle" par "freaked_out"
 * - Animation "blink" en tant que Quirk superposée aléatoirement sur n'importe quelle autre animation
 * - Animation "hi" lorsqu'il salue le joueur ou conclut un échange
 */
public class ToadEntity extends DataDrivenMarioEntity implements Merchant {
    public static final int TOAD_STATE_NORMAL = 0;
    public static final int TOAD_STATE_FLEE = 1;
    public static final int TOAD_STATE_FREAKED_OUT = 2;

    private static final RawAnimation TOAD_IDLE_ANIM = RawAnimation.begin().thenLoop("animation.toad.idle");
    private static final RawAnimation TOAD_WALK_ANIM = RawAnimation.begin().thenLoop("animation.toad.walk");
    private static final RawAnimation TOAD_FLEE_ANIM = RawAnimation.begin().thenLoop("animation.toad.flee");
    private static final RawAnimation TOAD_FREAKED_OUT_ANIM = RawAnimation.begin().thenLoop("animation.toad.freaked_out");
    private static final RawAnimation TOAD_HI_ANIM = RawAnimation.begin().thenPlay("animation.toad.hi");
    private static final RawAnimation TOAD_BLINK_ANIM = RawAnimation.begin().thenPlay("animation.toad.blink");

    private static final String TOAD_BLINK_CONTROLLER = "toad_blink";
    private static final String TOAD_ACTION_CONTROLLER = "toad_action";

    private static final EntityDataAccessor<String> DATA_VARIANT =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_TRADER =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_TOAD_STATE =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_HAPPY_TICKS =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TALK_SYLLABLE_TICKS =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_NODDING =
            SynchedEntityData.defineId(ToadEntity.class, EntityDataSerializers.BOOLEAN);

    private int blinkCooldownTicks = 60;
    private int fleeRepathCooldown = 0;
    private int corneredTicks = 0;
    private int hiCooldownTicks = 0;
    private int recentlyStressedTicks = 0;
    private int rescueRewardCooldown = 0;
    private int stressJumpCooldown = 0;
    private int stressSoundCooldown = 0;
    private int peerAlertCooldown = 0;
    private int hurtPanicTicks = 0;
    private boolean wasStressedLastTick = false;
    private long lastRestockDay = -1L;

    // Conversations sociales façon Mii
    private int chatPartnerId = -1;
    private int chatTicksRemaining = 0;
    private int chatTurnTicks = 0;
    private boolean isSpeakerTurn = false;
    private int syllablePauseTicks = 0;
    private int chatCooldownTicks = 140;

    @Nullable
    private BlockPos homePos = null;
    private double lastCheckX = 0.0D;
    private double lastCheckZ = 0.0D;
    private boolean hasLastCheckPos = false;

    @Nullable
    private Player tradingPlayer = null;
    @Nullable
    private MerchantOffers merchantOffers = null;

    public enum ToadVariant {
        CLASSIC("classic", "textures/entity/toad/toad.png"),
        RED("red", "textures/entity/toad/toad_red.png"),
        BLUE("blue", "textures/entity/toad/toad_blue.png"),
        GREEN("green", "textures/entity/toad/toad_green.png"),
        PURPLE("purple", "textures/entity/toad/toad_purple.png");

        private final String id;
        private final ResourceLocation textureLocation;

        ToadVariant(String id, String texturePath) {
            this.id = id;
            this.textureLocation = Mario_overworld.id(texturePath);
        }

        public String getId() {
            return this.id;
        }

        public ResourceLocation getTextureLocation() {
            return this.textureLocation;
        }

        public static ToadVariant fromId(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return CLASSIC;
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (ToadVariant v : values()) {
                if (v.id.equals(norm)) {
                    return v;
                }
            }
            return CLASSIC;
        }
    }

    public ToadEntity(EntityType<? extends PathfinderMob> entityType, Level level, MobDefinition definition) {
        super(entityType, level, definition);
        this.blinkCooldownTicks = 50 + this.random.nextInt(80);
        this.chatCooldownTicks = 120 + this.random.nextInt(160);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_VARIANT, ToadVariant.CLASSIC.getId());
        this.entityData.define(DATA_TRADER, false);
        this.entityData.define(DATA_TOAD_STATE, TOAD_STATE_NORMAL);
        this.entityData.define(DATA_HAPPY_TICKS, 0);
        this.entityData.define(DATA_TALK_SYLLABLE_TICKS, 0);
        this.entityData.define(DATA_NODDING, false);
    }

    @Override
    protected void setupGoalsFromDefinition() {
        double walkMod = this.getNavigationSpeedModifier(this.getTargetWalkSpeed());
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, walkMod) {
            @Override
            public boolean canUse() {
                return !ToadEntity.this.isStressed()
                        && ToadEntity.this.getTradingPlayer() == null
                        && ToadEntity.this.chatPartnerId == -1
                        && super.canUse();
            }

            @Override
            public void start() {
                super.start();
                this.mob.getNavigation().setSpeedModifier(ToadEntity.this.getNavigationSpeedModifier(ToadEntity.this.getTargetWalkSpeed()));
            }

            @Override
            public void tick() {
                super.tick();
                this.mob.getNavigation().setSpeedModifier(ToadEntity.this.getNavigationSpeedModifier(ToadEntity.this.getTargetWalkSpeed()));
            }

            @Override
            public boolean canContinueToUse() {
                return !ToadEntity.this.isStressed()
                        && ToadEntity.this.getTradingPlayer() == null
                        && ToadEntity.this.chatPartnerId == -1
                        && super.canContinueToUse();
            }
        });
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F) {
            @Override
            public boolean canUse() {
                return !ToadEntity.this.isStressed()
                        && ToadEntity.this.chatPartnerId == -1
                        && super.canUse();
            }
        });
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this) {
            @Override
            public boolean canUse() {
                return !ToadEntity.this.isStressed()
                        && ToadEntity.this.getTradingPlayer() == null
                        && ToadEntity.this.chatPartnerId == -1
                        && super.canUse();
            }
        });
    }

    @Override
    protected boolean shouldUseDataDrivenTargetMaintenance() {
        return false;
    }

    @Override
    public boolean isValidAttackTarget(@Nullable Entity entity) {
        return false;
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        this.setMobTargetDirect(null);
    }

    @Override
    @Nullable
    public SpawnGroupData finalizeSpawn(
            ServerLevelAccessor level,
            DifficultyInstance difficulty,
            MobSpawnType reason,
            @Nullable SpawnGroupData spawnData,
            @Nullable CompoundTag dataTag
    ) {
        SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, spawnData, dataTag);
        ToadVariant[] variants = ToadVariant.values();
        this.setVariant(variants[this.random.nextInt(variants.length)]);
        if (this.random.nextFloat() < 0.25F) {
            this.setTrader(true);
        }
        return result;
    }

    public ToadVariant getVariant() {
        return ToadVariant.fromId(this.entityData.get(DATA_VARIANT));
    }

    public void setVariant(ToadVariant variant) {
        this.entityData.set(DATA_VARIANT, (variant != null ? variant : ToadVariant.CLASSIC).getId());
    }

    public boolean isTrader() {
        return this.entityData.get(DATA_TRADER);
    }

    public void setTrader(boolean trader) {
        this.entityData.set(DATA_TRADER, trader);
        if (trader && this.merchantOffers == null) {
            this.merchantOffers = buildDefaultOffers();
            this.lastRestockDay = level().getDayTime() / 24000L;
        }
    }

    public int getToadState() {
        return this.entityData.get(DATA_TOAD_STATE);
    }

    public void setToadState(int state) {
        this.entityData.set(DATA_TOAD_STATE, state);
    }

    public boolean isStressed() {
        int s = this.getToadState();
        return s == TOAD_STATE_FLEE || s == TOAD_STATE_FREAKED_OUT;
    }

    public int getHappyTicks() {
        return this.entityData.get(DATA_HAPPY_TICKS);
    }

    public void setHappyTicks(int ticks) {
        this.entityData.set(DATA_HAPPY_TICKS, Math.max(0, ticks));
    }

    public int getTalkSyllableTicks() {
        return this.entityData.get(DATA_TALK_SYLLABLE_TICKS);
    }

    public void setTalkSyllableTicks(int ticks) {
        this.entityData.set(DATA_TALK_SYLLABLE_TICKS, Math.max(0, ticks));
    }

    public boolean isNodding() {
        return this.entityData.get(DATA_NODDING);
    }

    public void setNodding(boolean nodding) {
        this.entityData.set(DATA_NODDING, nodding);
    }

    public float getVoicePitch() {
        int bucket = Math.abs(this.getUUID().hashCode() % 100);
        return 1.38F + (bucket / 100.0F) * 0.44F;
    }

    @Nullable
    public BlockPos getHomePos() {
        return this.homePos;
    }

    public void setHomePos(@Nullable BlockPos pos) {
        this.homePos = pos != null ? pos.immutable() : null;
    }

    public void playHiAnimation() {
        if (!this.level().isClientSide() && !this.isStressed()) {
            this.triggerAnim(TOAD_ACTION_CONTROLLER, "hi");
            this.setHappyTicks(30);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, MOVEMENT_CONTROLLER, 4, this::predicateMovement));

        // Quirk "blink" : se joue aléatoirement et se superpose à n'importe quelle autre animation (idle, walk, flee, freaked_out, hi)
        controllers.add(new AnimationController<>(this, TOAD_BLINK_CONTROLLER, 0, state -> {
                    if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
                        state.getController().setAnimationSpeed(0.0D);
                        return PlayState.CONTINUE;
                    }
                    state.getController().setAnimationSpeed(1.0D);
                    if (!state.getController().isPlayingTriggeredAnimation()) {
                        return PlayState.STOP;
                    }
                    return PlayState.CONTINUE;
                })
                .receiveTriggeredAnimations()
                .triggerableAnim("blink", TOAD_BLINK_ANIM));

        controllers.add(new AnimationController<>(this, TOAD_ACTION_CONTROLLER, 3, state -> {
                    if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
                        state.getController().setAnimationSpeed(0.0D);
                        return PlayState.CONTINUE;
                    }
                    state.getController().setAnimationSpeed(1.0D);
                    if (this.isStressed()) {
                        return PlayState.STOP;
                    }
                    return state.getController().isPlayingTriggeredAnimation() ? PlayState.CONTINUE : PlayState.STOP;
                })
                .receiveTriggeredAnimations()
                .triggerableAnim("hi", TOAD_HI_ANIM));
    }

    @Override
    protected PlayState predicateMovement(AnimationState<BaseMarioGeoEntity> state) {
        if (net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(this)) {
            state.getController().setAnimationSpeed(0.0D);
            return PlayState.CONTINUE;
        }
        state.getController().setAnimationSpeed(1.0D);
        int toadState = this.getToadState();
        if (toadState == TOAD_STATE_FLEE) {
            return state.setAndContinue(TOAD_FLEE_ANIM);
        }
        if (toadState == TOAD_STATE_FREAKED_OUT) {
            return state.setAndContinue(TOAD_FREAKED_OUT_ANIM);
        }
        boolean moving = this.isActuallyMoving(state);
        if (moving) {
            return state.setAndContinue(TOAD_WALK_ANIM);
        }
        return state.setAndContinue(TOAD_IDLE_ANIM);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            return;
        }
        if (this.getHappyTicks() > 0) {
            this.setHappyTicks(this.getHappyTicks() - 1);
        }
        if (this.getTalkSyllableTicks() > 0) {
            this.setTalkSyllableTicks(this.getTalkSyllableTicks() - 1);
        }
        if (this.hiCooldownTicks > 0) {
            this.hiCooldownTicks--;
        }
        if (this.rescueRewardCooldown > 0) {
            this.rescueRewardCooldown--;
        }
        if (this.recentlyStressedTicks > 0) {
            this.recentlyStressedTicks--;
        }
        if (this.stressJumpCooldown > 0) {
            this.stressJumpCooldown--;
        }
        if (this.stressSoundCooldown > 0) {
            this.stressSoundCooldown--;
        }
        if (this.peerAlertCooldown > 0) {
            this.peerAlertCooldown--;
        }
        if (this.hurtPanicTicks > 0) {
            this.hurtPanicTicks--;
        }
        if (this.chatCooldownTicks > 0) {
            this.chatCooldownTicks--;
        }

        // Réapprovisionnement quotidien des offres du Toad Marchand
        if (this.isTrader() && this.merchantOffers != null && this.tickCount % 100 == 0) {
            long currentDay = this.level().getDayTime() / 24000L;
            if (currentDay < this.lastRestockDay) {
                this.lastRestockDay = currentDay;
            } else if (this.lastRestockDay < currentDay) {
                this.lastRestockDay = currentDay;
                for (MerchantOffer offer : this.merchantOffers) {
                    offer.resetUses();
                }
                if (tradingPlayer instanceof net.minecraft.server.level.ServerPlayer buyer) {
                    net.mario.mario_overworld.shop.ToadShopManager.refresh(buyer, this);
                }
            }
        }

        // Quirk "blink" aléatoire superposée (suspendue en panique/hi pour éviter le pop d'échelle des yeux)
        if (this.blinkCooldownTicks > 0) {
            this.blinkCooldownTicks--;
        } else if (!this.isStressed() && this.getHappyTicks() <= 0) {
            this.triggerAnim(TOAD_BLINK_CONTROLLER, "blink");
            this.blinkCooldownTicks = 60 + this.random.nextInt(90);
        }

        // Si un joueur échange avec le Toad Trader, il s'approche de lui tout en le regardant pour faire affaire
        if (this.tradingPlayer != null) {
            this.endConversation();
            if (!canTradeWith(this.tradingPlayer) || this.isStressed()) {
                this.interruptTradingSession(this.isStressed());
            } else {
                this.getLookControl().setLookAt(this.tradingPlayer, 30.0F, 30.0F);
                double distSq = this.distanceToSqr(this.tradingPlayer);
                if (distSq > 6.25D && (tickCount + getId()) % 5 == 0) {
                    this.getNavigation().moveTo(this.tradingPlayer, this.getNavigationSpeedModifier(this.getTargetWalkSpeed()));
                } else if (distSq <= 4.5D) {
                    this.getNavigation().stop();
                }
            }
        }

        this.tickThreatAndFlee();
        if (!this.isStressed() && this.tradingPlayer == null) {
            this.tickMiiSocialChatter();
        }
        this.tickVillageHomeRoutine();
    }

    private void tickVillageHomeRoutine() {
        if (this.homePos == null || this.isStressed() || this.tradingPlayer != null || this.chatPartnerId != -1 || this.tickCount % 40 != 0) {
            return;
        }
        double distSq = this.distanceToSqr(this.homePos.getX() + 0.5D, this.homePos.getY(), this.homePos.getZ() + 0.5D);
        double walkSpeed = this.getTargetWalkSpeed();
        boolean isNight = !this.level().isDay();
        if (isNight && distSq > 16.0D) {
            // La nuit, les Toads rentrent dans leur maison champignon pour se mettre à l'abri
            this.getNavigation().moveTo(this.homePos.getX() + 0.5D, this.homePos.getY(), this.homePos.getZ() + 0.5D, this.getNavigationSpeedModifier(walkSpeed * 1.15D));
        } else if (!isNight && distSq > 2025.0D) {
            // Le jour, les Toads peuvent parcourir librement tout le grand village (~45 blocs)
            this.getNavigation().moveTo(this.homePos.getX() + 0.5D, this.homePos.getY(), this.homePos.getZ() + 0.5D, this.getNavigationSpeedModifier(walkSpeed));
        }
    }

    private void endConversation() {
        if (this.chatPartnerId != -1) {
            Entity other = this.level().getEntity(this.chatPartnerId);
            this.chatPartnerId = -1;
            this.chatTicksRemaining = 0;
            this.chatTurnTicks = 0;
            this.isSpeakerTurn = false;
            this.syllablePauseTicks = 0;
            this.setNodding(false);
            this.setTalkSyllableTicks(0);
            if (other instanceof ToadEntity partner && partner.chatPartnerId == this.getId()) {
                partner.endConversation();
            }
        } else {
            this.setNodding(false);
            this.setTalkSyllableTicks(0);
        }
    }

    private void tickMiiSocialChatter() {
        if (this.chatPartnerId == -1) {
            if (this.chatCooldownTicks > 0 || this.tickCount % 20 != 0) {
                return;
            }
            if (!this.level().isDay() && this.homePos != null
                    && this.distanceToSqr(this.homePos.getX() + 0.5D, this.homePos.getY(), this.homePos.getZ() + 0.5D) > 25.0D) {
                return;
            }
            List<ToadEntity> peers = this.level().getEntitiesOfClass(
                    ToadEntity.class,
                    this.getBoundingBox().inflate(6.5D, 2.5D, 6.5D),
                    other -> other != this
                            && other.isAlive()
                            && !other.isStressed()
                            && other.getTradingPlayer() == null
                            && other.chatPartnerId == -1
                            && other.chatCooldownTicks <= 0
            );
            if (peers.isEmpty()) {
                this.chatCooldownTicks = 60 + this.random.nextInt(80);
                return;
            }
            ToadEntity partner = peers.get(this.random.nextInt(peers.size()));
            int duration = 110 + this.random.nextInt(71); // 5.5s à 9s
            this.chatPartnerId = partner.getId();
            this.chatTicksRemaining = duration;
            this.chatTurnTicks = 28 + this.random.nextInt(11);
            this.isSpeakerTurn = true;
            this.syllablePauseTicks = 2;

            partner.chatPartnerId = this.getId();
            partner.chatTicksRemaining = duration;
            partner.chatTurnTicks = this.chatTurnTicks;
            partner.isSpeakerTurn = false;
            partner.syllablePauseTicks = 2;
            partner.setNodding(true);

            this.playHiAnimation();
            return;
        }

        Entity partnerEntity = this.level().getEntity(this.chatPartnerId);
        if (!(partnerEntity instanceof ToadEntity partner)
                || !partner.isAlive()
                || partner.isStressed()
                || partner.getTradingPlayer() != null
                || partner.chatPartnerId != this.getId()
                || this.distanceToSqr(partner) > 100.0D) {
            this.endConversation();
            this.chatCooldownTicks = 160 + this.random.nextInt(160);
            return;
        }

        this.chatTicksRemaining--;
        if (this.chatTicksRemaining <= 0) {
            boolean celebrate = this.random.nextBoolean();
            this.endConversation();
            if (celebrate) {
                this.setHappyTicks(18);
                partner.setHappyTicks(18);
            }
            this.chatCooldownTicks = 220 + this.random.nextInt(260);
            partner.chatCooldownTicks = 220 + this.random.nextInt(260);
            return;
        }

        double distSq = this.distanceToSqr(partner);
        if (distSq > 5.3D) { // Se rapprochent jusqu'à ~2.3 blocs avant de discuter face à face
            if (this.getNavigation().isDone() || ((this.tickCount + this.getId()) % 6 == 0)) {
                this.getNavigation().moveTo(partner, this.getNavigationSpeedModifier(this.getTargetWalkSpeed()));
            }
            return;
        }

        this.getNavigation().stop();
        this.getLookControl().setLookAt(partner, 30.0F, 30.0F);

        // Le Toad ayant l'ID le plus bas arbitre les tours de parole pour éviter qu'ils parlent en même temps
        if (this.getId() < partner.getId()) {
            this.chatTurnTicks--;
            if (this.chatTurnTicks <= 0) {
                int nextTurn = 28 + this.random.nextInt(11);
                this.chatTurnTicks = nextTurn;
                partner.chatTurnTicks = nextTurn;
                this.isSpeakerTurn = !this.isSpeakerTurn;
                partner.isSpeakerTurn = !this.isSpeakerTurn;
                this.syllablePauseTicks = 2;
                partner.syllablePauseTicks = 2;
            }
        }

        if (this.isSpeakerTurn) {
            this.setNodding(false);
            if (this.syllablePauseTicks > 0) {
                this.syllablePauseTicks--;
            } else {
                this.syllablePauseTicks = 4 + this.random.nextInt(3);
                this.setTalkSyllableTicks(3);
                float baseVoice = this.getVoicePitch();
                float syllablePitch = baseVoice + (this.random.nextFloat() - 0.45F) * 0.28F;
                this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.20F, syllablePitch);
                this.level().playSound(null, this.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 0.12F, baseVoice * (0.90F + this.random.nextFloat() * 0.25F));
                if (this.random.nextFloat() < 0.22F && this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(
                            ParticleTypes.NOTE,
                            this.getX(),
                            this.getY() + this.getBbHeight() + 0.18D,
                            this.getZ(),
                            1,
                            0.18D, 0.08D, 0.18D,
                            this.random.nextDouble()
                    );
                }
            }
        } else {
            this.setNodding(true);
            this.setTalkSyllableTicks(0);
        }
    }

    public void interruptTradingSession(boolean scared) {
        if (this.tradingPlayer instanceof ServerPlayer sp) {
            net.mario.mario_overworld.shop.ToadShopManager.forceCloseShop(sp, this, scared);
        }
        this.setTradingPlayer(null);
    }

    public void onPeerPanicked(@Nullable LivingEntity threat) {
        if (this.level().isClientSide() || this.isStressed() || this.peerAlertCooldown > 0) {
            return;
        }
        this.peerAlertCooldown = 80;
        this.endConversation();
        this.interruptTradingSession(true);
        this.recentlyStressedTicks = Math.max(this.recentlyStressedTicks, 120);
        this.setToadState(TOAD_STATE_FLEE);
        if (threat != null) {
            Vec3 away = this.position().subtract(threat.position());
            double len = Math.sqrt(away.x * away.x + away.z * away.z);
            if (len > 0.05D) {
                Vec3 runDir = new Vec3(away.x / len, 0.0D, away.z / len);
                BlockPos step = BlockPos.containing(this.getX() + runDir.x * 8.0D, this.getY(), this.getZ() + runDir.z * 8.0D);
                int sy = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, step.getX(), step.getZ());
                this.getNavigation().moveTo(step.getX() + 0.5D, sy, step.getZ() + 0.5D, this.getNavigationSpeedModifier(this.getTargetRunSpeed()));
            }
        }
    }

    private List<LivingEntity> cachedThreats = java.util.Collections.emptyList();
    private int nextThreatScanTick = 0;

    private void tickThreatAndFlee() {
        // Répartir les recherches des Toads (4 ticks au calme, 3 ticks en panique/secours).
        if (!isStressed() && hurtPanicTicks == 0 && recentlyStressedTicks == 0
                && tickCount > 1 && (tickCount + getId()) % 4 != 0) {
            return;
        }
        List<LivingEntity> threats;
        if (tickCount >= nextThreatScanTick || (hurtPanicTicks > 0 && cachedThreats.isEmpty())) {
            threats = this.collectNearbyThreats();
            this.cachedThreats = threats;
            this.nextThreatScanTick = tickCount + (isStressed() ? 3 : 4);
        } else {
            threats = this.cachedThreats;
        }
        LivingEntity nearestThreat = threats.isEmpty() ? null : threats.get(0);
        if (nearestThreat == null && this.hurtPanicTicks > 0) {
            this.endConversation();
            if (this.tradingPlayer != null) {
                this.interruptTradingSession(true);
            }
            if (this.getToadState() != TOAD_STATE_FLEE) {
                this.setToadState(TOAD_STATE_FLEE);
            }
            if (this.fleeRepathCooldown > 0) {
                this.fleeRepathCooldown--;
            }
            if (this.fleeRepathCooldown <= 0) {
                LivingEntity attacker = this.getLastHurtByMob();
                Vec3 away = attacker != null
                        ? this.position().subtract(attacker.position())
                        : new Vec3(this.random.nextDouble() - 0.5D, 0.0D, this.random.nextDouble() - 0.5D);
                Vec3 horiz = new Vec3(away.x, 0.0D, away.z);
                if (horiz.lengthSqr() < 1.0E-4D) {
                    double yawRad = Math.toRadians(this.getYRot() + 180.0F);
                    horiz = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
                }
                double runMod = this.getNavigationSpeedModifier(this.getTargetRunSpeed());
                boolean escaped = this.tryMultiAngleEscape(horiz.normalize(), runMod, attacker);
                this.fleeRepathCooldown = escaped ? 10 : 8;
            }
            return;
        }
        if (nearestThreat == null) {
            this.wasStressedLastTick = false;
            boolean wasJustSaved = this.recentlyStressedTicks > 0 && this.rescueRewardCooldown <= 0;
            this.corneredTicks = 0;
            this.fleeRepathCooldown = 0;
            this.hasLastCheckPos = false;
            if (this.getToadState() != TOAD_STATE_NORMAL) {
                this.setToadState(TOAD_STATE_NORMAL);
            }
            if (wasJustSaved) {
                Player savior = this.level().getNearestPlayer(this, 10.0D);
                if (savior != null && !savior.isSpectator()) {
                    this.recentlyStressedTicks = 0;
                    this.rescueRewardCooldown = 2400; // 2 min cooldown anti-farm
                    this.playHiAnimation();
                    this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.9F, 1.35F);
                    int coinCount = 2 + this.random.nextInt(3);
                    ItemEntity gift = new ItemEntity(
                            this.level(),
                            this.getX(),
                            this.getY() + 0.9D,
                            this.getZ(),
                            new ItemStack(ModItems.COIN.get(), coinCount)
                    );
                    Vec3 toward = savior.position().subtract(this.position()).normalize().scale(0.25D);
                    gift.setDeltaMovement(toward.x, 0.25D, toward.z);
                    this.level().addFreshEntity(gift);
                }
            }
            return;
        }
        this.recentlyStressedTicks = 160;
        this.endConversation();

        if (!this.wasStressedLastTick) {
            this.wasStressedLastTick = true;
            if (this.onGround() && this.stressJumpCooldown <= 0) {
                Vec3 vel = this.getDeltaMovement();
                this.setDeltaMovement(vel.x, 0.22D, vel.z);
                this.stressJumpCooldown = 50;
            }
            if (this.stressSoundCooldown <= 0) {
                this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.45F, this.getVoicePitch() + 0.25F);
                this.stressSoundCooldown = 70;
            }
            // Propage l'alerte de panique aux Toads calmes à proximité
            List<ToadEntity> nearbyAllies = this.level().getEntitiesOfClass(
                    ToadEntity.class,
                    this.getBoundingBox().inflate(9.0D, 3.0D, 9.0D),
                    ally -> ally != this && ally.isAlive() && !ally.isStressed()
            );
            for (ToadEntity ally : nearbyAllies) {
                ally.onPeerPanicked(nearestThreat);
            }
        }

        // Ferme l'écran d'échange si un danger arrive
        if (this.tradingPlayer != null) {
            this.interruptTradingSession(true);
        }

        if (this.fleeRepathCooldown > 0) {
            this.fleeRepathCooldown--;
        }

        boolean foundEscapePath = !this.getNavigation().isDone();
        if (this.fleeRepathCooldown <= 0) {
            Vec3 repulsion = this.computeCombinedRepulsion(threats);
            double runMod = this.getNavigationSpeedModifier(this.getTargetRunSpeed());
            LivingEntity protector = this.findSafeProtector(repulsion);
            if (protector != null && this.distanceToSqr(protector) > 9.0D) {
                foundEscapePath = this.getNavigation().moveTo(protector, runMod);
                this.fleeRepathCooldown = 10;
            } else {
                foundEscapePath = this.tryMultiAngleEscape(repulsion, runMod, nearestThreat);
                this.fleeRepathCooldown = foundEscapePath ? 10 : 8;
            }
        }

        double movedSq = 0.0D;
        if (this.hasLastCheckPos) {
            double dx = this.getX() - this.lastCheckX;
            double dz = this.getZ() - this.lastCheckZ;
            movedSq = dx * dx + dz * dz;
        }
        this.lastCheckX = this.getX();
        this.lastCheckZ = this.getZ();
        this.hasLastCheckPos = true;

        boolean stationary = movedSq < 0.0004D && this.getDeltaMovement().horizontalDistanceSqr() < 0.0006D;
        if (stationary || !foundEscapePath) {
            this.corneredTicks = Math.min(40, this.corneredTicks + 1);
        } else {
            this.corneredTicks = Math.max(0, this.corneredTicks - 2);
        }

        // Freaked_out remplace idle uniquement quand Toad est pourchassé ET bloqué sur place sans issue !
        if (this.corneredTicks >= 5 && (stationary || (this.getToadState() == TOAD_STATE_FREAKED_OUT && !foundEscapePath))) {
            this.setToadState(TOAD_STATE_FREAKED_OUT);
            this.getLookControl().setLookAt(nearestThreat, 40.0F, 30.0F);
        } else {
            this.setToadState(TOAD_STATE_FLEE);
        }
    }

    private Vec3 computeCombinedRepulsion(List<LivingEntity> threats) {
        double rx = 0.0D;
        double rz = 0.0D;
        for (LivingEntity t : threats) {
            double dx = this.getX() - t.getX();
            double dz = this.getZ() - t.getZ();
            double dist = Math.max(0.5D, Math.sqrt(dx * dx + dz * dz));
            double weight = 1.0D / dist;
            rx += (dx / dist) * weight;
            rz += (dz / dist) * weight;
        }
        double totalLen = Math.sqrt(rx * rx + rz * rz);
        if (totalLen < 1.0E-4D) {
            double yawRad = Math.toRadians(this.getYRot());
            return new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
        }
        return new Vec3(rx / totalLen, 0.0D, rz / totalLen);
    }

    @Nullable
    private LivingEntity findSafeProtector(Vec3 repulsionDir) {
        List<LivingEntity> protectors = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(15.0D, 4.0D, 15.0D),
                e -> e.isAlive() && (e instanceof IronGolem
                        || (e instanceof PiranhaPlantEntity p && p.isTamed())
                        || (e instanceof Player player && !player.isCreative() && !player.isSpectator()))
        );
        LivingEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity p : protectors) {
            Vec3 toP = new Vec3(p.getX() - this.getX(), 0.0D, p.getZ() - this.getZ());
            double len = Math.sqrt(toP.x * toP.x + toP.z * toP.z);
            if (len < 0.1D) {
                continue;
            }
            double dot = (toP.x / len) * repulsionDir.x + (toP.z / len) * repulsionDir.z;
            if (dot < -0.15D) {
                continue;
            }
            double dSq = this.distanceToSqr(p);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private boolean tryMultiAngleEscape(Vec3 escapeDir, double runMod, @Nullable LivingEntity fallbackThreat) {
        double[] anglesDeg = {0.0D, 35.0D, -35.0D, 70.0D, -70.0D, 110.0D, -110.0D};
        int start = Math.floorMod(this.tickCount + this.getId(), anglesDeg.length);
        int maxChecks = 3;
        for (int i = 0; i < maxChecks; i++) {
            double deg = anglesDeg[(start + i) % anglesDeg.length];
            double rad = Math.toRadians(deg);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);
            double dirX = escapeDir.x * cos - escapeDir.z * sin;
            double dirZ = escapeDir.x * sin + escapeDir.z * cos;

            int tx = (int) Math.floor(this.getX() + dirX * 9.0D);
            int tz = (int) Math.floor(this.getZ() + dirZ * 9.0D);
            int ty = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz);
            if (Math.abs(ty - this.getY()) > 4.0D) {
                ty = (int) Math.round(this.getY());
            }
            BlockPos targetPos = new BlockPos(tx, ty, tz);
            Path path = this.getNavigation().createPath(targetPos, 0);
            if (path != null && path.canReach()) {
                return this.getNavigation().moveTo(path, runMod);
            }
        }
        // Dégâts environnementaux : aucun attaquant, utiliser la direction de fuite choisie.
        Vec3 danger = fallbackThreat == null ? position().subtract(escapeDir) : fallbackThreat.position();
        Vec3 awayPos = DefaultRandomPos.getPosAway(this, 10, 4, danger);
        if (awayPos != null) {
            return this.getNavigation().moveTo(awayPos.x, awayPos.y, awayPos.z, runMod);
        }
        return false;
    }

    private List<LivingEntity> collectNearbyThreats() {
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(
                LivingEntity.class,
                this.getBoundingBox().inflate(11.0D, 5.0D, 11.0D),
                e -> {
                    if (!e.isAlive() || e == this || e instanceof ToadEntity || e instanceof Player) {
                        return false;
                    }
                    if (distanceToSqr(e) > 81.0D && !(e instanceof Mob pursuer && pursuer.getTarget() == this)) {
                        return false;
                    }
                    if (e instanceof PiranhaPlantEntity piranha && piranha.isTamed()) {
                        return false;
                    }
                    if (e instanceof DataDrivenMarioEntity marioMob) {
                        if (marioMob.isCrushed()) {
                            return false;
                        }
                        if (marioMob.getTarget() == this) {
                            return true;
                        }
                        return marioMob.isGoomba() || marioMob instanceof Enemy;
                    }
                    if (e instanceof Mob mob && mob.getTarget() == this) {
                        return true;
                    }
                    return e instanceof Enemy;
                }
        );

        // Seule la première menace doit être la plus proche pour le regard et les alertes.
        if (candidates.size() > 1) {
            LivingEntity closest = nearestEntity(candidates);
            java.util.Collections.swap(candidates, 0, candidates.indexOf(closest));
        }
        return candidates;
    }

    public boolean canTradeWith(Player player) {
        return player.isAlive() && !player.isSpectator() && player.level() == level()
                && distanceToSqr(player) <= 64.0D;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (this.isStressed()) {
            if (!this.level().isClientSide() && this.isTrader()) {
                this.playSound(SoundEvents.VILLAGER_NO, 0.85F, 1.15F);
                player.displayClientMessage(Component.translatable("message.mario_overworld.toad_shop.too_scared"), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }
        if (!this.level().isClientSide()) {
            this.endConversation();
        }

        // Donner un coffre à un Toad normal le transforme en Toad Trader avec son sac à dos !
        if (!this.isTrader() && held.is(Items.CHEST)) {
            if (!this.level().isClientSide()) {
                this.setTrader(true);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                this.playHiAnimation();
                this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.9F, 1.3F);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }

        if (this.isTrader()) {
            if (!this.level().isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                if (player.isShiftKeyDown()) {
                    net.mario.mario_overworld.adventure.Journal.talk(serverPlayer,this);
                    return InteractionResult.CONSUME;
                }
                if (tradingPlayer != null && tradingPlayer != player && canTradeWith(tradingPlayer)) {
                    player.displayClientMessage(Component.translatable("message.mario_overworld.toad_shop.busy"), true);
                    return InteractionResult.CONSUME;
                }
                net.mario.mario_overworld.shop.ToadShopManager.openShop(serverPlayer, this);
                if (this.hiCooldownTicks <= 0) {
                    this.playHiAnimation();
                    this.hiCooldownTicks = 60;
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide());
        }

        // Toad classique : fait coucou ("hi") avec des particules joyeuses Snowstorm !
        if (!this.level().isClientSide() && this.hiCooldownTicks <= 0) {
            this.playHiAnimation();
            this.hiCooldownTicks = 55;
            this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.85F, 1.45F);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean result = super.hurt(source, amount);
        if (result && !this.level().isClientSide()) {
            this.endConversation();
            this.interruptTradingSession(true);
            this.hurtPanicTicks = Math.max(this.hurtPanicTicks, 100);
            this.fleeRepathCooldown = 0;
            this.setToadState(TOAD_STATE_FLEE);
        }
        return result;
    }

    @Override
    public void die(DamageSource damageSource) {
        if (!this.level().isClientSide()) {
            this.interruptTradingSession(true);
        }
        super.die(damageSource);
    }

    // =========================================================================
    // IMPLÉMENTATION MERCHANT (TOAD TRADER : PIÈCES MARIO <-> OBJETS DU MOD)
    // =========================================================================

    private MerchantOffers buildDefaultOffers() {
        MerchantOffers offers = new MerchantOffers();
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 8), new ItemStack(ModItems.SUPER_MUSHROOM.get(), 1), 16, 2, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 16), new ItemStack(ModItems.FIRE_FLOWER.get(), 1), 12, 4, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 16), new ItemStack(ModItems.ICE_FLOWER.get(), 1), 12, 4, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 20), new ItemStack(ModItems.ONE_UP_MUSHROOM.get(), 1), 8, 6, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 32), new ItemStack(ModItems.SUPER_STAR.get(), 1), 6, 10, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 12), new ItemStack(ModItems.PIRANHA_SEED.get(), 1), 12, 4, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 14), new ItemStack(ModItems.GOOMBA_MASK.get(), 1), 8, 5, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 10), new ItemStack(ModBlocks.POW_BLOCK.get(), 1), 12, 3, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 25), new ItemStack(ModBlocks.BOOMBOX.get(), 1), 6, 6, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 12), new ItemStack(ModBlocks.WARP_PIPE.get(), 2), 12, 3, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 6), new ItemStack(ModItems.ROASTED_SHROOM.get(), 3), 16, 2, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 5), new ItemStack(ModItems.GOOMNUT.get(), 4), 16, 2, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.RED_COIN.get(), 2), new ItemStack(ModItems.GOLDEN_MUSHROOM.get(), 1), 8, 8, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.BLUE_COIN.get(), 2), new ItemStack(ModItems.BLUE_MUSHROOM.get(), 1), 8, 8, 0.05F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 24), new ItemStack(ModItems.BLUE_COIN.get(), 1), new ItemStack(ModBlocks.MARIO_KART_ITEM_BOX.get(), 1), 4, 12, 0.05F));
        // Bureau de change de Pièces Mario du village Toad
        offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 10), new ItemStack(ModItems.RED_COIN.get(), 1), 16, 1, 0.0F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.RED_COIN.get(), 1), new ItemStack(ModItems.COIN.get(), 10), 16, 1, 0.0F));
        offers.add(new MerchantOffer(new ItemStack(ModItems.BLUE_COIN.get(), 1), new ItemStack(ModItems.COIN.get(), 10), 16, 1, 0.0F));
        appendDynamicShopOffers(offers);
        return offers;
    }

    /**
     * Ajoute la Boombox et toutes les Cassettes de {@code boombox/tracks.json} si elles ne sont pas déjà
     * présentes dans les offres, et retire d'éventuelles anciennes cassettes obsolètes (permet de mettre à jour les Toads sauvegardés).
     */
    private void appendDynamicShopOffers(MerchantOffers offers) {
        offers.removeIf(existing -> {
            String tid = net.mario.mario_overworld.item.CassetteItem.getTrackId(existing.getResult());
            return tid != null && net.mario.mario_overworld.data.BoomboxCatalog.getById(tid) == null;
        });

        boolean hasBoombox = false;
        boolean hasWalkPhone = false;
        java.util.Set<String> existingCassettes = new java.util.HashSet<>();
        for (MerchantOffer existing : offers) {
            ItemStack res = existing.getResult();
            if (res.is(ModBlocks.BOOMBOX.get().asItem())) {
                hasBoombox = true;
            }
            if (res.is(ModItems.WALKPHONE.get())) {
                hasWalkPhone = true;
            }
            String tid = net.mario.mario_overworld.item.CassetteItem.getTrackId(res);
            if (tid != null) {
                existingCassettes.add(tid);
            }
        }
        if (!hasBoombox) {
            offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 25), new ItemStack(ModBlocks.BOOMBOX.get(), 1), 6, 6, 0.05F));
        }
        if (!hasWalkPhone) {
            offers.add(new MerchantOffer(new ItemStack(ModItems.COIN.get(), 30), new ItemStack(ModItems.WALKPHONE.get(), 1), 4, 6, 0.05F));
        }
        for (net.mario.mario_overworld.data.BoomboxCatalog.TrackEntry entry : net.mario.mario_overworld.data.BoomboxCatalog.getAllTracks()) {
            if (!existingCassettes.contains(entry.id())) {
                offers.add(new MerchantOffer(
                        new ItemStack(ModItems.COIN.get(), entry.price()),
                        net.mario.mario_overworld.item.CassetteItem.createStack(entry.id()),
                        4, 2, 0.05F
                ));
            }
        }
    }

    @Override
    public void setTradingPlayer(@Nullable Player player) {
        this.tradingPlayer = player;
    }

    @Override
    @Nullable
    public Player getTradingPlayer() {
        return this.tradingPlayer;
    }

    @Override
    public MerchantOffers getOffers() {
        if (this.merchantOffers == null) {
            this.merchantOffers = buildDefaultOffers();
            this.lastRestockDay = level().getDayTime() / 24000L;
        } else {
            this.appendDynamicShopOffers(this.merchantOffers);
        }
        return this.merchantOffers;
    }

    @Override
    public void overrideOffers(MerchantOffers offers) {
        this.merchantOffers = offers;
    }

    @Override
    public void openTradingScreen(Player player, Component displayName, int level) {
        java.util.OptionalInt optionalInt = player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                (containerId, inv, p) -> new net.mario.mario_overworld.menu.ToadMerchantMenu(containerId, inv, this),
                displayName
        ));
        if (optionalInt.isPresent()) {
            MerchantOffers offers = this.getOffers();
            if (!offers.isEmpty()) {
                player.sendMerchantOffers(optionalInt.getAsInt(), offers, level, this.getVillagerXp(), this.showProgressBar(), this.canRestock());
            }
        }
    }

    @Override
    public void notifyTrade(MerchantOffer offer) {
        if (this.tradingPlayer != null && this.tradingPlayer.containerMenu instanceof net.mario.mario_overworld.menu.ToadMerchantMenu toadMenu) {
            toadMenu.onTradeCompleted(offer);
        }
        offer.increaseUses();
        this.ambientSoundTime = -this.getAmbientSoundInterval();
        if (!this.level().isClientSide()) {
            this.playHiAnimation();
            this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.95F, 1.35F);
        }
    }

    @Override
    public void notifyTradeUpdated(ItemStack stack) {
        if (!this.level().isClientSide() && this.ambientSoundTime > -this.getAmbientSoundInterval() + 20) {
            this.ambientSoundTime = -this.getAmbientSoundInterval();
            this.level().playSound(null, this.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.7F, 1.4F);
        }
    }

    @Override
    public int getVillagerXp() {
        return 0;
    }

    @Override
    public void overrideXp(int xp) {
    }

    @Override
    public boolean showProgressBar() {
        return false;
    }

    @Override
    public SoundEvent getNotifyTradeSound() {
        return SoundEvents.VILLAGER_YES;
    }

    @Override
    public boolean isClientSide() {
        return this.level().isClientSide();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putString("ToadVariant", this.getVariant().getId());
        compound.putBoolean("ToadTrader", this.isTrader());
        if (this.homePos != null) {
            compound.putInt("ToadHomeX", this.homePos.getX());
            compound.putInt("ToadHomeY", this.homePos.getY());
            compound.putInt("ToadHomeZ", this.homePos.getZ());
        }
        if (this.merchantOffers != null && !this.merchantOffers.isEmpty()) {
            compound.putLong("ToadRestockDay", lastRestockDay);
            compound.put("ToadOffers", this.merchantOffers.createTag());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("ToadVariant")) {
            this.setVariant(ToadVariant.fromId(compound.getString("ToadVariant")));
        }
        if (compound.contains("ToadTrader")) {
            this.setTrader(compound.getBoolean("ToadTrader"));
        }
        if (compound.contains("ToadHomeX") && compound.contains("ToadHomeY") && compound.contains("ToadHomeZ")) {
            this.homePos = new BlockPos(
                    compound.getInt("ToadHomeX"),
                    compound.getInt("ToadHomeY"),
                    compound.getInt("ToadHomeZ")
            );
        }
        if (compound.contains("ToadOffers")) {
            this.merchantOffers = new MerchantOffers(compound.getCompound("ToadOffers"));
            lastRestockDay = compound.contains("ToadRestockDay") ? compound.getLong("ToadRestockDay") : level().getDayTime() / 24000L;
        }
    }
}
