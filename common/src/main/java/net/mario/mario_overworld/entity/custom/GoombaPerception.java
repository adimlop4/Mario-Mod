package net.mario.mario_overworld.entity.custom;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

final class GoombaPerception {
    private GoombaPerception() {}

    static boolean isWithinScanRange(GoombaEntity self, LivingEntity target) {
        if (target == null || !target.isAlive()) {
            return false;
        }
        boolean hasPackIntel = self.packIntelTicks > 0 && self.packIntelTargetId == target.getId();
        double maxRange = hasPackIntel ? 64.0D : self.getGoombaDetectionRange();
        if (self.distanceToSqr(target) > maxRange * maxRange) {
            return false;
        }
        double dy = Math.abs(target.getY() - self.getY());
        return dy <= (hasPackIntel ? 24.0D : 16.0D);
    }

    static boolean isWithinGoombaPursuitRange(GoombaEntity self, LivingEntity target) {
        if (!self.isWithinScanRange(target)) {
            return false;
        }
        boolean hasPackIntel = self.packIntelTicks > 0 && self.packIntelTargetId == target.getId();

        // 2. Prise en compte de la vue directe sans obstacle (hasGoombaSight)
        boolean hasSight = self.hasGoombaSight(target);
        if (hasSight) {
            self.unseenCombatTicks = 0;
            self.lastKnownTargetPos = target.position();
            return true;
        }

        if (hasPackIntel) {
            self.unseenCombatTicks = 0;
            self.lastKnownTargetPos = self.packIntelTargetPos != null ? self.packIntelTargetPos : target.position();
            return true;
        }

        // Si la cible passe derrière un obstacle (mur, bloc opaque) :
        // Les sons émis par la cible (sprint, pas) influencent la persistance de l'attention
        double audibleRange = self.getEffectiveAudibleRange(target);
        boolean hearsSound = self.distanceTo(target) <= audibleRange;
        if (hearsSound) {
            self.lastKnownTargetPos = target.position();
        }

        self.unseenCombatTicks++;
        int maxUnseenGrace = hearsSound ? 60 : 40;
        return self.unseenCombatTicks <= maxUnseenGrace;
    }

    static Player findWakeUpPlayerForSleepingMob(GoombaEntity self) {
        List<Player> nearbyPlayers = self.level().getEntitiesOfClass(
                Player.class,
                self.getBoundingBox().inflate(6.5D, 3.0D, 6.5D),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator() && !self.isPlayerMaskedFromGoomba(p)
        );
        Player closestCulprit = null;
        double closestDistSq = Double.MAX_VALUE;
        for (Player player : nearbyPlayers) {
            double distSq = self.distanceToSqr(player);
            boolean isSneaking = player.isShiftKeyDown() || player.isCrouching();
            boolean tooCloseWhileSneaking = isSneaking && distSq <= 2.0D * 2.0D;
            double audibleRange = GoombaEntity.getPlayerAudibleSoundRange(player);
            boolean noisyOrUnstealthedClose = !isSneaking && (distSq <= 4.5D * 4.5D || (audibleRange > 0.0D && distSq <= audibleRange * audibleRange));
            if ((tooCloseWhileSneaking || noisyOrUnstealthedClose) && distSq < closestDistSq) {
                closestDistSq = distSq;
                closestCulprit = player;
            }
        }
        return closestCulprit;
    }
}
