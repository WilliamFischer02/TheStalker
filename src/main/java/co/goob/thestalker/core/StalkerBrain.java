package co.goob.thestalker.core;

/**
 * The decision core. Ticked every server tick by the mc/ adapter with a
 * WorldIn snapshot; returns a Directive the adapter executes. Pure Java.
 *
 * Knowledge model (the fairness contract):
 *  - The Stalker only knows the player's position via periodic PINGS
 *    (interval scales down with tier). Between pings it moves to the last
 *    known position, then SEARCHes — starting with the player's most-visited
 *    chunks ("it knows where you live").
 *  - Sneaking while >= sneakHideRadius blocks away suppresses pings entirely:
 *    crouch-walking away is always a real escape option.
 *  - Direct line of sight within aggro range overrides everything -> HUNT.
 */
public final class StalkerBrain {

    /** What the adapter should do this tick. */
    public record Directive(
            boolean wantSpawn,
            boolean wantDespawn,
            StalkerMode mode,
            int targetX, int targetY, int targetZ,
            boolean aggroPlayer,      // set attack target to the player
            ThreatBand band,
            String announce           // non-null -> print once to chat
    ) {}

    public enum ThreatBand { DORMANT, ROAMING, HUNTING, NEARBY }

    private final Rules rules;
    private final TierTable tiers;
    private final StalkerState state;

    private long lostSightSince = -1;
    private int patrolIndex = 0;
    private String pendingAnnounce = null;

    public StalkerBrain(Rules rules, TierTable tiers, StalkerState state) {
        this.rules = rules;
        this.tiers = tiers;
        this.state = state;
    }

    public StalkerState state() { return state; }
    public TierTable tiers() { return tiers; }
    public Rules rules() { return rules; }

    public void announceOnce(String msg) { pendingAnnounce = msg; }

    public Directive tick(WorldIn in) {
        String announce = pendingAnnounce;
        pendingAnnounce = null;

        if (!in.playerOnline() || in.peaceful() || state.defeated) {
            state.mode = StalkerMode.DORMANT;
            state.hudBand = ThreatBand.DORMANT;
            return new Directive(false, in.stalkerAlive(), StalkerMode.DORMANT,
                    0, 0, 0, false, ThreatBand.DORMANT, announce);
        }

        TierTable.TierSpec spec = tiers.spec(state.tier);
        long now = in.gameTime();

        // ---- Not in the world: decide whether to (re)spawn ----
        if (!in.stalkerAlive()) {
            state.mode = StalkerMode.DORMANT;
            state.hudBand = ThreatBand.DORMANT;
            long firstSpawnTick = rules.firstSpawnDay * 24000L;
            boolean due = now >= firstSpawnTick && now >= state.respawnAtGameTime;
            if (due && announce == null) {
                announce = "A chill runs down your spine. " + spec.name + " (Tier "
                        + state.tier + ") is hunting.";
            }
            return new Directive(due, false, StalkerMode.DORMANT,
                    0, 0, 0, false, ThreatBand.DORMANT, announce);
        }

        // ---- Grace after player respawn: stand off, no aggro ----
        long respawnedAt = in.playerRespawnedAtGameTime();
        if (respawnedAt >= 0 && now - respawnedAt < rules.graceAfterRespawnSeconds * 20L) {
            state.mode = StalkerMode.SEARCH;
            state.hudBand = ThreatBand.ROAMING;
            return new Directive(false, false, StalkerMode.SEARCH,
                    in.stalkerX(), in.stalkerY(), in.stalkerZ(), false,
                    ThreatBand.ROAMING, announce);
        }

        // ---- Ping update ----
        double dist = distance(in.stalkerX(), in.stalkerY(), in.stalkerZ(),
                in.playerX(), in.playerY(), in.playerZ());
        boolean sneakHidden = in.playerSneaking() && dist >= rules.sneakHideRadius;
        long pingInterval = spec.pingSeconds * 20L;
        if (!sneakHidden &&
                (state.lastPingGameTime < 0 || now - state.lastPingGameTime >= pingInterval)) {
            state.lastKnownX = in.playerX();
            state.lastKnownY = in.playerY();
            state.lastKnownZ = in.playerZ();
            state.lastPingGameTime = now;
        }

        // ---- Mode selection ----
        StalkerMode mode;
        boolean aggro = false;
        int tx, ty, tz;

        if (in.stalkerSeesPlayer() || dist < 16) {
            mode = StalkerMode.HUNT;
            aggro = true;
            tx = in.playerX(); ty = in.playerY(); tz = in.playerZ();
            lostSightSince = -1;
        } else {
            if (lostSightSince < 0) lostSightSince = now;
            boolean pingStale = state.lastPingGameTime < 0
                    || now - state.lastPingGameTime > rules.pingStaleSecondsToSearch * 20L;
            double distToLastKnown = distance(in.stalkerX(), in.stalkerY(), in.stalkerZ(),
                    state.lastKnownX, state.lastKnownY, state.lastKnownZ);

            if (distToLastKnown > 6 && !pingStale) {
                mode = StalkerMode.PROWL;
                tx = state.lastKnownX; ty = state.lastKnownY; tz = state.lastKnownZ;
            } else {
                // Arrived / info stale -> patrol the player's favorite places.
                mode = StalkerMode.SEARCH;
                var tops = state.topHabitChunks(rules.habitPatrolTop);
                if (!tops.isEmpty()) {
                    int[] c = tops.get(patrolIndex % tops.size());
                    tx = c[0] * 16 + 8; ty = in.stalkerY(); tz = c[1] * 16 + 8;
                    if (distance(in.stalkerX(), 0, in.stalkerZ(), tx, 0, tz) < 8) patrolIndex++;
                } else {
                    tx = state.lastKnownX; ty = state.lastKnownY; tz = state.lastKnownZ;
                }
            }
        }

        state.mode = mode;
        ThreatBand band = dist < 24 ? ThreatBand.NEARBY
                : mode == StalkerMode.HUNT ? ThreatBand.HUNTING
                : ThreatBand.ROAMING;
        state.hudBand = band;
        return new Directive(false, false, mode, tx, ty, tz, aggro, band, announce);
    }

    /** Adapter calls this when The Stalker dies. Returns chat lines to print. */
    public java.util.List<String> onStalkerDeath(long now) {
        TierTable.TierSpec died = tiers.spec(state.tier);
        java.util.List<String> lines = new java.util.ArrayList<>();

        if (state.tier >= tiers.maxTier() && rules.apexDefeatEnds) {
            state.defeated = true;
            lines.add("THE APEX IS DEAD. The Stalker will not return. Challenge complete.");
            return lines;
        }

        int nextTier = Math.min(state.tier + 1, tiers.maxTier());
        TierTable.TierSpec nextSpec = tiers.spec(nextTier);
        var gained = state.ledger.concludeFight(state.perks, nextSpec.perkSlots);

        state.tier = nextTier;
        state.respawnAtGameTime = now + died.respawnCooldownMin * 60L * 20L;
        state.lastPingGameTime = -1;

        lines.add(died.name + " falls... but something watched how you fought.");
        for (Perk p : gained) lines.add("IT LEARNED: " + p.name().replace('_', ' '));
        lines.add("It returns in " + died.respawnCooldownMin + " min as " + nextSpec.name
                + " (Tier " + nextTier + ").");
        return lines;
    }

    private static double distance(int x1, int y1, int z1, int x2, int y2, int z2) {
        double dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
