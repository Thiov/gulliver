package gulliver.common;

import gulliver.api.IResizeableEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.IllegalFormatException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Runtime helper port of the 1.6.4 GulliverEnvoy. Phase 3(2) covers only
 * the size-resolution subset (parsing, range strings, height notation,
 * entity-class checks, per-entity min/max/base lookups). Game-mechanic
 * helpers (canOpenSingleBlock, leaveHugeFootprints, getRisingUpdraft, …)
 * land in later phases as their consuming code paths come online.
 *
 * Translations from the 1.6.4 source (see reference/.../GulliverEnvoy.java):
 *   q   = entity.level()
 *   q.I = level.isClientSide()
 *   nt.b(entity)    = EntityType.getKey(entity.getType()).getPath()
 *   nt.a(entity)    = (legacy numeric ID — not directly portable)
 *   ua = Villager;  th = Monster;  uf = Player
 *   oj.c (CreatureAttribute.ARTHROPOD) = EntityTypeTags.ARTHROPOD
 *
 * All numeric formulas, branching, and special-case ordering preserved
 * exactly as the original — this is the source of truth for the port's
 * sizing behavior.
 */
public final class GulliverEnvoy {
    private static final Random RAND = new Random();

    private GulliverEnvoy() {}

    public static Random getRand() { return RAND; }

    // ---- entity classification (1.6.4 isNPC/isMonster/isAnimal/isArthropod) ----

    public static boolean isNPC(Entity entity) {
        // 1.6.4 checked instanceof EntityVillager — the only trader NPC
        // that existed. AbstractVillager covers its two modern
        // descendants (Villager + WanderingTrader) so both use the NPC
        // config bracket instead of the wandering trader silently
        // falling into "animal".
        return entity instanceof net.minecraft.world.entity.npc.villager.AbstractVillager;
    }

    public static boolean isMonster(Entity entity) {
        // Enemy, not Monster: slimes, ghasts, phantoms, shulkers and hoglins
        // are hostile too but don't extend Monster.
        return entity instanceof Enemy;
    }

    public static boolean isAnimal(Entity entity) {
        return !isNPC(entity) && !isMonster(entity) && !(entity instanceof Player);
    }

    public static boolean isArthropod(Entity entity) {
        if (!isMonster(entity)) return false;
        //#if MC >= 1.20.5
        return entity.getType().builtInRegistryHolder().is(EntityTypeTags.ARTHROPOD);
        //#else
        //$$ return entity instanceof LivingEntity l && l.getMobType() == net.minecraft.world.entity.MobType.ARTHROPOD;
        //#endif
    }

    public static boolean isDragonEntity(Entity entity) {
        // 1.6.4: instanceof EntityDragon || EntityDragonPart
        Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String path = key.getPath();
        return "ender_dragon".equals(path) || "ender_dragon_part".equals(path);
    }

    // ---- size resolution: per-entity max / min / new-base ----

    /** An entity type's id as written in the config: "minecraft:zombie". */
    private static Identifier entityTypeKey(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }

    /**
     * Per-entity config lookup. The full id ("othermod:zombie") wins; the
     * plain path ("zombie") that older configs use still works for vanilla
     * entities and for modded ones whose path doesn't also name a vanilla
     * entity, so a modded zombie is only reachable through its full id.
     */
    private static <V> V override(Map<String, V> map, Entity entity) {
        if (map == null || map.isEmpty()) return null;
        Identifier key = entityTypeKey(entity);
        if (key == null) return null;
        V exact = map.get(key.toString().toLowerCase(Locale.ROOT));
        if (exact != null) return exact;
        V plain = map.get(key.getPath().toLowerCase(Locale.ROOT));
        if (plain != null && plainPathApplies(key)) return plain;
        return null;
    }

    private static boolean plainPathApplies(Identifier key) {
        if ("minecraft".equals(key.getNamespace())) return true;
        //#if MC >= 1.21
        Identifier vanilla = Identifier.fromNamespaceAndPath("minecraft", key.getPath());
        //#else
        //$$ Identifier vanilla = new Identifier("minecraft", key.getPath());
        //#endif
        return !BuiltInRegistries.ENTITY_TYPE.containsKey(vanilla);
    }

    /**
     * The entity's effective size range: its per-entity override, else its
     * class's limit, else the general range, always inside the general range
     * (the config validates that already). Clients don't have the server's
     * class and entity tables; the server sends sizes already clamped and
     * its general range, which is all a client needs.
     * Slow (map lookups): entities cache the result, see MixinEntity.
     */
    public static void sizeLimitsFor(Entity entity, float[] out) {
        Level level = entity.level();
        if (level == null || level.isClientSide()) {
            out[0] = SyncedSettings.minSize();
            out[1] = SyncedSettings.maxSize();
            return;
        }
        // Only living creatures follow the configured limits; the dragon
        // is never resized, and items, arrows and the like stay as they are.
        if (isDragonEntity(entity)) {
            out[0] = 1.0F;
            out[1] = 1.0F;
            return;
        }
        if (!(entity instanceof LivingEntity)) {
            out[0] = GulliverConfig.MIN_SIZE;
            out[1] = GulliverConfig.MAX_SIZE;
            return;
        }
        GulliverConfig cfg = GulliverConfig.INSTANCE;
        GulliverConfig.General g = cfg.general;
        GulliverConfig.SizeLimit sl = cfg.sizeLimit;
        float envMin = (float) g.minEntitySize;
        float envMax = (float) g.maxEntitySize;

        double classMin;
        double classMax;
        if (entity instanceof Player) {
            classMin = sl.minPlayerSize;
            classMax = sl.maxPlayerSize;
        } else if (isNPC(entity)) {
            classMin = sl.minNpcSize;
            classMax = sl.maxNpcSize;
        } else if (isMonster(entity)) {
            classMin = sl.minMonsterSize;
            classMax = sl.maxMonsterSize;
        } else {
            classMin = sl.minAnimalSize;
            classMax = sl.maxAnimalSize;
        }
        Double minOverride = override(sl.minOverrides, entity);
        Double maxOverride = override(sl.maxOverrides, entity);
        float lo = (float) (minOverride != null && minOverride != 0.0D ? minOverride : classMin != 0.0D ? classMin : envMin);
        float hi = (float) (maxOverride != null && maxOverride != 0.0D ? maxOverride : classMax != 0.0D ? classMax : envMax);
        lo = Math.max(envMin, Math.min(envMax, lo));
        hi = Math.max(envMin, Math.min(envMax, hi));
        if (hi < lo) hi = lo;
        out[0] = lo;
        out[1] = hi;
    }

    public static double getMaxSizeForEntity(Entity entity) {
        float[] limits = new float[2];
        sizeLimitsFor(entity, limits);
        return limits[1];
    }

    public static double getMinSizeForEntity(Entity entity) {
        float[] limits = new float[2];
        sizeLimitsFor(entity, limits);
        return limits[0];
    }

    public static float getNewBasePlayerSize() {
        return getSizeFromRangeString(GulliverConfig.INSTANCE.spawnSize.basePlayerSize, true);
    }

    /**
     * 1.6.4 lookup order: per-entity override (by full id, or the plain
     * path of older configs) → class default.
     */
    public static float getNewBaseEntitySize(Entity entity) {
        Level level = entity.level();
        if (level == null || level.isClientSide()) {
            return 1.0F;
        }
        GulliverConfig.SpawnSize ss = GulliverConfig.INSTANCE.spawnSize;
        String byName = override(ss.overrides, entity);
        if (byName != null && !byName.isEmpty()) {
            return getSizeFromRangeString(byName, false);
        }
        if (isNPC(entity)) {
            return getSizeFromRangeString(ss.baseNpcSize, false);
        }
        if (isMonster(entity)) {
            return getSizeFromRangeString(ss.baseMonsterSize, false);
        }
        return getSizeFromRangeString(ss.baseAnimalSize, false);
    }

    // ---- string parsing (verbatim from 1.6.4) ----

    public static float parseFloatString(String s, float defv) {
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException ex) {
            return defv;
        }
    }

    public static boolean isInvalidSize(float f) {
        return f <= 0.0F || Float.isInfinite(f) || Float.isNaN(f);
    }

    /** Whether every size in a spawn-size string ("0.5", "0.5-2", "0.5,1,2", heights) parses. */
    public static boolean isValidSizeString(String sizes, boolean allowHeights) {
        if (sizes == null || sizes.isBlank()) return false;
        for (String set : sizes.split(",", -1)) {
            String[] range = set.trim().split("-", -1);
            if (range.length > 2) return false;
            for (int i = 0; i < range.length; i++) {
                String part = range[i].trim();
                try {
                    float f = allowHeights ? parsePlayerHeight(part) : Float.parseFloat(part);
                    // A range may start at 0 ("0-2"); it never rolls 0 itself.
                    boolean ok = i == 0 && range.length == 2
                            ? f >= 0.0F && !Float.isInfinite(f) && !Float.isNaN(f)
                            : !isInvalidSize(f);
                    if (!ok) return false;
                } catch (RuntimeException ex) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 1.6.4 getSizeFromRangeString:
     *   - comma-separated set: pick uniformly random
     *   - "a-b" range: f1 + (f2-f1) * random(0..8)/8  (9-step uniform quantization)
     *   - single value: parse directly
     *   - if allowHeights, parsePlayerHeight is used for parsing
     *
     * Lenient on malformed input (falls back to 1.0 / the first value),
     * matching the 1.6.4 config-read behavior. Command input should use
     * {@link #getSizeFromRangeStringStrict} instead so typos error out.
     */
    public static float getSizeFromRangeString(String sizes, boolean allowHeights) {
        return getSizeFromRangeString(sizes, allowHeights, false);
    }

    /**
     * Strict variant for command input: same grammar, but malformed
     * input returns NaN (flagged by isInvalidSize) instead of silently
     * falling back — so "/basesize garbage" reports an error rather
     * than quietly resetting the player to 1.0.
     */
    public static float getSizeFromRangeStringStrict(String sizes, boolean allowHeights) {
        return getSizeFromRangeString(sizes, allowHeights, true);
    }

    private static float getSizeFromRangeString(String sizes, boolean allowHeights, boolean strict) {
        float bad = strict ? Float.NaN : 1.0F;
        if (sizes == null) return bad;
        try {
            // A trailing separator ("1,", "-") keeps its empty piece, so the
            // set and range always have a first element to parse.
            String[] sets = sizes.split(",", -1);
            String[] range = sets[RAND.nextInt(sets.length)].split("-", -1);
            if (range.length > 2 && strict) return bad;
            float f1 = allowHeights ? parsePlayerHeight(range[0].trim()) : Float.parseFloat(range[0].trim());
            if (Float.isNaN(f1) || Float.isInfinite(f1) || f1 < 0.0F) return bad;
            if (range.length == 1) return isInvalidSize(f1) ? bad : f1;
            float f2;
            try {
                f2 = allowHeights ? parsePlayerHeight(range[1].trim()) : Float.parseFloat(range[1].trim());
            } catch (NumberFormatException ex) {
                return strict || isInvalidSize(f1) ? bad : f1;
            }
            if (isInvalidSize(f2)) return strict || isInvalidSize(f1) ? bad : f1;
            if (f1 > f2) return f1;

            // Nine evenly spaced rolls from start to end. A range that starts
            // at 0 ("0-2") skips the zero step: a size of 0 is no size.
            int step = RAND.nextInt(f1 > 0.0F ? 9 : 8) + (f1 > 0.0F ? 0 : 1);
            f1 += (f2 - f1) * step / 8.0F;
            return isInvalidSize(f1) ? bad : f1;
        } catch (RuntimeException ex) {
            return bad;
        }
    }

    /**
     * 1.6.4 parsePlayerHeight — supports raw multipliers and human height
     * notation: "5'9\"", "5ft9in", "5'", "9\"", "175cm", "1.8m", "70in".
     *
     * Player height baseline for division: 1.8m (matches the 1.6.4 mod).
     *   inches    → ×0.0254 m
     *   feet      → ×0.3048 m
     *   centimetres → ×0.01 m
     *   metres    → ×1.0
     * Then divide by 1.8m to get a multiplier.
     */
    public static float parsePlayerHeight(String s) {
        float sm;
        boolean isInches = s.endsWith("in");
        boolean isFeet = s.endsWith("ft");
        boolean isMetric = s.endsWith("m");
        boolean isCentimeters = s.endsWith("cm");

        if ((isInches || isFeet || isCentimeters) && s.length() > 2) {
            s = s.substring(0, s.length() - 2);
        } else if (isMetric && s.length() > 1) {
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("\"") && s.length() > 1) {
            s = s.substring(0, s.length() - 1);
            isInches = true;
        } else if (s.endsWith("'") && s.length() > 1) {
            s = s.substring(0, s.length() - 1);
            isFeet = true;
        }

        if (isInches) {
            String[] parts = s.split("'|ft");
            if (parts.length == 2) {
                sm = Float.parseFloat(parts[0]) * 12.0F + Float.parseFloat(parts[parts.length - 1]);
            } else {
                sm = Float.parseFloat(s);
            }
        } else {
            sm = Float.parseFloat(s);
        }

        if (isInches || isFeet || isMetric || isCentimeters) {
            sm /= 1.8F;
            if (isCentimeters) {
                sm *= 0.01F;
            } else if (isInches) {
                sm *= 0.0254F;
            } else if (isFeet) {
                sm *= 0.3048F;
            }
            // metres: ×1.0, no change
        }

        return sm;
    }

    public static String getPlayerHeightStringFromSizeMult(float sm) {
        try {
            float h = sm * 1.8F;
            float hf = h / 0.3048F;
            boolean useMeters = h >= 1.0F;
            boolean useFeet = hf >= 1.0F;
            String s;
            if (useMeters) {
                s = "%.2fm";
            } else {
                s = "%.2fcm";
                h *= 100.0F;
            }
            if (useFeet) {
                return String.format(s + " (%dft%.2fin)", h, (int) hf, hf * 12.0F % 12.0F);
            }
            return String.format(s + " (%.2fin)", h, hf * 12.0F);
        } catch (IllegalFormatException ignored) {
        }
        return "";
    }

    // ---- list helpers ----

    public static void pruneSmallerEntities(float minSize, List<? extends Entity> list) {
        if (minSize == 0.0F) return;
        Iterator<? extends Entity> it = list.iterator();
        while (it.hasNext()) {
            Entity e = it.next();
            if (((gulliver.api.IResizeableEntity) e).getSizeMultiplier() < minSize) {
                it.remove();
            }
        }
    }

    public static void pruneLargerEntities(float maxSize, List<? extends Entity> list) {
        if (maxSize == 0.0F) return;
        Iterator<? extends Entity> it = list.iterator();
        while (it.hasNext()) {
            Entity e = it.next();
            if (((gulliver.api.IResizeableEntity) e).getSizeMultiplier() > maxSize) {
                it.remove();
            }
        }
    }

    /**
     * Indirection point for any code that wants the LivingEntity-typed
     * size multiplier without an explicit cast.
     */
    public static float getSizeMultiplier(LivingEntity living) {
        return ((gulliver.api.IResizeableEntity) living).getSizeMultiplier();
    }

    // ---- canOpen* / smallBlockOpeningStrength (1.6.4 GulliverEnvoy) ----

    /**
     * Ports 1.6.4 GulliverEnvoy.smallBlockOpeningStrength verbatim:
     *   start at 3
     *   while mult < 0.6F: strengthadj--; mult *= 2.0F
     *   if mult >= 0.6F at start: return 3 (no descent)
     *   if holdingPointyItem: +1
     *   if hasEffect(SLOWNESS): -(amplifier+1)
     *   if hasEffect(HASTE):    +(amplifier+1)
     *
     * The original source short-circuited "mult >= 0.6F" before the loop —
     * this preserves that ordering exactly.
     *
     * The descent stops after three halvings (1/8 and below all count as
     * 1/8), so with the size range opened up to 1/32 a pointy item still
     * opens a door at any size instead of dropping below the threshold.
     */
    public static int smallBlockOpeningStrength(LivingEntity living) {
        float mult = ((IResizeableEntity) living).getSizeMultiplier();
        int strengthadj = 3;
        if (mult >= 0.6F) {
            return strengthadj;
        }
        for (int halvings = 0; mult < 0.6F && halvings < 3; halvings++) {
            strengthadj--;
            mult *= 2.0F;
        }
        if (holdingPointyItem(living)) {
            strengthadj++;
        }
        MobEffectInstance slowness = living.getEffect(MobEffects.SLOWNESS);
        if (slowness != null) {
            strengthadj -= slowness.getAmplifier() + 1;
        }
        MobEffectInstance haste = living.getEffect(MobEffects.HASTE);
        if (haste != null) {
            strengthadj += haste.getAmplifier() + 1;
        }
        return strengthadj;
    }

    public static boolean canOpenSingleBlock(LivingEntity living) {
        return smallBlockOpeningStrength(living) >= 1;
    }

    public static boolean canOpenDoubleBlock(LivingEntity living) {
        return smallBlockOpeningStrength(living) >= 2;
    }

    /**
     * Huge entities trigger buttons by stepping on them, like pressure plates.
     * Mirrors 1.6.4 GulliverEnvoy.canPressPlateLikeButton.
     */
    public static boolean canPressPlateLikeButton(LivingEntity living) {
        return ((IResizeableEntity) living).isHuge();
    }

    // ---- isItemPointy / holdingPointyItem (1.6.4 GulliverEnvoy) ----

    /**
     * Ports 1.6.4 GulliverEnvoy.isItemPointy. The 1.6.4 version checked:
     *   - block-form items where the block was Cactus, ThornyFlower, or
     *     specific block IDs (snowball, scissors-block, etc.)
     *   - or items: ItemSword, ItemPickaxe, ItemAxe, ItemShears, ItemHoe,
     *     plus snowball, dye-stick, scissors, magma-cream-style.
     *
     * 26.x replaces the per-class instance check with item tags
     * (minecraft:swords, :pickaxes, :axes, :shovels, :hoes). Snowball,
     * shears, and the cactus/thorny-flower block-items map to their
     * Items.* equivalents by identity. Behavior matches the 1.6.4
     * "pointy = yes" set as closely as the new item taxonomy allows.
     * Tridents, maces (1.21+) and spears (1.21.11+) count too.
     */
    public static boolean isItemPointy(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(ItemTags.SWORDS)) return true;
        if (stack.is(ItemTags.PICKAXES)) return true;
        if (stack.is(ItemTags.AXES)) return true;
        if (stack.is(ItemTags.HOES)) return true;
        if (stack.is(ItemTags.SHOVELS)) return true;
        if (stack.is(Items.SHEARS)) return true;
        if (stack.is(Items.SNOWBALL)) return true;
        if (stack.is(Items.CACTUS)) return true;
        if (stack.is(Items.STICK)) return true;
        if (stack.is(Items.TRIDENT)) return true;
        //#if MC >= 1.21
        if (stack.is(Items.MACE)) return true;
        //#endif
        //#if MC >= 1.21.11
        if (stack.is(ItemTags.SPEARS)) return true;
        //#endif
        // Thorny-flower / scissors / magma-cream had no direct 26.x
        // equivalents in the 1.6.4 vanilla set the original referenced.
        return false;
    }

    /** Block interaction range, on every version (see SizeAttributes for how it scales). */
    public static double blockReach(Player player) {
        //#if MC >= 1.20.5
        return player.blockInteractionRange();
        //#else
        //$$ return gulliver.platform.Services.platform().blockReach(player);
        //#endif
    }

    public static double entityReach(Player player) {
        //#if MC >= 1.20.5
        return player.entityInteractionRange();
        //#else
        //$$ return gulliver.platform.Services.platform().entityReach(player);
        //#endif
    }

    /** Something pointy in either hand, that the body can hold at all (gulliver.api.ItemScale). */
    public static boolean holdingPointyItem(LivingEntity living) {
        return isHolding(living, s -> isItemPointy(s) && gulliver.api.ItemScale.canHold(living, s));
    }

    /**
     * 1.6.4 GulliverEnvoy.canSizeGrief: players are gated by an
     * unmapped 'bG.d' flag (likely peaceful/disable-damage) AND the
     * 'sizeGriefing' gamerule (defaulting on if unset). Mobs are also
     * gated by mobGriefing.
     *
     * Modern translation: GulliverGameRules registers the
     * gulliver:size_griefing boolean gamerule (default true); players
     * are gated by it alone, mobs by it AND vanilla mobGriefing (the
     * same layering as 1.6.4).
     */
    public static boolean canSizeGrief(Entity entity) {
        if (!(entity.level() instanceof ServerLevel sl)) {
            // Client / no-server: be conservative, allow griefing (the
            // server will be the source of truth — we only block
            // grief actions on the server).
            return true;
        }
        boolean sizeGrief = gulliver.init.GulliverGameRules.sizeGriefing(sl);
        if (entity instanceof Player) {
            return sizeGrief;
        }
        // Mobs: gated by both sizeGriefing AND mobGriefing (1.6.4 layered them).
        return sizeGrief && gulliver.init.GulliverGameRules.mobGriefing(sl);
    }

    // ---- huge-entity ground effects (1.6.4 GulliverEnvoy) ----

    /** Game time a living entity smaller than normal last ticked on the server. */
    private static long smallBodySeen = Long.MIN_VALUE / 2;
    /** Same for a tiny one (below 0.3); lets the spider scan skip worlds without any. */
    private static long tinyBodySeen = Long.MIN_VALUE / 2;

    /** Called by every living entity's server tick; cheap trample gate. */
    public static void noteBodySize(net.minecraft.world.entity.LivingEntity entity) {
        float size = ((IResizeableEntity) entity).getSizeMultiplier();
        if (size < 1.0F) {
            long now = entity.level().getGameTime();
            smallBodySeen = now;
            if (size < 0.3F) tinyBodySeen = now;
        }
    }

    /** Whether some tiny creature has ticked on the server within the last couple of seconds. */
    public static boolean tinySeenRecently(Level level) {
        return level.getGameTime() - tinyBodySeen <= 40L;
    }

    /** Floor blocks one body may crack in a single tick. */
    private static final int MAX_FLOOR_CRACKS = 32;

    /**
     * 1.6.4 checkSupportingBlocksForHuge: when a huge entity stands on
     * brittle materials (glass, wool, leaves), those blocks
     * probabilistically break under the weight.
     *
     * Logic:
     *   - Scan blocks under the entity's hitbox at foot level.
     *   - Categorize each: solid (stone, dirt) → entity is "supported",
     *     no breaking.
     *     Brittle (glass, wool) → counted; only break if no solid support.
     *     Flimsy (leaves, snow layer) → not counted but doesn't support.
     *   - If unsupported (no solid blocks), break brittle blocks: blocks
     *     toward the center break at 1/10, edge blocks at 1/(10×count).
     *
     * Modern translation:
     *   - "brittle" = the gulliver:brittle block tag (glass, panes, wool;
     *     data packs can extend it). Portal frames, ice, lamps and
     *     lanterns are deliberately not in it.
     *   - "flimsy" = BlockTags.LEAVES OR !state.isFaceSturdy(level, pos, UP)
     *     (the modern test for "supports an entity standing on it").
     *   - Edge width uses bbox-width / 3, same as 1.6.4 (Mth.ceil(O / 3)).
     *
     * The blocks go through CollateralBreaking (claim mods can veto,
     * unbreakables are skipped) and at most {@link #MAX_FLOOR_CRACKS} give
     * way per tick, so a size-32 body on a glass plaza doesn't shatter
     * hundreds of blocks at once.
     */
    public static void checkSupportingBlocksForHuge(net.minecraft.world.entity.LivingEntity stepper,
                                                     java.util.Random rand) {
        net.minecraft.world.level.Level level = stepper.level();
        if (level.isClientSide()) return;
        if (!canSizeGrief(stepper)) return;

        net.minecraft.world.phys.AABB box = stepper.getBoundingBox();
        int y = net.minecraft.util.Mth.floor(box.minY - 0.2D - 0.001D);
        int sx1 = net.minecraft.util.Mth.floor(box.minX + 0.001D);
        int sz1 = net.minecraft.util.Mth.floor(box.minZ + 0.001D);
        int sx2 = net.minecraft.util.Mth.floor(box.maxX - 0.001D);
        int sz2 = net.minecraft.util.Mth.floor(box.maxZ - 0.001D);

        boolean supported = false;
        int brittleCount = 0;

        // first pass — categorize
        for (int x = sx1; x <= sx2 && !supported; x++) {
            for (int z = sz1; z <= sz2 && !supported; z++) {
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(x, y, z);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
                if (st.isAir()) continue;
                boolean brittle = isBrittleSupport(st);
                boolean flimsy = isFlimsySupport(st, level, pos);
                if (!brittle && !flimsy) {
                    supported = true;
                    break;
                }
                if (brittle && !flimsy) brittleCount++;
            }
        }
        if (supported || brittleCount == 0) return;

        // second pass — break brittle blocks per probability table
        float bboxWidth = (float) (box.maxX - box.minX);
        int edgew = (int) Math.ceil(bboxWidth / 3.0F);
        net.minecraft.server.level.ServerLevel serverLevel = (net.minecraft.server.level.ServerLevel) level;
        int cracked = 0;

        for (int x = sx1; x <= sx2 && cracked < MAX_FLOOR_CRACKS; x++) {
            for (int z = sz1; z <= sz2 && cracked < MAX_FLOOR_CRACKS; z++) {
                net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(x, y, z);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
                if (st.isAir() || !isBrittleSupport(st)) continue;

                boolean center = (x >= sx1 + edgew) && (x <= sx2 - edgew)
                              && (z >= sz1 + edgew) && (z <= sz2 - edgew);
                int p = center ? 10 : (10 * brittleCount);
                if (rand.nextInt(p) != 0) continue;

                if (CollateralBreaking.breakBlock(serverLevel, pos, stepper, CollateralBreaking.Mode.BODY)
                        != CollateralBreaking.Result.SKIPPED) {
                    cracked++;
                }
            }
        }
    }

    private static boolean isBrittleSupport(net.minecraft.world.level.block.state.BlockState st) {
        return st.is(gulliver.init.GulliverTags.BRITTLE);
    }

    private static boolean isFlimsySupport(net.minecraft.world.level.block.state.BlockState st,
                                            net.minecraft.world.level.Level level,
                                            net.minecraft.core.BlockPos pos) {
        if (st.is(net.minecraft.tags.BlockTags.LEAVES)) return true;
        if (st.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)) return true;
        return !st.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP);
    }

    // ---- tiny-entity helpers (1.6.4 GulliverEnvoy) ----

    /**
     * 1.6.4 blockClimbingRateForTiny: tinies can spider-climb soft / sticky
     * surfaces at material-typed rates. Vines + ladders use vanilla climbing;
     * Gulliver adds these per-material rates so tinies can scale dirt walls,
     * wool blocks, etc. like a tiny ant.
     *
     * 1.6.4 → 26.x rate table (verbatim values, modern detection):
     *   leaves                                  → 0.3
     *   dirt / sand / grass                     → 0.7
     *   wool                                    → 0.6
     *   bed (cake / cotton-like soft)           → 0.5
     *   cactus                                  → 0.4
     *   ice                                     → 0.3
     *   tripwire                                → 0.5
     *   web                                     → 0.5
     *   moss-named blocks                       → 0.7
     *   else                                    → 0.0 (cannot climb)
     */
    public static float blockClimbingRateForTiny(net.minecraft.world.level.Level level,
                                                  net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        if (st.isAir()) return 0.0F;
        net.minecraft.world.level.block.Block b = st.getBlock();

        if (b instanceof net.minecraft.world.level.block.WebBlock) return 0.5F;
        if (st.is(net.minecraft.tags.BlockTags.LEAVES)) return 0.3F;
        if (st.is(net.minecraft.tags.BlockTags.DIRT)) return 0.7F;
        // grass_block IS in BlockTags.DIRT in modern MC, but be explicit
        // for clarity/safety since 1.6.4 distinguished Material.grass.
        if (b == net.minecraft.world.level.block.Blocks.GRASS_BLOCK) return 0.7F;
        if (st.is(net.minecraft.tags.BlockTags.SAND)) return 0.7F;
        if (st.is(net.minecraft.tags.BlockTags.WOOL)) return 0.6F;
        if (b instanceof net.minecraft.world.level.block.CakeBlock) return 0.5F;
        if (b instanceof net.minecraft.world.level.block.CactusBlock) return 0.4F;
        if (st.is(net.minecraft.tags.BlockTags.ICE)) return 0.3F;
        if (b instanceof net.minecraft.world.level.block.TripWireBlock) return 0.5F;
        // moss-stone / mossy variants — 1.6.4 originally checked "stack name
        // contains 'moss'"; in 26.x most moss blocks live under specific
        // identifiers but they're tagged minecraft:replaceable_by_mushrooms or
        // similar — simplest detection is registry path containing 'moss'.
        net.minecraft.resources.Identifier id =
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b);
        if (id != null && id.getPath().contains("moss")) return 0.7F;

        return 0.0F;
    }

    /**
     * 1.6.4 alongStickySurface: tinies hugging the side of a ladder or
     * wall-sign can spider-walk along it (lateral movement, not just
     * up/down). The 1.6.4 logic picked the attached face out of the block's
     * direction metadata; here the block's own outline decides: the tiny is
     * "along" a ladder or wall sign when that thin plate is within half a
     * body width of its sides.
     */
    public static boolean alongStickySurface(net.minecraft.world.entity.LivingEntity entity) {
        if (!((IResizeableEntity) entity).isTiny()) return false;
        double half = entity.getBbWidth() * 0.5D;
        net.minecraft.world.phys.AABB box = entity.getBoundingBox().inflate(half, 0.0D, half);
        net.minecraft.world.level.Level level = entity.level();
        int x1 = net.minecraft.util.Mth.floor(box.minX);
        int y1 = net.minecraft.util.Mth.floor(box.minY);
        int z1 = net.minecraft.util.Mth.floor(box.minZ);
        int x2 = net.minecraft.util.Mth.floor(box.maxX);
        int y2 = net.minecraft.util.Mth.floor(box.maxY);
        int z2 = net.minecraft.util.Mth.floor(box.maxZ);
        net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    mp.set(x, y, z);
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(mp);
                    if (st.getBlock() instanceof net.minecraft.world.level.block.LadderBlock
                            || st.is(net.minecraft.tags.BlockTags.WALL_SIGNS)
                            || st.is(net.minecraft.tags.BlockTags.WALL_HANGING_SIGNS)) {
                        for (net.minecraft.world.phys.AABB part : st.getShape(level, mp).toAabbs()) {
                            if (part.move(x, y, z).intersects(box)) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * 1.6.4 getBlockHeatValue: heat output per source block.
     *   lava                       → 1.0
     *   fire                       → 1.0
     *   fire-on-grass-day-window   → 1.5  (the 1.6.4 source has an oddly-
     *                                 specific check 'world.getDayTime() % 24000 > 2000 &&
     *                                 < 10000 && grass at top' which reads as
     *                                 'fire blazing on grass during morning hours' —
     *                                 we preserve the magic constants exactly)
     *   torch                      → 0.75
     *   sunny grass top in daytime → 0.4  (also gated on the same daytime window)
     *   else                       → 0.0
     */
    public static double getBlockHeatValue(net.minecraft.world.level.Level level,
                                            net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        if (st.isAir()) return 0.0D;
        net.minecraft.world.level.block.Block b = st.getBlock();

        if (b == net.minecraft.world.level.block.Blocks.LAVA) return 1.0D;
        if (b == net.minecraft.world.level.block.Blocks.FIRE
                || b == net.minecraft.world.level.block.Blocks.SOUL_FIRE) return 1.0D;
        if (b == net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) return 0.75D;
        if (b == net.minecraft.world.level.block.Blocks.TORCH
                || b == net.minecraft.world.level.block.Blocks.WALL_TORCH) return 0.75D;
        if (b == net.minecraft.world.level.block.Blocks.SOUL_TORCH
                || b == net.minecraft.world.level.block.Blocks.SOUL_WALL_TORCH) return 0.5D;

        // sunny grass top during day — preserve 1.6.4's daytime window
        long dayTick = level.getDefaultClockTime() % 24000L;
        boolean isDay = dayTick > 2000L && dayTick < 10000L;
        if (isDay && level.canSeeSky(pos.above())
                && st.is(net.minecraft.tags.BlockTags.DIRT)) {
            return 0.4D;
        }
        return 0.0D;
    }

    /**
     * 1.6.4 getRisingUpdraft: a tiny floats on rising thermals from heat
     * sources directly below them and in the 4 cardinal-neighbor columns.
     *
     *   intensity_below = -0.04 × altitude + 0.2 × heat   (clamped >= 0)
     *   intensity_neighbour = same, scaled by 0.25 (or 0.75 if a magma-like
     *     block faces toward the tiny — the 1.6.4 'side check' which
     *     doesn't have a clean modern equivalent; we use a flat 0.25 for
     *     all neighbours which is close enough at gameplay scale).
     *   total += gaussian noise × 0.05
     *   final = total × stepperRoot if positive, else 0
     *
     * Result is added to the tiny's Y velocity by the per-tick mixin.
     */
    public static double getRisingUpdraft(net.minecraft.world.entity.LivingEntity entity) {
        net.minecraft.world.level.Level level = entity.level();
        double yPos = entity.getY() + entity.getEyeHeight();
        int l = net.minecraft.util.Mth.floor(entity.getX());
        int n = net.minecraft.util.Mth.floor(entity.getZ());
        int m = net.minecraft.util.Mth.floor(yPos);
        double total = 0.0D;

        // directly below
        total += updraftColumn(level, l, n, yPos, m, 1.0D);
        // 4 cardinal neighbour columns
        total += updraftColumn(level, l - 1, n,     yPos, m, 0.25D);
        total += updraftColumn(level, l + 1, n,     yPos, m, 0.25D);
        total += updraftColumn(level, l,     n - 1, yPos, m, 0.25D);
        total += updraftColumn(level, l,     n + 1, yPos, m, 0.25D);

        if (total > 0.0D) {
            total += total * 0.05D * RAND.nextGaussian();
            return total * Kinematics.root(entity);
        }
        return 0.0D;
    }

    private static double updraftColumn(net.minecraft.world.level.Level level,
                                         int x, int z, double yPos, int yStart, double scale) {
        net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
        // Only heat within 8 blocks lifts anything, so never scan further
        // down than that (an airborne tiny over the void used to scan to
        // the bottom of the world, five columns, twice a tick).
        int floor = Math.max(level.getMinY(), yStart - 9);
        int h = yStart;
        while (h > floor && level.getBlockState(mp.set(x, h, z)).isAir()) {
            h--;
        }
        double alt = yPos - h;
        if (alt > 8.0D) return 0.0D;
        double heat = getBlockHeatValue(level, mp.set(x, h, z));
        double intensity = -0.04D * alt + 0.2D * heat;
        if (intensity < 0.0D) intensity = 0.0D;
        return intensity * scale;
    }

    /**
     * 1.6.4 couldBeRainedOn: extra-tiny's exposed-to-rain check. The
     * 1.6.4 source walked up from the tiny's eye position to find a
     * roof — if the column is fully open or the only block above is a
     * snow layer (which doesn't shelter), the entity is exposed.
     *
     * Modern translation: vanilla's rain check asks about the block the
     * eye is in, but for the smallest bodies that block is often the very
     * slab, bed or carpet they are standing on. So the sky is asked about
     * the column ABOVE the eye's block, and the eye's own block only
     * shelters when part of it sits over the body (a top slab, a trapdoor).
     */
    public static boolean couldBeRainedOn(net.minecraft.world.entity.LivingEntity entity) {
        net.minecraft.world.level.Level level = entity.level();
        net.minecraft.world.phys.Vec3 eye = entity.getEyePosition();
        net.minecraft.core.BlockPos eyePos = net.minecraft.core.BlockPos.containing(eye);
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(eyePos);
        if (!st.isAir()) {
            double half = Math.max(0.01D, entity.getBbWidth() * 0.5D);
            double lx = eye.x - eyePos.getX();
            double ly = eye.y - eyePos.getY();
            double lz = eye.z - eyePos.getZ();
            for (net.minecraft.world.phys.AABB part : st.getCollisionShape(level, eyePos).toAabbs()) {
                if (part.maxY > ly && part.minX < lx + half && part.maxX > lx - half
                        && part.minZ < lz + half && part.maxZ > lz - half) {
                    return false;
                }
            }
        }
        // isRainingAt = raining + open sky above + a biome where it RAINS
        // there (snowfall and deserts don't count).
        return level.isRainingAt(eyePos.above());
    }

    /**
     * 1.6.4 isShelteredFromRain: scans up to 16 blocks above for a roof
     * (canSeeSky=false) AND checks for plant-leaves / ladder / hanging-
     * sign blocks above that count as cover. Also looks for any
     * doesUmbrella entity directly above as a moving shelter.
     *
     * Modern translation: if not couldBeRainedOn, sheltered. Also
     * sheltered if standing under leaves or any block tagged
     * minecraft:rain_protection (no such tag in vanilla — fall back to
     * canSeeSky behaviour).
     */
    public static boolean isShelteredFromRain(net.minecraft.world.entity.LivingEntity entity) {
        return !couldBeRainedOn(entity);
    }

    /**
     * 1.6.4 tinyCaughtInRain: extra-tiny + raining + not sheltered + not
     * holding umbrella. Used by per-tick mixin to apply rain damage.
     *
     * doesUmbrella() was an ASM-injected predicate on Entity meaning
     * "this entity holds something that shields it from rain (paper,
     * lily pad, umbrella)". Modern proxy: holding any of these items
     * (ItemStack identity check) — kept narrow to avoid surprises.
     */
    public static boolean tinyCaughtInRain(net.minecraft.world.entity.LivingEntity entity) {
        IResizeableEntity sized = (IResizeableEntity) entity;
        if (!sized.isExtraTiny()) return false;
        if (entity.isShiftKeyDown()) return false;
        if (!couldBeRainedOn(entity)) return false;
        if (((gulliver.api.IResizeableLiving) entity).doesUmbrella()) return false;
        return true;
    }

    /**
     * Whether rain drowning may hurt this body at all. The same exemptions
     * as vanilla's air logic under water: creatures that breathe there
     * (undead, turtles, axolotls), Water Breathing and Conduit Power, and
     * players who can't take damage (creative, spectator).
     */
    public static boolean rainCanDrown(net.minecraft.world.entity.LivingEntity entity) {
        if (entity.canBreatheUnderwater() || net.minecraft.world.effect.MobEffectUtil.hasWaterBreathing(entity)) return false;
        if (entity.isInvulnerable() || entity.isSpectator()) return false;
        return !(entity instanceof Player p && p.getAbilities().invulnerable);
    }

    /**
     * 1.6.4 isItemUmbrella (uf.java line 1829: `d == bEcF`). bEcF resolves
     * to aqz.bE = the lily-pad block (id 111). Lily pad alone — paper does
     * NOT qualify here (verified from JDCore decoding).
     */
    public static boolean isItemUmbrella(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(net.minecraft.world.item.Items.LILY_PAD);
    }

    /**
     * 1.6.4 CommonProxy.isGlideableItem (line 102):
     *   (d == aMcv) || (stack.b() instanceof xn) || (stack.b() instanceof yh)
     * aMcv = yc.aM = paper (id 339). xn/yh are paper-derived MC item
     * subclasses (filled-map / writable-book lineage). User playtest
     * correction: only literal paper qualifies.
     */
    public static boolean isGlideableItem(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.is(net.minecraft.world.item.Items.PAPER);
    }

    /**
     * 1.6.4 isHoldingStringOrLeash (GulliverEnvoy.java line 634-637):
     *   tiny holding string OR (medium-sized non-huge holding lead).
     * Used as a climb-rope predicate (mechanic reconstructed in 4(159)).
     * Read next to the item (gulliver.api.ItemScale): see {@link #isRopeFor}.
     */
    public static boolean isHoldingStringOrLeash(net.minecraft.world.entity.LivingEntity entity) {
        return isHolding(entity, s -> isRopeFor(entity, s));
    }

    // ---- the tiny tools, read next to the item (gulliver.api.ItemScale) ----

    /**
     * The holder's size next to the item: its size divided by the item's
     * (ItemScale.size, 1 without an addon), so the holder's own size for a
     * normal item. The tiny tools work when this is small, as it is for a
     * tiny holding a normal item.
     */
    public static float sizeNextTo(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
        return ((IResizeableEntity) holder).getSizeMultiplier() / gulliver.api.ItemScale.size(stack);
    }

    /** Paper the holder glides on: holdable, and the holder tiny next to it (below 0.3, as isTiny). */
    public static boolean isGliderFor(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
        return isGlideableItem(stack) && gulliver.api.ItemScale.canHold(holder, stack) && sizeNextTo(holder, stack) < 0.3F;
    }

    /** A lily pad the holder rafts on: holdable, and the holder tiny next to it. */
    public static boolean isRaftFor(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
        return stack.is(Items.LILY_PAD) && gulliver.api.ItemScale.canHold(holder, stack) && sizeNextTo(holder, stack) < 0.3F;
    }

    /** A lily pad the holder shelters under: holdable, and the holder at most half its size. */
    public static boolean isUmbrellaFor(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
        return isItemUmbrella(stack) && gulliver.api.ItemScale.canHold(holder, stack) && sizeNextTo(holder, stack) <= 0.5F;
    }

    /**
     * A climbing rope: string while the holder is tiny next to it, a lead
     * from there up to huge (2.4). Without an addon that is the 1.6.4 rule:
     * tinies climb string, bodies from 0.3 to 2.4 a lead.
     */
    public static boolean isRopeFor(net.minecraft.world.entity.LivingEntity holder, ItemStack stack) {
        boolean string = stack.is(Items.STRING);
        if (!string && !stack.is(Items.LEAD)) return false;
        if (!gulliver.api.ItemScale.canHold(holder, stack)) return false;
        float next = sizeNextTo(holder, stack);
        return string ? next < 0.3F : next >= 0.3F && next < 2.4F;
    }

    // ---- held-item helpers: every tiny tool works from either hand ----

    public static boolean isHolding(net.minecraft.world.entity.LivingEntity entity,
                                    net.minecraft.world.item.Item item) {
        return entity.getMainHandItem().is(item) || entity.getOffhandItem().is(item);
    }

    public static boolean isHolding(net.minecraft.world.entity.LivingEntity entity,
                                    java.util.function.Predicate<net.minecraft.world.item.ItemStack> test) {
        return test.test(entity.getMainHandItem()) || test.test(entity.getOffhandItem());
    }

    /**
     * The arm holding a matching item — main hand first — or null. Used by
     * the renderers to raise the right arm for an umbrella or glider.
     */
    public static net.minecraft.world.entity.HumanoidArm armHolding(
            net.minecraft.world.entity.LivingEntity entity,
            java.util.function.Predicate<net.minecraft.world.item.ItemStack> test) {
        if (test.test(entity.getMainHandItem())) return entity.getMainArm();
        if (test.test(entity.getOffhandItem())) return entity.getMainArm().getOpposite();
        return null;
    }

    /**
     * Rafting eligibility helper: true when there's a water block within
     * ~1.2 blocks below the entity's feet. Used as a sticky check so the
     * rafting flag doesn't flicker the moment MixinLivingEntityRaft snaps
     * the bbox to the water surface (which makes isInWater() flip false).
     */
    public static boolean isOverWaterShortRange(net.minecraft.world.entity.LivingEntity entity) {
        net.minecraft.world.level.Level level = entity.level();
        int x = net.minecraft.util.Mth.floor(entity.getX());
        int z = net.minecraft.util.Mth.floor(entity.getZ());
        int feetY = net.minecraft.util.Mth.floor(entity.getY() - 0.05);
        net.minecraft.core.BlockPos.MutableBlockPos cur = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 1; dy++) {
            cur.set(x, feetY - dy, z);
            net.minecraft.world.level.material.FluidState fs = level.getFluidState(cur);
            if (fs.is(net.minecraft.tags.FluidTags.WATER)) return true;
        }
        return false;
    }

    /**
     * 1.6.4 uf.java updateResizingFlags (line 1820): per-tick computation of
     * the four feel-flags on a LivingEntity. Called from MixinLivingEntity's
     * baseTick inject. Writes through IGulliverEntityInternal-style accessor
     * methods provided by MixinLivingEntity itself.
     *
     * Source-of-truth (uf.java 1820-1839):
     *   isRaftingFlag  = tiny + holding paper + above water + not sneaking +
     *                    not on ladder + closeAboveOrInWater
     *   couldUseUmbrella = !onLadder + !rafting + size <= 0.5 + holding paper +
     *                      in rain + not under water/ride
     *   isGlidingFlag  = tiny + glideable item + airborne + not in plant +
     *                    not on ladder + not in rain + not in water
     *   isStruggling   = set during impeded movement (cobweb/sweet-berry/snow);
     *                    set lazily by movement code, not here.
     */
    public static void updateResizingFlags(net.minecraft.world.entity.LivingEntity entity,
                                            gulliver.access.IGulliverFlagsInternal flags) {
        // Every feel-flag needs its item in hand, with the holder at most
        // half its size (umbrella) or tiny next to it (raft, glide). This
        // runs for every living entity every tick, so skip the rain / water
        // / plant probes when no hand holds such an item.
        boolean raftItem = isHolding(entity, s -> isRaftFor(entity, s));
        boolean umbrellaItem = isHolding(entity, s -> isUmbrellaFor(entity, s));
        boolean glideItem = isHolding(entity, s -> isGliderFor(entity, s));
        if (!raftItem && !umbrellaItem && !glideItem) {
            flags.gulliver$setRaftingFlag(false);
            flags.gulliver$setCouldUseUmbrella(false);
            flags.gulliver$setGlidingFlag(false);
            flags.gulliver$setStruggling(false);
            return;
        }
        // Holding string or a lead alone is no climb: rope-climbing is
        // reported by onClimbable itself, and only while the body presses
        // into a wall.
        boolean onLadder = entity.onClimbable();
        boolean inRain = couldBeRainedOn(entity);
        boolean inWater = entity.isInWater();

        // Rafting eligibility: in water OR sitting on the water surface
        // (which is where MixinLivingEntityRaft snaps us). Plain
        // isInWater() flips false the moment the snap lifts the bbox
        // out of water — that produces an on/off oscillation between
        // rafting and free-fall as gravity drops the player back in.
        // Accept water within ~1 block below the feet too, so the
        // flag stays sticky once the snap takes effect.
        // Also exclude onGround: a tiny standing on a placed lily-pad
        // block (or boat, or any solid platform over water) has water
        // 1 block below, but they're not rafting — they're walking on
        // a solid surface, and forcing rafting=true here would teleport
        // them down to the water-surface line beneath the platform.
        boolean closeAboveOrInWater = entity.isInWater() || isOverWaterShortRange(entity);
        boolean rafting = raftItem && isMovingFreely(entity)
                && !onLadder && !entity.isShiftKeyDown()
                && !entity.onGround()
                && closeAboveOrInWater;
        flags.gulliver$setRaftingFlag(rafting);

        boolean umbrella = umbrellaItem && !onLadder && !rafting
                && !inWater
                && inRain;
        flags.gulliver$setCouldUseUmbrella(umbrella);

        // Paper glides while its holder is tiny next to it (a normal sheet for a tiny; an addon's 1/4 sheet
        // in a 1/8 hand is no glider): gulliver.api.ItemScale, the holder's own size without an addon.
        boolean canGlide = glideItem
                && isMovingFreely(entity)
                && !onLadder && !entity.isShiftKeyDown()
                && !inWater && !inRain;
        // 1.6.4 also gates on airborne (entity.fallDistance > 0 OR not onGround);
        // we check onGround so newly-jumped tinies start gliding immediately.
        canGlide = canGlide && !entity.onGround();
        flags.gulliver$setGlidingFlag(canGlide);

        // isStruggling resets each tick; movement code may re-set it.
        flags.gulliver$setStruggling(false);
    }

    /**
     * Gliding and rafting are ways of falling and floating: they give way to
     * every other kind of flight and to anything that moves the body for it
     * (spectator, creative flight, elytra, a mount, no-clip).
     */
    public static boolean isMovingFreely(net.minecraft.world.entity.LivingEntity entity) {
        if (entity.isFallFlying() || entity.isSpectator() || entity.isPassenger() || entity.noPhysics) return false;
        return !(entity instanceof Player p && p.getAbilities().flying);
    }

    /**
     * Keeps the Hidden effect in step with hiding: an extra-tiny inside a
     * flower, sapling or flower pot is invisible to everyone else, and the
     * effect's icon is how the player knows. Server side, every tick.
     */
    public static void updateHidden(net.minecraft.server.level.ServerPlayer player) {
        boolean hiding = !player.isSpectator() && ((IResizeableEntity) player).isExtraTiny()
                && isEntityIntersectingPlant(player);
        var effect = gulliver.init.GulliverEffects.hidden();
        boolean shown = player.hasEffect(effect);
        if (hiding && !shown) {
            player.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect,
                    net.minecraft.world.effect.MobEffectInstance.INFINITE_DURATION, 0, true, false, true));
        } else if (!hiding && shown) {
            player.removeEffect(effect);
        }
    }

    /**
     * 1.6.4 isEntityIntersectingPlant: tiny inside a flower bbox or a
     * flower-pot bbox. Used for visual hide (tiny disappears in flora).
     * Visual hide itself is Phase 14 (renderer) — this helper just
     * returns the boolean.
     */
    public static boolean isEntityIntersectingPlant(net.minecraft.world.entity.Entity entity) {
        net.minecraft.world.level.Level level = entity.level();
        net.minecraft.core.BlockPos pos = entity.blockPosition();
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        if (st.is(net.minecraft.tags.BlockTags.FLOWERS)) return true;
        if (st.is(net.minecraft.tags.BlockItemTags.SAPLINGS.block())) return true;
        net.minecraft.world.level.block.Block b = st.getBlock();
        if (b instanceof net.minecraft.world.level.block.FlowerPotBlock) return true;
        return false;
    }

    /**
     * 1.6.4 breakBlocksViaGrowth: when an entity GROWS, blocks newly
     * swept by its expanding bounding box shatter if the body's new
     * mass exceeds their hardness — you burst through the ceiling as
     * you grow, Alice-style. Blocks the old box already overlapped are
     * untouched (you were coexisting with that tall grass), as are
     * fluids, block entities (growing through your own storage room
     * doesn't shred the chests), and unbreakables.
     *
     * Burst rule (1.6.4 verbatim): hardness < newSizeMultiplier, plus
     * the cobweb special-case for huge bodies. So a mild growth (1.5×)
     * pops glass, leaves, and dirt overhead; a size-4 giant bursts
     * stone and planks; obsidian stops anyone. The bigger you get,
     * the stronger the material you can grow through — and solid rock
     * simply cramps you instead (vanilla suffocation handles that
     * pressure, exactly like the original).
     *
     * Every block goes through CollateralBreaking: a player's burst can
     * be vetoed by claim mods and drops with the held tool (a growing mob
     * has no tool, so only blocks that drop bare-handed drop anything),
     * and a big growth is spread over several ticks by a per-tick budget.
     *
     * Call AFTER refreshDimensions with the bbox captured BEFORE the
     * size change. Server-side + size_griefing-gated.
     */
    private static boolean suppressGrowthBurst;

    /** Runs a resize that must not burst blocks (spawning at a configured size). */
    public static void withoutGrowthBurst(Runnable resize) {
        boolean prev = suppressGrowthBurst;
        suppressGrowthBurst = true;
        try {
            resize.run();
        } finally {
            suppressGrowthBurst = prev;
        }
    }

    public static void breakBlocksViaGrowth(net.minecraft.world.entity.LivingEntity entity,
                                             net.minecraft.world.phys.AABB oldBox) {
        net.minecraft.world.level.Level level = entity.level();
        if (level.isClientSide() || suppressGrowthBurst) return;
        if (!canSizeGrief(entity)) return;
        CollateralBreaking.growthBurst(entity, oldBox);
    }

    /**
     * 1.6.4 resizeCollision: when an entity's width changes, push it
     * outwards from any blocks it now overlaps. Returns true if a push
     * was applied.
     *
     * The original used a 0.03125 (1/32) tolerance × sizeMultiplier and
     * a per-block bbox-intersection scan to figure out which direction
     * to push. Modern translation: fudgePositionAfterSizeChange already
     * handles dimensional mismatch on the vanilla path; calling
     * level.noCollision is cheap and gives us the same "is the new bbox
     * clear" answer. We push along whichever single axis has the most
     * space available.
     */
    public static boolean resizeCollision(net.minecraft.world.entity.Entity entity,
                                           float oldWidth, float newWidth) {
        if (newWidth <= oldWidth) return false;
        net.minecraft.world.level.Level level = entity.level();
        if (level.isClientSide() && !(entity instanceof net.minecraft.world.entity.player.Player)) {
            return false;
        }
        if (level.noCollision(entity, entity.getBoundingBox())) return false;

        float offset = (newWidth - oldWidth) * 0.5F;
        // Try ±X then ±Z; pick the first that clears.
        for (double dx : new double[] { offset, -offset, 0.0D, 0.0D }) {
            for (double dz : new double[] { 0.0D, 0.0D, offset, -offset }) {
                if (dx == 0.0D && dz == 0.0D) continue;
                net.minecraft.world.phys.AABB shifted = entity.getBoundingBox().move(dx, 0.0D, dz);
                if (level.noCollision(entity, shifted)) {
                    entity.setPos(entity.getX() + dx, entity.getY(), entity.getZ() + dz);
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 1.6.4 leaveHugeFootprints: when a huge entity steps, calls
     * Block.onEntityWalking on the 4 corner blocks under its hitbox at
     * foot level, alternating left/right corners by getStepSide()'s sign
     * each stride. This is what makes farmland trample under a giant's
     * footsteps, pressure plates trigger, sound blocks play, etc.
     *
     * Modern translation: Block.stepOn replaces onEntityWalking.
     * getStepSide() (the 1.6.4 ASM-injected sign field that flipped each
     * stride) is approximated by tickCount-mod-2 alternation — close
     * enough to preserve the "diagonal corners alternating" feel.
     *
     * Only fires when the entity actually moved meaningful horizontal
     * distance this tick, to avoid trampling under a stationary giant.
     */
    public static void leaveHugeFootprints(net.minecraft.world.entity.LivingEntity stepper, double horiz) {
        net.minecraft.world.level.Level level = stepper.level();
        if (level.isClientSide()) return;
        if (horiz < 1.0E-4D) return;

        net.minecraft.world.phys.AABB box = stepper.getBoundingBox();
        int y = net.minecraft.util.Mth.floor(box.minY - 0.2D - 0.001D);
        int sx1 = net.minecraft.util.Mth.floor(box.minX + 0.001D);
        int sz1 = net.minecraft.util.Mth.floor(box.minZ + 0.001D);
        int sx2 = net.minecraft.util.Mth.floor(box.maxX - 0.001D);
        int sz2 = net.minecraft.util.Mth.floor(box.maxZ - 0.001D);

        // Alternate corner pair per stride — left/right.
        int[][] pairs = (stepper.tickCount & 1) == 0
                ? new int[][] { { sx1, sz1 }, { sx2, sz2 } }
                : new int[][] { { sx1, sz2 }, { sx2, sz1 } };

        for (int[] xz : pairs) {
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(xz[0], y, xz[1]);
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            state.getBlock().stepOn(level, pos, state, stepper);
        }
    }

    /**
     * 1.6.4 stepOnSmallerEntities. A big entity walking in the world looks
     * for small entities at its foot level and crushes them with PASSIVE
     * damage of ceil(0.5 × stepperRoot / targetRoot), at most 8.
     *
     * Original predicates:
     *   - collideableRideEntity(other) — target is collidable, not the
     *     stepper, not its passenger.
     *   - canSquish(other) — stepper much larger than target: the target
     *     is under {@code trampleSizeRatio} of the stepper's size and the
     *     stepper at least 1.5x taller.
     *   - foot-level test: target's top ≥ stepper's bottom AND target's
     *     bottom ≤ stepper's bottom + (1/16 × stepper's height). Target
     *     is genuinely under the stepper's foot. Only that slab is
     *     searched (a size-32 body is 57 blocks tall).
     * Added: the stepper's own pets, teammates and armor stands are
     * spared, at most {@link #MAX_TRAMPLED} creatures are hurt per tick,
     * a sneaking or crawling stepper treads carefully, and the
     * trampleDamage setting scales the damage.
     *
     * @param horizSqr squared horizontal distance the stepper moved this
     *                 tick (measured from its positions, since a server-side
     *                 player's delta movement is not kept up to date)
     */
    public static void stepOnSmallerEntities(net.minecraft.world.entity.LivingEntity stepper, double horizSqr) {
        net.minecraft.world.level.Level level = stepper.level();
        if (level.isClientSide()) return;
        double ratio = GulliverConfig.INSTANCE.general.trampleSizeRatio;
        if (ratio <= 0.0D) return;
        double dmgScale = GulliverConfig.INSTANCE.general.trampleDamage;
        if (dmgScale <= 0.0D) return;
        if (stepper.isSpectator() || stepper.isPassenger()) return;
        // Careful steps (#9): sneaking, or crawling (vanilla's crawl, ParCool
        // and Crawl all use the swimming pose on land), never tramples.
        if (stepper.isSteppingCarefully() || stepper.isVisuallyCrawling()) return;
        // Up to about 2.5x only sub-normal bodies can be trampled: skip the
        // entity query unless one has ticked lately (see noteBodySize).
        if (((IResizeableEntity) stepper).getSizeMultiplier() * ratio <= 1.0D
                && level.getGameTime() - smallBodySeen > 2L) return;

        // 1.6.4 canSquish gate (nn.java:1271): only crush when STEPPING.
        // The 1.6.4 mod gated this on collision-while-moving, which we
        // approximate with a horizontal-velocity threshold. Stationary
        // giant standing on a tiny no longer crushes them.
        if (horizSqr < 0.005D) return;

        net.minecraft.world.phys.AABB stepperBox = stepper.getBoundingBox();
        double sBottom = stepperBox.minY;
        double sHeight = stepperBox.maxY - stepperBox.minY;
        // The foot slab: from just below the soles to 1/16 of the body height up.
        net.minecraft.world.phys.AABB scan = new net.minecraft.world.phys.AABB(
                stepperBox.minX - 0.2D, sBottom - 0.1D, stepperBox.minZ - 0.2D,
                stepperBox.maxX + 0.2D, sBottom + sHeight * 0.0625D, stepperBox.maxZ + 0.2D);
        java.util.List<Entity> nearby = level.getEntities(stepper, scan);
        if (nearby == null || nearby.isEmpty()) return;

        float stepperMult = ((IResizeableEntity) stepper).getSizeMultiplier();
        float stepperRoot = ((IResizeableEntity) stepper).getSizeMultiplierRoot();
        // 1.6.4 nn.java:1273 canSquish height-ratio gate: stepper must
        // be at least 1.5x taller than target. Approximated here by
        // bbox-height ratio.
        float stepperHeight = stepper.getBbHeight();
        int trampled = 0;

        for (Entity target : nearby) {
            if (!(target instanceof net.minecraft.world.entity.LivingEntity living)) continue;
            if (target == stepper || target.getVehicle() == stepper) continue;
            if (isDragonEntity(target)) continue;
            // Never crush what you're carrying — a hand/shoulder passenger
            // is snapped to the carrier every tick and can intersect the
            // foot zone while the carrier walks downhill.
            if (stepper.getUUID().equals(
                    ((gulliver.access.IGulliverShoulderInternal) target).gulliver$getHoldingEntity())) {
                continue;
            }

            IResizeableEntity tsized = (IResizeableEntity) target;
            // 1.6.4 canSquish: target "quite smaller" (config ratio, 0.4 by
            // default) AND the stepper at least 1.5x taller.
            if (tsized.getSizeMultiplier() >= stepperMult * ratio) continue;
            if (stepperHeight <= target.getBbHeight() * 1.5F) continue;
            if (target.isSpectator() || target.isPassenger()) continue;
            if (stepper instanceof Player sp && target instanceof Player tp && !sp.canHarmPlayer(tp)) continue;
            if (GiantAoe.spares(stepper, target)) continue;

            net.minecraft.world.phys.AABB tBox = target.getBoundingBox();
            if (tBox.maxY < sBottom) continue;
            if (tBox.minY > sBottom + sHeight * 0.0625F) continue;

            // 1.6.4 used 2 * stepperRoot / targetRoot, which for a size-4
            // giant stepping on a size-0.125 tiny produces ceil(11.3) = 12
            // damage per hit. Combined with vanilla's 10-tick invuln window
            // that's 24 dmg/sec — instant kill on a normal-HP tiny. User
            // reported this as "crazy damage" in 4(343). Cut the multiplier
            // to 0.5 (0.25× the original): same scaling shape, but a giant
            // step is now ~3 dmg, which the tiny can flee from. The root
            // ratio reaches 32 at the ends of the 1/32..32 range, hence the cap.
            // The trampleDamage setting (#8) scales the damage and the cap.
            float dmg = (float) Math.ceil(0.5D * dmgScale * stepperRoot / tsized.getSizeMultiplierRoot());
            dmg = Math.max(1.0F, Math.min((float) (MAX_TRAMPLE_DAMAGE * dmgScale), dmg));
            living.hurt(gulliver.init.GulliverDamageTypes.passive(level, stepper), dmg);
            if (stepper instanceof net.minecraft.server.level.ServerPlayer player) {
                GulliverAdvancements.award(player, GulliverAdvancements.WATCH_YOUR_STEP);
            }
            if (++trampled >= MAX_TRAMPLED) break;
        }
    }

    private static final float MAX_TRAMPLE_DAMAGE = 8.0F;
    private static final int MAX_TRAMPLED = 24;
}
