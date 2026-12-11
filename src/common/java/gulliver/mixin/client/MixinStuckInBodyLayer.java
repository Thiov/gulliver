package gulliver.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import gulliver.client.VisualSize;
//#if MC >= 1.21.9
import gulliver.access.IGlideRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
//#else
//$$ import net.minecraft.client.renderer.MultiBufferSource;
//$$ import net.minecraft.world.entity.LivingEntity;
//#endif
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Arrows and bee stingers stuck in a player (#35) are drawn inside the
 * body's pose, so they grew and shrank with it: a skeleton's arrow in a
 * giant was a giant's arrow. Each one is drawn at its own size instead
 * (VisualSize.stuckInBodyScale), inside vanilla's pushPose / popPose around
 * every stuck item.
 */
@Mixin(StuckInBodyLayer.class)
public abstract class MixinStuckInBodyLayer {

    //#if MC >= 1.21.9
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/client/renderer/entity/layers/StuckInBodyLayer;submitStuckItem(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IFFFI)V"),
            require = 0)
    private void gulliver$ownSize(PoseStack pose, SubmitNodeCollector buf, int light, AvatarRenderState state,
                                  float yRot, float xRot, CallbackInfo ci) {
        if (!(state instanceof IGlideRenderState g)) return;
        float k = VisualSize.stuckInBodyScale(g.gulliver$getSizeMultiplier());
        if (k != 1.0F) pose.scale(k, k, k);
    }
    //#else
    //$$ @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
    //$$         at = @At(value = "INVOKE",
    //$$                  target = "Lnet/minecraft/client/renderer/entity/layers/StuckInBodyLayer;renderStuckItem(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFF)V"),
    //$$         require = 0)
    //$$ private void gulliver$ownSize(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity,
    //$$                               float limbSwing, float limbSwingAmount, float partialTick, float age,
    //$$                               float headYaw, float headPitch, CallbackInfo ci) {
    //$$     float k = VisualSize.stuckInBodyScale(VisualSize.of(entity, partialTick));
    //$$     if (k != 1.0F) pose.scale(k, k, k);
    //$$ }
    //#endif
}
