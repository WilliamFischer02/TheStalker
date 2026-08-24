package co.goob.thestalker.core;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.io.Reader;
import java.util.List;

/** Data-driven tier stats, loaded from tiers.json (config-dir override wins). */
public final class TierTable {

    public static final class TierSpec {
        public String name = "The Stalker";
        public double hp = 30;
        public double speed = 0.27;
        public double damage = 4;
        @SerializedName("ping_seconds") public int pingSeconds = 45;
        @SerializedName("respawn_cooldown_min") public int respawnCooldownMin = 20;
        @SerializedName("break_budget") public int breakBudget = 0;
        @SerializedName("perk_slots") public int perkSlots = 0;
    }

    private static final class Wrapper { List<TierSpec> tiers; }

    private final List<TierSpec> tiers;

    private TierTable(List<TierSpec> tiers) { this.tiers = tiers; }

    public static TierTable load(Reader json) {
        Wrapper w = new Gson().fromJson(json, Wrapper.class);
        if (w == null || w.tiers == null || w.tiers.isEmpty())
            throw new IllegalStateException("tiers.json missing or empty");
        return new TierTable(w.tiers);
    }

    /** 1-based tier -> spec, clamped to the table. */
    public TierSpec spec(int tier) {
        int i = Math.max(0, Math.min(tiers.size() - 1, tier - 1));
        return tiers.get(i);
    }

    public int maxTier() { return tiers.size(); }
}
