package co.goob.thestalker.mc;

// ============================================================================
// ADAPTER FILE — the only entity code that touches Minecraft classes.
// Written against 26.1 Mojang-official names; expect small signature drift.
// Fix compile errors HERE, never in core/.
// ============================================================================

import co.goob.thestalker.TheStalkerMod;
import co.goob.thestalker.core.Perk;
import co.goob.thestalker.core.StalkerState;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * The Stalker. Extends Zombie purely to inherit the humanoid model/renderer,
 * sounds and pathfinding for free (scaffold pragmatism — see CLAUDE.md for the
 * later custom-skin step). All vanilla zombie behavior is overridden off.
 */
public class StalkerEntity extends Zombie {

    // Set by Controller every tick from the brain's Directive.
    public int moveTargetX, moveTargetY, moveTargetZ;
    public boolean hasMoveTarget = false;

    private int breakBudget = 0;
    private int breakCooldown = 0;
    private int pounceCooldown = 0;
    private int stuckTicks = 0;
    private Vec3 lastPos = Vec3.ZERO;
    private int jumpCooldown = 0;
    private boolean retreating = false;
    private int retreatRegenTicks = 0;

    // Door-knock sequence state.
    private BlockPos knockDoor = null;
    private int knockCount = 0;
    private int knockTimer = 0;

    /** Transient sprint boost, added/removed as it chases. */
    private static final net.minecraft.resources.Identifier SPRINT_BOOST_ID =
            net.minecraft.resources.Identifier.fromNamespaceAndPath(
                    co.goob.thestalker.TheStalkerMod.MOD_ID, "sprint_boost");
    private static final AttributeModifier SPRINT_BOOST = new AttributeModifier(
            SPRINT_BOOST_ID, 0.30, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

    public StalkerEntity(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        this.setPersistenceRequired(); // never despawn naturally

        // Path like a player in a hurry, not like a cautious mob:
        //  - closed doors are routes, not walls (it knocks, then breaks them)
        //  - stop weighting "this might hurt" so heavily that it detours forever
        this.setPathfindingMalus(PathType.DOOR_WOOD_CLOSED, 0.0F);
        this.setPathfindingMalus(PathType.DOOR_IRON_CLOSED, 0.0F);
        this.setPathfindingMalus(PathType.DOOR_OPEN, 0.0F);
        this.setPathfindingMalus(PathType.DAMAGE_CAUTIOUS, 0.0F);
        this.setPathfindingMalus(PathType.WALKABLE_DOOR, 0.0F);
    }

    /**
     * How far the PATHFINDER is willing to drop. Vanilla mobs use 3, which is
     * why they refuse ledges and sidle along them instead. Raising it makes it
     * accept fall damage to reach you sooner -- the drop still hurts, it just
     * stops being a wall. Capped so it never walks off a genuine cliff.
     */
    @Override
    public int getMaxFallDistance() {
        return Math.max(3, TheStalkerMod.controller() == null
                ? 6 : TheStalkerMod.controller().maxFallBlocks());
    }

    public static AttributeSupplier.Builder createStalkerAttributes() {
        // Zombie.createAttributes() includes SPAWN_REINFORCEMENTS_CHANCE which
        // the attribute container requires for zombie subclasses.
        return Zombie.createAttributes()
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.ATTACK_DAMAGE, 4.0);
    }

    /** Applied by Controller on spawn/tier-up. */
    public void applyTier(double hp, double speed, double damage, int breakBudget) {
        this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
        this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(damage);
        this.setHealth((float) hp);
        this.breakBudget = breakBudget;
    }

    private StalkerState state() { return TheStalkerMod.controller().state(); }

    // ---- vanilla zombie behavior we do NOT want ----
    @Override protected boolean isSunSensitive() { return false; }     // confirmed: Zombie#isSunSensitive is protected in 26.1.1
    @Override public boolean isBaby() { return false; }

    // It looks like a player, so it should not groan like a zombie. Idle is
    // silent on purpose -- the silence is a big part of why it reads as creepy.
    @Override protected SoundEvent getAmbientSound() { return null; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.PLAYER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }
    @Override protected boolean convertsInWater() { return false; }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        this.goalSelector.addGoal(3, new BrainMoveGoal());
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0f));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        // Deliberately NO targetSelector goals: Controller decides aggro.
    }

    /** Walks toward the brain-provided target whenever we have no attack target. */
    private class BrainMoveGoal extends Goal {
        BrainMoveGoal() { this.setFlags(EnumSet.of(Goal.Flag.MOVE)); }
        @Override public boolean canUse() {
            return hasMoveTarget && getTarget() == null;
        }
        @Override public void tick() {
            getNavigation().moveTo(moveTargetX + 0.5, moveTargetY, moveTargetZ + 0.5, 1.0);
        }
        @Override public boolean requiresUpdateEveryTick() { return true; }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide()) return;

        // SWIFT_SWIM: no water slowdown when the perk is owned.
        if (state().perks.contains(Perk.SWIFT_SWIM) && this.isInWater()) {
            Vec3 v = this.getDeltaMovement();
            this.setDeltaMovement(v.x * 1.35, v.y, v.z * 1.35); // ADAPTER-NOTE: or add a swim-speed attribute modifier
        }

        tickRetreat();
        playerLikeMovement();
        tickDoors();

        // Stuck detection feeds BLOCK_BREAKER.
        if (this.position().distanceToSqr(lastPos) < 0.01) stuckTicks++; else stuckTicks = 0;
        lastPos = this.position();

        // Feeds Perk.BLOCK_BREAKER ("WALLS"). Fires once per stuck episode.
        if (stuckTicks == 60 && (hasMoveTarget || getTarget() != null)) {
            state().ledger.note("WALLS", 2);
        }
        if (breakCooldown > 0) breakCooldown--;
        if (pounceCooldown > 0) pounceCooldown--;

        // BLOCK_BREAKER: budgeted, blacklisted, only while actually stuck en route.
        if (state().perks.contains(Perk.BLOCK_BREAKER) && breakBudget > 0
                && stuckTicks > 40 && breakCooldown == 0 && (hasMoveTarget || getTarget() != null)) {
            tryBreakBlockTowardTarget();
        }

        // POUNCE: charged lunge to close vertical/horizontal gaps.
        LivingEntity target = getTarget();
        if (state().perks.contains(Perk.POUNCE) && target != null && pounceCooldown == 0) {
            double d = this.distanceTo(target);
            if (d > 4 && d < 12 && this.hasLineOfSight(target)) {
                Vec3 dir = target.position().subtract(this.position()).normalize();
                this.setDeltaMovement(dir.x * 1.2, 0.55, dir.z * 1.2);
                pounceCooldown = 100; // 5s
            }
        }

        // PET_CLEAVER: retarget nearby golems/pets over the player.
        if (state().perks.contains(Perk.PET_CLEAVER) && this.tickCount % 20 == 0) {
            var pets = this.level().getEntitiesOfClass(LivingEntity.class,
                    this.getBoundingBox().inflate(8),
                    e -> e instanceof IronGolem || (e instanceof TamableAnimal t && t.isTame()));
            if (!pets.isEmpty()) this.setTarget(pets.get(0));
        }
    }

    /**
     * Makes it move like a player rather than a shambling mob: it sprints when
     * it has ground to cover, and jumps obstacles and gaps instead of grinding
     * into them. Navigation still does the pathing -- this only adds the two
     * things a player does that vanilla mobs never bother with.
     */
    private void playerLikeMovement() {
        if (jumpCooldown > 0) jumpCooldown--;

        LivingEntity target = getTarget();
        boolean chasing = target != null || hasMoveTarget;
        double distToTarget = target != null ? this.distanceTo(target) : Double.MAX_VALUE;

        // Sprint on approach, but drop out of it in melee so it reads as
        // "closing distance" rather than permanently jogging on the spot.
        boolean shouldSprint = (chasing || retreating) && !this.isInWater() && distToTarget > 4.0;
        if (shouldSprint != this.isSprinting()) {
            this.setSprinting(shouldSprint);
            var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                if (shouldSprint) {
                    if (speed.getModifier(SPRINT_BOOST_ID) == null)
                        speed.addTransientModifier(SPRINT_BOOST);
                } else {
                    speed.removeModifier(SPRINT_BOOST_ID);
                }
            }
        }

        if (!chasing && !retreating) return;
        if (this.isInWater() || !this.onGround()) return;

        // Aim from where we WANT to go, not from current velocity. The old
        // velocity-based check was the bug behind "runs parallel to ledges":
        // pressed against a step, horizontal speed is ~0, so it never jumped
        // and just slid sideways along the wall forever.
        Vec3 aim = aimDirection(target);
        if (aim == null) return;

        BlockPos feet = this.blockPosition();
        BlockPos ahead = feet.offset((int) Math.round(aim.x), 0, (int) Math.round(aim.z));

        boolean stepUp = !level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.above()).isAir()
                && level().getBlockState(ahead.above(2)).isAir();
        boolean gap = level().getBlockState(ahead).isAir()
                && level().getBlockState(ahead.below()).isAir();

        // Spam-jump like a player holding space at a ledge: short cooldown, so
        // it keeps trying instead of giving up after a single hop.
        if (stepUp && jumpCooldown == 0) {
            this.jumpFromGround();
            // Nudge forward so the hop clears the lip instead of bouncing
            // straight up against it.
            Vec3 v = this.getDeltaMovement();
            this.setDeltaMovement(v.x + aim.x * 0.18, v.y, v.z + aim.z * 0.18);
            jumpCooldown = 4;                     // ~5 hops per second
        } else if (gap && jumpCooldown == 0) {
            Vec3 v = this.getDeltaMovement();
            double horiz = Math.sqrt(v.x * v.x + v.z * v.z);
            if (horiz > 0.08) {
                this.jumpFromGround();
                this.setDeltaMovement(v.x * 1.3, this.getDeltaMovement().y, v.z * 1.3);
                jumpCooldown = 8;
            }
        }
    }

    /** Unit vector toward the attack target, else the brain's move target. */
    private Vec3 aimDirection(LivingEntity target) {
        double tx, tz;
        if (target != null) {
            tx = target.getX(); tz = target.getZ();
        } else if (hasMoveTarget) {
            tx = moveTargetX + 0.5; tz = moveTargetZ + 0.5;
        } else {
            return null;
        }
        Vec3 d = new Vec3(tx - getX(), 0, tz - getZ());
        return d.lengthSqr() < 0.0001 ? null : d.normalize();
    }

    /**
     * Knock three times, then break through. A closed door is meant to buy the
     * player a few seconds, never to stop it permanently.
     */
    private void tickDoors() {
        if (!TheStalkerMod.controller().breakDoors()) return;
        if (getTarget() == null && !hasMoveTarget) { resetKnock(); return; }
        if (knockTimer > 0) { knockTimer--; return; }

        BlockPos door = knockDoor != null ? knockDoor : findAdjacentDoor();
        if (door == null) { resetKnock(); return; }

        var st = level().getBlockState(door);
        if (!(st.getBlock() instanceof DoorBlock)) { resetKnock(); return; }
        // An open door is just a doorway; walk through it.
        if (Boolean.TRUE.equals(st.getValue(DoorBlock.OPEN))) { resetKnock(); return; }

        knockDoor = door;
        knockCount++;
        if (knockCount <= 3) {
            level().playSound(null, door, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR,
                    SoundSource.HOSTILE, 1.6F, 0.75F);
            TheStalkerMod.controller().announceKnock(knockCount);
            knockTimer = 25; // ~1.25s between knocks
        } else {
            level().playSound(null, door, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR,
                    SoundSource.HOSTILE, 1.8F, 0.8F);
            // Doors are two blocks tall; clear both halves so the frame is passable.
            level().destroyBlock(door, false, this);
            level().destroyBlock(door.above(), false, this);
            level().destroyBlock(door.below(), false, this);
            TheStalkerMod.controller().announceDoorBroken();
            resetKnock();
            knockTimer = 20;
        }
    }

    private void resetKnock() { knockDoor = null; knockCount = 0; }

    /** A closed door within reach. */
    private BlockPos findAdjacentDoor() {
        BlockPos feet = this.blockPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos q = feet.offset(dx, dy, dz);
                    var st = level().getBlockState(q);
                    if (st.getBlock() instanceof DoorBlock
                            && !Boolean.TRUE.equals(st.getValue(DoorBlock.OPEN))) {
                        return q;
                    }
                }
            }
        }
        return null;
    }

    /** True while it is running away to lick its wounds. */
    public boolean isRetreating() { return retreating; }

    /**
     * Below the retreat threshold it breaks off and flees, and only re-engages
     * once healed well clear of that threshold, so the player has to run it
     * down rather than trade hits at the boundary.
     */
    private void tickRetreat() {
        int pct = TheStalkerMod.controller().retreatPercent();
        if (pct <= 0) { retreating = false; return; }
        float frac = this.getHealth() / this.getMaxHealth();
        float enter = pct / 100.0F;
        float leave = Math.min(0.9F, enter * 2.0F);

        if (!retreating && frac <= enter) {
            retreating = true;
            TheStalkerMod.controller().announceRetreat(true);
        } else if (retreating && frac >= leave) {
            retreating = false;
            TheStalkerMod.controller().announceRetreat(false);
        }

        if (retreating) {
            // Slow regen: fleeing is a clock the player has to beat.
            if (++retreatRegenTicks >= 20) {
                retreatRegenTicks = 0;
                this.heal(0.5F);
            }
        } else {
            retreatRegenTicks = 0;
        }
    }

    private void tryBreakBlockTowardTarget() {
        int tx = getTarget() != null ? (int) getTarget().getX() : moveTargetX;
        int ty = getTarget() != null ? (int) getTarget().getY() : moveTargetY;
        int tz = getTarget() != null ? (int) getTarget().getZ() : moveTargetZ;
        Vec3 dir = new Vec3(tx - getX(), 0, tz - getZ()).normalize();
        BlockPos base = this.blockPosition().offset((int) Math.round(dir.x), 0, (int) Math.round(dir.z));
        BlockPos[] candidates = { base, base.above(), ty > getY() + 2 ? this.blockPosition().above(2) : base };
        for (BlockPos pos : candidates) {
            var stateAt = this.level().getBlockState(pos);
            if (stateAt.isAir()) continue;
            String id = TheStalkerMod.blockId(stateAt);
            if (TheStalkerMod.controller().rules().blockBreakBlacklist.contains(id)) continue;
            if (stateAt.getDestroySpeed(this.level(), pos) < 0) continue; // unbreakable
            this.level().destroyBlock(pos, false, this);
            breakBudget--;
            breakCooldown = 30;
            return;
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // 26.x: Entity#hurt(DamageSource,float) is `public final void`; hurtServer
        // is the overridable server-side hook. Always server-side here, so the old
        // isClientSide() guard is gone.
        var ledger = state().ledger;
        if (source.getDirectEntity() != null && source.getDirectEntity() != source.getEntity()) {
            ledger.note("RANGED", 2);
            if (state().perks.contains(Perk.PROJECTILE_DAMPENING)) amount *= 0.4f;
        } else if (source.getEntity() instanceof Player) {
            ledger.note("MELEE");
            if (source.getEntity() instanceof Player p && p.isBlocking()) ledger.note("SHIELD", 2);
        }
        if (source.is(DamageTypeTags.IS_FIRE)) {
            ledger.note("FIRE", 2);
            if (state().perks.contains(Perk.FIRE_IMMUNITY)) return false;
        }
        if (source.getEntity() instanceof IronGolem
                || (source.getEntity() instanceof TamableAnimal t && t.isTame())) {
            ledger.note("PETS", 2);
        }
        return super.hurtServer(level, source, amount);
    }

    @Override public boolean fireImmune() {
        return state().perks.contains(Perk.FIRE_IMMUNITY) || super.fireImmune();
    }

    /** How long SHIELD_BREAKER locks a shield out, in ticks (vanilla axe-style). */
    private static final int SHIELD_DISABLE_TICKS = 100; // 5s

    /** SHIELD_BREAKER: axe-like shield disable on hit. */
    @Override
    public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && state().perks.contains(Perk.SHIELD_BREAKER)
                && target instanceof Player p && p.isBlocking()) {
            // 26.x removed Player#disableShield(). Vanilla's shield disable is now
            // "stop the block + put the blocking item on cooldown".
            ItemStack blocking = p.getItemBlockingWith();
            if (blocking != null && !blocking.isEmpty()) {
                p.getCooldowns().addCooldown(blocking, SHIELD_DISABLE_TICKS);
            }
            p.stopUsingItem();
        }
        return hit;
    }
}
