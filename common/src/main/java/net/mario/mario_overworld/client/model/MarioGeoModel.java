package net.mario.mario_overworld.client.model;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.PiranhaPlantEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;

import java.util.List;

/**
 * Modèle GeckoLib enrichi pour les entités Mario (Goomba, etc.).
 * Gère le suivi intelligent et vivant du regard : dès qu'un Goomba voit un joueur,
 * ses yeux (pupilles) l'observent en priorité avec une grande réactivité,
 * tandis que sa tête suit le mouvement de façon logique et naturelle.
 */
@Environment(EnvType.CLIENT)
public class MarioGeoModel<T extends LivingEntity & GeoEntity> extends DefaultedEntityGeoModel<T> {
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0D);

    public MarioGeoModel(ResourceLocation assetSubpath) {
        super(assetSubpath, false);
    }

    public MarioGeoModel(ResourceLocation assetSubpath, boolean turnsHead) {
        super(assetSubpath, turnsHead);
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        if (animatable instanceof PiranhaPlantEntity piranha) {
            return piranha.getEvolutionType().getTextureLocation();
        }
        if (animatable instanceof ToadEntity toad) {
            return toad.getVariant().getTextureLocation();
        }
        return super.getTextureResource(animatable);
    }

    @Override
    public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);

        if (animatable instanceof DataDrivenMarioEntity marioMob && "goomba".equalsIgnoreCase(marioMob.getMobId())) {
            this.applyGoombaGazeAndHeadTracking(marioMob, animationState.getPartialTick());
        } else if (animatable instanceof PiranhaPlantEntity piranha) {
            this.applyPiranhaPlantStatePose(piranha, animationState.getPartialTick());
        } else if (animatable instanceof ToadEntity toad) {
            CoreGeoBone backpack = getAnimationProcessor().getBone("backpack");
            if (backpack != null) {
                backpack.setHidden(!toad.isTrader());
            }
            this.applyToadConversationPose(toad, animationState.getPartialTick());
        }
    }

    private void applyToadConversationPose(ToadEntity toad, float partialTick) {
        CoreGeoBone mouthOpen = getAnimationProcessor().getBone("mouth_open");
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        CoreGeoBone armLeft = getAnimationProcessor().getBone("arm_left");
        CoreGeoBone armRight = getAnimationProcessor().getBone("arm_right");

        if (toad.isStressed() || net.mario.mario_overworld.util.MarioFreezeManager.isFrozen(toad)) {
            if (mouthOpen != null) {
                mouthOpen.setPosY(0.0F);
                mouthOpen.setPosZ(0.0F);
            }
            return;
        }

        float ageInTicks = toad.tickCount + partialTick;
        int talkTicks = toad.getTalkSyllableTicks();
        if (talkTicks > 0) {
            if (mouthOpen != null) {
                mouthOpen.setPosY(-1.0F);
                mouthOpen.setPosZ(-1.0F);
            }
            if (head != null) {
                head.setRotX(head.getRotX() + Mth.sin(ageInTicks * 0.9F) * (5.5F * DEG_TO_RAD));
            }
            if (armLeft != null) {
                armLeft.setRotX(armLeft.getRotX() - (10.0F * DEG_TO_RAD) + Mth.sin(ageInTicks * 0.65F) * (8.0F * DEG_TO_RAD));
            }
            if (armRight != null) {
                armRight.setRotX(armRight.getRotX() - (10.0F * DEG_TO_RAD) - Mth.sin(ageInTicks * 0.65F) * (8.0F * DEG_TO_RAD));
            }
        } else {
            if (mouthOpen != null) {
                mouthOpen.setPosY(0.0F);
                mouthOpen.setPosZ(0.0F);
            }
            if (toad.isNodding() && head != null) {
                head.setRotX(head.getRotX() + Mth.sin(ageInTicks * 0.35F) * (5.0F * DEG_TO_RAD));
            }
        }
    }

    private void applyPiranhaPlantStatePose(PiranhaPlantEntity piranha, float partialTick) {
        CoreGeoBone body = getAnimationProcessor().getBone("body");
        CoreGeoBone torso = getAnimationProcessor().getBone("torso");
        CoreGeoBone torso2 = getAnimationProcessor().getBone("torso2");
        CoreGeoBone torso3 = getAnimationProcessor().getBone("torso3");
        CoreGeoBone torso4 = getAnimationProcessor().getBone("torso4");
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        CoreGeoBone jaw = getAnimationProcessor().getBone("jaw");
        CoreGeoBone armLeft = getAnimationProcessor().getBone("arm_left");
        CoreGeoBone armRight = getAnimationProcessor().getBone("arm_right");

        int state = piranha.getPiranhaState();
        float ageInTicks = piranha.tickCount + partialTick;

        if (torso3 != null) {
            torso3.setScaleX(1.0F);
            torso3.setScaleY(1.0F);
            torso3.setScaleZ(1.0F);
        }
        if (torso4 != null) {
            torso4.setScaleX(1.0F);
            torso4.setScaleY(1.0F);
            torso4.setScaleZ(1.0F);
        }

        if (state == PiranhaPlantEntity.STATE_HIDDEN) {
            if (body != null) {
                body.setPosY(-18.0F);
                body.setScaleY(0.15F);
            }
            if (head != null) {
                head.setScaleX(0.45F);
                head.setScaleY(0.45F);
                head.setScaleZ(0.45F);
            }
            return;
        }

        if (body != null) {
            body.setPosY(0.0F);
            body.setScaleY(1.0F);
        }
        if (head != null) {
            head.setScaleX(1.0F);
            head.setScaleY(1.0F);
            head.setScaleZ(1.0F);
        }

        if (state == PiranhaPlantEntity.STATE_SINGING) {
            float beat = Mth.sin(ageInTicks * 0.45F);
            float sway = Mth.cos(ageInTicks * 0.225F);
            if (body != null) {
                body.setPosY(Math.abs(beat) * 1.6F);
            }
            if (torso != null) {
                torso.setRotZ(torso.getRotZ() + sway * (10.0F * DEG_TO_RAD));
            }
            if (head != null) {
                head.setRotZ(head.getRotZ() - sway * (12.0F * DEG_TO_RAD));
            }
            if (jaw != null) {
                jaw.setRotX(jaw.getRotX() - Math.abs(beat) * (24.0F * DEG_TO_RAD));
            }
            if (armLeft != null) {
                armLeft.setRotZ(armLeft.getRotZ() + beat * (18.0F * DEG_TO_RAD));
            }
            if (armRight != null) {
                armRight.setRotZ(armRight.getRotZ() - beat * (18.0F * DEG_TO_RAD));
            }
            return;
        }

        int inhaleTicks = piranha.getInhaleTicks();
        if (inhaleTicks > 0) {
            float progress = 1.0F - Mth.clamp(inhaleTicks / (float) PiranhaPlantEntity.PUTRID_INHALE_DURATION_TICKS, 0.0F, 1.0F);
            float swell = 1.0F + 0.24F * progress;
            if (torso4 != null) {
                torso4.setScaleX(swell);
                torso4.setScaleZ(swell);
            }
            if (head != null) {
                head.setScaleX(1.0F + 0.14F * progress);
                head.setScaleZ(1.0F + 0.14F * progress);
                head.setRotX(head.getRotX() + (22.0F * DEG_TO_RAD) * progress);
            }
            if (jaw != null) {
                jaw.setRotX(jaw.getRotX() - (22.0F * DEG_TO_RAD) * progress);
            }
            return;
        }

        if (piranha.getEvolutionType() == PiranhaPlantEntity.EvolutionType.PTOOIE && piranha.hasSpikeBall()) {
            if (head != null) {
                head.setRotX(head.getRotX() + (24.0F * DEG_TO_RAD));
            }
            if (jaw != null) {
                jaw.setRotX(jaw.getRotX() - (12.0F * DEG_TO_RAD));
            }
            return;
        }
    }

    /**
     * Système dynamique de suivi visuel du Goomba :
     * - Les yeux (pupilles) se déplacent en priorité sur la surface de l'œil (horizontalement et verticalement).
     * - La tête s'oriente logiquement vers le joueur avec un angle modéré et naturel (yaw et pitch).
     * - Si Mario saute au-dessus du Goomba, la tête se penche en arrière et les pupilles regardent tout droit vers le haut.
     * - Si Mario est très proche (< 2 blocs), une légère convergence stéréoscopique naturelle s'applique.
     */
    private void applyGoombaGazeAndHeadTracking(DataDrivenMarioEntity marioMob, float partialTick) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        CoreGeoBone torso = getAnimationProcessor().getBone("torso");
        CoreGeoBone body = getAnimationProcessor().getBone("body");
        CoreGeoBone pupilLeft = getAnimationProcessor().getBone("pupil_left");
        CoreGeoBone pupilRight = getAnimationProcessor().getBone("pupil_right");
        CoreGeoBone eyelidLeft = getAnimationProcessor().getBone("eyelid_left");
        CoreGeoBone eyelidRight = getAnimationProcessor().getBone("eyelid_right");
        CoreGeoBone footRight = getAnimationProcessor().getBone("foot_right");
        CoreGeoBone footLeft = getAnimationProcessor().getBone("foot_left");

        if (!marioMob.isAlive() || marioMob.isCrushed()) {
            marioMob.clientGazePupilX = 0.0F;
            marioMob.clientGazePupilY = 0.0F;
            marioMob.clientGazeHeadYaw = 0.0F;
            marioMob.clientGazeHeadPitch = 0.0F;
            if (pupilLeft != null) {
                pupilLeft.setPosX(0.0F);
                pupilLeft.setPosY(0.0F);
                pupilLeft.setPosZ(0.0F);
            }
            if (pupilRight != null) {
                pupilRight.setPosX(0.0F);
                pupilRight.setPosY(0.0F);
                pupilRight.setPosZ(0.0F);
            }
            return;
        }

        int goombaState = marioMob.getGoombaState();
        float ageInTicks = marioMob.tickCount + partialTick;
        if (goombaState == DataDrivenMarioEntity.GOOMBA_STATE_SLEEPING) {
            if (eyelidLeft != null) {
                eyelidLeft.setPosZ(-1.0F);
            }
            if (eyelidRight != null) {
                eyelidRight.setPosZ(-1.0F);
            }
            if (head != null) {
                float sleepBob = Mth.sin(ageInTicks * 0.08F) * (3.0F * DEG_TO_RAD);
                head.setRotX(head.getRotX() - (14.0F * DEG_TO_RAD) + sleepBob);
            }
            return;
        }
        if (goombaState == DataDrivenMarioEntity.GOOMBA_STATE_FACEPLANT) {
            if (eyelidLeft != null) {
                eyelidLeft.setPosZ(-1.0F);
            }
            if (eyelidRight != null) {
                eyelidRight.setPosZ(-1.0F);
            }
            if (body != null) {
                body.setRotX(body.getRotX() - (65.0F * DEG_TO_RAD));
            }
            return;
        }
        if (goombaState == DataDrivenMarioEntity.GOOMBA_STATE_STUNNED) {
            if (eyelidLeft != null) {
                eyelidLeft.setPosZ(0.0F);
            }
            if (eyelidRight != null) {
                eyelidRight.setPosZ(0.0F);
            }
            if (head != null) {
                head.setRotZ(head.getRotZ() + Mth.sin(ageInTicks * 0.55F) * (14.0F * DEG_TO_RAD));
            }
            if (pupilLeft != null) {
                pupilLeft.setPosX(Mth.cos(ageInTicks * 0.65F) * 0.70F);
                pupilLeft.setPosY(Mth.sin(ageInTicks * 0.65F) * 0.70F);
            }
            if (pupilRight != null) {
                pupilRight.setPosX(-Mth.cos(ageInTicks * 0.65F) * 0.70F);
                pupilRight.setPosY(-Mth.sin(ageInTicks * 0.65F) * 0.70F);
            }
            return;
        }
        if (!marioMob.isQuirkActive()) {
            if (eyelidLeft != null) {
                eyelidLeft.setPosZ(0.0F);
            }
            if (eyelidRight != null) {
                eyelidRight.setPosZ(0.0F);
            }
        }

        Vec3 gazeTarget = this.findGazeTargetPos(marioMob, partialTick);

        float targetHeadYaw = 0.0F;
        float targetHeadPitch = 0.0F;
        float targetPupilX = 0.0F;
        float targetPupilY = 0.0F;
        float convergence = 0.0F;
        boolean inTower = marioMob.isInGoombaTower();
        boolean isTop = marioMob.isTowerTop();

        if (gazeTarget != null) {
            Vec3 eyePos = marioMob.getEyeWorldPos(partialTick);

            double dx = gazeTarget.x - eyePos.x;
            double dy = gazeTarget.y - eyePos.y;
            double dz = gazeTarget.z - eyePos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            double horizDist = Math.sqrt(dx * dx + dz * dz);
            double totalDist = Math.sqrt(distSq);

            float bodyYaw = Mth.rotLerp(partialTick, marioMob.yBodyRotO, marioMob.yBodyRot);
            double targetYaw = Math.toDegrees(Math.atan2(dz, dx)) - 90.0D;
            float diffYaw = (float) Mth.wrapDegrees(targetYaw - bodyYaw);
            float pitchDeg = (float) Math.toDegrees(Math.atan2(dy, Math.max(0.12D, horizDist)));

            // Si la cible est directement au-dessus ou en-dessous (ex: Goomba adjacent dans la tour),
            // on autorise le regard vertical même si l'angle horizontal est indéterminé !
            boolean verticalTowerGlance = horizDist < 0.40D;

            // REGARD FIXE SANS SE DÉTOURNER :
            // Même si la cible se déplace sur le côté ou vers l'arrière, les yeux restent
            // orientés vers elle au maximum de l'amplitude possible sans jamais lâcher la cible !
            float normYaw = verticalTowerGlance ? 0.0F : Mth.clamp(diffYaw / 65.0F, -1.0F, 1.0F);
            float normPitch = Mth.clamp(pitchDeg / 55.0F, -1.0F, 1.0F);

            // 1. La TÊTE :
            // Dans une tour de Goombas, tous les Goombas (base, intermédiaires et sommet)
            // ont la tête et le corps 100% droits et regardent droit devant ensemble !
            if (inTower) {
                targetHeadYaw = 0.0F;
                targetHeadPitch = 0.0F;
            } else {
                targetHeadYaw = normYaw * (18.0F * DEG_TO_RAD);
                targetHeadPitch = normPitch > 0
                        ? normPitch * (14.0F * DEG_TO_RAD)
                        : normPitch * (12.0F * DEG_TO_RAD);
            }

            // 2. Les YEUX (pupilles) : font TOUT le suivi dans la tour !
            targetPupilX = -normYaw * 0.85F;
            targetPupilY = normPitch > 0
                    ? normPitch * 0.95F
                    : normPitch * 0.65F;

            // Convergence stéréoscopique si l'objet/joueur est tout près (< 2.2 blocs) et pas vertical pur
            if (!verticalTowerGlance && totalDist < 2.2D && totalDist > 0.1D) {
                convergence = (float) ((2.2D - totalDist) * 0.08D);
            }

            marioMob.clientWanderGazeTimer = 0;
            marioMob.clientWanderNextChangeMs = 0L;
        } else {
            // RÈGLE 3 : Sinon, il regarde toujours n'importe où !
            // Change de point de regard ambiant uniquement toutes les 5 à 10 secondes (5000ms à 10000ms)
            // pour garantir une stabilité totale et éviter tout tremblement ou bug visuel des yeux !
            Minecraft mcPauseCheck = Minecraft.getInstance();
            if (mcPauseCheck == null || !mcPauseCheck.isPaused()) {
                long now = System.currentTimeMillis();
                if (marioMob.clientWanderNextChangeMs == 0L) {
                    // Désynchronise immédiatement le premier changement pour chaque Goomba grâce à son ID unique
                    int idHash = Math.abs(marioMob.getId() * 37);
                    marioMob.clientWanderNextChangeMs = now + 500L + (idHash % 4500L);
                }
                if (now >= marioMob.clientWanderNextChangeMs) {
                    marioMob.clientWanderNextChangeMs = now + 5000L + (long) marioMob.getRandom().nextInt(5000);

                    // Angles aléatoires d'inspection ambiante
                    float randYawDeg = (marioMob.getRandom().nextFloat() * 70.0F - 35.0F); // -35° à +35°
                    float randPitchDeg = (marioMob.getRandom().nextFloat() * 40.0F - 20.0F); // -20° à +20°

                    float normYaw = randYawDeg / 40.0F;
                    float normPitch = randPitchDeg / 25.0F;

                    if (inTower) {
                        marioMob.clientWanderTargetHeadYaw = 0.0F;
                        marioMob.clientWanderTargetHeadPitch = 0.0F;
                        marioMob.clientWanderTargetPupilX = 0.0F;
                        marioMob.clientWanderTargetPupilY = 0.0F;
                    } else {
                        marioMob.clientWanderTargetHeadYaw = normYaw * (12.0F * DEG_TO_RAD);
                        marioMob.clientWanderTargetHeadPitch = normPitch * (8.0F * DEG_TO_RAD);
                        marioMob.clientWanderTargetPupilX = -normYaw * 0.75F;
                        marioMob.clientWanderTargetPupilY = normPitch > 0 ? normPitch * 0.70F : normPitch * 0.50F;
                    }
                }
            }

            targetHeadYaw = inTower ? 0.0F : marioMob.clientWanderTargetHeadYaw;
            targetHeadPitch = inTower ? 0.0F : marioMob.clientWanderTargetHeadPitch;
            targetPupilX = inTower ? 0.0F : marioMob.clientWanderTargetPupilX;
            targetPupilY = inTower ? 0.0F : marioMob.clientWanderTargetPupilY;
        }

        // Pendant l'animation "quirk", le Goomba ne détourne les yeux que s'il n'a AUCUNE cible repérée à fixer !
        if (marioMob.isAmbientQuirkActive() && gazeTarget == null) {
            targetHeadYaw *= 0.20F;
            targetHeadPitch *= 0.20F;
            targetPupilX *= 0.20F;
            targetPupilY *= 0.20F;
            convergence = 0.0F;
        }

        // Interpolation indépendante du framerate (exponentielle via getDeltaFrameTime) et figée en pause
        Minecraft mc = Minecraft.getInstance();
        boolean paused = mc != null && mc.isPaused();
        float dt = (!paused && mc != null) ? Math.min(1.5F, Math.max(0.0F, mc.getDeltaFrameTime())) : 0.0F;
        float eyeRate = gazeTarget != null ? 0.90F : 0.28F;
        float headRate = gazeTarget != null ? 0.45F : 0.16F;
        float lerpEyes = paused ? 0.0F : (1.0F - (float) Math.exp(-eyeRate * dt));
        float lerpHead = paused ? 0.0F : (1.0F - (float) Math.exp(-headRate * dt));

        if (!paused) {
            marioMob.clientGazePupilX = Mth.lerp(lerpEyes, marioMob.clientGazePupilX, targetPupilX);
            marioMob.clientGazePupilY = Mth.lerp(lerpEyes, marioMob.clientGazePupilY, targetPupilY);
            marioMob.clientGazeHeadYaw = inTower ? 0.0F : Mth.lerp(lerpHead, marioMob.clientGazeHeadYaw, targetHeadYaw);
            marioMob.clientGazeHeadPitch = inTower ? 0.0F : Mth.lerp(lerpHead, marioMob.clientGazeHeadPitch, targetHeadPitch);
        } else if (inTower) {
            marioMob.clientGazeHeadYaw = 0.0F;
            marioMob.clientGazeHeadPitch = 0.0F;
        }

        // Application sur les bones du modèle Blockbench :
        // Le regard libre n'incline la tête que hors tour (dans une tour, ils regardent droit devant)
        // tout en préservant intactes les animations Blockbench (dandinement, marche, respiration) qui
        // se répercutent dynamiquement sur le locator_head_top pour tous les Goombas empilés au-dessus !
        if (!inTower && !marioMob.isQuirkActive()) {
            if (head != null && (Math.abs(marioMob.clientGazeHeadYaw) > 0.0001F || Math.abs(marioMob.clientGazeHeadPitch) > 0.0001F)) {
                head.setRotY(head.getRotY() + marioMob.clientGazeHeadYaw);
                head.setRotX(head.getRotX() + marioMob.clientGazeHeadPitch);
            }
        }

        if (marioMob.isPassenger()) {
            if (footRight != null) {
                footRight.setRotX(0.0F);
                footRight.setRotY(7.5F * DEG_TO_RAD);
                footRight.setRotZ(0.0F);
                footRight.setPosX(0.0F);
                footRight.setPosY(0.0F);
                footRight.setPosZ(0.0F);
            }
            if (footLeft != null) {
                footLeft.setRotX(0.0F);
                footLeft.setRotY(-7.5F * DEG_TO_RAD);
                footLeft.setRotZ(0.0F);
                footLeft.setPosX(0.0F);
                footLeft.setPosY(0.0F);
                footLeft.setPosZ(0.0F);
            }
        }

        // RÈGLE D'OR : Pendant la Quirk, les yeux sont décoincés pour que ses pupilles fonctionnent
        // comme elles ont été modélisées et animées dans Blockbench (keyframes sur pupil_left et pupil_right) !
        // Hors Quirk, on applique le mécanisme de regard dynamique (gaze tracking).
        if (!marioMob.isQuirkActive()) {
            // Positionnement absolu et indépendant des pupilles pour chaque Goomba :
            // Ne jamais additionner à l'ancienne position du bone partagé du modèle pour éviter toute accumulation dans les tours !
            if (pupilLeft != null) {
                float finalLeftX = Mth.clamp(marioMob.clientGazePupilX - convergence, -1.0F, 1.0F);
                float finalLeftY = Mth.clamp(marioMob.clientGazePupilY, -1.1F, 1.2F);
                pupilLeft.setPosX(finalLeftX);
                pupilLeft.setPosY(finalLeftY);
                pupilLeft.setPosZ(0.0F);
            }

            if (pupilRight != null) {
                float finalRightX = Mth.clamp(marioMob.clientGazePupilX + convergence, -1.0F, 1.0F);
                float finalRightY = Mth.clamp(marioMob.clientGazePupilY, -1.1F, 1.2F);
                pupilRight.setPosX(finalRightX);
                pupilRight.setPosY(finalRightY);
                pupilRight.setPosZ(0.0F);
            }
        } else if (!paused) {
            // Pendant Quirk : amène en douceur clientGazePupilX/Y vers 0 afin qu'à la fin de la Quirk,
            // la reprise du regard se fasse de façon fluide sans à-coup brusque !
            float quirkLerp = 1.0F - (float) Math.exp(-0.35F * dt);
            marioMob.clientGazePupilX = Mth.lerp(quirkLerp, marioMob.clientGazePupilX, 0.0F);
            marioMob.clientGazePupilY = Mth.lerp(quirkLerp, marioMob.clientGazePupilY, 0.0F);
        }
    }

    /**
     * Calcule la position 3D dans le monde observée par le Goomba :
     * - Entité (joueur, power-up / item au sol, Goomba au-dessus ou en-dessous dans une tour...)
     * - Bloc interactif du mod (Bloc ?, Bloc de Briques...)
     */
    private Vec3 findGazeTargetPos(DataDrivenMarioEntity marioMob, float partialTick) {
        int id = marioMob.getObservedEntityId();
        if (id != -1) {
            Entity entity = marioMob.level().getEntity(id);
            if (entity != null && entity.isAlive()) {
                if (entity instanceof LivingEntity living) {
                    return new Vec3(
                            Mth.lerp(partialTick, living.xo, living.getX()),
                            Mth.lerp(partialTick, living.yo, living.getY()) + living.getEyeHeight(),
                            Mth.lerp(partialTick, living.zo, living.getZ())
                    );
                } else {
                    return new Vec3(
                            Mth.lerp(partialTick, entity.xo, entity.getX()),
                            Mth.lerp(partialTick, entity.yo, entity.getY()) + (entity.getBbHeight() * 0.5D),
                            Mth.lerp(partialTick, entity.zo, entity.getZ())
                    );
                }
            }
        }

        BlockPos blockPos = marioMob.getObservedBlockPos();
        if (blockPos != null && !blockPos.equals(BlockPos.ZERO)) {
            return new Vec3(blockPos.getX() + 0.5D, blockPos.getY() + 0.5D, blockPos.getZ() + 0.5D);
        }

        return null;
    }
}
