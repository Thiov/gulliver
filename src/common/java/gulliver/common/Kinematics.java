package gulliver.common;

import gulliver.api.IResizeableEntity;
import gulliver.api.ScaleFrame;
import net.minecraft.world.entity.Entity;

/**
 * The size as Gulliver's movement rules see it: the body's size divided by
 * the scale of its active Scale Frame ({@link ScaleFrame}). The brackets
 * and curves are the ones of {@link IResizeableEntity}, read from that
 * residual size. Outside a frame (and always without a frame provider) every
 * method answers exactly what the entity's own method does.
 *
 * Only kinematic rules come here; body rules (damage, health, reach, sounds,
 * rendering, dimensions) ask the entity itself.
 */
public final class Kinematics {
    private Kinematics() {}

    /** Set while a body rule asks a kinematic value of the real size ({@link #realStepHeight}). */
    private static final ThreadLocal<Boolean> REAL = new ThreadLocal<>();

    public static float size(Entity e) {
        if (ScaleFrame.getProvider() == null || REAL.get() != null) return ((IResizeableEntity) e).getSizeMultiplier();
        return ScaleFrame.residualSize(e);
    }

    /**
     * The step height of the body's real size, whatever frame is active: for
     * body rules that measure against the body (fall damage starts above
     * one and a half steps).
     */
    public static float realStepHeight(Entity e) {
        if (ScaleFrame.getProvider() == null) return e.maxUpStep();
        REAL.set(Boolean.TRUE);
        try {
            return e.maxUpStep();
        } finally {
            REAL.remove();
        }
    }

    public static float root(Entity e) {
        if (ScaleFrame.getProvider() == null) return ((IResizeableEntity) e).getSizeMultiplierRoot();
        return (float) Math.sqrt(size(e));
    }

    /** The speed curve (sqrt, or linear for a weighted body) of the residual size. */
    public static float movement(Entity e) {
        IResizeableEntity sized = (IResizeableEntity) e;
        if (ScaleFrame.getProvider() == null) return sized.getSizeMovementMultiplier();
        return Movement.speedMultiplier(size(e), sized.isWeighted());
    }

    public static boolean tiny(Entity e) {
        return size(e) < 0.3F;
    }

    public static boolean extraTiny(Entity e) {
        return size(e) < 0.15F;
    }

    public static boolean huge(Entity e) {
        return size(e) >= 2.4F;
    }
}
