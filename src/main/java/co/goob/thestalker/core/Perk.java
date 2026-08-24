package co.goob.thestalker.core;

/**
 * Adaptations The Stalker can earn between lives. Each maps to a "habit flag"
 * recorded by AdaptationLedger during the fight that killed it.
 * Effects are applied in mc/StalkerEntity — keep this enum pure data.
 */
public enum Perk {
    /** Player fought at range -> takes 60% less projectile damage. */
    PROJECTILE_DAMPENING("RANGED"),
    /** Player used fire/lava -> immune to fire damage. */
    FIRE_IMMUNITY("FIRE"),
    /** Player escaped through water -> swims at full land speed. */
    SWIFT_SWIM("WATER"),
    /** Player hid behind blocks -> may break blocks toward the player (budgeted). */
    BLOCK_BREAKER("WALLS"),
    /** Player towered / kept vertical distance -> charged 6-block pounce on cooldown. */
    POUNCE("TOWERED"),
    /** Golems / tamed pets did the work -> prioritizes pets and cleaves. */
    PET_CLEAVER("PETS"),
    /** Player turtled behind a shield -> attacks disable shields like an axe. */
    SHIELD_BREAKER("SHIELD");

    public final String flag;
    Perk(String flag) { this.flag = flag; }

    public static Perk forFlag(String flag) {
        for (Perk p : values()) if (p.flag.equals(flag)) return p;
        return null;
    }
}
