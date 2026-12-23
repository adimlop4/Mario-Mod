package net.mario.mario_overworld.item;

import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.powerup.IMarioPowerUpItem;
import net.mario.mario_overworld.powerup.MarioPowerUpType;
import net.mario.mario_overworld.powerup.PlayerPowerUpData;
import net.minecraft.server.level.ServerPlayer;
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
 * Item Fleur de Feu (fire_flower) & Fleur de Glace (ice_flower) animés avec GeckoLib 4 :
 * - Modèle 3D Blockbench : assets/mario_overworld/geo/item/flower.geo.json
 * - Animation d'écrasement/rebond idle : assets/mario_overworld/animations/item/flower.animation.json
 * - Sprite 2D uniquement dans l'inventaire (GUI).
 * - Modèle 3D animé avec "idle" lorsqu'il est posé au sol et tenu en main !
 * - Priorité Évolution Piranha : Clic Droit sur une Plante Piranha apprivoisée fait évoluer la plante
 *   au lieu d'être consommé par le joueur (préparé pour Phase 2/3).
 * - Sinon, active PowerUpType.FIRE ou ICE sur le joueur (24 tirs, 3 tolérance, son power_up).
 */
public class MarioFlowerItem extends Item implements IMarioPowerUpItem, GeoAnimatable {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this, true);
    private final PlayerPowerUpData.PowerUpType flowerType;
    private final MarioPowerUpType marioPowerUpType;

    public MarioFlowerItem(
            PlayerPowerUpData.PowerUpType flowerType,
            MarioPowerUpType marioPowerUpType,
            Properties properties
    ) {
        super(properties.rarity(Rarity.RARE));
        this.flowerType = flowerType;
        this.marioPowerUpType = marioPowerUpType;
    }

    public PlayerPowerUpData.PowerUpType getFlowerType() {
        return this.flowerType;
    }

    @Override
    public MarioPowerUpType getPowerUpType() {
        return this.marioPowerUpType;
    }

    @Override
    public InteractionResult interactLivingEntity(
            ItemStack stack,
            Player player,
            LivingEntity interactionTarget,
            InteractionHand usedHand
    ) {
        // Priorité absolue : si on clique sur une Plante Piranha apprivoisée (Phase 3),
        // l'item évolue la plante ou bloque la consommation par le joueur.
        if (interactionTarget instanceof PiranhaPlantEntity piranha && piranha.isTamed()) {
            piranha.tryEvolveWithItem(player, stack);
            return InteractionResult.sidedSuccess(player.level().isClientSide());
        }
        return super.interactLivingEntity(stack, player, interactionTarget, usedHand);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            ItemStack sourceCopy = stack.copyWithCount(1);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            PlayerPowerUpData.activatePowerUp(serverPlayer, this.flowerType, sourceCopy);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    public static boolean isTamedPiranhaTarget(LivingEntity target) {
        return target instanceof PiranhaPlantEntity piranha && piranha.isTamed();
    }

    public String getFlowerId() {
        return this.flowerType == PlayerPowerUpData.PowerUpType.ICE ? "ice_flower" : "fire_flower";
    }

    public static float getFlowerScale() {
        return 0.50F;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "flower_controller", 0, this::predicateFlower));
    }

    private PlayState predicateFlower(AnimationState<MarioFlowerItem> state) {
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
