package gulliver.mixin;

import gulliver.api.IResizeableEntity;
//#if !FORGE || MC >= 1.21.10
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//#else
//$$ import org.spongepowered.asm.mixin.injection.Redirect;
//#endif
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.6.4 nn.java:672-680 sprint-dust ("tilecrack") scaling. Vanilla
 * spawnSprintParticle ends with one Level.addParticle call; the 1.6.4
 * mod wraps that call with three changes:
 *
 *   - stochastic skip when sizeMultiplier < 0.5
 *       ab.nextInt((int)(1/size)) != 0 -> skip
 *   - extra copies for huge entities
 *       cnt = sizeRoot <= 1 ? 1 : (int) sizeRoot
 *   - Y-offset and Y-velocity scaled by sizeMultiplier
 *       y_off  = 0.1 * size  (vanilla 0.1)
 *       y_vel  = 1.5 * size  (vanilla 1.5)
 *
 * X/Z position and velocity unchanged. Each extra copy regenerates fresh
 * random X/Z so the dust spreads instead of stacking on one point
 * (1.6.4 calls ab.nextFloat() per loop iteration).
 *
 * A wrap (MixinExtras @WrapOperation), not a @Redirect, so other mods that
 * hook the same call (Sable, #38) chain with it instead of being skipped.
 * MixinExtras ships with Fabric Loader, NeoForge and Forge from 1.21.10;
 * Forge 1.20.1 and 1.21.1 have no MixinExtras, and keep the redirect.
 */
@Mixin(Entity.class)
public abstract class MixinEntitySprintParticle {

    //#if !FORGE || MC >= 1.21.10
    @WrapOperation(
    //#else
    //$$ @Redirect(
    //#endif
        method = "spawnSprintParticle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
        ),
        require = 0
    )
    private void gulliver$scaleSprintParticle(Level level, ParticleOptions opts,
                                               double x, double y, double z,
                                               //#if !FORGE || MC >= 1.21.10
                                               double dx, double dy, double dz, Operation<Void> addParticle) {
                                               //#else
                                               //$$ double dx, double dy, double dz) {
                                               //#endif
        Entity self = (Entity) (Object) this;
        float size = ((IResizeableEntity) self).getSizeMultiplier();

        if (size < 0.5F) {
            int slots = Mth.ceil(1.0F / size);
            if (slots > 1 && self.level().getRandom().nextInt(slots) != 0) {
                return;
            }
        }

        float root = ((IResizeableEntity) self).getSizeMultiplierRoot();
        int cnt = root <= 1.0F ? 1 : (int) root;

        double scaledY = y - 0.1 + 0.1 * size;
        // With particle scaling on, the whole particle (speed included) follows
        // the size already (ParticleScale); scaling the speed here too would
        // count it twice.
        double scaledDy = gulliver.common.GulliverConfig.INSTANCE.client.particleScaling ? dy : dy * size;
        float width = self.getBbWidth();

        //#if !FORGE || MC >= 1.21.10
        addParticle.call(level, opts, x, scaledY, z, dx, scaledDy, dz);
        //#else
        //$$ level.addParticle(opts, x, scaledY, z, dx, scaledDy, dz);
        //#endif
        for (int p = 1; p < cnt; p++) {
            double px = self.getX() + (self.level().getRandom().nextDouble() - 0.5) * width;
            double pz = self.getZ() + (self.level().getRandom().nextDouble() - 0.5) * width;
            //#if !FORGE || MC >= 1.21.10
            addParticle.call(level, opts, px, scaledY, pz, dx, scaledDy, dz);
            //#else
            //$$ level.addParticle(opts, px, scaledY, pz, dx, scaledDy, dz);
            //#endif
        }
    }
}
