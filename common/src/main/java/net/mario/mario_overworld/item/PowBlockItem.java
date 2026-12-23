package net.mario.mario_overworld.item;

import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Item du Bloc POW (3D GeckoLib) :
 * - Clic droit sur un bloc : pose le bloc POW en tant que bloc 3D (qui pourra être ramassé au clic droit).
 * - Clic droit dans l'air : lance le bloc POW vers l'avant ! Dès qu'il percute le sol, il fait tout trembler.
 */
public class PowBlockItem extends BlockItem implements GeoAnimatable {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this, true);

    public PowBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        // Accroupi (Shift) : permet de poser le Bloc POW statique sur une structure / un bloc (Survie et Créatif)
        if (player != null && player.isShiftKeyDown()) {
            return super.useOn(context);
        }
        // Debout (clic droit normal) : lance le Bloc POW vers l'avant pour tout faire trembler à l'impact !
        if (player != null) {
            return this.use(context.getLevel(), player, context.getHand()).getResult();
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, 15);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.75F, 0.65F);

        if (!level.isClientSide()) {
            Vec3 look = player.getLookAngle();
            double spawnX = player.getX();
            double spawnY = player.getEyeY() - 0.1D;
            double spawnZ = player.getZ();

            ItemStack single = stack.copy();
            single.setCount(1);

            ItemEntity thrownPow = new ItemEntity(level, spawnX, spawnY, spawnZ, single);
            double speed = 0.82D;
            thrownPow.setDeltaMovement(new Vec3(
                    look.x * speed,
                    look.y * speed + 0.22D,
                    look.z * speed
            ));
            thrownPow.setThrower(player.getUUID());
            thrownPow.addTag("MarioThrownPow");
            thrownPow.setPickUpDelay(30);
            thrownPow.hasImpulse = true;

            level.addFreshEntity(thrownPow);

            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.awardStat(Stats.ITEM_USED.get(this));
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public double getTick(Object object) {
        return CoinRenderContext.getCurrentEntityTick();
    }
}
