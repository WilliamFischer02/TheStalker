package co.goob.thestalker.mc.config;

// ============================================================================
// Owns the player's settings and layers them onto freshly-reloaded base data.
//
// Design: rules.json / tiers.json are NEVER written to -- they stay the authored
// base. Every apply reloads them from disk and re-derives the live values, so
// multipliers can't compound across repeated applies.
// ============================================================================

import co.goob.thestalker.core.Rules;
import co.goob.thestalker.core.TierTable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class SettingsManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private SettingsManager() {}

    private static Path file;
    private static List<Preset> presets = List.of();
    private static StalkerSettings current = new StalkerSettings();
    private static Supplier<Rules> baseRules = Rules::new;
    private static Supplier<TierTable> baseTiers;
    private static Consumer<Applied> sink = a -> {};

    /** The derived, ready-to-use config produced by an apply. */
    public record Applied(Rules rules, TierTable tiers, int startingTier,
                         int maxFallBlocks, boolean breakDoors, int retreatPercent,
                         boolean enabled) {}

    public static void init(Path settingsFile, List<Preset> loadedPresets,
                            Supplier<Rules> rulesLoader, Supplier<TierTable> tiersLoader,
                            Consumer<Applied> applySink) {
        file = settingsFile;
        presets = loadedPresets;
        baseRules = rulesLoader;
        baseTiers = tiersLoader;
        sink = applySink;
        current = read();
    }

    public static List<Preset> presets() { return presets; }
    public static StalkerSettings current() { return current; }

    public static Preset presetById(String id) {
        for (Preset p : presets) if (p.id.equals(id)) return p;
        return null;
    }

    /** Replace the live settings, auto-labelling CUSTOM when no preset matches. */
    public static void set(StalkerSettings s) {
        s.clampSpawnDistances();
        String label = StalkerSettings.CUSTOM;
        for (Preset p : presets) {
            if (p.settings.sameKnobsAs(s)) { label = p.id; break; }
        }
        s.preset = label;
        current = s;
    }

    /** Adopt a named preset's challenge knobs, keeping the player's appearance. */
    public static boolean selectPreset(String id) {
        Preset p = presetById(id);
        if (p == null) return false;
        StalkerSettings next = p.settings.copy();
        next.enabled = current.enabled;     // master switch is not a preset choice
        next.skin = current.skin;           // cosmetic settings survive preset changes
        next.slimArms = current.slimArms;
        next.preset = p.id;
        current = next;
        return true;
    }

    /** Reload base JSON, layer the settings on, hand the result to the controller. */
    public static void apply() {
        Rules r = baseRules.get();
        TierTable t = baseTiers.get();
        StalkerSettings s = current;
        if (r == null || t == null) return;

        r.firstSpawnDay = s.firstSpawnDay;
        r.sneakHideRadius = s.sneakHideRadius;
        r.graceAfterRespawnSeconds = s.graceSeconds;
        r.spawnMinDistance = s.spawnMinDistance;
        r.spawnMaxDistance = s.spawnMaxDistance;
        r.stealCount = s.theftEnabled ? s.stealCount : 0;
        r.apexDefeatEnds = s.apexEndsChallenge;

        for (int tier = 1; tier <= t.maxTier(); tier++) {
            TierTable.TierSpec spec = t.spec(tier);
            spec.hp = Math.max(1.0, spec.hp * s.healthPercent / 100.0);
            spec.damage = Math.max(0.5, spec.damage * s.damagePercent / 100.0);
            spec.speed = Math.max(0.05, spec.speed * s.speedPercent / 100.0);
            spec.pingSeconds = Math.max(1, spec.pingSeconds * s.pingPercent / 100);
            if (!s.blockBreakingEnabled) spec.breakBudget = 0;
        }

        sink.accept(new Applied(r, t, s.startingTier,
                s.maxFallBlocks, s.breakDoors, s.retreatPercent, s.enabled));
    }

    // ---- persistence (config/thestalker/settings.json) ----

    private static StalkerSettings read() {
        try {
            if (file != null && Files.exists(file)) {
                StalkerSettings s = GSON.fromJson(Files.readString(file), StalkerSettings.class);
                if (s != null) { s.clampSpawnDistances(); return s; }
            }
        } catch (Exception e) {
            System.err.println("[thestalker] settings load failed, using defaults: " + e);
        }
        return new StalkerSettings();
    }

    public static void save() {
        try {
            if (file == null) return;
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(current));
        } catch (Exception e) {
            System.err.println("[thestalker] settings save failed: " + e);
        }
    }
}
