package net.mario.mario_overworld.item;

import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * WalkPhone : casque audio portable équipé sur la tête, capable de lire les cassettes de Boombox.
 * La cassette insérée est stockée dans le NBT "TrackId" de l'ItemStack.
 */
public class WalkPhoneItem extends Item implements Equipable {
    public static final String TAG_TRACK_ID = "TrackId";

    public WalkPhoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
        if (!(ctx.getLevel().getBlockState(ctx.getClickedPos()).getBlock() instanceof net.mario.mario_overworld.block.WarpPipeBlock))
            return net.minecraft.world.InteractionResult.PASS;
        if (ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p)
            net.mario.mario_overworld.adventure.PipeNetwork.get(p.serverLevel()).select(p,ctx.getClickedPos());
        return net.minecraft.world.InteractionResult.sidedSuccess(ctx.getLevel().isClientSide());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player.isShiftKeyDown()) {
            if (player instanceof net.minecraft.server.level.ServerPlayer p)
                net.mario.mario_overworld.adventure.Journal.open(p);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide());
        }
        return this.swapWithEquipmentSlot(this, level, player, hand);
    }

    public static @Nullable String getTrackId(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof WalkPhoneItem) || !stack.hasTag()) {
            return null;
        }
        String id = stack.getTag().getString(TAG_TRACK_ID);
        return id.isEmpty() ? null : id;
    }

    public static boolean hasCassette(ItemStack stack) {
        return getTrackId(stack) != null;
    }

    public static void setTrackId(ItemStack stack, @Nullable String trackId) {
        if (stack.isEmpty() || !(stack.getItem() instanceof WalkPhoneItem)) {
            return;
        }
        if (trackId == null || trackId.isBlank()) {
            if (stack.hasTag()) {
                stack.getTag().remove(TAG_TRACK_ID);
                if (stack.getTag().isEmpty()) {
                    stack.setTag(null);
                }
            }
            return;
        }
        stack.getOrCreateTag().putString(TAG_TRACK_ID, trackId.trim());
    }

    public static ItemStack createCassetteStack(ItemStack walkphone) {
        String id = getTrackId(walkphone);
        return id != null ? CassetteItem.createStack(id) : ItemStack.EMPTY;
    }

    @Override
    public boolean overrideOtherStackedOnMe(
            ItemStack walkphone,
            ItemStack other,
            Slot slot,
            ClickAction action,
            Player player,
            SlotAccess carriedAccess
    ) {
        if (!slot.allowModification(player)) {
            return false;
        }
        if (other.getItem() instanceof CassetteItem) {
            String newTrack = CassetteItem.getTrackId(other);
            if (newTrack == null) {
                return false;
            }
            ItemStack previous = createCassetteStack(walkphone);
            setTrackId(walkphone, newTrack);
            if (other.getCount() > 1) {
                other.shrink(1);
                if (!previous.isEmpty() && !player.getInventory().add(previous)) {
                    player.drop(previous, false);
                }
            } else {
                carriedAccess.set(previous);
            }
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 1.15F);
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && hasCassette(walkphone)) {
            ItemStack ejected = createCassetteStack(walkphone);
            setTrackId(walkphone, null);
            carriedAccess.set(ejected);
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 0.75F);
            return true;
        }
        return false;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack walkphone, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
            return false;
        }
        ItemStack inSlot = slot.getItem();
        if (inSlot.getItem() instanceof CassetteItem) {
            String newTrack = CassetteItem.getTrackId(inSlot);
            if (newTrack == null) {
                return false;
            }
            ItemStack previous = createCassetteStack(walkphone);
            setTrackId(walkphone, newTrack);
            if (inSlot.getCount() > 1) {
                inSlot.shrink(1);
                if (!previous.isEmpty() && !player.getInventory().add(previous)) {
                    player.drop(previous, false);
                }
            } else {
                slot.set(previous);
            }
            player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 1.15F);
            return true;
        }
        if (inSlot.isEmpty() && hasCassette(walkphone)) {
            ItemStack ejected = createCassetteStack(walkphone);
            if (slot.mayPlace(ejected)) {
                setTrackId(walkphone, null);
                slot.set(ejected);
                player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 0.75F);
                return true;
            }
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String trackId = getTrackId(stack);
        if (trackId != null) {
            tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".walkphone.playing",
                    CassetteItem.getTrackTitleComponent(trackId)).withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".walkphone.empty")
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".walkphone.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
