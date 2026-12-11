package gulliver.mixin.client;

import gulliver.client.BelongingsScale;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Cinematic Belongings (#33): its mouse picking casts rays from the camera
 * into the bag. With the scene drawn at the player's size
 * (MixinCinematicBelongingsSize), the rays start where the camera would be
 * at normal size, so the cursor still lands on the item under it.
 * Pseudo: does nothing unless the mod is installed.
 *
 * In Belongings 1.6.0 a capture method has no Vec3 argument (#36). An
 * implicit argument match (no ordinal) then throws while the class loads,
 * which require = 0 does not catch; with ordinal = 0 a method without a
 * Vec3 simply has nothing to modify. Like every mixin into another mod it
 * sits in gulliver.compat.mixins.json, which is not required: any other
 * change there costs a warning in the log, never the game.
 */
@Pseudo
@Mixin(targets = "com.cinematicbelongings.render.Picking", remap = false)
public abstract class MixinCinematicBelongingsPicking {

    @ModifyVariable(method = "capture", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static Vec3 gulliver$normalCamera(Vec3 camera) {
        return BelongingsScale.normalCamera(camera);
    }
}
