package net.mario.mario_overworld.item;

import dev.architectury.core.item.ArchitecturySpawnEggItem;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtils;

/**
 * Œuf d'apparition avancé pour Super Mario: Overworld.
 * Supporte simultanément :
 * - Une icône 2D Pixel-Art dans l'inventaire (textures/item/<id>_spawn_egg.png)
 * - Un modèle 3D Blockbench animé dans la main du joueur (geo/item/<id>_spawn_egg.geo.json + textures/item/<id>_spawn_egg_3d.png)
 */
public class MarioSpawnEggItem extends ArchitecturySpawnEggItem implements GeoAnimatable {
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");

    private final String eggId;
    private final boolean hand3d;
    private final boolean glowLayer;
    private final int dynamicLightLevel;
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this, true);

    public MarioSpawnEggItem(
            String eggId,
            RegistrySupplier<? extends EntityType<? extends Mob>> entityType,
            int primaryColor,
            int secondaryColor,
            boolean hand3d,
            boolean glowLayer,
            int dynamicLightLevel,
            Properties properties
    ) {
        super(entityType, primaryColor, secondaryColor, properties);
        this.eggId = eggId;
        this.hand3d = hand3d;
        this.glowLayer = glowLayer;
        this.dynamicLightLevel = Math.max(0, Math.min(15, dynamicLightLevel));
    }

    public String getEggId() {
        return this.eggId;
    }

    public boolean hasHand3dModel() {
        return this.hand3d;
    }

    public boolean hasGlowLayer() {
        return this.glowLayer;
    }

    public int getDynamicLightLevel() {
        return this.dynamicLightLevel;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 0, state -> state.setAndContinue(IDLE_ANIM)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    @Override
    public double getTick(Object object) {
        return RenderUtils.getCurrentTick();
    }
}
