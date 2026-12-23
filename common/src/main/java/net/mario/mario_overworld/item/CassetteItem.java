package net.mario.mario_overworld.item;

import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.data.BoomboxCatalog;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Cassette musicale pour Boombox : porte l'identifiant d'une piste de {@code boombox/tracks.json} (NBT "TrackId").
 * Une cassette par piste de {@code boombox/tracks.json} est générée automatiquement dans l'onglet créatif.
 */
public class CassetteItem extends Item {
    public static final String TAG_TRACK_ID = "TrackId";

    public CassetteItem(Properties properties) {
        super(properties);
    }

    public static ItemStack createStack(String trackId) {
        ItemStack stack = new ItemStack(ModItems.CASSETTE.get());
        stack.getOrCreateTag().putString(TAG_TRACK_ID, trackId);
        return stack;
    }

    public static @Nullable String getTrackId(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof CassetteItem) || !stack.hasTag()) {
            return null;
        }
        String id = stack.getTag().getString(TAG_TRACK_ID);
        return id.isEmpty() ? null : id;
    }

    public static Component getTrackTitleComponent(String trackId) {
        BoomboxCatalog.TrackEntry entry = BoomboxCatalog.getById(trackId);
        String fallback = entry != null ? entry.title() : trackId;
        return Component.translatableWithFallback("boombox." + Mario_overworld.MOD_ID + ".track." + trackId, fallback);
    }

    @Override
    public Component getName(ItemStack stack) {
        String trackId = getTrackId(stack);
        if (trackId == null) {
            return super.getName(stack);
        }
        return Component.translatable("item." + Mario_overworld.MOD_ID + ".cassette.named", getTrackTitleComponent(trackId));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String trackId = getTrackId(stack);
        if (trackId != null) {
            BoomboxCatalog.TrackEntry entry = BoomboxCatalog.getById(trackId);
            if (entry != null) {
                tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".cassette.game", entry.game()).withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".cassette.producer", entry.producer()).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        tooltip.add(Component.translatable("tooltip." + Mario_overworld.MOD_ID + ".cassette.hint").withStyle(ChatFormatting.AQUA));
    }
}
