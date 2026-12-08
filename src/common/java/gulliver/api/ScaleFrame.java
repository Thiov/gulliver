package gulliver.api;

import net.minecraft.world.entity.Entity;

/**
 * Scale Frames: a way for another mod to simulate a resized body's physics
 * in a scaled coordinate frame (Lilliput Unbound moves a 1/8 body as a
 * full-size body in a world that is 8 times larger). While such a frame is
 * active for a body, that mod has already scaled the body's movement by
 * {@code frameScale}; Gulliver's own movement rules then have to use the
 * rest only, or the body would be scaled twice.
 *
 * <p>Kinematic rules (walk, fly and swim speed, jump power, step height,
 * terminal velocity, climbing, gliding, rafting, block speed factors,
 * updrafts) read {@link #residualSize}. Body rules (damage, fall damage,
 * knockback, health, hunger, reach, carrying, trampling, sounds, rendering,
 * dimensions) keep {@link IResizeableEntity#getSizeMultiplier()}.
 *
 * <p>Without a provider nothing changes: {@code frameScale} is 1 and
 * {@code residualSize} is the size itself.
 */
public final class ScaleFrame {
    private ScaleFrame() {}

    /** Answers the scale of the frame a body is being simulated in right now. */
    public interface Provider {
        /** 2^k while the body's Scale Frame is active (inside its physics), else 1. */
        float frameScale(Entity entity);
    }

    private static volatile Provider provider;

    /** Installs the frame provider ({@code null} removes it). One provider at a time; the last call wins. */
    public static void setProvider(Provider p) {
        provider = p;
    }

    /** The installed provider, or {@code null}. */
    public static Provider getProvider() {
        return provider;
    }

    /** The scale of the body's active frame, 1 when there is none (or the provider's answer is unusable). */
    public static float frameScale(Entity entity) {
        Provider p = provider;
        if (p == null || entity == null) return 1.0F;
        float f = p.frameScale(entity);
        return f > 0.0F && !Float.isInfinite(f) ? f : 1.0F;
    }

    /** size / frameScale: the size Gulliver's movement rules use for this body right now. */
    public static float residualSize(Entity entity) {
        float size = ((IResizeableEntity) entity).getSizeMultiplier();
        Provider p = provider;
        if (p == null) return size;
        float f = frameScale(entity);
        return f == 1.0F ? size : size / f;
    }
}
