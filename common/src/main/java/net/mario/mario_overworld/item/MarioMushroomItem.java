package net.mario.mario_overworld.item;

import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.mario.mario_overworld.powerup.MarioPowerUpManager;
import net.mario.mario_overworld.util.MarioCoinData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Famille des Champignons Mario (Super Champi, 1-Up, Champi Bleu/Mini, Champi Doré)
 * animés avec GeckoLib 4 :
 * - Modèle 3D Blockbench : assets/mario_overworld/geo/item/mushroom.geo.json
 * - Animation d'écrasement/rebond idle : assets/mario_overworld/animations/item/mushroom.animation.json
 * - Sprite 2D uniquement dans l'inventaire (GUI).
 * - Modèle 3D animé avec "idle" lorsqu'il est posé au sol et tenu en main !
 * - Le champignon bleu a 30/100 la taille d'un champignon normal (0.15F vs 0.50F).
 * - Effets permanents / constants (sans timer de potion).
 */
public class MarioMushroomItem extends Item implements GeoAnimatable {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this, true);
    private final MushroomType type;

    public enum MushroomType {
        SUPER("super_mushroom", Rarity.UNCOMMON),
        ONE_UP("one_up_mushroom", Rarity.RARE),
        BLUE("blue_mushroom", Rarity.EPIC),
        GOLDEN("golden_mushroom", Rarity.EPIC);

        private final String id;
        private final Rarity rarity;

        MushroomType(String id, Rarity rarity) {
            this.id = id;
            this.rarity = rarity;
        }

        public String getId() {
            return this.id;
        }

        public Rarity getRarity() {
            return this.rarity;
        }
    }

    public MarioMushroomItem(MushroomType type, Properties properties) {
        super(properties.rarity(type.getRarity()));
        this.type = type;
    }

    public MushroomType getMushroomType() {
        return this.type;
    }

    /**
     * Échelle fidèle du modèle 3D :
     * Le champignon bleu est un Mini-Champi qui a 30/100 la taille d'un champignon normal (0.15F vs 0.50F).
     */
    public static float getMushroomScale(MarioMushroomItem item) {
        return item.getMushroomType() == MushroomType.BLUE ? 0.15F : 0.50F;
    }

    /**
     * Vérifie si le joueur a actuellement le Super Champignon actif.
     */
    public static boolean isSuperMushroomActive(Player player) {
        return MarioPowerUpManager.isSuperMario(player);
    }

    /**
     * Vérifie si le joueur a actuellement ce Power-Up actif (ex: Super Champignon ou Mini Champignon).
     * Les bonus instantanés (1-Up, Champignon Doré) ne sont pas des formes persistantes et renvoient toujours false.
     */
    public boolean isThisPowerUpActive(Player player) {
        if (this.type == MushroomType.ONE_UP || this.type == MushroomType.GOLDEN) {
            return false;
        }
        return MarioPowerUpManager.isPowerUpActive(player, this.type.getId());
    }

    @Override
    public InteractionResult interactLivingEntity(
            ItemStack stack,
            Player player,
            LivingEntity interactionTarget,
            InteractionHand usedHand
    ) {
        // Priorité Évolution Piranha (Phase 3) : le Super Champignon sert d'abord à faire grandir la plante.
        if (this.type == MushroomType.SUPER
                && interactionTarget instanceof net.mario.mario_overworld.entity.custom.PiranhaPlantEntity piranha
                && piranha.isTamed()) {
            piranha.tryEvolveWithItem(player, stack);
            return InteractionResult.sidedSuccess(player.level().isClientSide());
        }
        return super.interactLivingEntity(stack, player, interactionTarget, usedHand);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);

        // Règle Mario : si le joueur a déjà ce même Power-Up actif (ex: Super Champi ou Mini Champi),
        // il ne peut pas le consommer une deuxième fois et l'item reste dans son inventaire !
        if (isThisPowerUpActive(player)) {
            if (!level.isClientSide()) {
                player.displayClientMessage(
                        Component.translatable("message.mario_overworld.power_up_already_active"),
                        true
                );
                level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6F, 1.2F);
            }
            return InteractionResultHolder.fail(stack);
        }

        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            ItemStack sourceCopy = stack.copyWithCount(1);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            applyMushroomEffects(serverPlayer, this.type, sourceCopy);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /**
     * Applique les effets constants du champignon lorsqu'il est consommé ou touché au sol.
     */
    public static void applyMushroomEffects(ServerPlayer player, MushroomType type, ItemStack sourceStack) {
        ServerLevel level = player.serverLevel();
        double x = player.getX();
        double y = player.getY() + 0.5D;
        double z = player.getZ();

        switch (type) {
            case SUPER -> {
                player.heal(12.0F); // 6 cœurs restaurés
                player.getFoodData().eat(8, 6.0F);
                MarioPowerUpManager.equipPowerUp(player, "super_mushroom", sourceStack);
                level.sendParticles(ParticleTypes.HEART, x, y, z, 8, 0.35D, 0.35D, 0.35D, 0.05D);
            }
            case ONE_UP -> {
                // Champignon 1-Up (Vert) : +1 Vie permanente (Totem de résurrection) + 6 cœurs
                MarioCoinData.grantOneUp(player);
                player.heal(12.0F);
                player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.6F);
            }
            case BLUE -> {
                // Mini Champignon (Bleu) : Mini Mario (0.3 bloc de haut, saut hyper haut, marche sur l'eau)
                player.heal(8.0F);
                MarioPowerUpManager.equipPowerUp(player, "blue_mushroom", sourceStack);
                level.sendParticles(ParticleTypes.SPLASH, x, y, z, 20, 0.3D, 0.3D, 0.3D, 0.1D);
            }
            case GOLDEN -> {
                // Champignon Doré : Bonus immédiat (comme le Champi 1-Up vert)
                // +50 Pièces Mario directes + Soin complet + Son triomphal et particules dorées
                MarioCoinData.addCoins(player, 50);
                player.heal(20.0F);
                player.getFoodData().eat(8, 8.0F);
                player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.85F, 1.2F);
                player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.5F);
                level.sendParticles(ParticleTypes.WAX_ON, x, y, z, 25, 0.4D, 0.4D, 0.4D, 0.05D);
                level.sendParticles(ParticleTypes.CRIT, x, y, z, 20, 0.35D, 0.35D, 0.35D, 0.1D);
            }
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "mushroom_controller", 0, this::predicateMushroom));
    }

    private PlayState predicateMushroom(AnimationState<MarioMushroomItem> state) {
        return state.setAndContinue(IDLE_ANIM);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public double getTick(Object object) {
        return CoinRenderContext.getCurrentEntityTick();
    }
}
