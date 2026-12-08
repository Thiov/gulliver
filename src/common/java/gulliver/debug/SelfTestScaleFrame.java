package gulliver.debug;

import gulliver.api.IResizeableEntity;
import gulliver.api.IResizeableLiving;
import gulliver.api.ScaleFrame;
import gulliver.common.Kinematics;
import gulliver.common.Movement;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Scale Frame checks (gulliver.api.ScaleFrame): with a provider that frames
 * one body, the kinematic rules see the residual size and the body rules
 * the real one; without a provider nothing changes. Run by SelfTest.
 */
final class SelfTestScaleFrame {
    private SelfTestScaleFrame() {}

    private static void check(List<String> failures, boolean ok, String what) {
        if (!ok) failures.add(what);
        gulliver.Gulliver.LOGGER.info("selftest {} {}", ok ? "ok  " : "FAIL", what);
    }

    //#if MC >= 1.21.5
    private static double fallArg(double distance) { return distance; }
    //#else
    //$$ private static float fallArg(double distance) { return (float) distance; }
    //#endif

    private static float fallLoss(Mob mob, double distance) {
        mob.setHealth(mob.getMaxHealth());
        SelfTest.clearHurtCooldown(mob);
        float before = mob.getHealth();
        mob.causeFallDamage(fallArg(distance), 1.0F, mob.damageSources().fall());
        return before - mob.getHealth();
    }

    private static double push(Mob mob) {
        mob.setYRot(0.0F);
        mob.setDeltaMovement(0.0D, 0.0D, 0.0D);
        mob.moveRelative(0.1F, new Vec3(0.0D, 0.0D, 1.0D));
        double d = mob.getDeltaMovement().horizontalDistance();
        mob.setDeltaMovement(0.0D, 0.0D, 0.0D);
        return d;
    }

    static void run(ServerLevel level, List<String> failures) {
        BlockPos o = new BlockPos(8, 200, 8);
        Mob framed = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, o);
        Mob free = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, o);
        Mob ref = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, o);
        Mob giant = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, o);
        if (framed == null || free == null || ref == null || giant == null) {
            check(failures, false, "scale frame: test mobs spawn");
            return;
        }
        for (Mob m : new Mob[] { framed, free, ref, giant }) {
            m.setNoGravity(true);
            m.setBaby(false);
        }
        ((IResizeableLiving) framed).setBaseSize(0.125F);
        ((IResizeableLiving) free).setBaseSize(0.125F);
        ((IResizeableLiving) giant).setBaseSize(8.0F);

        ScaleFrame.Provider before = ScaleFrame.getProvider();
        ScaleFrame.setProvider(null);
        try {
            check(failures, ScaleFrame.frameScale(framed) == 1.0F && ScaleFrame.residualSize(framed) == 0.125F
                            && Kinematics.size(giant) == 8.0F && Kinematics.tiny(framed) && Kinematics.huge(giant),
                    "scale frame: without a provider the residual size is the size");
            float tinyStep = free.maxUpStep();
            double tinyPush = push(free);
            float tinyHeight = free.getBbHeight();
            float tinyFall = fallLoss(free, 300.0D);
            float giantFall = fallLoss(giant, 40.0D);

            ScaleFrame.setProvider(e -> e == framed ? 0.125F : e == giant ? 8.0F : 1.0F);
            check(failures, ScaleFrame.frameScale(framed) == 0.125F && ScaleFrame.residualSize(framed) == 1.0F
                            && ScaleFrame.frameScale(giant) == 8.0F && ScaleFrame.residualSize(giant) == 1.0F
                            && ScaleFrame.frameScale(free) == 1.0F && ScaleFrame.residualSize(free) == 0.125F,
                    "scale frame: the provider's scale is divided out (1/8 in a 1/8 frame, 8 in an 8 frame)");

            // Kinematic rules: the framed bodies move like the size-1 reference.
            float refStep = ref.maxUpStep();
            check(failures, framed.maxUpStep() == refStep && giant.maxUpStep() == refStep
                            && free.maxUpStep() == tinyStep
                            && Math.abs(tinyStep - Movement.stepHeight(refStep, 0.125F)) < 1.0E-6F,
                    "scale frame: step height uses the residual size (" + framed.maxUpStep() + ", " + giant.maxUpStep()
                            + " vs " + refStep + "; unframed tiny " + free.maxUpStep() + ")");
            double refPush = push(ref);
            double framedPush = push(framed);
            double giantPush = push(giant);
            check(failures, framedPush == refPush && giantPush == refPush && push(free) == tinyPush
                            && Math.abs(tinyPush - refPush * Math.sqrt(0.125D)) < 1.0E-6D,
                    "scale frame: walking speed uses the residual size (" + framedPush + ", " + giantPush + " vs "
                            + refPush + "; unframed tiny " + tinyPush + ")");
            check(failures, !Kinematics.tiny(framed) && !Kinematics.extraTiny(framed) && !Kinematics.huge(giant)
                            && Kinematics.tiny(free) && Kinematics.root(framed) == 1.0F && Kinematics.movement(giant) == 1.0F,
                    "scale frame: the movement brackets use the residual size");
            //#if MC >= 1.21.2
            double[] jump = new double[3];
            Mob[] jumpers = { ref, framed, giant };
            for (int i = 0; i < jumpers.length; i++) {
                jumpers[i].setOnGround(true);
                jumpers[i].setDeltaMovement(0.0D, 0.0D, 0.0D);
                jumpers[i].jumpFromGround();
                jump[i] = jumpers[i].getDeltaMovement().y;
                jumpers[i].setDeltaMovement(0.0D, 0.0D, 0.0D);
            }
            check(failures, jump[0] > 0.4D && jump[1] == jump[0] && jump[2] == jump[0],
                    "scale frame: jump power uses the residual size (" + jump[1] + ", " + jump[2] + " vs " + jump[0] + ")");
            //#endif

            // Body rules: the real size.
            IResizeableEntity sized = (IResizeableEntity) framed;
            check(failures, sized.getSizeMultiplier() == 0.125F && sized.isTiny() && sized.isExtraTiny()
                            && ((IResizeableEntity) giant).isHuge() && sized.getRangeMultiplier() == 0.125F
                            && framed.getBbHeight() == tinyHeight && giant.getBbHeight() == ref.getBbHeight() * 8.0F,
                    "scale frame: size, brackets, reach and dimensions stay real inside a frame");
            float framedFall = fallLoss(framed, 300.0D);
            float framedGiantFall = fallLoss(giant, 40.0D);
            float refFall = fallLoss(ref, 8.0D);
            check(failures, framedFall == tinyFall && tinyFall > 0.0F && framedGiantFall == giantFall && refFall != tinyFall,
                    "scale frame: fall damage uses the real size (1/8: " + framedFall + " vs " + tinyFall + ", 8: "
                            + framedGiantFall + " vs " + giantFall + ", size 1: " + refFall + ")");

            ScaleFrame.setProvider(e -> Float.NaN);
            check(failures, ScaleFrame.frameScale(framed) == 1.0F && ScaleFrame.residualSize(framed) == 0.125F,
                    "scale frame: an unusable provider answer counts as no frame");
            ScaleFrame.setProvider(null);
            check(failures, framed.maxUpStep() == tinyStep && push(framed) == tinyPush,
                    "scale frame: with the provider removed the framed body moves by its size again");
        } finally {
            ScaleFrame.setProvider(before);
            framed.discard();
            free.discard();
            ref.discard();
            giant.discard();
        }
    }
}
