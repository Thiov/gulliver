package gulliver.api;

import net.minecraft.world.item.ItemStack;

/**
 * Item scales: a way for another mod to tell Gulliver an item stack's own
 * size (Lilliput Unbound's scaled items: a 1/8 paper is 0.125, a 2x paper 2).
 * Gulliver's tiny tools that work because the item is big next to its holder
 * read {@link #size}: paper glides only while it is bigger than its holder,
 * as a normal sheet is for a tiny.
 *
 * <p>Without a provider every item is size 1 and nothing changes.
 */
public final class ItemScale {
    private ItemScale() {}

    /** Answers an item stack's size (1 for a normal item). */
    public interface Provider {
        float size(ItemStack stack);
    }

    private static volatile Provider provider;

    public static void setProvider(Provider p) {
        provider = p;
    }

    /** The stack's size: the provider's answer when it is a positive number, else 1. */
    public static float size(ItemStack stack) {
        Provider p = provider;
        if (p == null || stack == null || stack.isEmpty()) return 1.0F;
        float s = p.size(stack);
        return s > 0.0F && !Float.isInfinite(s) && !Float.isNaN(s) ? s : 1.0F;
    }
}
