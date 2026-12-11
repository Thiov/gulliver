package gulliver.client;

import gulliver.api.IResizeableLiving;
import gulliver.common.GulliverConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.phys.Vec3;

/**
 * Where a fishing line starts (#37): at the tip of the rod in the hand, at
 * any size. Vanilla starts it at fixed offsets made for a normal body, so a
 * giant's line came out of its chest and a tiny's from far beside it.
 *
 * Third person: vanilla's offset from the eye is the hand (worked out from
 * the player model holding an item: 0.35 to the side, 0.29 forward, 0.85
 * below the eye) plus the rod out of it. The body is drawn at its size and
 * the rod, in the classic held-item look, at 1/sqrt of that inside the hand
 * (MixinItemInHandLayer), so the hand part scales with the size and the rod
 * part with both.
 *
 * First person: vanilla aims the line at a fixed spot of the screen where
 * the rod tip is drawn. The classic look scales the rod around its grip
 * (VisualSize.heldItemScale), which moves the tip on the screen; the spot is
 * moved with it, worked out from the first-person rod model (the grip at
 * 0.56, -0.52, -0.72 and the tip 0.47 up and 0.08 further, seen through the
 * hands' 70 degree view).
 */
public final class FishingLine {
    private FishingLine() {}

    private static final double HAND_SIDE = 0.35D, HAND_FORWARD = 0.29D, HAND_DOWN = 0.85D;
    private static final double GRIP_X = 0.56D, GRIP_Y = -0.52D, GRIP_Z = -0.72D;
    private static final double TIP_UP = 0.4671D, TIP_DEPTH = -0.0836D;
    private static final double HAND_FOV_TAN = Math.tan(Math.toRadians(35.0D));

    private static boolean firstPerson(Player owner) {
        Minecraft mc = Minecraft.getInstance();
        return mc.options.getCameraType().isFirstPerson() && owner == mc.player;
    }

    private static boolean classicItems() {
        return !GulliverConfig.INSTANCE.client.proportionalHeldItems();
    }

    /** The line's start in third person, from vanilla's; null to keep vanilla's. */
    public static Vec3 thirdPerson(Player owner, Vec3 vanilla, float partialTick) {
        if (vanilla == null || firstPerson(owner)) return null;
        float s = VisualSize.of(owner, partialTick);
        float real = VisualSize.logical(owner);
        if (!(s > 0.0F) || !(real > 0.0F) || (s == 1.0F && real == 1.0F)) return null;
        Vec3 eye = owner.getEyePosition(partialTick);
        Vec3 feet = owner.getPosition(partialTick);
        Vec3 drawnEye = feet.add(eye.subtract(feet).scale(s / real));
        double yaw = Mth.lerp(partialTick, owner.yBodyRotO, owner.yBodyRot) * (Math.PI / 180.0D);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        HumanoidArm arm = owner.getMainHandItem().getItem() instanceof FishingRodItem
                ? owner.getMainArm() : owner.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        double g = 1.0D;
        //#if MC >= 1.20.5
        g = owner.getScale();
        //#endif
        double crouch = owner.isCrouching() ? -0.1875D : 0.0D;
        Vec3 offset = vanilla.subtract(eye).subtract(0.0D, crouch, 0.0D);
        double r = side * HAND_SIDE * g, f = HAND_FORWARD * g;
        Vec3 hand = new Vec3(-cos * r - sin * f, -HAND_DOWN * g, -sin * r + cos * f);
        double k = classicItems() ? 1.0D / Math.sqrt(s) : 1.0D;
        Vec3 tip = hand.add(offset.subtract(hand).scale(k)).scale(s);
        return drawnEye.add(tip).add(0.0D, crouch * s, 0.0D);
    }

    /** First person: the screen fraction (x across, y up) vanilla aims at, moved to the drawn rod tip. */
    public static float firstPersonX(float x, float y) {
        double[] d = firstPersonShift(x);
        return d == null ? x : (float) (x + d[0]);
    }

    public static float firstPersonY(float x, float y) {
        double[] d = firstPersonShift(x);
        return d == null ? y : (float) (y + d[1]);
    }


    private static double[] firstPersonShift(float x) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || !classicItems()) return null;
        IResizeableLiving sized = (IResizeableLiving) player;
        if (sized.isRafting() || sized.isGliding() || sized.doesUmbrella()) return null;
        float s = VisualSize.of(player);
        if (!(s > 0.0F) || s == 1.0F) return null;
        double k = VisualSize.heldItemScale(s);
        double side = x < 0.0F ? -1.0D : 1.0D;
        double aspect = mc.getWindow().getHeight() > 0 ? (double) mc.getWindow().getWidth() / mc.getWindow().getHeight() : 1.0D;
        double[] normal = screen(side * GRIP_X, GRIP_Y + TIP_UP, GRIP_Z + TIP_DEPTH, aspect);
        double[] scaled = screen(side * GRIP_X, GRIP_Y + TIP_UP * k, GRIP_Z + TIP_DEPTH * k, aspect);
        return new double[] { scaled[0] - normal[0], scaled[1] - normal[1] };
    }

    private static double[] screen(double x, double y, double z, double aspect) {
        double depth = Math.max(1.0E-3D, -z) * HAND_FOV_TAN;
        return new double[] { x / (depth * aspect), y / depth };
    }
}
