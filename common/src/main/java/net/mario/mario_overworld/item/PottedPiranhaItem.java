package net.mario.mario_overworld.item;

import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.block.WarpPipeBlock;
import net.mario.mario_overworld.client.render.CoinRenderContext;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.powerup.PortablePiranhaManager;
import net.mario.mario_overworld.registry.ModEntities;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.mario.mario_overworld.adventure.PlantOrders;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Plante Piranha en Pot Portative (référence Mario Kart 8) :
 * - Obtenue via Shift + Clic Droit à mains nues sur une PiranhaPlantEntity apprivoisée dans un pot.
 * - Tenue en Off-hand ou main principale : mord automatiquement les ennemis à < 3 blocs devant le joueur
 *   toutes les 1.5 secondes (30 ticks) et accorde un boost Speed II pendant 2 secondes !
 * - Consomme de l'endurance/faim rechargeable avec de la viande ou de la poudre d'os.
 * - Peut être reposée dans un Pot de fleurs vide, sur un Tuyau Warp ou sur le sol (Shift + Clic Droit).
 */
public class PottedPiranhaItem extends Item implements GeoAnimatable {
    public static final int MAX_STAMINA = 24;
    public static final int BITE_INTERVAL_TICKS = 30;
    public static final double BITE_RANGE = 3.0D;
    public static final int SPEED_BOOST_TICKS = 40;
    public static final float BASE_BITE_DAMAGE = 6.0F;

    private static final String TAG_EVOLUTION = "PiranhaEvolution";
    private static final String TAG_STAMINA = "PiranhaStamina";
    private static final String TAG_HEALTH = "PiranhaHealth";
    private static final String TAG_OWNER_UUID = "OwnerUUID";

    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    public PottedPiranhaItem(Properties properties) {
        super(properties.rarity(Rarity.UNCOMMON));
    }

    public static ItemStack createFromEntity(PiranhaPlantEntity plant) {
        ItemStack stack = new ItemStack(ModItems.POTTED_PIRANHA_ITEM.get(), 1);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(TAG_EVOLUTION, plant.getEvolutionType().getId());
        tag.putString("PlantOrder",plant.order.key());
        tag.putInt("PlantBond",plant.bond);
        tag.putInt(TAG_STAMINA, Mth.clamp(plant.getPortableStamina(), 0, MAX_STAMINA));
        tag.putFloat(TAG_HEALTH, Math.max(1.0F, plant.getHealth()));
        if (plant.getOwnerUUID() != null) {
            tag.putUUID(TAG_OWNER_UUID, plant.getOwnerUUID());
        }
        if (plant.hasCustomName()) {
            stack.setHoverName(plant.getCustomName());
        }
        return stack;
    }

    public static PiranhaPlantEntity.EvolutionType getEvolutionType(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_EVOLUTION)) {
            return PiranhaPlantEntity.EvolutionType.CLASSIC;
        }
        return PiranhaPlantEntity.EvolutionType.fromId(tag.getString(TAG_EVOLUTION));
    }

    public static int getStamina(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_STAMINA)) {
            return MAX_STAMINA;
        }
        return Mth.clamp(tag.getInt(TAG_STAMINA), 0, MAX_STAMINA);
    }

    public static void setStamina(ItemStack stack, int stamina) {
        stack.getOrCreateTag().putInt(TAG_STAMINA, Mth.clamp(stamina, 0, MAX_STAMINA));
    }

    public static float getStoredHealth(ItemStack stack, PiranhaPlantEntity.EvolutionType evo) {
        CompoundTag tag = stack.getTag();
        float fallback = evo == PiranhaPlantEntity.EvolutionType.BIG ? 40.0F : 20.0F;
        if (tag == null || !tag.contains(TAG_HEALTH)) {
            return fallback;
        }
        return Math.max(1.0F, tag.getFloat(TAG_HEALTH));
    }

    @Nullable
    public static UUID getOwnerUuid(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.hasUUID(TAG_OWNER_UUID) ? tag.getUUID(TAG_OWNER_UUID) : null;
    }

    public static boolean isPiranhaFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(Items.BONE_MEAL)) {
            return true;
        }
        FoodProperties food = stack.getItem().getFoodProperties();
        if (food != null && food.isMeat()) {
            return true;
        }
        return stack.is(Items.ROTTEN_FLESH)
                || stack.is(Items.COD)
                || stack.is(Items.SALMON)
                || stack.is(Items.COOKED_COD)
                || stack.is(Items.COOKED_SALMON)
                || stack.is(Items.TROPICAL_FISH);
    }

    public static int getFoodStaminaRestore(ItemStack foodStack) {
        if (!isPiranhaFood(foodStack)) {
            return 0;
        }
        return foodStack.is(Items.BONE_MEAL) ? 6 : 10;
    }

    public static boolean tryFeedPiranhaStack(ItemStack pottedStack, ItemStack foodStack, @Nullable Player player) {
        if (!(pottedStack.getItem() instanceof PottedPiranhaItem)) {
            return false;
        }
        int restore = getFoodStaminaRestore(foodStack);
        int current = getStamina(pottedStack);
        if (restore <= 0 || current >= MAX_STAMINA) {
            return false;
        }
        int bond = Math.min(10,PlantOrders.bond(pottedStack)+1);
        pottedStack.getOrCreateTag().putInt("PlantBond",bond);
        setStamina(pottedStack, current + restore + bond/5);
        if (player == null || !player.getAbilities().instabuild) {
            foodStack.shrink(1);
        }
        if (player != null) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.85F, 1.05F);
            if (player.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.1D, player.getZ(), 6, 0.35D, 0.35D, 0.35D, 0.03D);
            }
        }
        return true;
    }

    public static boolean isValidPortableTarget(Player player, @Nullable LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate == player || candidate instanceof ArmorStand) {
            return false;
        }
        if (candidate instanceof Player attacker) {
            return PiranhaPlantEntity.shouldDefendOwner(player, attacker);
        }
        if (candidate instanceof PiranhaPlantEntity plant && plant.isTamed()) {
            return false;
        }
        if (candidate instanceof OwnableEntity ownable && player.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        if (candidate instanceof AbstractVillager || candidate instanceof AbstractGolem || candidate instanceof ToadEntity) {
            return false;
        }
        if (candidate instanceof Enemy || (candidate instanceof PiranhaPlantEntity wildPlant && !wildPlant.isTamed())) {
            return true;
        }
        if (candidate instanceof Mob mob && mob.getTarget() != null
                && (mob.getTarget() == player || player.getUUID().equals(mob.getTarget().getUUID()))) {
            return true;
        }
        return candidate == player.getLastHurtByMob() || candidate == player.getLastHurtMob();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack pottedStack = player.getItemInHand(usedHand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide()) PlantOrders.cycle(pottedStack,player);
            return InteractionResultHolder.sidedSuccess(pottedStack,level.isClientSide());
        }
        if (getStamina(pottedStack) < MAX_STAMINA) {
            InteractionHand otherHand = usedHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack otherStack = player.getItemInHand(otherHand);
            if (isPiranhaFood(otherStack)) {
                if (!level.isClientSide()) {
                    tryFeedPiranhaStack(pottedStack, otherStack, player);
                }
                return InteractionResultHolder.sidedSuccess(pottedStack, level.isClientSide());
            }
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack invStack = player.getInventory().getItem(i);
                if (isPiranhaFood(invStack)) {
                    if (!level.isClientSide()) {
                        tryFeedPiranhaStack(pottedStack, invStack, player);
                    }
                    return InteractionResultHolder.sidedSuccess(pottedStack, level.isClientSide());
                }
            }
        }
        return super.use(level, player, usedHand);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        Level level = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();

        InteractionResult potOrPipe = tryPlaceFromItem(level, player, stack, clickedPos);
        if (potOrPipe.consumesAction()) {
            return potOrPipe;
        }

        // Shift + Clic Droit sur le dessus d'un bloc solide : pose directement un nouveau Pot de Fleurs + la plante dedans
        if (player != null && (player.isShiftKeyDown() || player.isCrouching()) && context.getClickedFace() == Direction.UP) {
            BlockPos placePos = clickedPos.above();
            BlockPos abovePlantPos = placePos.above();
            if (!player.mayBuild() || !level.mayInteract(player, placePos)) {
                return InteractionResult.FAIL;
            }
            if (level.getBlockState(placePos).canBeReplaced()
                    && (level.getBlockState(abovePlantPos).isAir() || level.getBlockState(abovePlantPos).canBeReplaced())
                    && Blocks.FLOWER_POT.defaultBlockState().canSurvive(level, placePos)) {
                if (level.isClientSide()) {
                    return InteractionResult.SUCCESS;
                }
                level.setBlockAndUpdate(placePos, Blocks.FLOWER_POT.defaultBlockState());
                InteractionResult result = tryPlaceFromItem(level, player, stack, placePos);
                if (!result.consumesAction()) {
                    level.removeBlock(placePos, false);
                }
                return result;
            }
        }

        return InteractionResult.PASS;
    }

    public static InteractionResult tryPlaceFromItem(
            Level level,
            @Nullable Player player,
            ItemStack stack,
            BlockPos anchorPos
    ) {
        if (!(stack.getItem() instanceof PottedPiranhaItem)) {
            return InteractionResult.PASS;
        }
        BlockState clickedState = level.getBlockState(anchorPos);
        boolean isWarpPipe = clickedState.getBlock() instanceof WarpPipeBlock;
        boolean isEmptyPot = clickedState.getBlock() instanceof FlowerPotBlock pot && pot.getContent() == Blocks.AIR;
        if (!isWarpPipe && !isEmptyPot) {
            return InteractionResult.PASS;
        }
        if (player != null && (!player.mayBuild() || !level.mayInteract(player, anchorPos))) {
            return InteractionResult.FAIL;
        }

        BlockPos abovePos = anchorPos.above();
        BlockState aboveState = level.getBlockState(abovePos);
        if (!aboveState.isAir() && !aboveState.canBeReplaced()) {
            return InteractionResult.FAIL;
        }
        PiranhaPlantEntity.EvolutionType evoCheck = getEvolutionType(stack);
        if (evoCheck == PiranhaPlantEntity.EvolutionType.BIG || !isEmptyPot) {
            BlockPos headCheckPos = abovePos.above();
            BlockState headCheckState = level.getBlockState(headCheckPos);
            if (!headCheckState.isAir() && !headCheckState.canBeReplaced()) {
                return InteractionResult.FAIL;
            }
        }

        List<PiranhaPlantEntity> existing = level.getEntitiesOfClass(
                PiranhaPlantEntity.class,
                new AABB(anchorPos).inflate(1.5D),
                plant -> plant.isAlive() && anchorPos.equals(plant.getAnchorPos())
        );
        if (!existing.isEmpty()) {
            return InteractionResult.FAIL;
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        var supplier = ModEntities.getDataDrivenEntities().get("piranha_plant");
        if (supplier == null) {
            return InteractionResult.FAIL;
        }
        EntityType<DataDrivenMarioEntity> entityType = supplier.get();
        DataDrivenMarioEntity spawned = entityType.create(level);
        if (!(spawned instanceof PiranhaPlantEntity piranha)) {
            if (spawned != null) {
                spawned.discard();
            }
            return InteractionResult.FAIL;
        }

        double spawnY = isEmptyPot ? anchorPos.getY() + 0.375D : anchorPos.getY() + 1.0D;
        float facingYaw = player != null ? (player.getYRot() + 180.0F) : 0.0F;
        piranha.moveTo(anchorPos.getX() + 0.5D, spawnY, anchorPos.getZ() + 0.5D, facingYaw, 0.0F);
        piranha.setYBodyRot(facingYaw);
        piranha.setYHeadRot(facingYaw);

        PiranhaPlantEntity.EvolutionType evo = getEvolutionType(stack);
        piranha.setEvolutionType(evo);
        piranha.setTamed(true);
        UUID ownerUuid = getOwnerUuid(stack);
        if (ownerUuid == null && player != null) {
            ownerUuid = player.getUUID();
        }
        piranha.setOwnerUUID(ownerUuid);
        piranha.order = PlantOrders.mode(stack);
        piranha.bond = PlantOrders.bond(stack);
        piranha.setAnchorPos(anchorPos);
        piranha.setPlantedInPot(isEmptyPot);
        piranha.setPortableStamina(getStamina(stack));
        piranha.setNoGravity(true);
        piranha.applyEvolutionStats(false);
        piranha.setHealth(Math.min(piranha.getMaxHealth(), getStoredHealth(stack, evo)));
        if (stack.hasCustomHoverName()) {
            piranha.setCustomName(stack.getHoverName());
        }

        if (level.addFreshEntity(piranha)) {
            PortablePiranhaManager.transferStateOnPlace(player, stack, piranha);
            level.playSound(null, anchorPos, SoundEvents.FLOWERING_AZALEA_PLACE, SoundSource.BLOCKS, 0.9F, 1.1F);
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.HAPPY_VILLAGER, anchorPos.getX() + 0.5D, spawnY + 0.65D, anchorPos.getZ() + 0.5D, 8, 0.25D, 0.25D, 0.25D, 0.02D);
            }
            consumePlacedPortableStack(player, stack);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.FAIL;
    }

    /**
     * Retire le pot portatif posé de la main du joueur, même en Créatif (où Minecraft restaure
     * autrement l'ancien compteur de la pile après ItemStack.useOn).
     */
    private static void consumePlacedPortableStack(@Nullable Player player, ItemStack stack) {
        if (player == null) {
            stack.shrink(1);
            return;
        }
        InteractionHand heldHand = null;
        if (player.getMainHandItem() == stack) {
            heldHand = InteractionHand.MAIN_HAND;
        } else if (player.getOffhandItem() == stack) {
            heldHand = InteractionHand.OFF_HAND;
        }
        if (heldHand != null) {
            ItemStack remaining = stack.copy();
            remaining.shrink(1);
            player.setItemInHand(heldHand, remaining.isEmpty() ? ItemStack.EMPTY : remaining);
        } else {
            stack.shrink(1);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.inventoryMenu.broadcastChanges();
        }
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack stack, Slot slot, ClickAction action, Player player) {
        if (action == ClickAction.SECONDARY && slot.hasItem() && tryFeedPiranhaStack(stack, slot.getItem(), player)) {
            return true;
        }
        return super.overrideStackedOnOther(stack, slot, action, player);
    }

    @Override
    public boolean overrideOtherStackedOnMe(
            ItemStack stack,
            ItemStack other,
            Slot slot,
            ClickAction action,
            Player player,
            SlotAccess access
    ) {
        if (action == ClickAction.SECONDARY && !other.isEmpty() && tryFeedPiranhaStack(stack, other, player)) {
            return true;
        }
        return super.overrideOtherStackedOnMe(stack, other, slot, action, player, access);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * getStamina(stack) / (float) MAX_STAMINA);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float ratio = Math.max(0.0F, Math.min(1.0F, getStamina(stack) / (float) MAX_STAMINA));
        return Mth.hsvToRgb(ratio / 3.0F, 0.95F, 1.0F);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltipComponents, TooltipFlag isAdvanced) {
        super.appendHoverText(stack, level, tooltipComponents, isAdvanced);
        PiranhaPlantEntity.EvolutionType evo = getEvolutionType(stack);
        tooltipComponents.add(PlantOrders.mode(stack).label());
        tooltipComponents.add(Component.translatable("plant.mario_overworld.bond",PlantOrders.bond(stack)));
        int stamina = getStamina(stack);
        tooltipComponents.add(Component.translatable(
                "tooltip.mario_overworld.potted_piranha.evolution",
                Component.translatable("evolution.mario_overworld.piranha_plant." + evo.getId())
        ).withStyle(ChatFormatting.GOLD));
        tooltipComponents.add(Component.translatable("tooltip.mario_overworld.potted_piranha.stamina", stamina, MAX_STAMINA).withStyle(stamina > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        if (stamina <= 0) {
            tooltipComponents.add(Component.translatable("tooltip.mario_overworld.potted_piranha.empty").withStyle(ChatFormatting.YELLOW));
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "potted_piranha_controller", 0, this::predicatePotted));
    }

    private PlayState predicatePotted(AnimationState<PottedPiranhaItem> state) {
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
