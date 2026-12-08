package gulliver.mixin;

import gulliver.api.IResizeableEntity;
import gulliver.access.IGulliverEntityInternal;
import gulliver.common.GulliverConfig;
import gulliver.common.GulliverEnvoy;
import gulliver.access.IGulliverShoulderInternal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Implements IResizeableEntity on every Entity. The three multipliers
 * (base, potion, item) compose into getSizeMultiplier() exactly as in
 * the 1.6.4 mod's ASM-injected fields. No vanilla Attributes.SCALE.
 *
 * Thresholds (1.6.4 nn.java lines 352/357/362):
 *   isTiny      : sizeMultiplier <  0.3
 *   isExtraTiny : sizeMultiplier <  0.15
 *   isHuge      : sizeMultiplier >= 2.4
 */
@Mixin(Entity.class)
public abstract class MixinEntity implements IResizeableEntity, IGulliverEntityInternal, IGulliverShoulderInternal {

    @Unique private float gulliver$sizeBaseMultiplier = 1.0F;
    @Unique private float gulliver$sizeBaseDestMultiplier = 1.0F;
    @Unique private float gulliver$sizePotionMultiplier = 1.0F;
    @Unique private float gulliver$sizeItemMultiplier = 1.0F;
    @Unique private boolean gulliver$sizeInitialized = false;
    /** base x potion x item clamped to the entity's limits; what getSizeMultiplier() answers. */
    @Unique private float gulliver$effectiveSize = 1.0F;
    @Unique private float gulliver$minSize = GulliverConfig.MIN_SIZE;
    @Unique private float gulliver$maxSize = GulliverConfig.MAX_SIZE;
    /** GulliverConfig.generation() the cached limits were resolved against; -1 = not yet. */
    @Unique private int gulliver$limitsGeneration = -1;
    @Unique private float gulliver$appliedSize = 1.0F;
    @Unique private int gulliver$settleTicks = 0;
    @Unique private java.util.UUID gulliver$holdingEntity = null;
    @Unique private java.util.UUID gulliver$handEntity = null;
    @Unique private java.util.UUID gulliver$rightShoulder = null;
    @Unique private java.util.UUID gulliver$leftShoulder = null;
    @Unique private int gulliver$chewTicks = -1;
    @Unique private net.minecraft.world.phys.Vec3 gulliver$grabOffset;
    @Unique private net.minecraft.world.phys.Vec3 gulliver$lastSlot;

    @Override @Unique public boolean gulliver$isSizeInitialized() { return gulliver$sizeInitialized; }
    @Override @Unique public void gulliver$setSizeInitialized(boolean v) { gulliver$sizeInitialized = v; }

    /**
     * One rule for every consumer (dimensions, attributes, sync, saving):
     * base x potion x item, clamped to this entity's [min, max]. The result
     * is cached; it is recomputed when one of the multipliers is set and
     * when the config (or the limits a server announced) change, so the hot
     * path is a field read and one counter compare.
     */
    @Override
    @Unique
    public float getSizeMultiplier() {
        if (gulliver$limitsGeneration != GulliverConfig.generation()) gulliver$ensureLimits();
        return gulliver$effectiveSize;
    }

    @Unique
    private void gulliver$recomputeSize() {
        gulliver$ensureLimits();
        gulliver$effectiveSize = gulliver$clampRaw(gulliver$sizeBaseMultiplier
                * gulliver$sizePotionMultiplier
                * gulliver$sizeItemMultiplier);
    }

    /**
     * Resolves the per-entity limits again when the config generation moved
     * on, and with them the cached size.
     */
    @Unique
    private void gulliver$ensureLimits() {
        int generation = GulliverConfig.generation();
        if (gulliver$limitsGeneration == generation) return;
        float[] limits = { GulliverConfig.MIN_SIZE, GulliverConfig.MAX_SIZE };
        try {
            GulliverEnvoy.sizeLimitsFor((Entity) (Object) this, limits);
        } catch (RuntimeException e) {
            // A half-built entity or an unregistered type: the full range will do.
        }
        gulliver$minSize = limits[0];
        gulliver$maxSize = limits[1];
        gulliver$limitsGeneration = generation;
        gulliver$effectiveSize = gulliver$clampRaw(gulliver$sizeBaseMultiplier
                * gulliver$sizePotionMultiplier
                * gulliver$sizeItemMultiplier);
    }

    @Unique
    private float gulliver$clampRaw(float size) {
        if (Float.isNaN(size)) size = 1.0F;
        return Math.max(gulliver$minSize, Math.min(gulliver$maxSize, size));
    }

    @Override
    @Unique
    public float gulliver$clampSize(float size) {
        gulliver$ensureLimits();
        return gulliver$clampRaw(size);
    }

    @Override
    @Unique
    public float gulliver$getEffectiveDestSize() {
        return gulliver$clampSize(gulliver$sizeBaseDestMultiplier
                * gulliver$sizePotionMultiplier
                * gulliver$sizeItemMultiplier);
    }

    @Override
    @Unique
    public float gulliver$getMinSize() {
        gulliver$ensureLimits();
        return gulliver$minSize;
    }

    @Override
    @Unique
    public float gulliver$getMaxSize() {
        gulliver$ensureLimits();
        return gulliver$maxSize;
    }

    @Override @Unique public float gulliver$getAppliedSize() { return gulliver$appliedSize; }
    @Override @Unique public void gulliver$setAppliedSize(float size) { gulliver$appliedSize = size; }
    @Override @Unique public int gulliver$getSettleTicks() { return gulliver$settleTicks; }
    @Override @Unique public void gulliver$setSettleTicks(int ticks) { gulliver$settleTicks = ticks; }

    @Override
    @Unique
    public float getSizeMultiplierRoot() {
        return (float) Math.sqrt(getSizeMultiplier());
    }

    @Override
    @Unique
    public void halveSize() {
        // Set the destination; the per-tick tween in MixinLivingEntitySizeTween
        // will lerp the live base toward it. LivingEntity overrides this to
        // honour per-class config bounds; on raw Entity (items, projectiles)
        // we just halve the destination directly.
        gulliver$sizeBaseDestMultiplier *= 0.5F;
    }

    @Override
    @Unique
    public void doubleSize() {
        gulliver$sizeBaseDestMultiplier *= 2.0F;
    }

    @Override
    @Unique
    public boolean isTiny() {
        // 1.6.4 nn.java line 352: size < 0.3
        return getSizeMultiplier() < 0.3F;
    }

    @Override
    @Unique
    public boolean isExtraTiny() {
        // 1.6.4 nn.java line 357: size < 0.15
        return getSizeMultiplier() < 0.15F;
    }

    @Override
    @Unique
    public boolean isHuge() {
        // 1.6.4 nn.java line 362: size >= 2.4
        return getSizeMultiplier() >= 2.4F;
    }

    @Override
    @Unique
    public float getRangeMultiplier() {
        // Linear scaling for ALL sizes — user playtest: sqrt-for-tinies
        // gave ~3 block reach at size 0.125, which is too long. Linear
        // gives 0.56 blocks at 0.125x, 2.25 at 0.5x, 4.5 at vanilla,
        // 36 at size 8 — matches the original Gulliver mod's tighter
        // reach feel.
        return getSizeMultiplier();
    }

    @Override
    @Unique
    public float getSizeMovementMultiplier() {
        // 1.6.4 nn.java line 316-325 (curve and its large-size cap: Movement)
        return gulliver.common.Movement.speedMultiplier(getSizeMultiplier(), isWeighted());
    }

    @Override
    @Unique
    public boolean isWeighted() {
        // 1.6.4 nn.java/of.java default; Player override comes from MixinPlayer.
        return false;
    }

    @Override
    @Unique
    public boolean isSticky() {
        return false;
    }

    @Override
    @Unique
    public int getStepSide() {
        // 1.6.4 nn.java line 374: default 0; LivingEntity override returns 1.
        return 0;
    }

    @Override @Unique public float gulliver$getSizeBaseMultiplier() { return gulliver$sizeBaseMultiplier; }
    @Override @Unique public float gulliver$getSizeBaseDestMultiplier() { return gulliver$sizeBaseDestMultiplier; }
    @Override @Unique public float gulliver$getSizePotionMultiplier() { return gulliver$sizePotionMultiplier; }
    @Override @Unique public float gulliver$getSizeItemMultiplier() { return gulliver$sizeItemMultiplier; }

    @Override @Unique public void gulliver$setSizeBaseMultiplier(float v) { gulliver$sizeBaseMultiplier = v; gulliver$recomputeSize(); }
    @Override @Unique public void gulliver$setSizeBaseDestMultiplier(float v) { gulliver$sizeBaseDestMultiplier = v; }
    @Override @Unique public void gulliver$setSizePotionMultiplier(float v) { gulliver$sizePotionMultiplier = v; gulliver$recomputeSize(); }
    @Override @Unique public void gulliver$setSizeItemMultiplier(float v) { gulliver$sizeItemMultiplier = v; gulliver$recomputeSize(); }

    @Override @Unique public java.util.UUID gulliver$getHoldingEntity() { return gulliver$holdingEntity; }
    @Override @Unique public void gulliver$setHoldingEntity(java.util.UUID id) {
        gulliver$holdingEntity = id;
        if (id == null) gulliver$lastSlot = null;
    }
    @Override @Unique public java.util.UUID gulliver$getHandEntity()      { return gulliver$handEntity; }
    @Override @Unique public java.util.UUID gulliver$getRightShoulder()   { return gulliver$rightShoulder; }
    @Override @Unique public java.util.UUID gulliver$getLeftShoulder()    { return gulliver$leftShoulder; }
    @Override @Unique public void gulliver$setHandEntity(java.util.UUID id)    { gulliver$handEntity = id; }
    @Override @Unique public void gulliver$setRightShoulder(java.util.UUID id) { gulliver$rightShoulder = id; }
    @Override @Unique public void gulliver$setLeftShoulder(java.util.UUID id)  { gulliver$leftShoulder = id; }
    @Override @Unique public int gulliver$getChewTicks() { return gulliver$chewTicks; }
    @Override @Unique public void gulliver$setChewTicks(int ticks) { gulliver$chewTicks = ticks; }
    @Override @Unique public net.minecraft.world.phys.Vec3 gulliver$getGrabOffset() { return gulliver$grabOffset; }
    @Override @Unique public void gulliver$setGrabOffset(net.minecraft.world.phys.Vec3 offset) { gulliver$grabOffset = offset; }
    @Override @Unique public net.minecraft.world.phys.Vec3 gulliver$getLastSlot() { return gulliver$lastSlot; }
    @Override @Unique public void gulliver$setLastSlot(net.minecraft.world.phys.Vec3 slot) { gulliver$lastSlot = slot; }

    /**
     * Scale the entity's dimensions (width, height, eye height) uniformly by
     * sizeMultiplier. Mirrors the 1.6.4 mod where
     * EntityResizeablePlayerMP.f() returned 1.62F * getSizeMultiplier() —
     * the vanilla 1.62 default eye height multiplied. EntityDimensions.scale
     * does width*=s, height*=s, eyeHeight*=s — same shape as 1.6.4's manual
     * override, applied uniformly to every entity (not via Attributes.SCALE).
     */
    @Inject(method = "getDimensions", at = @At("RETURN"), cancellable = true)
    private void gulliver$scaleDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        float m = getSizeMultiplier();
        if (m == 1.0F) return;
        EntityDimensions base = cir.getReturnValue();
        if (base == null) return;
        cir.setReturnValue(base.scale(m));
    }

    /**
     * 1.6.4 of.java lines 486-512 getStepHeight — power-of-2 normalization,
     * NOT a simple linear multiplier:
     *
     *   f = Y          (vanilla maxUpStep)
     *   norm = 1.0
     *   while (norm * size < 0.5) { norm *= 2;  f /= 2; }
     *   while (norm * size > 1.0) { norm /= 2;  f *= 2; }
     *   if (norm * size < 0.65)   { f *= norm * size; }
     *
     * For size=2  (huge): one downward iteration -> norm=0.5,  f=2Y;
     * for size=0.5      : norm=1, no iter, last clause: f *= 0.5 -> 0.5Y
     * for size=0.125    : norm=8, f=Y/8; last clause not hit (1.0 >= 0.65) -> Y/8
     * for size=0.25     : norm=2, f=Y/2; norm*size=0.5 < 0.65 -> f*=0.5 -> Y/4
     *
     * Linear "0.6 * size" would give 0.15 at size=0.25 — the 1.6.4 formula
     * gives 0.15 for vanilla Y=0.6 too (Y/4 = 0.15), but for size=0.5 gives
     * 0.3 vs linear's 0.3 — only diverges at extreme sizes. The whole point
     * is huge entities can step over 2-block walls and tinies don't slip up
     * staircases meant for full-size entities.
     *
     * Never add a getStepHeight() method to Entity: before 1.20.5 Forge and
     * NeoForge have IForgeEntity.getStepHeight() (maxUpStep() plus the
     * STEP_HEIGHT_ADDITION attribute) and Entity.collide steps with it, so a
     * mixin method of that name replaces it and nothing can step up (#7).
     */
    @Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
    private void gulliver$scaleStepHeight(CallbackInfoReturnable<Float> cir) {
        // Kinematic: the residual size inside a Scale Frame (gulliver.api.ScaleFrame).
        float m = gulliver.common.Kinematics.size((Entity) (Object) this);
        if (m == 1.0F) return;
        // (shared with LivingEntity's own maxUpStep, MixinLivingEntityStep)
        cir.setReturnValue(gulliver.common.Movement.stepHeight(cir.getReturnValue(), m));
    }

    /**
     * 1.6.4 of.java:2638 — `moveFlying(par1, par2, getSizeMovementMultiplier()
     * * f4)` scaled the third argument (friction-influenced speed) by the
     * size-movement multiplier (sqrt(size) when !isWeighted, else linear).
     *
     * Modern equivalent: Entity.moveRelative(float amount, Vec3 input) is
     * called from every travel path (travelInAir, travelInWater, etc.).
     * Scale `amount` here so the input vector gets multiplied by the
     * sized speed regardless of which travel branch the entity uses.
     *
     * Catches:
     *   - LivingEntity.travelInAir's moveRelative
     *   - travelInFluid / travelInWater / travelInLava
     *   - Player.travel overrides if any
     *   - Mob AI travel paths
     *
     * Replaces the previous getSpeed() injection which didn't propagate
     * through every travel branch.
     */
    @ModifyVariable(method = "moveRelative(FLnet/minecraft/world/phys/Vec3;)V",
                    at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float gulliver$scaleMoveSpeed(float amount) {
        // Kinematic: the residual size inside a Scale Frame (gulliver.api.ScaleFrame).
        float m = gulliver.common.Kinematics.size((Entity) (Object) this);
        if (m == 1.0F) return amount;
        return amount * gulliver.common.Kinematics.movement((Entity) (Object) this);
    }

    /**
     * Freeze a carried entity's self-driven motion. While something is
     * holding this entity (hand / shoulder carry), the carrier snaps it to
     * the hand/shoulder every tick via setPos (MixinPlayerShoulder). If the
     * entity is ALSO allowed to move under its own gravity / AI / knockback
     * it droops between those snaps, which reads as jitter when the carrier
     * walks. Cancelling move() leaves the carrier's setPos as the ONLY
     * thing that repositions it — on both client and server, so the
     * server-broadcast position and the locally-computed hand position
     * agree exactly (no interpolation tug-of-war). Cleared automatically on
     * drop/throw when gulliver$holdingEntity goes null. The orphan check
     * (carrier gone) runs from the entity's own tick, MixinEntityCarryRide.
     */
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void gulliver$freezeCarriedMove(net.minecraft.world.entity.MoverType type,
                                            net.minecraft.world.phys.Vec3 movement,
                                            CallbackInfo ci) {
        if (gulliver$holdingEntity != null) {
            ((Entity) (Object) this).setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            ci.cancel();
        }
    }

    /**
     * Preserve a carried entity's interpolation origin. The level calls
     * setOldPosAndRot() at the START of every entity tick (xOld = x, ...).
     * For a carried entity that would clobber the last-tick hand position
     * stored in MixinPlayerShoulder.placePassenger whenever the carried
     * entity happens to tick AFTER its carrier — snapping the render lerp
     * origin and causing jitter that flips with tick order. While carried,
     * the carrier owns both old and new position, so skip vanilla's update
     * entirely and let placePassenger drive the interpolation.
     */
    @Inject(method = "setOldPosAndRot()V", at = @At("HEAD"), cancellable = true)
    private void gulliver$freezeCarriedOldPos(CallbackInfo ci) {
        if (gulliver$holdingEntity != null) {
            ci.cancel();
        }
    }
}
