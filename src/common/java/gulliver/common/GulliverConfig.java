package gulliver.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gulliver.Gulliver;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gulliver config — Gson POJO, single file at config/gulliver.json.
 *
 * Mirrors the 4 categories from the 1.6.4 GulliverConfigHelper exactly:
 *   [potion]      legacy resizing-potion ID slots (preserved for save-game compat reads,
 *                 even though 26.x potions aren't ID-based)
 *   [general]     dye-resizing toggle, karma-mode toggle, hard min/max clamps
 *   [spawn-size]  per-class default spawn sizes + per-entity-name overrides
 *                 (the 1.6.4 'base-size-spider', 'base-size-entity90' style — represented
 *                 as a flat overrides map keyed by lowercase entity name or 'entity{id}')
 *   [size-limit]  per-class min/max + per-entity-name min/max overrides
 *
 * All fields default to the same values the 1.6.4 mod's defaults (0.125/8.0/...);
 * spawn-size strings preserve the "1.0" / range / height-notation flexibility of
 * the original (parsed by GulliverEnvoy.getSizeFromRangeString in Phase 3(2)).
 *
 * Whatever the file says, {@link #validate()} makes it playable before it goes
 * live: every number finite and inside its range, min never above max, spawn
 * strings that parse. The size range itself is [general.minEntitySize,
 * general.maxEntitySize], which may open up to {@link #MIN_SIZE}..{@link #MAX_SIZE};
 * per-class and per-entity limits can only narrow it.
 */
public final class GulliverConfig {
    /** Smallest size the config may allow (1/32). */
    public static final float MIN_SIZE = 1.0F / 32.0F;
    /** Largest size the config may allow. */
    public static final float MAX_SIZE = 32.0F;
    private static final double DEFAULT_MIN = 0.125D;
    private static final double DEFAULT_MAX = 8.0D;
    /** Largest trample damage multiplier. */
    public static final double MAX_TRAMPLE_DAMAGE = 10.0D;
    /** Largest sound scaling strength (volume and pitch). */
    public static final double MAX_SOUND_SCALING = 10.0D;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILENAME = "gulliver.json";

    public Potion potion = new Potion();
    public General general = new General();
    public SpawnSize spawnSize = new SpawnSize();
    public SizeLimit sizeLimit = new SizeLimit();
    public Client client = new Client();
    public ItemRestrictions itemRestrictions = new ItemRestrictions();
    public StarterSize starterSize = new StarterSize();

    public static GulliverConfig INSTANCE = new GulliverConfig();

    /**
     * Bumped whenever the live config (or the limits the server announced)
     * changes. Entities cache their size limits against it, so the hot
     * getSizeMultiplier() never touches the config maps.
     */
    private static volatile int generation;
    /** How many values the last load/validation had to correct. */
    private static int lastFixes;

    public static int generation() {
        return generation;
    }

    public static synchronized void bump() {
        generation++;
    }

    public static int lastFixes() {
        return lastFixes;
    }

    /**
     * (Re)reads config/gulliver.json and makes it live. Returns null on
     * success, otherwise a short reason; then the previous settings stay in
     * force (defaults on the first load), the broken file is copied to
     * gulliver.json.broken-&lt;timestamp&gt; and the file itself is left alone.
     */
    public static String load() {
        Path file = gulliver.platform.Services.platform().configDir().resolve(FILENAME);
        if (Files.isRegularFile(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                GulliverConfig parsed = GSON.fromJson(r, GulliverConfig.class);
                if (parsed == null) parsed = new GulliverConfig();
                lastFixes = parsed.validate();
                INSTANCE = parsed;
                bump();
            } catch (IOException | RuntimeException e) {
                String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                Gulliver.LOGGER.error("Could not read {} ({}); keeping the previous settings and leaving the file as it is",
                        file, reason);
                backUp(file);
                return reason;
            }
        } else {
            lastFixes = 0;
            bump();
        }
        save();
        return null;
    }

    /** Copies an unreadable config next to itself, once per distinct content. */
    private static void backUp(Path file) {
        try {
            Path dir = file.getParent();
            try (DirectoryStream<Path> older = Files.newDirectoryStream(dir, FILENAME + ".broken-*")) {
                for (Path p : older) {
                    if (Files.mismatch(p, file) == -1L) return;
                }
            }
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
            Path backup = dir.resolve(FILENAME + ".broken-" + stamp);
            Files.copy(file, backup);
            Gulliver.LOGGER.error("The unreadable config was saved as {}", backup);
        } catch (IOException | RuntimeException e) {
            Gulliver.LOGGER.warn("Could not back up the unreadable config", e);
        }
    }

    public static void save() {
        Path dir = gulliver.platform.Services.platform().configDir();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            Gulliver.LOGGER.error("Failed to create config dir {}", dir, e);
            return;
        }
        Path file = dir.resolve(FILENAME);
        try (Writer w = Files.newBufferedWriter(file)) {
            GSON.toJson(INSTANCE, w);
        } catch (IOException | RuntimeException e) {
            Gulliver.LOGGER.error("Failed to write {}", file, e);
        }
    }

    /** Makes an edited copy (the settings screen's draft) the live config and writes it out. */
    public static void apply(GulliverConfig edited) {
        edited.validate();
        INSTANCE = edited;
        bump();
        save();
    }

    /** An independent copy, for editing without touching the live config. */
    public GulliverConfig copy() {
        GulliverConfig c = GSON.fromJson(GSON.toJson(this), GulliverConfig.class);
        c.fillDefaults();
        return c;
    }

    private void fillDefaults() {
        if (potion == null) potion = new Potion();
        if (general == null) general = new General();
        if (spawnSize == null) spawnSize = new SpawnSize();
        if (sizeLimit == null) sizeLimit = new SizeLimit();
        if (client == null) client = new Client();
        if (itemRestrictions == null) itemRestrictions = new ItemRestrictions();
        if (itemRestrictions.rules == null) itemRestrictions.rules = new ArrayList<>();
        if (starterSize == null) starterSize = new StarterSize();
        if (starterSize.choices == null) starterSize.choices = StarterSize.defaultChoices();
        if (spawnSize.overrides == null) spawnSize.overrides = new LinkedHashMap<>();
        if (sizeLimit.minOverrides == null) sizeLimit.minOverrides = new LinkedHashMap<>();
        if (sizeLimit.maxOverrides == null) sizeLimit.maxOverrides = new LinkedHashMap<>();
    }

    // ---- validation ----

    /**
     * Brings every value into a range the game can run with and logs what it
     * changed. Returns the number of corrections.
     */
    public int validate() {
        fillDefaults();
        List<String> fixes = new ArrayList<>();
        General g = general;

        // The size range everything else lives inside.
        g.minEntitySize = sizeValue(g.minEntitySize, DEFAULT_MIN, MIN_SIZE, MAX_SIZE, "general.minEntitySize", fixes);
        g.maxEntitySize = sizeValue(g.maxEntitySize, DEFAULT_MAX, MIN_SIZE, MAX_SIZE, "general.maxEntitySize", fixes);
        if (g.maxEntitySize < g.minEntitySize) {
            fixes.add("general.maxEntitySize " + g.maxEntitySize + " is below minEntitySize; raised to " + g.minEntitySize);
            g.maxEntitySize = g.minEntitySize;
        }
        // The general range is only the outer clamp: a class or entity limit
        // beyond it widens it (with the base-size range), so allowing 1/32
        // players is one change, not two.
        double wantLo = g.minEntitySize;
        double wantHi = g.maxEntitySize;
        for (double v : explicitLimits()) {
            if (Double.isNaN(v) || v <= 0.0D || v < MIN_SIZE || v > MAX_SIZE) continue;
            wantLo = Math.min(wantLo, v);
            wantHi = Math.max(wantHi, v);
        }
        if (wantLo < g.minEntitySize) {
            if (g.minEntityBaseSize <= g.minEntitySize) g.minEntityBaseSize = wantLo;
            g.minEntitySize = wantLo;
        }
        if (wantHi > g.maxEntitySize) {
            if (g.maxEntityBaseSize >= g.maxEntitySize) g.maxEntityBaseSize = wantHi;
            g.maxEntitySize = wantHi;
        }
        double lo = g.minEntitySize;
        double hi = g.maxEntitySize;
        g.minEntityBaseSize = sizeValue(g.minEntityBaseSize, lo, lo, hi, "general.minEntityBaseSize", fixes);
        g.maxEntityBaseSize = sizeValue(g.maxEntityBaseSize, hi, lo, hi, "general.maxEntityBaseSize", fixes);
        if (g.maxEntityBaseSize < g.minEntityBaseSize) {
            fixes.add("general.maxEntityBaseSize " + g.maxEntityBaseSize + " is below minEntityBaseSize; raised to " + g.minEntityBaseSize);
            g.maxEntityBaseSize = g.minEntityBaseSize;
        }
        g.grappleMaxSize = sizeValue(g.grappleMaxSize, 0.3D, MIN_SIZE, MAX_SIZE, "general.grappleMaxSize", fixes);
        g.trampleSizeRatio = ratioValue(g.trampleSizeRatio, 0.4D, "general.trampleSizeRatio", fixes);
        g.trampleDamage = sizeValue(g.trampleDamage, 1.0D, 0.0D, MAX_TRAMPLE_DAMAGE, "general.trampleDamage", fixes);
        g.breathGustMinSize = sizeValue(g.breathGustMinSize, GiantBossBars.MIN_SIZE, 0.0D, MAX_SIZE, "general.breathGustMinSize", fixes);
        g.prickProofSize = sizeValue(g.prickProofSize, GiantBossBars.MIN_SIZE, 0.0D, MAX_SIZE, "general.prickProofSize", fixes);
        g.soundVolumeScaling = sizeValue(g.soundVolumeScaling, 1.0D, 0.0D, MAX_SOUND_SCALING, "general.soundVolumeScaling", fixes);

        SizeLimit l = sizeLimit;
        l.minPlayerSize = limitValue(l.minPlayerSize, lo, hi, "sizeLimit.minPlayerSize", fixes);
        l.maxPlayerSize = limitValue(l.maxPlayerSize, lo, hi, "sizeLimit.maxPlayerSize", fixes);
        l.minAnimalSize = limitValue(l.minAnimalSize, lo, hi, "sizeLimit.minAnimalSize", fixes);
        l.maxAnimalSize = limitValue(l.maxAnimalSize, lo, hi, "sizeLimit.maxAnimalSize", fixes);
        l.minMonsterSize = limitValue(l.minMonsterSize, lo, hi, "sizeLimit.minMonsterSize", fixes);
        l.maxMonsterSize = limitValue(l.maxMonsterSize, lo, hi, "sizeLimit.maxMonsterSize", fixes);
        l.minNpcSize = limitValue(l.minNpcSize, lo, hi, "sizeLimit.minNpcSize", fixes);
        l.maxNpcSize = limitValue(l.maxNpcSize, lo, hi, "sizeLimit.maxNpcSize", fixes);
        l.maxPlayerSize = notBelow(l.maxPlayerSize, l.minPlayerSize, "sizeLimit.maxPlayerSize", fixes);
        l.maxAnimalSize = notBelow(l.maxAnimalSize, l.minAnimalSize, "sizeLimit.maxAnimalSize", fixes);
        l.maxMonsterSize = notBelow(l.maxMonsterSize, l.minMonsterSize, "sizeLimit.maxMonsterSize", fixes);
        l.maxNpcSize = notBelow(l.maxNpcSize, l.minNpcSize, "sizeLimit.maxNpcSize", fixes);
        l.minOverrides = limitMap(l.minOverrides, lo, hi, "sizeLimit.minOverrides", fixes);
        l.maxOverrides = limitMap(l.maxOverrides, lo, hi, "sizeLimit.maxOverrides", fixes);
        for (Map.Entry<String, Double> e : l.maxOverrides.entrySet()) {
            Double min = l.minOverrides.get(e.getKey());
            if (min != null && min > e.getValue() && e.getValue() != 0.0D) {
                fixes.add("sizeLimit.maxOverrides." + e.getKey() + " is below its minimum; raised to " + min);
                e.setValue(min);
            }
        }

        SpawnSize s = spawnSize;
        s.basePlayerSize = spawnString(s.basePlayerSize, true, "spawnSize.basePlayerSize", fixes);
        s.baseAnimalSize = spawnString(s.baseAnimalSize, false, "spawnSize.baseAnimalSize", fixes);
        s.baseMonsterSize = spawnString(s.baseMonsterSize, false, "spawnSize.baseMonsterSize", fixes);
        s.baseNpcSize = spawnString(s.baseNpcSize, false, "spawnSize.baseNpcSize", fixes);
        Map<String, String> overrides = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : s.overrides.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) continue;
            String key = normalizeKey(e.getKey());
            overrides.put(key, spawnString(e.getValue(), false, "spawnSize.overrides." + key, fixes));
        }
        s.overrides = overrides;

        Client c = client;
        if (c.heldItemScaling == null || !(c.heldItemScaling.equalsIgnoreCase("classic")
                || c.heldItemScaling.equalsIgnoreCase("proportional"))) {
            fixes.add("client.heldItemScaling must be classic or proportional; using classic");
            c.heldItemScaling = "classic";
        }
        c.screenShake = ratioValue(c.screenShake, 1.0D, "client.screenShake", fixes);
        c.soundPitchScaling = sizeValue(c.soundPitchScaling, 1.0D, 0.0D, MAX_SOUND_SCALING, "client.soundPitchScaling", fixes);
        c.cinematicMinSize = sizeValue(c.cinematicMinSize, 0.75D, 0.0D, MAX_SIZE, "client.cinematicMinSize", fixes);
        c.cinematicMaxSize = sizeValue(c.cinematicMaxSize, 1.5D, c.cinematicMinSize, MAX_SIZE, "client.cinematicMaxSize", fixes);

        validateItemRestrictions(fixes);
        validateStarterSize(fixes);

        for (String fix : fixes) Gulliver.LOGGER.warn("gulliver.json: {}", fix);
        return fixes.size();
    }

    private void validateItemRestrictions(List<String> fixes) {
        ItemRestrictions r = itemRestrictions;
        String penalty = penaltyName(r.penalty);
        if (penalty == null) {
            fixes.add("itemRestrictions.penalty must be drop, break or deny; using drop");
            penalty = ItemRestrictions.DROP;
        }
        r.penalty = penalty;
        List<ItemRule> rules = new ArrayList<>();
        int i = 0;
        for (ItemRule rule : r.rules) {
            String name = "itemRestrictions.rules[" + i++ + "]";
            if (rule == null) continue;
            if (rule.items == null) rule.items = new ArrayList<>();
            rule.items.removeIf(id -> id == null || id.isBlank());
            String mode = rule.mode == null ? "" : rule.mode.trim().toLowerCase(Locale.ROOT);
            switch (mode) {
                case "deny", "blacklist", "block" -> mode = ItemRule.DENY;
                case "allow", "whitelist", "only" -> mode = ItemRule.ALLOW;
                default -> {
                    fixes.add(name + ".mode must be deny or allow; using deny");
                    mode = ItemRule.DENY;
                }
            }
            rule.mode = mode;
            if (rule.penalty != null && !rule.penalty.isBlank()) {
                String own = penaltyName(rule.penalty);
                if (own == null) fixes.add(name + ".penalty must be drop, break or deny; using the general one");
                rule.penalty = own;
            } else {
                rule.penalty = null;
            }
            rule.minSize = boundValue(rule.minSize, name + ".minSize", fixes);
            rule.maxSize = boundValue(rule.maxSize, name + ".maxSize", fixes);
            if (rule.maxSize > 0.0D && rule.minSize > rule.maxSize) {
                fixes.add(name + ".maxSize " + rule.maxSize + " is below minSize; swapped");
                double t = rule.minSize;
                rule.minSize = rule.maxSize;
                rule.maxSize = t;
            }
            rules.add(rule);
        }
        r.rules = rules;
    }

    /**
     * Starter sizes (#32): every choice a positive size inside the player
     * range (clamped into it), named, at most {@link StarterSize#MAX_CHOICES}
     * of them, no two the same size; the custom range inside the player
     * range too. An empty list with custom sizes off turns the choice off.
     */
    private void validateStarterSize(List<String> fixes) {
        StarterSize st = starterSize;
        double lo = playerMin();
        double hi = playerMax();
        List<StarterChoice> choices = new ArrayList<>();
        int i = 0;
        for (StarterChoice c : st.choices) {
            String name = "starterSize.choices[" + i++ + "]";
            if (c == null) continue;
            if (Double.isNaN(c.size) || Double.isInfinite(c.size) || c.size <= 0.0D) {
                fixes.add(name + ".size " + c.size + " is not a size; dropped");
                continue;
            }
            double fixed = Math.max(lo, Math.min(hi, c.size));
            if (fixed != c.size) {
                fixes.add(name + ".size " + c.size + " is outside the player size range; using " + fixed);
                c.size = fixed;
            }
            boolean duplicate = false;
            for (StarterChoice other : choices) duplicate |= Math.abs(other.size - c.size) < 1.0E-4D;
            if (duplicate) {
                fixes.add(name + " has the same size as an earlier choice; dropped");
                continue;
            }
            if (c.name != null) c.name = c.name.trim();
            if (choices.size() >= StarterSize.MAX_CHOICES) {
                fixes.add(name + ": at most " + StarterSize.MAX_CHOICES + " choices; dropped");
                continue;
            }
            choices.add(c);
        }
        st.choices = choices;
        // 0 follows the player limits (and keeps following them when they change).
        if (st.customMin != 0.0D) st.customMin = sizeValue(st.customMin, lo, lo, hi, "starterSize.customMin", fixes);
        if (st.customMax != 0.0D) st.customMax = sizeValue(st.customMax, hi, lo, hi, "starterSize.customMax", fixes);
        if (st.customMax != 0.0D && st.customMax < customMin()) {
            fixes.add("starterSize.customMax " + st.customMax + " is below customMin; raised to " + customMin());
            st.customMax = customMin();
        }
    }

    /** The smallest custom starter size: starterSize.customMin, or the player minimum when 0. */
    public double customMin() {
        return starterSize.customMin > 0.0D ? starterSize.customMin : playerMin();
    }

    /** The largest custom starter size. */
    public double customMax() {
        return starterSize.customMax > 0.0D ? Math.max(starterSize.customMax, customMin()) : playerMax();
    }

    /** Smallest size a player may have: the player class limit, else the general range. */
    public double playerMin() {
        double base = Math.max(general.minEntitySize, general.minEntityBaseSize);
        return sizeLimit.minPlayerSize > 0.0D ? Math.max(base, sizeLimit.minPlayerSize) : base;
    }

    /** Largest size a player may have. */
    public double playerMax() {
        double base = Math.min(general.maxEntitySize, general.maxEntityBaseSize);
        return sizeLimit.maxPlayerSize > 0.0D ? Math.min(base, sizeLimit.maxPlayerSize) : base;
    }

    /** "drop", "break" or "deny" (and their synonyms), normalised; null when it is none of them. */
    private static String penaltyName(String raw) {
        String p = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (p) {
            case "drop", "classic" -> ItemRestrictions.DROP;
            case "break", "destroy", "modern" -> ItemRestrictions.BREAK;
            case "deny", "block", "refuse" -> ItemRestrictions.DENY;
            default -> null;
        };
    }

    /** A rule's size bound: 0 (none) or a positive size. */
    private static double boundValue(double v, String name, List<String> fixes) {
        if (Double.isNaN(v) || Double.isInfinite(v) || v < 0.0D) {
            fixes.add(name + " " + v + " is not a size; using 0 (no bound)");
            return 0.0D;
        }
        return v;
    }

    /** Every per-class and per-entity limit that is set (0 = follows the general range). */
    private java.util.List<Double> explicitLimits() {
        SizeLimit l = sizeLimit;
        java.util.List<Double> out = new ArrayList<>(java.util.List.of(
                l.minPlayerSize, l.maxPlayerSize, l.minAnimalSize, l.maxAnimalSize,
                l.minMonsterSize, l.maxMonsterSize, l.minNpcSize, l.maxNpcSize));
        if (l.minOverrides != null) for (Double v : l.minOverrides.values()) if (v != null) out.add(v);
        if (l.maxOverrides != null) for (Double v : l.maxOverrides.values()) if (v != null) out.add(v);
        return out;
    }

    /** A size: finite, inside [lo, hi]; the default when it is not a number. */
    private static double sizeValue(double v, double def, double lo, double hi, String name, List<String> fixes) {
        double fixed = v;
        if (Double.isNaN(v) || Double.isInfinite(v)) fixed = def;
        fixed = Math.max(lo, Math.min(hi, fixed));
        if (fixed != v) fixes.add(name + " " + v + " is out of range; using " + fixed);
        return fixed;
    }

    private static double ratioValue(double v, double def, String name, List<String> fixes) {
        double fixed = Double.isNaN(v) || Double.isInfinite(v) ? def : Math.max(0.0D, Math.min(1.0D, v));
        if (fixed != v) fixes.add(name + " " + v + " is out of range; using " + fixed);
        return fixed;
    }

    /** A per-class limit: 0 means "use the general one", anything else must sit inside the general range. */
    private static double limitValue(double v, double lo, double hi, String name, List<String> fixes) {
        if (v == 0.0D) return 0.0D;
        if (Double.isNaN(v) || Double.isInfinite(v) || v < 0.0D) {
            fixes.add(name + " " + v + " is not a size; using the general limit");
            return 0.0D;
        }
        double fixed = Math.max(lo, Math.min(hi, v));
        if (fixed != v) fixes.add(name + " " + v + " is outside the general range; using " + fixed);
        return fixed;
    }

    private static double notBelow(double max, double min, String name, List<String> fixes) {
        if (max != 0.0D && min != 0.0D && max < min) {
            fixes.add(name + " " + max + " is below its minimum; raised to " + min);
            return min;
        }
        return max;
    }

    private static Map<String, Double> limitMap(Map<String, Double> in, double lo, double hi, String name, List<String> fixes) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : in.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) continue;
            String key = normalizeKey(e.getKey());
            out.put(key, limitValue(e.getValue(), lo, hi, name + "." + key, fixes));
        }
        return out;
    }

    /** Spawn-size strings that don't parse fall back to 1.0 (never an exception on an entity tick). */
    private static String spawnString(String v, boolean allowHeights, String name, List<String> fixes) {
        if (GulliverEnvoy.isValidSizeString(v, allowHeights)) return v.trim();
        fixes.add(name + " \"" + v + "\" is not a size, range or list; using 1.0");
        return "1.0";
    }

    /** Override keys: lowercase, trimmed; "zombie" or "othermod:zombie". */
    private static String normalizeKey(String key) {
        return key.trim().toLowerCase(Locale.ROOT);
    }

    // ---- sections ----

    public static final class Potion {
        public int tinyId = 26;
        public int hugeId = 27;
    }

    public static final class General {
        public boolean enableDyeResizing = true;
        public boolean enableKarmaMode = false;
        /**
         * The size range every creature lives inside (1/32 to 32 at most);
         * per-class and per-entity limits can only narrow it.
         */
        public double minEntitySize = 0.125D;
        public double maxEntitySize = 8.0D;
        /**
         * The range the base size (what the commands and keys set) may take;
         * potions multiply on top, up to the limits above. Keep these in step
         * with minEntitySize / maxEntitySize when widening the range.
         */
        public double minEntityBaseSize = 0.125D;
        public double maxEntityBaseSize = 8.0D;
        /** Tiny anglers' bobbers grab onto blocks; reeling in pulls you up (1.6.4). */
        public boolean fishingRodGrapple = true;
        /** Largest size whose fishing rod works as a grappling hook (tiny = below 0.3). */
        public double grappleMaxSize = 0.3D;
        /**
         * Anything walking over a creature smaller than this fraction of its
         * own size tramples it (1.6.4 "quite smaller"). 0 disables trampling.
         */
        public double trampleSizeRatio = 0.4D;
        /**
         * Multiplies trample damage and its cap: 0 turns the damage off,
         * 10 lets a giant's step flatten whatever it crushes.
         */
        public double trampleDamage = 1.0D;
        /** Holding the breath key blows smaller creatures and projectiles away; costs air. */
        public boolean breathGust = true;
        /** How big a player must be to blow a breath gust: by default the size giant boss bars start at; 0 lets anyone. */
        public double breathGustMinSize = GiantBossBars.MIN_SIZE;
        /**
         * From this size up cactus and sweet berry bushes can't hurt a body
         * (#41; fire, lava and magma still do). By default the size giant
         * boss bars start at; 0 turns it off.
         */
        public double prickProofSize = GiantBossBars.MIN_SIZE;
        /**
         * Small bodies take fall damage from short falls as in the original
         * 1.6.4 mod (#25): a tiny is hurt from little more than a block.
         */
        public boolean classicSmallFalls = false;
        /** Giants (size 2+) eat creatures a quarter of their size: players by hand, hostile mobs in a fight. */
        public boolean giantAppetite = true;
        /** Mob loot grows with the mob's size (a giant cow drops more beef). */
        public boolean lootScaling = true;
        /** Mobs at size 4 and above show a boss bar to nearby players. */
        public boolean giantBossBars = false;
        /** Tinies can ride small animals (chickens, cats, wolves, foxes, rabbits). */
        public boolean tinyMounts = true;
        /**
         * How strongly a creature's size changes how loud it is (and so how
         * far it is heard): 0 turns it off, 1 is the normal curve, up to 10
         * exaggerates it. Decided by the server, which sends sounds out.
         */
        public double soundVolumeScaling = 1.0D;
        /**
         * Creatures much smaller than you can't push you around: below a
         * quarter of your size you are a wall to them (Entity.push).
         */
        public boolean sizePushing = true;
        /** A creeper's explosion grows and shrinks with the creeper. */
        public boolean creeperExplosionScaling = true;
        /**
         * Buttons, levers, pressure plates and signs are solid for tinies,
         * and a pressure plate springing back up throws them into the air.
         */
        public boolean smallBlockCollision = true;
    }

    /** Client-only look and feel; ignored by dedicated servers. */
    public static final class Client {
        /**
         * How held items scale with your body:
         *  "classic"      - items grow/shrink by the square root of your size
         *                   (the 1.6.4 look: a tiny's sword looks big)
         *  "proportional" - items scale exactly with your body, so they stay
         *                   in proportion (matches tools worn on your back)
         */
        public String heldItemScaling = "classic";
        /** Screen shake strength, 0 (off) to 1 (full). Also scaled by vanilla's Damage Tilt option. */
        public double screenShake = 1.0D;
        /** Animate size changes on screen (the hitbox still changes at once). */
        public boolean smoothResize = true;
        /** Show your new size on the action bar when it changes. */
        public boolean sizeReadout = true;
        /**
         * How strongly sounds are re-pitched by the size gap between their
         * source and you: 0 turns it off, 1 is the normal curve, up to 10
         * exaggerates it.
         */
        public double soundPitchScaling = 1.0D;
        /** Particles a creature gives off are drawn at its size (dust, bubbles, hearts, explosions...). */
        public boolean particleScaling = true;
        /**
         * Whether a tiny sprinting jumps a full block (the classic jump) or
         * as high as a walking tiny. Toggled with its key (default J).
         */
        public boolean sprintFullJump = true;
        /**
         * Cinematic Interactions (#33) stages its workstation scenes for a
         * normal-size body; outside this size range stations open their
         * normal window instead. Set both to 0 and 32 to always allow scenes.
         */
        public double cinematicMinSize = 0.75D;
        public double cinematicMaxSize = 1.5D;

        public boolean proportionalHeldItems() {
            return "proportional".equalsIgnoreCase(heldItemScaling);
        }
    }

    /**
     * Items players may not use at some sizes (#30). Empty by default: write
     * rules to use it, e.g. guns only at normal size:
     *   {"items": ["tacz:*"], "mode": "allow", "minSize": 0.75, "maxSize": 1.5}
     */
    public static final class ItemRestrictions {
        public static final String DROP = "drop";
        public static final String BREAK = "break";
        public static final String DENY = "deny";

        public boolean enabled = true;
        /**
         * What happens to a restricted item: "drop" (classic, falls out of
         * your hands), "break" (modern, shatters like a worn-out tool) or
         * "deny" (stays, but can't be used; worn armor goes back into the
         * inventory).
         */
        public String penalty = DROP;
        /** Caught while held in either hand. */
        public boolean checkHeld = true;
        /** Caught while worn in an armor slot. */
        public boolean checkWorn = true;
        /** Caught when used: right-clicked, swung at a creature or used to mine. */
        public boolean checkUsed = true;
        /** "This item is restricted at your size" on the action bar. */
        public boolean showMessage = true;
        /** Creative and spectator players are never restricted. */
        public boolean exemptCreative = true;
        public List<ItemRule> rules = new ArrayList<>();

        public String penalty() {
            return penalty == null ? DROP : penalty;
        }
    }

    public static final class ItemRule {
        public static final String DENY = "deny";
        public static final String ALLOW = "allow";

        /**
         * Item ids ("minecraft:diamond_sword"), a whole mod ("tacz:*"),
         * patterns ("*_sword") or item tags ("#minecraft:swords").
         */
        public List<String> items = new ArrayList<>();
        /**
         * "deny": restricted while your size is inside [minSize, maxSize].
         * "allow": restricted while it is outside (usable only inside).
         */
        public String mode = DENY;
        /** 0 = no lower bound. */
        public double minSize = 0.0D;
        /** 0 = no upper bound. */
        public double maxSize = 0.0D;
        /** This rule's own penalty ("drop", "break" or "deny"); unset uses itemRestrictions.penalty. */
        public String penalty;
    }

    /**
     * Starter sizes (#32): the first time a player joins a world, a screen
     * lets them pick the size they start at, once. No operator or cheats
     * needed. Turn it off with {@code enabled}; operators can let a player
     * pick again with {@code /gulliver starter reset <players>}.
     */
    public static final class StarterSize {
        public static final int MAX_CHOICES = 6;

        /** Ask every player who hasn't picked yet, on joining (also existing worlds and players). */
        public boolean enabled = true;
        /**
         * The sizes on offer. A name of tiny, small, normal, big or giant is
         * translated; anything else is shown as written, and a missing name
         * is made from the size.
         */
        public List<StarterChoice> choices = defaultChoices();
        /** Also offer a slider for any size between customMin and customMax. */
        public boolean allowCustom = false;
        /** Custom slider bounds; 0 follows the player size limits. */
        public double customMin = 0.0D;
        public double customMax = 0.0D;
        /**
         * Players may close the screen and decide later (it opens again on
         * their next join, or with /gulliver starter). Off: they have to pick.
         */
        public boolean allowLater = true;
        /**
         * Players who picked may pick again whenever they like, with
         * /gulliver starter, where the game rule gulliver:starter_repick
         * (default on) allows it in that world. Off: one pick per player
         * (operators can still reset it).
         */
        public boolean allowRepick = false;

        public static List<StarterChoice> defaultChoices() {
            List<StarterChoice> list = new ArrayList<>();
            list.add(new StarterChoice("tiny", 0.125D));
            list.add(new StarterChoice("normal", 1.0D));
            list.add(new StarterChoice("giant", 8.0D));
            return list;
        }
    }

    public static final class StarterChoice {
        public String name;
        public double size = 1.0D;

        public StarterChoice() {}

        public StarterChoice(String name, double size) {
            this.name = name;
            this.size = size;
        }
    }

    public static final class SpawnSize {
        public String basePlayerSize = "1.0";
        public String baseAnimalSize = "1.0";
        public String baseMonsterSize = "1.0";
        public String baseNpcSize = "1.0";
        /** Keyed by entity id ("minecraft:zombie", "othermod:zombie"); a plain path ("zombie") still works. */
        public Map<String, String> overrides = new LinkedHashMap<>();
    }

    public static final class SizeLimit {
        /** 0 in any of these means "use general.minEntitySize / maxEntitySize". */
        public double minPlayerSize = 0.125D;
        public double maxPlayerSize = 8.0D;
        public double minAnimalSize = 0.125D;
        public double maxAnimalSize = 8.0D;
        public double minMonsterSize = 0.125D;
        public double maxMonsterSize = 8.0D;
        public double minNpcSize = 0.125D;
        public double maxNpcSize = 8.0D;
        /** Keyed by entity id ("minecraft:zombie", "othermod:zombie"); a plain path ("zombie") still works. */
        public Map<String, Double> minOverrides = new LinkedHashMap<>();
        public Map<String, Double> maxOverrides = new LinkedHashMap<>();
    }
}
