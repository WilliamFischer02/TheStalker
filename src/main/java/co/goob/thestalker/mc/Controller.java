package co.goob.thestalker.mc;

// ============================================================================
// ADAPTER FILE — glue between the pure-Java brain and the live server.
// Owns state/persistence, executes brain Directives, handles steal-on-kill.
// ============================================================================

import co.goob.thestalker.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.UUID;

public final class Controller {

    private final Rules rules;
    private final TierTable tiers;

    private MinecraftServer server;
    private StalkerBrain brain;
    private StalkerState state = new StalkerState();
    private Path statePath;

    private UUID stalkerId;
    private long playerRespawnedAt = -1;
    private long lastHabitSample = 0;
    private long lastFightSample = 0;
    private long lastSave = 0;

    public Controller(Rules rules, TierTable tiers) {
        this.rules = rules;
        this.tiers = tiers;
    }

    public Rules rules() { return rules; }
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
    }

    public void onServerStopping() {
        if (statePath != null) Persistence.save(statePath, state);
        server = null;
    }

    public void onPlayerRespawned(long gameTime) { this.playerRespawnedAt = gameTime; }

    // ---- per-tick ----

    public void tick(MinecraftServer server) {
        if (brain == null) return;
        ServerPlayer player = server.getPlayerList().getPlayers().isEmpty()
                ? null : server.getPlayerList().getPlayers().get(0); // singleplayer by design
        ServerLevel level = player != null ? (ServerLevel) player.level() : server.overworld();
        StalkerEntity stalker = findStalker(level);
        long now = level.getGameTime();

        // Habit tracking: where does the player spend time?
        if (player != null && now - lastHabitSample >= rules.habitSampleSeconds * 20L) {
            lastHabitSample = now;
            state.noteHabitChunk(player.chunkPosition().x, player.chunkPosition().z);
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

        if (d.announce() != null) announce(d.announce(), ChatFormatting.DARK_RED);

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

        if (now - lastSave >= 600) { // every 30s
            lastSave = now;
            Persistence.save(statePath, state);
        }
    }

    private StalkerEntity findStalker(ServerLevel level) {
        if (stalkerId == null) return null;
        var e = level.getEntity(stalkerId);
        return e instanceof StalkerEntity s && s.isAlive() ? s : null;
    }

    // ---- deaths ----

    /** Called from the AFTER_DEATH hook when the dead entity is The Stalker. */
    public void onStalkerDeath(StalkerEntity stalker) {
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

    private void announce(String msg, ChatFormatting color) {
        if (server == null) return;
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
