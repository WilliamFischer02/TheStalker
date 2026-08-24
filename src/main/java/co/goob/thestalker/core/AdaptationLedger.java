package co.goob.thestalker.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Records HOW the player fights The Stalker during its current life
 * ("habit flags" with weights), then converts the strongest habits into
 * new Perks when The Stalker dies. This is the "it learns" mechanic —
 * fully deterministic and explainable so it can be narrated on stream.
 */
public final class AdaptationLedger {

    /** flag -> accumulated weight this life. */
    public Map<String, Integer> flags = new HashMap<>();

    public void note(String flag) { note(flag, 1); }

    public void note(String flag, int weight) {
        flags.merge(flag, weight, Integer::sum);
    }

    /**
     * Called when The Stalker dies. Picks the top habit flags (by weight) that
     * map to perks not already owned, until total owned == nextTierSlots.
     * Mutates `owned` in place, clears the ledger for the next life, and
     * returns only the perks NEWLY gained (for the on-stream announcement).
     */
    public List<Perk> concludeFight(Set<Perk> owned, int nextTierSlots) {
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(flags.entrySet());
        ranked.sort(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()));

        List<Perk> gained = new ArrayList<>();
        Set<Perk> result = new LinkedHashSet<>(owned);
        for (Map.Entry<String, Integer> e : ranked) {
            if (result.size() >= nextTierSlots) break;
            Perk p = Perk.forFlag(e.getKey());
            if (p != null && result.add(p)) gained.add(p);
        }
        owned.clear();
        owned.addAll(result);
        flags.clear();
        return gained;
    }
}
