package gulliver.debug;

import gulliver.access.IGulliverFlagsInternal;
import gulliver.api.IResizeableLiving;
import gulliver.api.ItemScale;
import gulliver.common.GulliverConfig;
import gulliver.common.GulliverEnvoy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Item Scale checks (gulliver.api.ItemScale): the tiny tools read the
 * holder's size next to the item and need a stack the holder can hold;
 * without a provider nothing changes. Also the prick-proof giants (#41).
 * Run by SelfTest.
 */
final class SelfTestItemScale {
    private SelfTestItemScale() {}

    private static void check(List<String> failures, boolean ok, String what) {
        if (!ok) failures.add(what);
        gulliver.Gulliver.LOGGER.info("selftest {} {}", ok ? "ok  " : "FAIL", what);
    }

    static void run(ServerLevel level, List<String> failures) {
        itemScale(level, failures);
        prickProof(level, failures);
    }

    private static void itemScale(ServerLevel level, List<String> failures) {
        Mob tiny = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, new BlockPos(8, 200, 8));
        Mob normal = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, new BlockPos(8, 200, 8));
        if (tiny == null || normal == null) {
            check(failures, false, "item scale: test mobs spawn");
            return;
        }
        ItemStack paper = new ItemStack(Items.PAPER);
        ItemStack quarterPaper = new ItemStack(Items.PAPER);
        ItemStack heavyPaper = new ItemStack(Items.PAPER);
        ItemStack lily = new ItemStack(Items.LILY_PAD);
        ItemStack quarterLily = new ItemStack(Items.LILY_PAD);
        ItemStack string = new ItemStack(Items.STRING);
        ItemStack lead = new ItemStack(Items.LEAD);
        ItemStack tinyLead = new ItemStack(Items.LEAD);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        ItemStack heavySword = new ItemStack(Items.IRON_SWORD);
        ItemScale.Provider beforeProvider = ItemScale.getProvider();
        ItemScale.Holding beforeHolding = ItemScale.getHolding();
        try {
            for (Mob m : new Mob[] { tiny, normal }) {
                m.setNoGravity(true);
                m.setBaby(false);
            }
            ((IResizeableLiving) tiny).setBaseSize(0.125F);
            ItemScale.setProvider(null);
            ItemScale.setHolding(null);
            check(failures, GulliverEnvoy.sizeNextTo(tiny, paper) == 0.125F && ItemScale.canHold(tiny, heavyPaper)
                            && GulliverEnvoy.isGliderFor(tiny, paper) && !GulliverEnvoy.isGliderFor(normal, paper)
                            && GulliverEnvoy.isRaftFor(tiny, lily) && GulliverEnvoy.isUmbrellaFor(tiny, lily)
                            && !GulliverEnvoy.isUmbrellaFor(normal, lily)
                            && GulliverEnvoy.isRopeFor(tiny, string) && !GulliverEnvoy.isRopeFor(tiny, lead)
                            && GulliverEnvoy.isRopeFor(normal, lead) && !GulliverEnvoy.isRopeFor(normal, string),
                    "item scale: without a provider the tools go by the holder's own size");

            ItemScale.setProvider(s -> s == quarterPaper || s == quarterLily ? 0.25F : s == tinyLead ? 0.125F : 1.0F);
            ItemScale.setHolding((holder, s) -> s != heavyPaper && s != heavySword);
            check(failures, !GulliverEnvoy.isGliderFor(tiny, quarterPaper),
                    "item scale: a 1/8 holder doesn't glide on a 1/4 sheet");
            check(failures, GulliverEnvoy.isGliderFor(tiny, paper),
                    "item scale: a 1/8 holder glides on a normal sheet");
            check(failures, !GulliverEnvoy.isGliderFor(tiny, heavyPaper) && !ItemScale.canHold(tiny, heavyPaper),
                    "item scale: a sheet the holder can't hold doesn't glide");
            check(failures, !GulliverEnvoy.isRaftFor(tiny, quarterLily) && GulliverEnvoy.isUmbrellaFor(tiny, quarterLily),
                    "item scale: a 1/4 lily pad shelters a 1/8 holder (0.5) but carries no raft");
            check(failures, GulliverEnvoy.isRopeFor(tiny, tinyLead) && !GulliverEnvoy.isRopeFor(tiny, lead),
                    "item scale: a 1/8 lead is a rope for a 1/8 holder, a normal lead is not");

            tiny.setItemSlot(EquipmentSlot.MAINHAND, heavySword);
            boolean heavyPointy = GulliverEnvoy.holdingPointyItem(tiny);
            tiny.setItemSlot(EquipmentSlot.MAINHAND, sword);
            check(failures, !heavyPointy && GulliverEnvoy.holdingPointyItem(tiny),
                    "item scale: a weapon the holder can't hold isn't pointy in its hand");

            // The glide flag itself, in mid-air (rain stops gliding, so only in dry weather).
            if (!level.isRaining()) {
                tiny.setPos(8.5D, 250.0D, 8.5D);
                tiny.setOnGround(false);
                IGulliverFlagsInternal flags = (IGulliverFlagsInternal) tiny;
                tiny.setItemSlot(EquipmentSlot.MAINHAND, quarterPaper);
                GulliverEnvoy.updateResizingFlags(tiny, flags);
                boolean quarter = ((IResizeableLiving) tiny).isGliding();
                tiny.setItemSlot(EquipmentSlot.MAINHAND, heavyPaper);
                GulliverEnvoy.updateResizingFlags(tiny, flags);
                boolean heavy = ((IResizeableLiving) tiny).isGliding();
                tiny.setItemSlot(EquipmentSlot.MAINHAND, paper);
                GulliverEnvoy.updateResizingFlags(tiny, flags);
                boolean normalSheet = ((IResizeableLiving) tiny).isGliding();
                check(failures, !quarter && !heavy && normalSheet,
                        "item scale: the glide flag follows (1/4 sheet " + quarter + ", unholdable " + heavy
                                + ", normal sheet " + normalSheet + ")");
            }

            ItemScale.setHolding((holder, s) -> { throw new IllegalStateException("selftest"); });
            check(failures, ItemScale.canHold(tiny, paper) && GulliverEnvoy.isGliderFor(tiny, paper),
                    "item scale: a Holding that throws counts as can hold");
        } finally {
            ItemScale.setProvider(beforeProvider);
            ItemScale.setHolding(beforeHolding);
            tiny.discard();
            normal.discard();
        }
    }

    /** #41: from general.prickProofSize cactus and berry bushes can't hurt; fire still does. */
    private static void prickProof(ServerLevel level, List<String> failures) {
        Mob giant = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, new BlockPos(8, 200, 8));
        Mob normal = SelfTest.spawnMob(level, EntityTypes.ZOMBIE, new BlockPos(8, 200, 8));
        if (giant == null || normal == null) {
            check(failures, false, "prick-proof: test mobs spawn");
            return;
        }
        double before = GulliverConfig.INSTANCE.general.prickProofSize;
        try {
            giant.setNoGravity(true);
            normal.setNoGravity(true);
            ((IResizeableLiving) giant).setBaseSize(4.0F);
            GulliverConfig.INSTANCE.general.prickProofSize = 4.0D;
            boolean giantCactus = hurts(level, giant, level.damageSources().cactus());
            boolean giantBush = hurts(level, giant, level.damageSources().sweetBerryBush());
            boolean giantFire = hurts(level, giant, level.damageSources().inFire());
            boolean normalCactus = hurts(level, normal, level.damageSources().cactus());
            check(failures, !giantCactus && !giantBush && giantFire && normalCactus,
                    "prick-proof: a size-4 giant takes no cactus (" + giantCactus + ") or berry bush (" + giantBush
                            + ") damage, fire still hurts (" + giantFire + "), size 1 is pricked (" + normalCactus + ")");
            GulliverConfig.INSTANCE.general.prickProofSize = 0.0D;
            check(failures, hurts(level, giant, level.damageSources().cactus()),
                    "prick-proof: 0 turns it off");
        } finally {
            GulliverConfig.INSTANCE.general.prickProofSize = before;
            giant.discard();
            normal.discard();
        }
    }

    private static boolean hurts(ServerLevel level, Mob mob, DamageSource source) {
        mob.setHealth(mob.getMaxHealth());
        SelfTest.clearHurtCooldown(mob);
        float health = mob.getHealth();
        //#if MC >= 1.21.2
        mob.hurtServer(level, source, 1.0F);
        //#else
        //$$ mob.hurt(source, 1.0F);
        //#endif
        mob.clearFire();
        return mob.getHealth() < health;
    }
}
