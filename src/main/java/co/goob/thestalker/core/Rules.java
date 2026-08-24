package co.goob.thestalker.core;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.io.Reader;
import java.util.List;

/** All balance tunables, loaded from rules.json (config-dir override wins). */
public final class Rules {
    @SerializedName("first_spawn_day") public int firstSpawnDay = 3;
    @SerializedName("spawn_min_distance") public int spawnMinDistance = 60;
    @SerializedName("spawn_max_distance") public int spawnMaxDistance = 110;
    @SerializedName("no_spawn_within") public int noSpawnWithin = 24;
    @SerializedName("ping_stale_seconds_to_search") public int pingStaleSecondsToSearch = 25;
    @SerializedName("sneak_hide_radius") public int sneakHideRadius = 20;
    @SerializedName("lost_sight_seconds_to_search") public int lostSightSecondsToSearch = 8;
    @SerializedName("grace_after_player_respawn_seconds") public int graceAfterRespawnSeconds = 10;
    @SerializedName("steal_count") public int stealCount = 2;
    @SerializedName("steal_priority") public List<String> stealPriority = List.of();
    @SerializedName("habit_sample_seconds") public int habitSampleSeconds = 5;
    @SerializedName("habit_patrol_top") public int habitPatrolTop = 3;
    @SerializedName("block_break_blacklist") public List<String> blockBreakBlacklist = List.of();
    @SerializedName("apex_defeat_ends_challenge") public boolean apexDefeatEnds = true;
    @SerializedName("fight_window_seconds") public int fightWindowSeconds = 60;

    public static Rules load(Reader json) {
        Rules r = new Gson().fromJson(json, Rules.class);
        return r == null ? new Rules() : r;
    }
}
