package net.mario.mario_overworld.block;

import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.TickEvent;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class MarioBlockHelper {

    private static final List<CoinCircleSequence> ACTIVE_SEQUENCES = new CopyOnWriteArrayList<>();

    private MarioBlockHelper() {
    }

    public static void initCommon() {
        TickEvent.SERVER_POST.register(server -> tickSequences());
        LifecycleEvent.SERVER_STOPPED.register(server -> ACTIVE_SEQUENCES.clear());
    }

    private static void tickSequences() {
        if (ACTIVE_SEQUENCES.isEmpty()) {
            return;
        }
        ACTIVE_SEQUENCES.removeIf(CoinCircleSequence::tick);
    }

    public static void playBumpSound(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        net.mario.mario_overworld.entity.custom.GoombaTickCache.invalidatePowerUpBlocks(level, pos);
        SoundEvent customBump = ModSounds.getOrNull("block.mario.bump");
        if (customBump != null) {
            level.playSound(null, pos, customBump, SoundSource.BLOCKS, 0.65F, 1.0F);
        } else {
            level.playSound(null, pos, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 0.45F, 1.6F);
        }
    }

    public static void releaseContent(Level level, BlockPos pos, MarioBlockContent content, boolean downward) {
        releaseContent(level, pos, content, downward, null);
    }

    /**
     * Fait sortir le contenu du bloc :
     * 1. Si c'est la fontaine de 10 pièces : elles jaillissent progressivement sur 360° pour former un cercle parfait au sol !
     * 2. Si c'est un item / power-up / petites pièces : calcule la trajectoire parabolique exacte pour atterrir
     *    directement sur le joueur, évitant ainsi d'avoir à chercher l'objet.
     */
    public static void releaseContent(Level level, BlockPos pos, MarioBlockContent content, boolean downward, @Nullable Player player) {
        if (level.isClientSide() || content == MarioBlockContent.NONE) {
            return;
        }

        // Cas 1 : Fontaine de 10 pièces jaillissant sur 360° en cercle parfait
        if (content == MarioBlockContent.COINS_10 && level instanceof ServerLevel serverLevel) {
            startCoinCircleSequence(serverLevel, pos, downward, player);
            return;
        }

        // Cas 2 : Objets, power-ups ou pièces (1 à 3)
        List<ItemStack> drops = content.createDrops();
        for (ItemStack stack : drops) {
            if (downward) {
                popItemBelow(level, pos, stack, 0.08D);
            } else if (stack.getItem() instanceof net.mario.mario_overworld.item.MarioStarItem) {
                // L'Étoile Mario bondit vers l'avant et s'échappe pour que le joueur la poursuive (style Mario) !
                popEscapingStar(level, pos, stack, player);
            } else if (player != null) {
                // Pour les autres objets / power-ups / pièces : atterrit directement sur le joueur
                popItemTowardPlayer(level, pos, stack, player);
            } else {
                popItemAbove(level, pos, stack, 0.08D, null);
            }
        }
    }

    /**
     * Fait jaillir la Super Étoile du bloc avec une trajectoire fuyante :
     * Elle saute du bloc et commence immédiatement ses bonds dynamiques vers l'avant !
     */
    public static void popEscapingStar(Level level, BlockPos pos, ItemStack stack, @Nullable Player player) {
        if (level.isClientSide() || stack.isEmpty()) {
            return;
        }

        double spawnX = pos.getX() + 0.5D;
        double spawnY = pos.getY() + 1.15D;
        double spawnZ = pos.getZ() + 0.5D;

        // Direction de fuite : vers l'avant du regard du joueur (ou direction opposée s'il est très proche)
        double escapeAngle;
        if (player != null) {
            Vec3 look = player.getLookAngle();
            escapeAngle = Math.atan2(look.z, look.x) + (level.random.nextDouble() - 0.5D) * 0.4D;
        } else {
            escapeAngle = level.random.nextDouble() * Math.PI * 2.0D;
        }

        double hSpeed = 0.16D;
        double vx = Math.cos(escapeAngle) * hSpeed;
        double vz = Math.sin(escapeAngle) * hSpeed;
        double vy = 0.42D;

        ItemEntity starEntity = new ItemEntity(level, spawnX, spawnY, spawnZ, stack);
        starEntity.setDeltaMovement(new Vec3(vx, vy, vz));
        starEntity.setPickUpDelay(15); // Petit délai pour laisser le temps à l'étoile de commencer à bondir
        level.addFreshEntity(starEntity);

        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.END_ROD, spawnX, spawnY + 0.2D, spawnZ, 12, 0.25D, 0.25D, 0.25D, 0.05D);
        }
    }

    /**
     * Calcule la trajectoire parabolique pour faire atterrir l'objet (power-up ou pièce)
     * directement au sol dans une zone accessible au joueur, en franchissant toujours les rebords du bloc !
     */
    public static void popItemTowardPlayer(Level level, BlockPos pos, ItemStack stack, Player player) {
        if (level.isClientSide() || stack.isEmpty()) {
            return;
        }

        double spawnX = pos.getX() + 0.5D;
        double spawnY = pos.getY() + 1.15D;
        double spawnZ = pos.getZ() + 0.5D;

        double dx = player.getX() - spawnX;
        double dz = player.getZ() - spawnZ;
        double dist = Math.sqrt(dx * dx + dz * dz);

        // Si le joueur est sous le bloc ou très proche (< 1.25 bloc), on force une impulsion
        // d'au moins 1.30 bloc dans la direction du joueur pour que l'item quitte obligatoirement le dessus du bloc !
        if (dist < 1.25D) {
            if (dist > 0.08D) {
                dx = (dx / dist) * 1.30D;
                dz = (dz / dist) * 1.30D;
            } else {
                float yRot = player.getYRot();
                double rad = Math.toRadians(yRot + 90.0D);
                dx = Math.cos(rad) * 1.30D;
                dz = Math.sin(rad) * 1.30D;
            }
        }

        double vy0 = 0.44D;
        double dragSum = 13.0D;

        double vx = dx / dragSum;
        double vz = dz / dragSum;

        ItemEntity itemEntity = new ItemEntity(level, spawnX, spawnY, spawnZ, stack);
        itemEntity.setDeltaMovement(new Vec3(vx, vy0, vz));
        itemEntity.setPickUpDelay(2); // Prêt à être collecté dès l'impact
        level.addFreshEntity(itemEntity);

        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CRIT, spawnX, spawnY + 0.2D, spawnZ, 8, 0.2D, 0.2D, 0.2D, 0.1D);
        }
    }

    /**
     * Démarre la séquence progressive de 10 pièces réparties sur un cercle complet de 360°.
     */
    private static void startCoinCircleSequence(ServerLevel level, BlockPos pos, boolean downward, @Nullable Player player) {
        double spawnX = pos.getX() + 0.5D;
        double spawnY = downward ? pos.getY() - 0.25D : pos.getY() + 1.15D;
        double spawnZ = pos.getZ() + 0.5D;

        // Angle de départ aléatoire pour varier chaque jaillissement circulaire à 360°
        double baseAngle = level.random.nextDouble() * Math.PI * 2.0D;

        ACTIVE_SEQUENCES.add(new CoinCircleSequence(level, pos, spawnX, spawnY, spawnZ, baseAngle, 10, downward));
    }

    /**
     * Déclenche automatiquement le Bloc POW situé directement au-dessus d'un bloc Mario percuté par en-dessous,
     * et projette/élimine tout ennemi Mario (ex: Goomba, Koopa) qui marchait sur le bloc au moment de l'impact !
     */
    public static void triggerPowBlockAboveIfPresent(Level level, BlockPos pos, @Nullable Player player) {
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        if (aboveState.getBlock() instanceof PowBlock) {
            level.removeBlock(above, false);
            PowShockwave.trigger(level, above, player);
        }

        if (!level.isClientSide()) {
            net.minecraft.world.phys.AABB boxAbove = new net.minecraft.world.phys.AABB(
                    pos.getX() - 0.1D, pos.getY() + 0.9D, pos.getZ() - 0.1D,
                    pos.getX() + 1.1D, pos.getY() + 2.0D, pos.getZ() + 1.1D
            );
            List<net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity> mobsOnBlock =
                    level.getEntitiesOfClass(net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity.class, boxAbove);
            for (net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity mob : mobsOnBlock) {
                mob.knockedOutFromBelow(player);
            }
        }
    }

    public static void popItemAbove(Level level, BlockPos pos, ItemStack stack, double extraUpwardVelocity) {
        popItemAbove(level, pos, stack, extraUpwardVelocity, null);
    }

    public static void popItemAbove(Level level, BlockPos pos, ItemStack stack, double extraUpwardVelocity, @Nullable Player player) {
        if (level.isClientSide() || stack.isEmpty()) {
            return;
        }
        if (player != null) {
            popItemTowardPlayer(level, pos, stack, player);
        } else {
            spawnPoppedItem(level, pos.getX() + 0.5D, pos.getY() + 1.10D, pos.getZ() + 0.5D, stack, 0.44D + extraUpwardVelocity, 0.0D, 0.0D);
        }
    }

    public static void popItemBelow(Level level, BlockPos pos, ItemStack stack, double extraVelocity) {
        if (level.isClientSide() || stack.isEmpty()) {
            return;
        }
        double vx = (level.random.nextDouble() - 0.5D) * 0.08D;
        double vz = (level.random.nextDouble() - 0.5D) * 0.08D;
        spawnPoppedItem(level, pos.getX() + 0.5D, pos.getY() - 0.35D, pos.getZ() + 0.5D, stack, -0.12D - extraVelocity * 0.5D, vx, vz);
    }

    private static void spawnPoppedItem(Level level, double x, double y, double z, ItemStack stack, double vy, double vx, double vz) {
        ItemEntity itemEntity = new ItemEntity(level, x, y, z, stack);
        itemEntity.setDeltaMovement(new Vec3(vx, vy, vz));
        itemEntity.setPickUpDelay(8);
        level.addFreshEntity(itemEntity);

        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CRIT, x, y + 0.2D, z, 8, 0.2D, 0.2D, 0.2D, 0.1D);
        }
    }

    /**
     * Séquence progressive générant 10 pièces l'une après l'autre réparties sur 360°,
     * créant un cercle parfait qui se dessine sous les yeux du joueur !
     */
    private static final class CoinCircleSequence {
        final ServerLevel level;
        final BlockPos pos;
        final double centerX;
        final double centerY;
        final double centerZ;
        final double baseAngle;
        final int totalCoins;
        final boolean downward;
        int coinsSpawned = 0;
        int nextDelay = 0;

        CoinCircleSequence(ServerLevel level, BlockPos pos, double centerX, double centerY, double centerZ, double baseAngle, int totalCoins, boolean downward) {
            this.level = level;
            this.pos = pos.immutable();
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.baseAngle = baseAngle;
            this.totalCoins = totalCoins;
            this.downward = downward;
        }

        boolean tick() {
            if (this.nextDelay > 0) {
                this.nextDelay--;
                return false;
            }

            int i = this.coinsSpawned;
            // Répartition régulière sur 360° pour former un cercle parfait
            double angle = this.baseAngle + ((double) i / (double) this.totalCoins) * (Math.PI * 2.0D);
            double hSpeed = this.downward ? 0.16D : 0.22D;
            double vx = Math.cos(angle) * hSpeed;
            double vz = Math.sin(angle) * hSpeed;
            double vy = this.downward ? -0.16D : 0.44D;

            ItemStack coinStack = new ItemStack(ModItems.COIN.get(), 1);
            ItemEntity coin = new ItemEntity(this.level, this.centerX, this.centerY, this.centerZ, coinStack);
            coin.setDeltaMovement(new Vec3(vx, vy, vz));
            coin.setPickUpDelay(10);
            this.level.addFreshEntity(coin);

            // Son de carillon de pièce qui monte progressivement dans les aigus (style Mario)
            SoundEvent coinSound = ModSounds.getOrNull("item.coin.pickup");
            if (coinSound != null) {
                float pitch = 0.95F + (i * 0.04F);
                this.level.playSound(null, this.pos, coinSound, SoundSource.BLOCKS, 0.40F, pitch);
            }

            this.level.sendParticles(
                    ParticleTypes.CRIT,
                    this.centerX,
                    this.centerY + 0.1D,
                    this.centerZ,
                    6,
                    0.15D,
                    0.15D,
                    0.15D,
                    0.08D
            );

            this.coinsSpawned++;
            this.nextDelay = 2; // Délai de 2 ticks (0.1 seconde) entre chaque pièce

            return this.coinsSpawned >= this.totalCoins;
        }
    }
}
