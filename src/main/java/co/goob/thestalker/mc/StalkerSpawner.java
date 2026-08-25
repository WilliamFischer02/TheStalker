package co.goob.thestalker.mc;

// ADAPTER FILE — spawn placement. Fix compile errors here, never in core/.

import co.goob.thestalker.TheStalkerMod;
import co.goob.thestalker.core.Rules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.Heightmap;

/** Places The Stalker on the surface, out of immediate sight, at a fair distance. */
public final class StalkerSpawner {

    private StalkerSpawner() {}

    /** @return the spawned entity, or null if no valid spot was found this attempt. */
    public static StalkerEntity trySpawn(ServerLevel level, ServerPlayer player, Rules rules) {
        var rand = level.getRandom();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rand.nextDouble() * Math.PI * 2;
            int dist = rules.spawnMinDistance
                    + rand.nextInt(Math.max(1, rules.spawnMaxDistance - rules.spawnMinDistance));
            int x = (int) (player.getX() + Math.cos(angle) * dist);
            int z = (int) (player.getZ() + Math.sin(angle) * dist);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos pos = new BlockPos(x, y, z);

            if (pos.distToCenterSqr(player.position()) < (double) rules.noSpawnWithin * rules.noSpawnWithin)
                continue;
            if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir())
                continue;

            StalkerEntity stalker = TheStalkerMod.STALKER.create(level, EntitySpawnReason.EVENT);
            // ADAPTER-NOTE: older signature is STALKER.create(level); pick whichever compiles.
            if (stalker == null) return null;
            stalker.snapTo(x + 0.5, y, z + 0.5, rand.nextFloat() * 360f, 0f); // 26.x: moveTo -> snapTo
            level.addFreshEntity(stalker);
            return stalker;
        }
        return null;
    }
}
