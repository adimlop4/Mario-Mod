package net.mario.mario_overworld.client.particle.snowstorm;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Émetteur Snowstorm : simule les particules à 20 Hz (ou delta temps) et les rend en billboards depth-testés.
 * Supporte à la fois les émetteurs monde et les émetteurs locaux attachés (ex : boule tenue en 1ère personne).
 */
@Environment(EnvType.CLIENT)
public final class SnowstormEmitter {
    public static final class Particle {
        float x, y, z;
        float prevX, prevY, prevZ;
        float vx, vy, vz;
        float age;
        float lifetime;
        float rot;
        float prevRot;
        float rotSpeed;
        float rand1, rand2, rand3, rand4;
        float swirlAxisX, swirlAxisY, swirlAxisZ;
    }

    private final SnowstormParticleDefinition def;
    private final List<Particle> particles = new ArrayList<>();
    private final RandomSource random = RandomSource.create();
    private final MolangExpr.Context ctx = new MolangExpr.Context();

    private double originX, originY, originZ;
    private float radiusScale = 1.0F;
    private float sizeScale = 1.0F;
    private float emitterAge = 0.0F;
    private float spawnAccumulator = 0.0F;
    private boolean instantSpawned = false;
    private boolean active = true;
    private long lastTickedGameTime = -1L;
    private long lastHeartbeatGameTime = -1L;
    private boolean hasDirectionOverride = false;
    private float dirX = 0.0F, dirY = 1.0F, dirZ = 0.0F;
    private float dirSpread = 0.35F;
    private boolean rgbRainbow = false;

    public SnowstormEmitter(SnowstormParticleDefinition def, double x, double y, double z) {
        this.def = def;
        this.originX = x;
        this.originY = y;
        this.originZ = z;
        this.ctx.random = this.random;
        this.ctx.emitterLifetime = def.activeTime;
        this.ctx.emitterRandom1 = this.random.nextFloat();
        this.ctx.emitterRandom2 = this.random.nextFloat();
        this.ctx.emitterRandom3 = this.random.nextFloat();
        this.ctx.emitterRandom4 = this.random.nextFloat();
    }

    public SnowstormParticleDefinition getDefinition() {
        return this.def;
    }

    public void setScale(float radiusScale, float sizeScale) {
        this.radiusScale = radiusScale;
        this.sizeScale = sizeScale;
    }

    public void setEmissionDirection(float dx, float dy, float dz, float spread) {
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 1.0E-5F) {
            this.dirX = dx / len;
            this.dirY = dy / len;
            this.dirZ = dz / len;
            this.dirSpread = Math.max(0.0F, spread);
            this.hasDirectionOverride = true;
        }
    }

    public void setRgbRainbow(boolean enabled) {
        this.rgbRainbow = enabled;
    }

    public void moveTo(double x, double y, double z) {
        this.moveTo(x, y, z, this.lastHeartbeatGameTime);
    }

    public void moveTo(double x, double y, double z, long gameTime) {
        this.originX = x;
        this.originY = y;
        this.originZ = z;
        this.active = true;
        this.lastHeartbeatGameTime = gameTime;
        this.lastTickedGameTime = gameTime;
    }

    public void markHeartbeat(long gameTime) {
        this.lastTickedGameTime = gameTime;
        this.lastHeartbeatGameTime = gameTime;
    }

    public long getLastHeartbeatGameTime() {
        return this.lastHeartbeatGameTime;
    }

    public long getLastTickedGameTime() {
        return this.lastTickedGameTime;
    }

    public int getParticleCount() {
        return this.particles.size();
    }

    public void stopEmitting() {
        this.active = false;
    }

    public boolean isFinished() {
        return !this.active && this.particles.isEmpty();
    }

    public void spawnBurst(int count) {
        this.spawnBurst(count, Integer.MAX_VALUE);
    }

    public void spawnBurst(int count, int availableGlobalSlots) {
        int spawned = 0;
        for (int i = 0; i < count && spawned < availableGlobalSlots && this.particles.size() < this.def.maxParticles; i++) {
            this.spawnOne();
            spawned++;
        }
    }

    public void tick(float dt) {
        this.tick(dt, Integer.MAX_VALUE);
    }

    public void tick(float dt, int availableGlobalSlots) {
        this.emitterAge += dt;
        this.ctx.emitterAge = this.emitterAge;

        if (this.active) {
            if (this.def.instantRate) {
                if (!this.instantSpawned) {
                    this.instantSpawned = true;
                    int count = Math.round(this.def.spawnRate.eval(this.ctx));
                    this.spawnBurst(count, availableGlobalSlots);
                    if (!this.def.looping) {
                        this.active = false;
                    }
                }
            } else {
                float cycle = this.def.activeTime + this.def.sleepTime;
                float phase = this.def.looping && cycle > 0.0F ? (this.emitterAge % cycle) : this.emitterAge;
                boolean inActiveWindow = this.def.looping ? (phase <= this.def.activeTime) : (this.emitterAge <= this.def.activeTime);
                if (inActiveWindow) {
                    float rate = Math.max(0.0F, this.def.spawnRate.eval(this.ctx));
                    this.spawnAccumulator += rate * dt;
                    int spawned = 0;
                    while (this.spawnAccumulator >= 1.0F) {
                        this.spawnAccumulator -= 1.0F;
                        if (spawned < availableGlobalSlots && this.particles.size() < this.def.maxParticles) {
                            this.spawnOne();
                            spawned++;
                        }
                    }
                } else if (!this.def.looping) {
                    this.active = false;
                }
            }
        }

        Iterator<Particle> it = this.particles.iterator();
        while (it.hasNext()) {
            Particle p = it.next();
            p.prevX = p.x;
            p.prevY = p.y;
            p.prevZ = p.z;
            p.prevRot = p.rot;
            p.age += dt;
            if (p.age >= p.lifetime) {
                it.remove();
                continue;
            }

            this.fillParticleContext(p);
            float ax = this.def.linearAcceleration[0].eval(this.ctx) * this.sizeScale;
            float ay = this.def.linearAcceleration[1].eval(this.ctx) * this.sizeScale;
            float az = this.def.linearAcceleration[2].eval(this.ctx) * this.sizeScale;
            float drag = Math.max(0.0F, this.def.linearDrag.eval(this.ctx));

            // Mouvement tourbillonnant qui contourne la balle avec trajectoires aléatoires
            if (this.def.swirlTangentSpeed > 0.0F || this.def.swirlTurbulence > 0.0F) {
                float rx = p.x - (float) this.originX;
                float ry = p.y - (float) this.originY;
                float rz = p.z - (float) this.originZ;
                float dist = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
                if (dist > 1.0E-4F) {
                    // Tangente = swirlAxis x rNormalized (fait littéralement tourner la flamme autour de la sphère)
                    float invD = 1.0F / dist;
                    float nx = rx * invD;
                    float ny = ry * invD;
                    float nz = rz * invD;
                    float tx = p.swirlAxisY * nz - p.swirlAxisZ * ny;
                    float ty = p.swirlAxisZ * nx - p.swirlAxisX * nz;
                    float tz = p.swirlAxisX * ny - p.swirlAxisY * nx;
                    float swirl = this.def.swirlTangentSpeed * (0.7F + 0.6F * p.rand2) * this.radiusScale;
                    ax += tx * swirl * 6.0F;
                    ay += ty * swirl * 6.0F;
                    az += tz * swirl * 6.0F;

                    // Force radiale douce pour garder les flammes collées autour du rayon orbital (contournement)
                    float targetR = this.def.swirlOrbitRadius * this.radiusScale;
                    float radialErr = targetR - dist;
                    ax += nx * radialErr * this.def.swirlRadialPull * 14.0F;
                    ay += ny * radialErr * this.def.swirlRadialPull * 14.0F;
                    az += nz * radialErr * this.def.swirlRadialPull * 14.0F;
                }
                if (this.def.swirlTurbulence > 0.0F) {
                    float turb = this.def.swirlTurbulence * this.sizeScale * 8.0F;
                    ax += (this.random.nextFloat() - 0.5F) * turb;
                    ay += (this.random.nextFloat() - 0.5F) * turb;
                    az += (this.random.nextFloat() - 0.5F) * turb;
                }
            }

            p.vx += (ax - p.vx * drag) * dt;
            p.vy += (ay - p.vy * drag) * dt;
            p.vz += (az - p.vz * drag) * dt;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += p.vz * dt;

            float rotAcc = this.def.rotationAcceleration.eval(this.ctx);
            float rotDrag = Math.max(0.0F, this.def.rotationDrag.eval(this.ctx));
            p.rotSpeed += (rotAcc - p.rotSpeed * rotDrag) * dt;
            p.rot += p.rotSpeed * dt;
        }
    }

    private void spawnOne() {
        Particle p = new Particle();
        p.rand1 = this.random.nextFloat();
        p.rand2 = this.random.nextFloat();
        p.rand3 = this.random.nextFloat();
        p.rand4 = this.random.nextFloat();
        p.age = 0.0F;
        this.fillParticleContext(p);
        p.lifetime = Math.max(0.05F, this.def.maxLifetime.eval(this.ctx));
        this.ctx.particleLifetime = p.lifetime;

        float ox = this.def.shapeOffset[0].eval(this.ctx) * this.radiusScale;
        float oy = this.def.shapeOffset[1].eval(this.ctx) * this.radiusScale;
        float oz = this.def.shapeOffset[2].eval(this.ctx) * this.radiusScale;

        float dx = 0.0F, dy = 1.0F, dz = 0.0F;
        if (this.def.shape == SnowstormParticleDefinition.EmitterShape.SPHERE) {
            float u = this.random.nextFloat() * 2.0F - 1.0F;
            float theta = this.random.nextFloat() * Mth.TWO_PI;
            float s = Mth.sqrt(Math.max(0.0F, 1.0F - u * u));
            float nx = s * Mth.cos(theta);
            float ny = u;
            float nz = s * Mth.sin(theta);

            float r = Math.max(0.001F, this.def.shapeRadius.eval(this.ctx)) * this.radiusScale;
            if (!this.def.surfaceOnly) {
                r *= (float) Math.cbrt(this.random.nextFloat());
            }
            ox += nx * r;
            oy += ny * r;
            oz += nz * r;

            if ("inwards".equalsIgnoreCase(this.def.shapeDirectionMode)) {
                dx = -nx;
                dy = -ny;
                dz = -nz;
            } else {
                dx = nx;
                dy = ny;
                dz = nz;
            }
        }
        if ("vector".equals(this.def.shapeDirectionMode) && this.def.shapeDirectionVec != null) {
            dx = this.def.shapeDirectionVec[0].eval(this.ctx);
            dy = this.def.shapeDirectionVec[1].eval(this.ctx);
            dz = this.def.shapeDirectionVec[2].eval(this.ctx);
            float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 1.0E-5F) {
                dx /= len;
                dy /= len;
                dz /= len;
            }
        }

        if (this.hasDirectionOverride) {
            dx = this.dirX + (this.random.nextFloat() * 2.0F - 1.0F) * this.dirSpread;
            dy = this.dirY + (this.random.nextFloat() * 2.0F - 1.0F) * this.dirSpread;
            dz = this.dirZ + (this.random.nextFloat() * 2.0F - 1.0F) * this.dirSpread;
            float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > 1.0E-5F) {
                dx /= len;
                dy /= len;
                dz /= len;
            }
        }

        // Axe aléatoire incliné pour le tourbillon autour de la balle
        float ax = (this.random.nextFloat() - 0.5F) * 1.4F;
        float ay = 0.55F + this.random.nextFloat() * 0.9F;
        float az = (this.random.nextFloat() - 0.5F) * 1.4F;
        if (this.random.nextBoolean()) {
            ax = -ax;
            ay = -ay;
            az = -az;
        }
        float aLen = Mth.sqrt(ax * ax + ay * ay + az * az);
        p.swirlAxisX = ax / aLen;
        p.swirlAxisY = ay / aLen;
        p.swirlAxisZ = az / aLen;

        p.x = (float) this.originX + ox;
        p.y = (float) this.originY + oy;
        p.z = (float) this.originZ + oz;
        p.prevX = p.x;
        p.prevY = p.y;
        p.prevZ = p.z;

        if (this.def.initialSpeedIsVector) {
            p.vx = this.def.initialSpeed[0].eval(this.ctx) * this.sizeScale;
            p.vy = this.def.initialSpeed[1].eval(this.ctx) * this.sizeScale;
            p.vz = this.def.initialSpeed[2].eval(this.ctx) * this.sizeScale;
        } else {
            float speed = this.def.initialSpeed[0].eval(this.ctx) * this.sizeScale;
            p.vx = dx * speed;
            p.vy = dy * speed;
            p.vz = dz * speed;
        }

        // Impulsion tangentielle initiale pour un contournement immédiat
        if (this.def.swirlTangentSpeed > 0.0F) {
            float tx = p.swirlAxisY * dz - p.swirlAxisZ * dy;
            float ty = p.swirlAxisZ * dx - p.swirlAxisX * dz;
            float tz = p.swirlAxisX * dy - p.swirlAxisY * dx;
            p.vx += tx * this.def.swirlTangentSpeed * this.sizeScale;
            p.vy += ty * this.def.swirlTangentSpeed * this.sizeScale;
            p.vz += tz * this.def.swirlTangentSpeed * this.sizeScale;
        }

        p.rot = this.def.initialRotation.eval(this.ctx);
        p.prevRot = p.rot;
        p.rotSpeed = this.def.initialRotationRate.eval(this.ctx);
        this.particles.add(p);
    }

    private void fillParticleContext(Particle p) {
        this.ctx.particleAge = p.age;
        this.ctx.particleLifetime = Math.max(0.05F, p.lifetime);
        this.ctx.particleRandom1 = p.rand1;
        this.ctx.particleRandom2 = p.rand2;
        this.ctx.particleRandom3 = p.rand3;
        this.ctx.particleRandom4 = p.rand4;
    }

    /**
     * Rendu monde (via LevelRendererMixin) avec profondeur testée contre le terrain et les entités.
     */
    public void renderWorld(PoseStack poseStack, Camera camera, float partialTicks) {
        if (this.particles.isEmpty()) {
            return;
        }
        Vec3 camPos = camera.getPosition();
        Quaternionf camRot = camera.rotation();
        Matrix4f mat = poseStack.last().pose();

        beginRenderState();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buf = tesselator.getBuilder();
        boolean began = false;
        boolean ended = false;
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            began = true;

            Vector3f v0 = new Vector3f();
            Vector3f v1 = new Vector3f();
            Vector3f v2 = new Vector3f();
            Vector3f v3 = new Vector3f();
            Quaternionf q = new Quaternionf();

            for (Particle p : this.particles) {
                this.fillParticleContext(p);
                float cx = (float) (Mth.lerp(partialTicks, p.prevX, p.x) - camPos.x);
                float cy = (float) (Mth.lerp(partialTicks, p.prevY, p.y) - camPos.y);
                float cz = (float) (Mth.lerp(partialTicks, p.prevZ, p.z) - camPos.z);

                float hw = Math.max(0.005F, this.def.sizeX.eval(this.ctx) * this.sizeScale * 0.5F);
                float hh = Math.max(0.005F, this.def.sizeY.eval(this.ctx) * this.sizeScale * 0.5F);
                float rotDeg = Mth.lerp(partialTicks, p.prevRot, p.rot);

                q.set(camRot).rotateZ(rotDeg * Mth.DEG_TO_RAD);
                v0.set(-hw, -hh, 0.0F).rotate(q).add(cx, cy, cz);
                v1.set(-hw, hh, 0.0F).rotate(q).add(cx, cy, cz);
                v2.set(hw, hh, 0.0F).rotate(q).add(cx, cy, cz);
                v3.set(hw, -hh, 0.0F).rotate(q).add(cx, cy, cz);

                emitQuad(buf, mat, v0, v1, v2, v3, p);
            }

            tesselator.end();
            ended = true;
        } finally {
            if (began && !ended) {
                tesselator.end();
            }
            endRenderState();
        }
    }

    /**
     * Rendu local attaché (ex : boule tenue en 1ère personne) en espace caméra directement,
     * depth-testé contre la boule solide déjà dessinée dans le tampon de profondeur.
     */
    public void renderLocalViewSpace(PoseStack poseStack, float partialTicks) {
        if (this.particles.isEmpty()) {
            return;
        }
        Matrix4f poseMat = poseStack.last().pose();
        Vector3f scaleVec = new Vector3f();
        poseMat.getScale(scaleVec);
        float avgScale = (Math.abs(scaleVec.x) + Math.abs(scaleVec.y) + Math.abs(scaleVec.z)) / 3.0F;

        Matrix4f identity = new Matrix4f();
        beginRenderState();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buf = tesselator.getBuilder();
        boolean began = false;
        boolean ended = false;
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            began = true;

            Vector4f viewCenter = new Vector4f();
            Vector3f v0 = new Vector3f();
            Vector3f v1 = new Vector3f();
            Vector3f v2 = new Vector3f();
            Vector3f v3 = new Vector3f();
            Quaternionf q = new Quaternionf();

            for (Particle p : this.particles) {
                this.fillParticleContext(p);
                float lx = Mth.lerp(partialTicks, p.prevX, p.x);
                float ly = Mth.lerp(partialTicks, p.prevY, p.y);
                float lz = Mth.lerp(partialTicks, p.prevZ, p.z);
                viewCenter.set(lx, ly, lz, 1.0F).mul(poseMat);

                float hw = Math.max(0.005F, this.def.sizeX.eval(this.ctx) * this.sizeScale * avgScale * 0.5F);
                float hh = Math.max(0.005F, this.def.sizeY.eval(this.ctx) * this.sizeScale * avgScale * 0.5F);
                float rotDeg = Mth.lerp(partialTicks, p.prevRot, p.rot);

                q.identity().rotateZ(rotDeg * Mth.DEG_TO_RAD);
                v0.set(-hw, -hh, 0.0F).rotate(q).add(viewCenter.x, viewCenter.y, viewCenter.z);
                v1.set(-hw, hh, 0.0F).rotate(q).add(viewCenter.x, viewCenter.y, viewCenter.z);
                v2.set(hw, hh, 0.0F).rotate(q).add(viewCenter.x, viewCenter.y, viewCenter.z);
                v3.set(hw, -hh, 0.0F).rotate(q).add(viewCenter.x, viewCenter.y, viewCenter.z);

                emitQuad(buf, identity, v0, v1, v2, v3, p);
            }

            tesselator.end();
            ended = true;
        } finally {
            if (began && !ended) {
                tesselator.end();
            }
            endRenderState();
        }
    }

    private void emitQuad(
            BufferBuilder buf,
            Matrix4f mat,
            Vector3f v0,
            Vector3f v1,
            Vector3f v2,
            Vector3f v3,
            Particle p
    ) {
        float u0 = this.def.uvX;
        float v0Tex = this.def.uvY;
        if (this.def.flipbook) {
            int frame;
            if (this.def.flipbookStretchToLifetime) {
                float progress = Mth.clamp(p.age / Math.max(0.01F, p.lifetime), 0.0F, 0.9999F);
                frame = (int) (progress * this.def.flipbookMaxFrame);
            } else {
                int raw = (int) (p.age * this.def.flipbookFps);
                frame = this.def.flipbookLoop ? (raw % this.def.flipbookMaxFrame) : Math.min(raw, this.def.flipbookMaxFrame - 1);
            }
            u0 += this.def.flipbookStepX * frame;
            v0Tex += this.def.flipbookStepY * frame;
        }
        float minU = u0 / this.def.textureWidth;
        float maxU = (u0 + this.def.uvWidth) / this.def.textureWidth;
        float minV = v0Tex / this.def.textureHeight;
        float maxV = (v0Tex + this.def.uvHeight) / this.def.textureHeight;

        float t = this.def.tintInterpolant.eval(this.ctx);
        float[] rgba = this.def.sampleColor(t);
        float r = rgba[0], g = rgba[1], b = rgba[2], a = rgba[3];
        if (this.rgbRainbow) {
            float hue = (p.rand1 + p.age * 0.45F) % 1.0F;
            int rgb = Mth.hsvToRgb(hue, 0.92F, 1.0F);
            r = ((rgb >> 16) & 0xFF) / 255.0F;
            g = ((rgb >> 8) & 0xFF) / 255.0F;
            b = (rgb & 0xFF) / 255.0F;
        }

        buf.vertex(mat, v0.x, v0.y, v0.z).uv(minU, maxV).color(r, g, b, a).endVertex();
        buf.vertex(mat, v1.x, v1.y, v1.z).uv(minU, minV).color(r, g, b, a).endVertex();
        buf.vertex(mat, v2.x, v2.y, v2.z).uv(maxU, minV).color(r, g, b, a).endVertex();
        buf.vertex(mat, v3.x, v3.y, v3.z).uv(maxU, maxV).color(r, g, b, a).endVertex();
    }

    private void beginRenderState() {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, this.def.texture);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        if (this.def.material == SnowstormParticleDefinition.MaterialType.ADD) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        } else {
            RenderSystem.defaultBlendFunc();
        }
    }

    private static void endRenderState() {
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
