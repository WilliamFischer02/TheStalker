package co.goob.thestalker.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything about The Stalker that must survive relogs. Persisted per-world
 * as JSON by Persistence (world dir, not global config — each world gets its
 * own hunter). Pure data; no Minecraft types.
 */
public final class StalkerState {
    public int tier = 1;
    public boolean defeated = false;              // apex killed -> challenge won
    public Set<Perk> perks = new LinkedHashSet<>();
    public AdaptationLedger ledger = new AdaptationLedger();

    /** Item ids stolen from the player on kills; dropped when The Stalker dies. */
    public List<String> stolenItems = new ArrayList<>();

    /** "chunkX,chunkZ" -> visit weight. Tracks where the player spends time. */
    public Map<String, Integer> habitChunks = new HashMap<>();

    /** Last pinged player position (block coords). */
    public int lastKnownX, lastKnownY, lastKnownZ;
    public long lastPingGameTime = -1;

    /** Game time (ticks) when respawn is allowed. 0 = eligible now. */
    public long respawnAtGameTime = 0;

    /** Runtime-only (not meaningfully persisted): current mode for HUD. */
    public StalkerMode mode = StalkerMode.DORMANT;

    /** Runtime-only threat band for the HUD (transient -> never serialized). */
    public transient StalkerBrain.ThreatBand hudBand = StalkerBrain.ThreatBand.DORMANT;

    /** Top-N habit chunks by weight, as long-encoded [chunkX, chunkZ] pairs. */
    public List<int[]> topHabitChunks(int n) {
        return habitChunks.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(n)
                .map(e -> {
                    String[] p = e.getKey().split(",");
                    return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
                })
                .toList();
    }

    public void noteHabitChunk(int chunkX, int chunkZ) {
        habitChunks.merge(chunkX + "," + chunkZ, 1, Integer::sum);
        // Keep the map bounded so a 100-hour world doesn't bloat the save file.
        if (habitChunks.size() > 512) {
            String weakest = null; int min = Integer.MAX_VALUE;
            for (Map.Entry<String, Integer> e : habitChunks.entrySet())
                if (e.getValue() < min) { min = e.getValue(); weakest = e.getKey(); }
            if (weakest != null) habitChunks.remove(weakest);
        }
    }
}
