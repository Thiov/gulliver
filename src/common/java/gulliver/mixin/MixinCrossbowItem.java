//#if MC >= 1.21
package gulliver.mixin;

import gulliver.api.IResizeableEntity;
import gulliver.common.SizeScaling;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Size-scaled crossbow loading. Everything crossbow-related (the
 * release check, the charge-percent used by onUseTick's loading
 * sounds, quick-charge math) funnels through the static
 * getChargeDuration(stack, entity), so one RETURN scale covers the
 * whole mechanic consistently on client and server:
 *
 *   duration' = duration / size
 *
 *   size 0.125 → 200 ticks (10 s of cranking — it's a siege engine
 *                at that scale)
 *   size 0.5   → 50 ticks (2.5 s)
 *   vanilla    → 25 ticks
 *   size 4+    → ~6 ticks (a giant spans it with two fingers)
 *
 * Never under 4 ticks and never over 8x vanilla (SizeScaling.scaledTicks).
 * Before 1.21 the charge time has no entity to ask about; see
 * MixinCrossbowItemLegacy.
 */
@Mixin(CrossbowItem.class)
public abstract class MixinCrossbowItem {

    @Inject(method = "getChargeDuration", at = @At("RETURN"), cancellable = true)
    private static void gulliver$scaleChargeDuration(ItemStack stack, LivingEntity entity,
                                                      CallbackInfoReturnable<Integer> cir) {
        float size = gulliver.common.GulliverEnvoy.sizeNextTo(entity, stack);
        if (size == 1.0F) return;
        cir.setReturnValue(SizeScaling.scaledTicks(cir.getReturnValueI(), size));
    }
}
//#endif
