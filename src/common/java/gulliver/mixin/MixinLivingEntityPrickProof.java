package gulliver.mixin;

import gulliver.common.SizeScaling;
//#if MC >= 1.21.2
import net.minecraft.server.level.ServerLevel;
//#endif
import net.minecraft.world.damagesource.DamageSource;
//#if MC >= 1.20.5
import net.minecraft.world.entity.LivingEntity;
//#else
//$$ import net.minecraft.world.entity.Entity;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Giants don't feel spines (#41): from general.prickProofSize (4 by default,
 * 0 turns it off) cactus and sweet berry bush damage can't hurt a body. Fire,
 * lava and magma still do. Asked where the game asks whether a body is
 * invulnerable to a damage source, so nothing else of being hurt happens
 * either (no flash, no knockback, no parrots leaving the shoulders).
 */
//#if MC >= 1.20.5
@Mixin(LivingEntity.class)
//#else
//$$ @Mixin(Entity.class)
//#endif
public abstract class MixinLivingEntityPrickProof {

    //#if MC >= 1.21.2
    @Inject(method = "isInvulnerableTo(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)Z",
            at = @At("HEAD"), cancellable = true)
    private void gulliver$prickProof(ServerLevel level, DamageSource source, CallbackInfoReturnable<Boolean> cir) {
    //#else
    //$$ @Inject(method = "isInvulnerableTo(Lnet/minecraft/world/damagesource/DamageSource;)Z", at = @At("HEAD"), cancellable = true)
    //$$ private void gulliver$prickProof(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
    //#endif
        if (SizeScaling.prickProof(this, source)) cir.setReturnValue(true);
    }
}
