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
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Zombie;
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

    public StalkerEntity(EntityType<? extends Zombie> type, Level level) {
        super(type, level);
        this.setPersistenceRequired(); // never despawn naturally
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
    @Override public boolean isSunSensitive() { return false; }        // ADAPTER-NOTE: method name may differ (isSunBurnTick / shouldBurnInDay)
    @Override public boolean isBaby() { return false; }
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

        // Stuck detection feeds BLOCK_BREAKER.
        if (this.position().distanceToSqr(lastPos) < 0.01) stuckTicks++; else stuckTicks = 0;
        lastPos = this.position();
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
    public boolean hurt(DamageSource source, float amount) {
        // ADAPTER-NOTE: in newer versions this may be hurtServer(ServerLevel, DamageSource, float).
        if (!this.level().isClientSide()) {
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
        }
        return super.hurt(source, amount);
    }

    @Override public boolean fireImmune() {
        return state().perks.contains(Perk.FIRE_IMMUNITY) || super.fireImmune();
    }

    /** SHIELD_BREAKER: axe-like shield disable on hit. ADAPTER-NOTE: hook name drift likely. */
    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && state().perks.contains(Perk.SHIELD_BREAKER)
                && target instanceof Player p && p.isBlocking()) {
            p.disableShield(); // ADAPTER-NOTE: may need (boolean) arg or item-cooldown call in 26.x
        }
        return hit;
    }
}
