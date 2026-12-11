package gulliver.mixin;

import gulliver.api.IResizeableEntity;
import gulliver.common.SizeScaling;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Size-scaled bow draw: the smaller you are, the longer a full draw
 * takes (a bow is a two-hand workout for a tiny); the bigger you are,
 * the faster (a giant flexes it like a twig).
 *
 * Vanilla releaseUsing computes charge = getUseDuration() - remaining
 * and feeds it to getPowerForTime (full power at charge >= 20). We
 * redirect the getUseDuration call INSIDE releaseUsing so the computed
 * charge becomes `heldTicks * size`:
 *
 *   size 0.125 → full draw at 160 ticks (8 s)
 *   size 0.5   → full draw at 40 ticks (2 s)
 *   vanilla    → 20 ticks (1 s)
 *   size 4     → 5 ticks (instant snap-shot)
 *
 * The size is the holder's next to the bow (GulliverEnvoy.sizeNextTo,
 * gulliver.api.ItemScale): the holder's own size for a normal bow, 1 for
 * a 1/8 body drawing a 1/8 bow of an addon that scales items, which then
 * draws like vanilla. Crossbows and tridents read it the same way.
 *
 * The draw time stays between 4 ticks and 8x vanilla whatever the size
 * (SizeScaling.chargeFactor), so the 1/32..32 range neither freezes a
 * tiny's bow nor makes a giant's fire in the same tick.
 *
 * Redirect-only: the countdown seed (ItemStack.getUseDuration) stays
 * at the unscaled 72000, so client and server agree on remaining ticks
 * and the release math is self-consistent on both sides.
 */
@Mixin(BowItem.class)
public abstract class MixinBowItem {

    //#if MC >= 1.20.5
    @Redirect(method = "releaseUsing",
              at = @At(value = "INVOKE",
                       target = "Lnet/minecraft/world/item/BowItem;getUseDuration(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)I"))
    private int gulliver$scaleDrawCharge(BowItem item, ItemStack stack, LivingEntity entity,
                                          ItemStack stack2, Level level, LivingEntity user,
                                          int remaining) {
        int duration = item.getUseDuration(stack, entity);
        float size = gulliver.common.GulliverEnvoy.sizeNextTo(entity, stack);
        if (size == 1.0F) return duration;
        // charge = returned - remaining; we want charge' = heldTicks * factor
        // where heldTicks = duration - remaining. So return
        // remaining + round(heldTicks * factor).
        int held = duration - remaining;
        return remaining + Math.round(held * SizeScaling.chargeFactor(size, 20));
    }
    //#else
    //$$ @Redirect(method = "releaseUsing",
    //$$           at = @At(value = "INVOKE",
    //$$                    target = "Lnet/minecraft/world/item/BowItem;getUseDuration(Lnet/minecraft/world/item/ItemStack;)I"))
    //$$ private int gulliver$scaleDrawCharge(BowItem item, ItemStack stack, ItemStack stack2, Level level,
    //$$                                   LivingEntity user, int remaining) {
    //$$     int duration = item.getUseDuration(stack);
    //$$     float size = gulliver.common.GulliverEnvoy.sizeNextTo(user, stack);
    //$$     if (size == 1.0F) return duration;
    //$$     return remaining + Math.round((duration - remaining) * SizeScaling.chargeFactor(size, 20));
    //$$ }
    //#endif
}
