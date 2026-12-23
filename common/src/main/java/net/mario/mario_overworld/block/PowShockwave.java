package net.mario.mario_overworld.block;

import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.item.KoopaShellItem;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModItems;
import net.mario.mario_overworld.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Gère l'onde de choc et le séisme causé par le Bloc POW lorsqu'il percute le sol :
 * 1. Tremblement de terre géant (25m de rayon) avec secousse d'écran (screen shake) sur tous les joueurs proches.
 * 2. Détonne un son assourdissant de choc et projette des anneaux d'ondes au sol.
 * 3. Projette tous les ennemis au sol en l'air et leur inflige de lourds dégâts (Goombas éliminés, Koopas retournés en carapace).
 * 4. Déclenche tous les Blocs ? et Blocs de Briques dans le rayon, faisant jaillir leurs pièces et objets !
 */
public final class PowShockwave {
    public static final ResourceLocation POW_SHAKE_PACKET = Mario_overworld.id("pow_screenshake");
    public static final double SHOCKWAVE_RADIUS = 26.0D;

    private PowShockwave() {
    }

    @Environment(EnvType.CLIENT)
    public static final class ClientHandler {
        private static int clientShakeTicks = 0;
        private static float clientShakeIntensity = 0.0F;

        public static void initClient() {
            ClientTickEvent.CLIENT_POST.register(client -> tickClient());
            ClientPlayerEvent.CLIENT_PLAYER_JOIN.register(player -> resetClientShake());
            ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> resetClientShake());

            NetworkManager.registerReceiver(NetworkManager.Side.S2C, POW_SHAKE_PACKET, (buf, context) -> {
                float intensity = buf.readFloat();
                int duration = buf.readInt();
                double cx = buf.readDouble();
                double cy = buf.readDouble();
                double cz = buf.readDouble();
                context.queue(() -> {
                    if (intensity > 0.0F && duration > 0) {
                        clientShakeIntensity = intensity;
                        clientShakeTicks = duration;
                        Player player = Minecraft.getInstance().player;
                        if (player != null) {
                            player.hurtTime = Math.min(14, (int) (intensity * 12));
                            player.hurtDuration = player.hurtTime;
                        }
                    }
                    spawnShockwaveParticlesClient(cx, cy, cz);
                });
            });
        }

        private static void resetClientShake() {
            clientShakeTicks = 0;
            clientShakeIntensity = 0.0F;
        }

        private static void spawnShockwaveParticlesClient(double cx, double cy, double cz) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return;
            }
            mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, cx, cy + 0.3D, cz, 0.0D, 0.0D, 0.0D);
            for (int i = 0; i < 4; i++) {
                double ox = (mc.level.random.nextDouble() - 0.5D) * 0.4D;
                double oy = (mc.level.random.nextDouble() - 0.5D) * 0.4D;
                double oz = (mc.level.random.nextDouble() - 0.5D) * 0.4D;
                mc.level.addParticle(ParticleTypes.FLASH, cx + ox, cy + 0.5D + oy, cz + oz, 0.0D, 0.0D, 0.0D);
            }
            for (double r = 2.0D; r <= SHOCKWAVE_RADIUS; r += 3.5D) {
                int points = Math.max(8, (int) (r * 3));
                for (int i = 0; i < points; i++) {
                    double angle = (i * 2.0D * Math.PI) / points;
                    double px = cx + Math.cos(angle) * r;
                    double pz = cz + Math.sin(angle) * r;
                    mc.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, px, cy + 0.1D, pz, 0.0D, 0.02D, 0.0D);
                    mc.level.addParticle(ParticleTypes.CLOUD, px, cy + 0.1D, pz, 0.0D, 0.01D, 0.0D);
                }
            }
        }

        public static int getClientShakeTicks() {
            return clientShakeTicks;
        }

        public static float getClientShakeIntensity() {
            return clientShakeIntensity;
        }

        public static void tickClient() {
            if (clientShakeTicks > 0) {
                clientShakeTicks--;
                if (clientShakeTicks == 0) {
                    clientShakeIntensity = 0.0F;
                }
            }
        }
    }

    /**
     * Déclenche l'onde de choc du Bloc POW au centre spécifié.
     */
    public static void trigger(Level level, BlockPos center, @Nullable Entity source) {
        if (level.isClientSide()) {
            return;
        }

        double cx = center.getX() + 0.5D;
        double cy = center.getY() + 0.5D;
        double cz = center.getZ() + 0.5D;
        Vec3 centerVec = new Vec3(cx, cy, cz);

        // 1. Sons massifs superposés (impact, foudre et tremblement sourd)
        SoundEvent customPow = ModSounds.getOrNull("block.pow.shake");
        if (customPow != null) {
            level.playSound(null, center, customPow, SoundSource.BLOCKS, 2.0F, 0.85F);
        }
        level.playSound(null, center, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.BLOCKS, 1.6F, 0.55F);
        level.playSound(null, center, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 1.8F, 0.65F);
        level.playSound(null, center, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.BLOCKS, 1.5F, 0.50F);

        if (level instanceof ServerLevel serverLevel) {
            // 2 & 3. Paquet unique par joueur proche : déclenche les anneaux de particules côté client + screen shake <= 36m
            for (ServerPlayer player : serverLevel.players()) {
                double dist = player.position().distanceTo(centerVec);
                if (dist <= 48.0D) {
                    boolean inShakeRange = dist <= 36.0D;
                    float intensity = inShakeRange ? (float) Math.max(0.2D, 1.0D - (dist / 36.0D)) : 0.0F;
                    int duration = inShakeRange ? 30 : 0;
                    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                    buf.writeFloat(intensity);
                    buf.writeInt(duration);
                    buf.writeDouble(cx);
                    buf.writeDouble(cy);
                    buf.writeDouble(cz);
                    NetworkManager.sendToPlayer(player, POW_SHAKE_PACKET, buf);

                    // Petit saut de secousse pour les joueurs au sol
                    if (inShakeRange && player.onGround()) {
                        player.setDeltaMovement(player.getDeltaMovement().add(0.0D, 0.35D, 0.0D));
                        player.hurtMarked = true;
                    }
                }
            }
        }

        // 4. Effets sur les ennemis hostiles dans le rayon de 26m (exclut joueurs, villageois, golems, animaux, Piranhas apprivoisées)
        AABB effectBox = new AABB(center).inflate(SHOCKWAVE_RADIUS, 10.0D, SHOCKWAVE_RADIUS);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, effectBox);
        Player sourcePlayer = source instanceof Player p ? p : null;
        DamageSource damageSource = sourcePlayer != null
                ? level.damageSources().playerAttack(sourcePlayer)
                : level.damageSources().magic();

        for (LivingEntity entity : entities) {
            if (entity instanceof Player) {
                continue; // Les joueurs ne prennent pas de dégâts du POW (seulement la secousse)
            }
            if (!(entity instanceof Monster
                    || entity instanceof net.mario.mario_overworld.entity.custom.HostileMarioEntity
                    || (entity instanceof PiranhaPlantEntity p && !p.isTamed()))) {
                continue;
            }

            double dist = entity.position().distanceTo(centerVec);
            if (dist > SHOCKWAVE_RADIUS) {
                continue;
            }

            // Calcul de la propulsion verticale inversement proportionnelle à la distance
            double falloff = Math.max(0.3D, 1.0D - (dist / SHOCKWAVE_RADIUS));
            double launchY = 0.55D + (falloff * 0.25D);
            entity.setDeltaMovement(entity.getDeltaMovement().x * 0.5D, launchY, entity.getDeltaMovement().z * 0.5D);
            entity.hasImpulse = true;

            // Cas particulier : Mobs Mario (Goombas et tours de Goombas renversés, Koopas retournés en carapace)
            if (entity instanceof DataDrivenMarioEntity marioMob) {
                String mobId = marioMob.getMobId();
                if ("koopa".equalsIgnoreCase(mobId)) {
                    // Le Koopa est retourné et laisse une Carapace utilisable !
                    ItemStack shell = new ItemStack(ModItems.KOOPA_SHELL.get());
                    ItemEntity shellEntity = new ItemEntity(level, marioMob.getX(), marioMob.getY() + 0.3D, marioMob.getZ(), shell);
                    shellEntity.setDeltaMovement(0.0D, 0.3D, 0.0D);
                    level.addFreshEntity(shellEntity);
                    marioMob.discard();
                    continue;
                } else if ("goomba".equalsIgnoreCase(mobId)) {
                    // Élimination authentique du Goomba (et des Goombas empilés au-dessus) avec son de Stomp et drop exact de pièces !
                    marioMob.knockedOutFromBelow(sourcePlayer);
                    continue;
                }
            }

            // Dégâts massifs sur les autres monstres / créatures au sol
            entity.hurt(damageSource, (float) (16.0F * falloff));
        }

        // 5. Réaction en chaîne des Blocs Mario (les Blocs ? et Briques libèrent leur contenu)
        triggerNearbyMarioBlocks(level, center, sourcePlayer);
    }

    /**
     * Active tous les Blocs ? et Blocs de Briques dans un rayon de 18 blocs comme dans Super Mario 3D World / Mario Maker !
     */
    private static void triggerNearbyMarioBlocks(Level level, BlockPos center, @Nullable Player sourcePlayer) {
        int r = 18;
        BlockPos min = center.offset(-r, -5, -r);
        BlockPos max = center.offset(r, 7, r);

        for (BlockPos rawPos : BlockPos.betweenClosed(min, max)) {
            if (rawPos.distSqr(center) > r * r) {
                continue;
            }
            BlockPos pos = rawPos.immutable();
            if (sourcePlayer != null && (!sourcePlayer.mayBuild() || !level.mayInteract(sourcePlayer, pos))) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();

            if (block instanceof QuestionBlock) {
                MarioBlockContent content = state.getValue(QuestionBlock.CONTENT);
                MarioBlockHelper.playBumpSound(level, pos);
                MarioBlockHelper.releaseContent(level, pos, content, false, sourcePlayer);
                level.setBlock(pos, ModBlocks.EMPTY_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
            } else if (block instanceof MarioBrickBlock) {
                MarioBlockContent content = state.getValue(MarioBrickBlock.CONTENT);
                if (content == MarioBlockContent.NONE) {
                    // Les briques vides sont pulvérisées par le séisme (ainsi que celles empilées au-dessus) !
                    level.destroyBlock(pos, false, sourcePlayer);
                    MarioBrickBlock.destroyEmptyBricksAbove(level, pos, sourcePlayer);
                } else {
                    MarioBlockHelper.playBumpSound(level, pos);
                    MarioBlockHelper.releaseContent(level, pos, content, false, sourcePlayer);
                    level.setBlock(pos, ModBlocks.EMPTY_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
    }
}
