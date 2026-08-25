package co.goob.thestalker.mc.config;

// ============================================================================
// The knob model behind the settings screen. Pure data (Gson) -- it holds the
// player's ADJUSTMENTS, never the base balance numbers. rules.json/tiers.json
// stay the authored base; these values are layered on top at apply time.
// ============================================================================

import com.google.gson.annotations.SerializedName;

public final class StalkerSettings {

    /**
     * Master switch. When false the mod is completely inert: nothing spawns,
     * any live Stalker is removed, the HUD hides and no theft can occur.
     * Deliberately excluded from preset matching -- turning the mod off is
     * not a difficulty choice.
     */
    @SerializedName("enabled") public boolean enabled = true;

    /** Preset id from presets.json, or CUSTOM once a knob is hand-tweaked. */
    @SerializedName("preset") public String preset = "CLASSIC";

    // ---- difficulty multipliers (percent of the tier table's value) ----
    @SerializedName("health_percent") public int healthPercent = 100;
    @SerializedName("damage_percent") public int damagePercent = 100;
    @SerializedName("speed_percent") public int speedPercent = 100;
    /** LOWER = shorter interval between position pings = harder. */
    @SerializedName("ping_percent") public int pingPercent = 100;

    // ---- pacing / fairness ----
    @SerializedName("first_spawn_day") public int firstSpawnDay = 3;
    @SerializedName("starting_tier") public int startingTier = 1;
    @SerializedName("sneak_hide_radius") public int sneakHideRadius = 20;
    @SerializedName("grace_seconds") public int graceSeconds = 10;
    @SerializedName("spawn_min_distance") public int spawnMinDistance = 60;
    @SerializedName("spawn_max_distance") public int spawnMaxDistance = 110;

    // ---- rules ----
    @SerializedName("steal_count") public int stealCount = 2;
    @SerializedName("theft_enabled") public boolean theftEnabled = true;
    @SerializedName("block_breaking_enabled") public boolean blockBreakingEnabled = true;
    @SerializedName("apex_ends_challenge") public boolean apexEndsChallenge = true;
    /** How far the pathfinder will drop to reach you. Higher = more reckless. */
    @SerializedName("max_fall_blocks") public int maxFallBlocks = 6;
    @SerializedName("break_doors") public boolean breakDoors = true;
    /** Health %% at which it breaks off and flees. 0 disables retreating. */
    @SerializedName("retreat_health_percent") public int retreatPercent = 25;

    // ---- appearance (cosmetic; intentionally excluded from preset matching
    //      so changing a skin never flips your preset to CUSTOM) ----
    @SerializedName("skin") public String skin = "(default)";
    @SerializedName("slim_arms") public boolean slimArms = false;

    public static final String CUSTOM = "CUSTOM";

    public StalkerSettings copy() {
        StalkerSettings s = new StalkerSettings();
        s.enabled = enabled;
        s.preset = preset;
        s.healthPercent = healthPercent; s.damagePercent = damagePercent;
        s.speedPercent = speedPercent;   s.pingPercent = pingPercent;
        s.firstSpawnDay = firstSpawnDay; s.startingTier = startingTier;
        s.sneakHideRadius = sneakHideRadius; s.graceSeconds = graceSeconds;
        s.spawnMinDistance = spawnMinDistance; s.spawnMaxDistance = spawnMaxDistance;
        s.stealCount = stealCount; s.theftEnabled = theftEnabled;
        s.blockBreakingEnabled = blockBreakingEnabled; s.apexEndsChallenge = apexEndsChallenge;
        s.maxFallBlocks = maxFallBlocks; s.breakDoors = breakDoors;
        s.retreatPercent = retreatPercent;
        s.skin = skin; s.slimArms = slimArms;
        return s;
    }

    /** Field-wise equality, ignoring the preset label itself. */
    public boolean sameKnobsAs(StalkerSettings o) {
        return o != null
                && healthPercent == o.healthPercent && damagePercent == o.damagePercent
                && speedPercent == o.speedPercent && pingPercent == o.pingPercent
                && firstSpawnDay == o.firstSpawnDay && startingTier == o.startingTier
                && sneakHideRadius == o.sneakHideRadius && graceSeconds == o.graceSeconds
                && spawnMinDistance == o.spawnMinDistance && spawnMaxDistance == o.spawnMaxDistance
                && stealCount == o.stealCount && theftEnabled == o.theftEnabled
                && blockBreakingEnabled == o.blockBreakingEnabled
                && apexEndsChallenge == o.apexEndsChallenge
                && maxFallBlocks == o.maxFallBlocks && breakDoors == o.breakDoors
                && retreatPercent == o.retreatPercent;
    }

    /** Keeps min < max so the spawner's nextInt() range can never go negative. */
    public void clampSpawnDistances() {
        if (spawnMaxDistance <= spawnMinDistance) spawnMaxDistance = spawnMinDistance + 10;
    }
}
