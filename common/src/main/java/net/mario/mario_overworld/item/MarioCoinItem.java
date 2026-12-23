package net.mario.mario_overworld.item;

import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.minecraft.world.item.Item;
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
 * Pièce Mario 3D (Dorée, Rouge, Bleue) propulsée par GeckoLib 4.
 * - Dans les airs (jetée ou jaillissant d'un bloc '?') : joue automatiquement l'animation "spawn".
 * - Posée au sol (ou tenue en main) : joue automatiquement l'animation "idle".
 */
public class MarioCoinItem extends Item implements GeoAnimatable {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation SPAWN_ANIM = RawAnimation.begin().thenLoop("spawn");

    private final String coinId;
    private final int coinValue;
    // singletonObject = true : crée un SingletonAnimatableInstanceCache qui isole chaque ItemEntity par son ID !
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this, true);

    public MarioCoinItem(String coinId, int coinValue, Properties properties) {
        super(properties);
        this.coinId = coinId;
        this.coinValue = coinValue;
    }

    public String getCoinId() {
        return this.coinId;
    }

    public int getCoinValue() {
        return this.coinValue;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "coin_controller", 2, this::predicateCoin));
    }

    private PlayState predicateCoin(AnimationState<MarioCoinItem> state) {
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
