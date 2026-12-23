package net.mario.mario_overworld.item;

import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.mario.mario_overworld.util.MarioStarPowerManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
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
import software.bernie.geckolib.util.RenderUtils;

/**
 * Super Étoile (Power-Up Mario) propulsée par GeckoLib 4.
 * - Dans l'inventaire (GUI) et en main : utilise son sprite 2D (textures/item/super_star.png).
 * - Dans le monde (jetée ou sortant d'un bloc) : utilise son modèle 3D (geo/item/super_star.geo.json)
 *   avec l'animation "spawn" dans les airs et "idle" au sol.
 * - S'active automatiquement quand on la ramasse au sol OU en faisant clic droit avec en main (durée : 13,5s).
 */
public class MarioStarItem extends Item implements GeoAnimatable {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation SPAWN_ANIM = RawAnimation.begin().thenLoop("spawn");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this, true);

    public MarioStarItem(Properties properties) {
        super(properties.rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);

        // Si l'effet de Super Étoile est déjà actif, on ne la consomme pas à nouveau !
        if (MarioStarPowerManager.isStarActive(player)) {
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
            MarioStarPowerManager.activateStarPower(serverPlayer);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "star_controller", 2, this::predicateStar));
    }

    private PlayState predicateStar(AnimationState<MarioStarItem> state) {
        if (CoinRenderContext.isCurrentCoinInAir()) {
            return state.setAndContinue(SPAWN_ANIM);
        }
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
