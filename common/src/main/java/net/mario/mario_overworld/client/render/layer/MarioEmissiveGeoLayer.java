package net.mario.mario_overworld.client.render.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Couche de rendu émissive sur-mesure (compatible Vanilla + tous les Shaders Iris/Oculus).
 * Fonctionne automatiquement sur :
 * - Le mob de base (<mob>.png -> applique <mob>_emissive.png)
 * - La version Cappy (<mob>_cappy.png -> applique automatiquement <mob>_emissive.png,
 *   ou <mob>_cappy_emissive.png si une variante spécifique existe).
 */
@Environment(EnvType.CLIENT)
public class MarioEmissiveGeoLayer<T extends GeoAnimatable> extends GeoRenderLayer<T> {
    private static final Map<ResourceLocation, Optional<ResourceLocation>> RESOLVED_CACHE = new ConcurrentHashMap<>();

    public MarioEmissiveGeoLayer(GeoRenderer<T> entityRendererIn) {
        super(entityRendererIn);
    }

    public static void clearCache() {
        RESOLVED_CACHE.clear();
    }

    /**
     * Résout la texture émissive à appliquer, en partageant automatiquement <mob>_emissive.png
     * entre <mob>.png et <mob>_cappy.png. Résultat mis en cache pour un coût d'exécution nul après la première résolution.
     */
    public static @Nullable ResourceLocation resolveEmissiveResource(ResourceLocation activeTexture) {
        if (activeTexture == null) {
            return null;
        }
        return RESOLVED_CACHE.computeIfAbsent(activeTexture, tex -> {
            ResourceManager resourceManager = Minecraft.getInstance().getResourceManager();
            String path = tex.getPath();
            String directPath = path.endsWith(".png")
                    ? path.substring(0, path.length() - 4) + "_emissive.png"
                    : path + "_emissive";
            ResourceLocation directEmissive = new ResourceLocation(tex.getNamespace(), directPath);
            if (resourceManager.getResource(directEmissive).isPresent()) {
                return Optional.of(directEmissive);
            }

            if (path.endsWith("_cappy.png")) {
                String baseWithoutCappy = path.substring(0, path.length() - "_cappy.png".length()) + "_emissive.png";
                ResourceLocation sharedEmissive = new ResourceLocation(tex.getNamespace(), baseWithoutCappy);
                if (resourceManager.getResource(sharedEmissive).isPresent()) {
                    return Optional.of(sharedEmissive);
                }
            }

            return Optional.empty();
        }).orElse(null);
    }

    @Override
    public void render(
            PoseStack poseStack,
            T animatable,
            BakedGeoModel bakedModel,
            RenderType renderType,
            MultiBufferSource bufferSource,
            VertexConsumer buffer,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        ResourceLocation activeTexture = this.getTextureResource(animatable);
        ResourceLocation emissiveTexture = resolveEmissiveResource(activeTexture);

        if (emissiveTexture == null) {
            return;
        }

        RenderType emissiveRenderType = RenderType.entityTranslucentEmissive(emissiveTexture);
        VertexConsumer emissiveBuffer = bufferSource.getBuffer(emissiveRenderType);

        this.getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                animatable,
                emissiveRenderType,
                emissiveBuffer,
                partialTick,
                LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY,
                1.0F,
                1.0F,
                1.0F,
                1.0F
        );
    }
}
