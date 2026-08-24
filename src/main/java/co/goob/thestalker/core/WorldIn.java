package co.goob.thestalker.core;

/**
 * Everything StalkerBrain needs to know about the world each tick.
 * Implemented by the mc/ adapter; keeps the brain compilable against zero
 * Minecraft classes so version bumps never touch decision logic.
 */
public interface WorldIn {
    long gameTime();                 // ticks
    boolean peaceful();
    boolean playerOnline();
    int playerX(); int playerY(); int playerZ();
    boolean playerSneaking();
    long playerRespawnedAtGameTime(); // last respawn tick, -1 if never

    boolean stalkerAlive();
    int stalkerX(); int stalkerY(); int stalkerZ();
    boolean stalkerSeesPlayer();     // line of sight within follow range
}
