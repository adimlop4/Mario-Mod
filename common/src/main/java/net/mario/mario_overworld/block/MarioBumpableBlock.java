package net.mario.mario_overworld.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Interface pour les blocs Mario qui réagissent :
 * - quand on saute dedans par en dessous (coup de tête) -> le contenu sort par le DESSUS
 * - quand on fonce dessus en Charge au sol (saut + accroupi) -> le contenu sort par le DESSOUS
 */
public interface MarioBumpableBlock {
    void onBumpedFromBelow(Level level, BlockPos pos, @Nullable Player player);

    /**
     * Appelé quand un joueur percute le bloc par le dessus pendant une Charge au sol.
     *
     * @return true si le joueur traverse le bloc et continue sa descente, false s'il s'arrête dessus.
     */
    default boolean onGroundPounded(Level level, BlockPos pos, Player player) {
        return false;
    }
}
