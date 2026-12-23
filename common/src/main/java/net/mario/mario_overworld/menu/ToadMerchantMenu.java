package net.mario.mario_overworld.menu;

import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.item.MarioCoinItem;
import net.mario.mario_overworld.util.MarioCoinData;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jetbrains.annotations.Nullable;

/**
 * Menu d'échange dédié au Toad Marchand :
 * - Utilise l'écran MerchantMenu/MerchantScreen vanilla.
 * - Permet au joueur de payer directement depuis son compteur de Pièces Mario (HUD / {@link MarioCoinData})
 *   même s'il n'a aucun item de pièce physique dans son inventaire (en survie, les pièces ramassées
 *   vont automatiquement dans le compteur HUD).
 * - Empêche toute extraction ou duplication des pièces virtuelles placées temporairement dans les slots d'échange.
 */
public class ToadMerchantMenu extends MerchantMenu {
    private final Player player;

    private int virtualCount0 = 0;
    @Nullable
    private MarioCoinItem virtualItem0 = null;

    private int virtualCount1 = 0;
    @Nullable
    private MarioCoinItem virtualItem1 = null;

    public ToadMerchantMenu(int containerId, Inventory playerInventory, ToadEntity toad) {
        super(containerId, playerInventory, toad);
        this.player = playerInventory.player;
    }

    /**
     * Rembourse vers {@link MarioCoinData} toutes les pièces virtuelles encore présentes dans les slots 0 et 1.
     */
    private void refundVirtualCoins() {
        if (this.player.level().isClientSide()) {
            return;
        }
        int totalRefund = 0;

        if (this.virtualCount0 > 0 && this.virtualItem0 != null) {
            ItemStack stack0 = this.getSlot(0).getItem();
            int available = stack0.is(this.virtualItem0) ? stack0.getCount() : 0;
            int toRemove = Math.min(this.virtualCount0, available);
            if (toRemove > 0) {
                stack0.shrink(toRemove);
                this.getSlot(0).set(stack0.isEmpty() ? ItemStack.EMPTY : stack0);
                totalRefund += toRemove * this.virtualItem0.getCoinValue();
            }
            this.virtualCount0 = 0;
            this.virtualItem0 = null;
        }

        if (this.virtualCount1 > 0 && this.virtualItem1 != null) {
            ItemStack stack1 = this.getSlot(1).getItem();
            int available = stack1.is(this.virtualItem1) ? stack1.getCount() : 0;
            int toRemove = Math.min(this.virtualCount1, available);
            if (toRemove > 0) {
                stack1.shrink(toRemove);
                this.getSlot(1).set(stack1.isEmpty() ? ItemStack.EMPTY : stack1);
                totalRefund += toRemove * this.virtualItem1.getCoinValue();
            }
            this.virtualCount1 = 0;
            this.virtualItem1 = null;
        }

        if (totalRefund > 0) {
            // setCoins (et non addCoins) pour éviter de déclencher un 1-Up lors d'un simple remboursement
            MarioCoinData.setCoins(this.player, MarioCoinData.getCoins(this.player) + totalRefund);
        }
    }

    @Override
    public void tryMoveItems(int offerIndex) {
        this.refundVirtualCoins();
        super.tryMoveItems(offerIndex);

        if (this.player.level().isClientSide()) {
            return;
        }
        MerchantOffers offers = this.getOffers();
        if (offerIndex < 0 || offerIndex >= offers.size()) {
            return;
        }
        MerchantOffer offer = offers.get(offerIndex);
        if (offer.isOutOfStock()) {
            return;
        }
        // Ne pré-remplit pas le bureau de change (résultat = pièce) depuis le compteur HUD pour éviter tout exploit
        if (offer.getResult().getItem() instanceof MarioCoinItem) {
            return;
        }

        ItemStack costA = offer.getCostA();
        ItemStack costB = offer.getCostB();

        int missingA = 0;
        MarioCoinItem coinA = null;
        if (!costA.isEmpty() && costA.getItem() instanceof MarioCoinItem ca) {
            ItemStack current0 = this.getSlot(0).getItem();
            if (current0.isEmpty()) {
                missingA = costA.getCount();
                coinA = ca;
            } else if (current0.is(ca) && current0.getCount() < costA.getCount()) {
                missingA = costA.getCount() - current0.getCount();
                coinA = ca;
            }
        }

        int missingB = 0;
        MarioCoinItem coinB = null;
        if (!costB.isEmpty() && costB.getItem() instanceof MarioCoinItem cb) {
            ItemStack current1 = this.getSlot(1).getItem();
            if (current1.isEmpty()) {
                missingB = costB.getCount();
                coinB = cb;
            } else if (current1.is(cb) && current1.getCount() < costB.getCount()) {
                missingB = costB.getCount() - current1.getCount();
                coinB = cb;
            }
        }

        int neededPoints = (coinA != null ? missingA * coinA.getCoinValue() : 0)
                + (coinB != null ? missingB * coinB.getCoinValue() : 0);
        if (neededPoints <= 0) {
            return;
        }

        int playerCoins = MarioCoinData.getCoins(this.player);
        if (playerCoins < neededPoints) {
            return;
        }

        MarioCoinData.setCoins(this.player, playerCoins - neededPoints);

        if (coinA != null && missingA > 0) {
            ItemStack current0 = this.getSlot(0).getItem();
            int newCount = (current0.isEmpty() ? 0 : current0.getCount()) + missingA;
            this.getSlot(0).set(new ItemStack(coinA, newCount));
            this.virtualCount0 = missingA;
            this.virtualItem0 = coinA;
        }

        if (coinB != null && missingB > 0) {
            ItemStack current1 = this.getSlot(1).getItem();
            int newCount = (current1.isEmpty() ? 0 : current1.getCount()) + missingB;
            this.getSlot(1).set(new ItemStack(coinB, newCount));
            this.virtualCount1 = missingB;
            this.virtualItem1 = coinB;
        }

        this.slotsChanged(this.getSlot(0).container);
        this.broadcastChanges();
    }

    /**
     * Appelé par {@link ToadEntity#notifyTrade(MerchantOffer)} lorsqu'un échange est validé :
     * les pièces virtuelles consommées ne doivent plus être remboursées.
     */
    public void onTradeCompleted(MerchantOffer offer) {
        if (this.virtualCount0 > 0) {
            int consumed0 = offer.getCostA().getCount();
            this.virtualCount0 = Math.max(0, this.virtualCount0 - consumed0);
            if (this.virtualCount0 == 0) {
                this.virtualItem0 = null;
            }
        }
        if (this.virtualCount1 > 0 && !offer.getCostB().isEmpty()) {
            int consumed1 = offer.getCostB().getCount();
            this.virtualCount1 = Math.max(0, this.virtualCount1 - consumed1);
            if (this.virtualCount1 == 0) {
                this.virtualItem1 = null;
            }
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        // Interdit de sortir manuellement les pièces virtuelles des slots d'entrée (remboursement immédiat)
        if (!player.level().isClientSide()
                && ((slotId == 0 && this.virtualCount0 > 0) || (slotId == 1 && this.virtualCount1 > 0))) {
            this.refundVirtualCoins();
            this.slotsChanged(this.getSlot(0).container);
            this.broadcastChanges();
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public void removed(Player player) {
        this.refundVirtualCoins();
        super.removed(player);
    }
}
