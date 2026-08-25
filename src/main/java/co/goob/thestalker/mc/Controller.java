package co.goob.thestalker.mc;

// ============================================================================
// ADAPTER FILE — glue between the pure-Java brain and the live server.
// Owns state/persistence, executes brain Directives, handles steal-on-kill.
// ============================================================================

import co.goob.thestalker.TheStalkerMod;
import co.goob.thestalker.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.UUID;

public final class Controller {

    private Rules rules;      // swapped live by the settings screen
    private TierTable tiers;  // swapped live by the settings screen

    private MinecraftServer server;
    private StalkerBrain brain;
    private StalkerState state = new StalkerState();
    private Path statePath;

    private UUID stalkerId;
    private long playerRespawnedAt = -1;
    private long lastHabitSample = 0;
    private long lastFightSample = 0;
    private long lastSave = 0;
    private String lastAnnounceText = null;
    private long lastAnnounceTick = Long.MIN_VALUE;

    // Behaviour knobs read by StalkerEntity each tick.
    private int maxFallBlocks = 6;
    private boolean breakDoors = true;
    private int retreatPercent = 25;
    private boolean enabled = true;

    public Controller(Rules rules, TierTable tiers) {
        this.rules = rules;
        this.tiers = tiers;
    }

    public Rules rules() { return rules; }
    public TierTable tiers() { return tiers; }
    public MinecraftServer server() { return server; }
    public int maxFallBlocks() { return maxFallBlocks; }
    public boolean breakDoors() { return breakDoors; }
    public int retreatPercent() { return retreatPercent; }
    public boolean enabled() { return enabled; }

    public void setBehaviour(int maxFall, boolean doors, int retreatPct, boolean on) {
        this.maxFallBlocks = maxFall;
        this.breakDoors = doors;
        this.retreatPercent = retreatPct;
        this.enabled = on;
    }
    public StalkerState state() { return state; }
    public StalkerBrain brain() { return brain; }

    // ---- lifecycle ----

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.statePath = server.getWorldPath(LevelResource.ROOT).resolve("thestalker_state.json");
        this.state = Persistence.load(statePath);
        this.brain = new StalkerBrain(rules, tiers, state);
        this.stalkerId = null;
        this.playerRespawnedAt = -1;
        this.lastAnnounceText = null;
        this.lastAnnounceTick = Long.MIN_VALUE;
    }

    public void onServerStopping() {
        if (statePath != null) Persistence.save(statePath, state);
        server = null;
    }

    public void onPlayerRespawned(long gameTime) { this.playerRespawnedAt = gameTime; }

    /**
     * Swap in re-derived config. The settings screen runs on the render thread
     * while the brain ticks on the server thread, so the actual mutation is
     * bounced onto the server executor rather than racing the tick.
     */
    public void applyConfig(Rules newRules, TierTable newTiers, int startingTier) {
        MinecraftServer srv = this.server;
        Runnable swap = () -> {
            this.rules = newRules;
            this.tiers = newTiers;
            this.brain = new StalkerBrain(newRules, newTiers, state);
            // Starting tier is a fresh-world knob: never rewind real progress.
            if (startingTier > state.tier && state.perks.isEmpty()
                    && !state.defeated && state.stolenItems.isEmpty()) {
                state.tier = Math.min(startingTier, newTiers.maxTier());
            }
            if (statePath != null) Persistence.save(statePath, state);
        };
        if (srv != null) srv.execute(swap); else swap.run();
    }

    // ---- per-tick ----

    public void tick(MinecraftServer server) {
        if (brain == null) return;

        // Master switch: leave the world exactly as if the mod were absent.
        // Applied live as well as on world load, so toggling it off mid-game
        // removes the Stalker instead of waiting for a reload.
        if (!enabled) {
            if (stalkerId != null) {
                ServerLevel lvl = server.overworld();
                StalkerEntity live = findStalker(lvl);
                if (live != null) live.discard();
                stalkerId = null;
            }
            state.mode = StalkerMode.DORMANT;
            state.hudBand = StalkerBrain.ThreatBand.DORMANT;
            return;
        }

        ServerPlayer player = server.getPlayerList().getPlayers().isEmpty()
                ? null : server.getPlayerList().getPlayers().get(0); // singleplayer by design
        ServerLevel level = player != null ? (ServerLevel) player.level() : server.overworld();
        StalkerEntity stalker = findStalker(level);
        long now = level.getGameTime();

        // Habit tracking: where does the player spend time?
        if (player != null && now - lastHabitSample >= rules.habitSampleSeconds * 20L) {
            lastHabitSample = now;
            state.noteHabitChunk(player.chunkPosition().x(), player.chunkPosition().z());
        }

        // Fight-context sampling for the ledger while a fight is plausible.
        if (player != null && stalker != null && now - lastFightSample >= 20
                && stalker.distanceTo(player) < 32) {
            lastFightSample = now;
            if (player.isInWater()) state.ledger.note("WATER");
            if (player.getY() - stalker.getY() > 5) state.ledger.note("TOWERED");
        }

        StalkerBrain.Directive d = brain.tick(new WorldIn() {
            @Override public long gameTime() { return now; }
            @Override public boolean peaceful() {
                return level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL;
            }
            @Override public boolean playerOnline() { return player != null; }
            @Override public int playerX() { return player == null ? 0 : player.getBlockX(); }
            @Override public int playerY() { return player == null ? 0 : player.getBlockY(); }
            @Override public int playerZ() { return player == null ? 0 : player.getBlockZ(); }
            @Override public boolean playerSneaking() { return player != null && player.isCrouching(); }
            @Override public long playerRespawnedAtGameTime() { return playerRespawnedAt; }
            @Override public boolean stalkerAlive() { return stalker != null && stalker.isAlive(); }
            @Override public int stalkerX() { return stalker == null ? 0 : stalker.getBlockX(); }
            @Override public int stalkerY() { return stalker == null ? 0 : stalker.getBlockY(); }
            @Override public int stalkerZ() { return stalker == null ? 0 : stalker.getBlockZ(); }
            @Override public boolean stalkerSeesPlayer() {
                return stalker != null && player != null && stalker.hasLineOfSight(player)
                        && stalker.distanceTo(player) < 48;
            }
        });

        if (d.announce() != null) announceDeduped(d.announce(), ChatFormatting.DARK_RED);

        if (d.wantDespawn() && stalker != null) {
            stalker.discard();
            stalkerId = null;
        }

        if (d.wantSpawn() && player != null && stalker == null) {
            StalkerEntity spawned = StalkerSpawner.trySpawn(level, player, rules);
            if (spawned != null) {
                var spec = tiers.spec(state.tier);
                spawned.applyTier(spec.hp, spec.speed, spec.damage, spec.breakBudget);
                spawned.setCustomName(Component.literal(spec.name)); // nameplate = tier telegraph
                stalkerId = spawned.getUUID();
            }
        }

        if (stalker != null && player != null) {
            if (stalker.isRetreating()) {
                // Wounded: break off and put distance between it and the player.
                // The brain still ticks, but its directive is overridden here so
                // core/ keeps knowing nothing about combat state.
                Vec3 away = stalker.position().subtract(player.position());
                if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
                away = away.normalize();
                stalker.moveTargetX = (int) (stalker.getX() + away.x * 28);
                stalker.moveTargetY = (int) stalker.getY();
                stalker.moveTargetZ = (int) (stalker.getZ() + away.z * 28);
                stalker.hasMoveTarget = true;
                stalker.setTarget(null);
            } else {
                stalker.moveTargetX = d.targetX();
                stalker.moveTargetY = d.targetY();
                stalker.moveTargetZ = d.targetZ();
                stalker.hasMoveTarget = true;
                if (d.aggroPlayer()) {
                    if (stalker.getTarget() == null) stalker.setTarget(player);
                } else if (stalker.getTarget() == player) {
                    stalker.setTarget(null);
                }
            }
        }

        if (now - lastSave >= 600) { // every 30s
            lastSave = now;
            Persistence.save(statePath, state);
        }
    }

    private StalkerEntity findStalker(ServerLevel level) {
        if (stalkerId == null) return null;
        var e = level.getEntityInAnyDimension(stalkerId);
        return e instanceof StalkerEntity s && s.isAlive() ? s : null;
    }

    // ---- deaths ----

    /** Called from the AFTER_DEATH hook when the dead entity is The Stalker. */
    public void onStalkerDeath(StalkerEntity stalker) {
        if (!enabled) return;
        // Drop everything it stole, right where it died.
        for (String itemId : state.stolenItems) {
            ItemStack stack = TheStalkerMod.stackFor(itemId);
            if (!stack.isEmpty()) {
                stalker.level().addFreshEntity(new ItemEntity(
                        stalker.level(), stalker.getX(), stalker.getY() + 0.5, stalker.getZ(), stack));
            }
        }
        if (!state.stolenItems.isEmpty())
            announce("It drops everything it took from you.", ChatFormatting.GREEN);
        state.stolenItems.clear();

        for (String line : brain.onStalkerDeath(stalker.level().getGameTime()))
            announce(line, ChatFormatting.GOLD);
        stalkerId = null;
        Persistence.save(statePath, state);
    }

    /** Called from the AFTER_DEATH hook when the dead entity is the player. */
    public void onPlayerKilledByStalker(ServerPlayer player) {
        if (!enabled) return;
        int taken = 0;
        for (String wanted : rules.stealPriority) {
            if (taken >= rules.stealCount) break;
            var inv = player.getInventory();
            for (int slot = 0; slot < inv.getContainerSize() && taken < rules.stealCount; slot++) {
                ItemStack s = inv.getItem(slot);
                if (!s.isEmpty() && TheStalkerMod.itemId(s).equals(wanted)) {
                    state.stolenItems.add(wanted);
                    s.shrink(1); // ADAPTER-NOTE: runs before vanilla drops; verify ordering vs. keepInventory/death drops in 26.x
                    taken++;
                }
            }
        }
        if (taken > 0) {
            announce("IT TOOK " + taken + " OF YOUR THINGS. Kill it to take them back.",
                    ChatFormatting.DARK_RED);
            Persistence.save(statePath, state);
        }
    }

    /** Chat lines driven by the entity (knocks, door breaks, retreat). */
    public void announceKnock(int n) {
        announce(n == 1 ? "Knock." : n == 2 ? "Knock. Knock." : "Knock. Knock. Knock.",
                ChatFormatting.YELLOW);
    }

    public void announceDoorBroken() {
        announce("THE DOOR GIVES WAY.", ChatFormatting.DARK_RED);
    }

    public void announceRetreat(boolean fleeing) {
        announce(fleeing
                ? "IT'S HURT - IT'S RUNNING. Chase it down before it heals."
                : "It has recovered. It is coming back.", ChatFormatting.AQUA);
    }

    /**
     * De-duplicates identical consecutive lines.
     *
     * The brain re-emits its spawn line every tick while the spawn is pending --
     * it has no memory of having said it, and cannot get one without editing
     * core/. Spawning takes several ticks (placement search, then the entity
     * resolving by UUID), so the "it is hunting" line landed three times on
     * world load. Suppressing repeats of the same text inside a window fixes
     * that here, and guards every other announcement too.
     */
    /**
     * For brain-sourced lines only. StalkerBrain re-emits its pending-spawn
     * line every tick -- it has no memory of having said it and cannot get one
     * without editing core/ -- and spawning takes several ticks (placement
     * search, then the entity resolving by UUID), so that line landed three
     * times on world load. Collapsing repeats of identical text fixes it.
     *
     * Deliberately NOT applied to entity-driven lines: knocking on a second
     * door repeats the same three strings and must still be heard.
     */
    private void announceDeduped(String msg, ChatFormatting color) {
        if (server == null || msg == null) return;
        long now = server.overworld().getGameTime();
        if (msg.equals(lastAnnounceText) && now - lastAnnounceTick < 600) return; // 30s
        lastAnnounceText = msg;
        lastAnnounceTick = now;
        announce(msg, color);
    }

    private void announce(String msg, ChatFormatting color) {
        if (server == null || msg == null) return;
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("[STALKER] ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(msg).withStyle(color, ChatFormatting.BOLD)),
                false);
    }

    // ---- commands ----

    public String cmdStatus() {
        var spec = tiers.spec(state.tier);
        return "Tier " + state.tier + " (" + spec.name + ") mode=" + state.mode
                + " perks=" + state.perks + " stolen=" + state.stolenItems.size()
                + (state.defeated ? " [DEFEATED — challenge complete]" : "");
    }

    public void cmdForceSpawnNow() { state.respawnAtGameTime = 0; }

    public void cmdDespawn(ServerLevel level) {
        StalkerEntity s = findStalker(level);
        if (s != null) s.discard();
        stalkerId = null;
    }

    public void cmdReset() {
        state = new StalkerState();
        brain = new StalkerBrain(rules, tiers, state);
        stalkerId = null;
        Persistence.save(statePath, state);
    }

    public void cmdSetTier(int tier) {
        state.tier = Math.max(1, Math.min(tiers.maxTier(), tier));
    }
}
