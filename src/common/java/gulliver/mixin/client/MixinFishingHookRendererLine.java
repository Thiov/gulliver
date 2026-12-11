//#if MC >= 1.20.5
package gulliver.mixin.client;

import gulliver.client.FishingLine;
import net.minecraft.client.renderer.entity.FishingHookRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The fishing line starts at the rod tip in the hand at any size (#37):
 * see FishingLine. 1.20.1 works the start out inline in render and keeps
 * vanilla's.
 */
@Mixin(FishingHookRenderer.class)
public abstract class MixinFishingHookRendererLine {

    /** First person: the spot on the screen vanilla aims the line at, across... */
    @ModifyArg(method = "getPlayerHandPos",
               at = @At(value = "INVOKE",
                        target = "Lnet/minecraft/client/Camera$NearPlane;getPointOnPlane(FF)Lnet/minecraft/world/phys/Vec3;"),
               index = 0, require = 0)
    private float gulliver$rodTipX(float x, float y) {
        return FishingLine.firstPersonX(x, y);
    }

    /** ... and up. */
    @ModifyArg(method = "getPlayerHandPos",
               at = @At(value = "INVOKE",
                        target = "Lnet/minecraft/client/Camera$NearPlane;getPointOnPlane(FF)Lnet/minecraft/world/phys/Vec3;"),
               index = 1, require = 0)
    private float gulliver$rodTipY(float x, float y) {
        return FishingLine.firstPersonY(x, y);
    }

    /** Third person: the hand and the rod at the size they are drawn. */
    @Inject(method = "getPlayerHandPos", at = @At("RETURN"), cancellable = true, require = 0)
    private void gulliver$rodTipAtSize(Player owner, float swing, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        Vec3 tip = FishingLine.thirdPerson(owner, cir.getReturnValue(), partialTick);
        if (tip != null) cir.setReturnValue(tip);
    }
}
//#endif
