package net.mario.mario_overworld.adventure;

import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

public enum PlantOrders {
    AGGRESSIVE, DEFENSIVE, GUARD, PRIORITY, PASSIVE;

    public String key() { return name().toLowerCase(Locale.ROOT); }
    public Component label() { return Component.translatable("plant.mario_overworld."+key()); }
    public PlantOrders next() { return values()[(ordinal()+1)%values().length]; }

    public static PlantOrders read(String key) {
        for (var order : values()) if (order.key().equals(key)) return order;
        return AGGRESSIVE;
    }

    public static PlantOrders mode(ItemStack stack) {
        return stack.hasTag() ? read(stack.getTag().getString("PlantOrder")) : AGGRESSIVE;
    }

    public static int bond(ItemStack stack) {
        return stack.hasTag() ? Math.max(0, Math.min(10,stack.getTag().getInt("PlantBond"))) : 0;
    }

    public static void cycle(ItemStack stack, Player player) {
        var owner = PottedPiranhaItem.getOwnerUuid(stack);
        if (owner != null && !owner.equals(player.getUUID())) return;
        var order = mode(stack).next();
        stack.getOrCreateTag().putString("PlantOrder",order.key());
        player.displayClientMessage(order.label(),true);
    }

    // Always apply the species and PvP filters as well.
    public boolean allows(Player owner, LivingEntity target, double distanceSq) {
        return switch (this) {
            case PASSIVE -> false;
            case GUARD -> distanceSq <= 36;
            case DEFENSIVE -> owner != null && (owner.getLastHurtByMob()==target
                    || target instanceof Mob mob && mob.getTarget()==owner);
            default -> true;
        };
    }

    public double score(Player owner, LivingEntity target, double distanceSq) {
        if (this==PRIORITY && owner!=null && owner.getLastHurtMob()==target
                && owner.tickCount-owner.getLastHurtMobTimestamp() < 100) return -1;
        return distanceSq;
    }
}
