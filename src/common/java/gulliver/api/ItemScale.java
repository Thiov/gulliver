package gulliver.api;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Item scales: a way for another mod to tell Gulliver an item stack's own
 * size (Lilliput Unbound's scaled items: a 1/8 paper is 0.125, a 2x paper 2)
 * and whether a body can hold a stack at all.
 *
 * <p>Gulliver's item-based tiny tools go by the holder's size next to the
 * item, {@code holderSize / size(stack)} (the holder's size itself for a
 * normal item), and only work with a stack the holder {@link #canHold can hold}:
 * <ul>
 *   <li>paper glides below 0.3 (a normal sheet carries a tiny, a 1/4 sheet
 *       does not carry a 1/8 body);</li>
 *   <li>a lily pad is a raft below 0.3 and an umbrella up to 0.5;</li>
 *   <li>string is a climbing rope below 0.3, a lead from 0.3 up to 2.4 (too
 *       thick a rope below that, where string takes over);</li>
 *   <li>holding a slime ball (sticky climbing) and holding something pointy
 *       (a tiny's weapon and tool privileges) need a stack the holder can
 *       hold.</li>
 * </ul>
 *
 * <p>{@link Provider} answers the size and {@link Holding} the holding rule;
 * they are separate interfaces, so a provider written before {@code Holding}
 * existed keeps working. Without them every item is size 1 and holdable, and
 * nothing changes. A {@code Holding} that throws counts as "can hold".
 */
public final class ItemScale {
    private ItemScale() {}

    /** Answers an item stack's size (1 for a normal item). */
    public interface Provider {
        float size(ItemStack stack);
    }

    /** Whether a holder can hold a stack at all (Lilliput Unbound: up to 8x its own size). */
    public interface Holding {
        boolean canHold(LivingEntity holder, ItemStack stack);
    }

    private static volatile Provider provider;
    private static volatile Holding holding;
    private static volatile boolean holdingFailed;

    public static void setProvider(Provider p) {
        provider = p;
    }

    public static Provider getProvider() {
        return provider;
    }

    public static void setHolding(Holding h) {
        holding = h;
        holdingFailed = false;
    }

    public static Holding getHolding() {
        return holding;
    }

    /** The stack's size: the provider's answer when it is a positive number, else 1. */
    public static float size(ItemStack stack) {
        Provider p = provider;
        if (p == null || stack == null || stack.isEmpty()) return 1.0F;
        float s = p.size(stack);
        return s > 0.0F && !Float.isInfinite(s) && !Float.isNaN(s) ? s : 1.0F;
    }

    /** Whether {@code holder} can hold {@code stack}: true without a Holding, and true if it throws. */
    public static boolean canHold(LivingEntity holder, ItemStack stack) {
        Holding h = holding;
        if (h == null || holder == null || stack == null) return true;
        try {
            return h.canHold(holder, stack);
        } catch (RuntimeException | LinkageError e) {
            if (!holdingFailed) {
                holdingFailed = true;
                gulliver.Gulliver.LOGGER.warn("ItemScale.Holding failed; every stack counts as holdable", e);
            }
            return true;
        }
    }
}
