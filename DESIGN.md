# THE STALKER — Design Spec (v1)

## 1. Pitch
One persistent hunter haunts your world. Kill it and it comes back stronger — and it **learns**:
fight it with a bow and it shrugs off arrows next life; hide behind walls and it starts breaking
them; it even patrols the places you visit most. When it kills you, it **steals your best loot**
and keeps it. Kill it to take everything back. Kill its final form — **THE APEX** — and the
challenge is won.

## 2. Core loop
survive → it finds you → fight or flee → (you die: it robs you) / (it dies: it evolves) →
cooldown breather → it returns smarter and stronger → ... → kill Tier 7 to win.

The loop that makes streams: every Stalker death is a **narratable evolution moment** — the mod
literally announces `IT LEARNED: PROJECTILE DAMPENING` in chat, so the audience watches their
own chat fill with "stop using the bow!!"

## 3. Mechanics
### Knowledge model (the fairness contract)
- The Stalker does NOT wallhack-track. It gets a **ping** of your position every N seconds
  (45s at Tier 1 → 12s at Apex). Between pings it walks to your last known position, then searches.
- **Sneaking ≥20 blocks away suppresses pings entirely.** Crouch-walking away always works.
- Direct line of sight within 48 blocks → full chase (HUNT).
- When info goes stale, it patrols your **top 3 most-visited chunk areas** — it knows where you live.

### Tiers (data-driven, `tiers.json`)
T1 The Shadow → T7 THE APEX. HP 30→160, speed 0.27→0.40, damage 4→13, ping 45s→12s,
respawn cooldown 20→8 min, block-break budget 0→24, perk slots 0→3.

### Learning (AdaptationLedger → Perks)
During each of its lives, the mod tallies weighted "habit flags" from how you fight it.
On its death, the top flags become perks (up to the next tier's slot count):

| You did this | It gains |
|---|---|
| Ranged damage | PROJECTILE_DAMPENING (−60% projectile dmg) |
| Fire/lava damage | FIRE_IMMUNITY |
| Escaped through water | SWIFT_SWIM |
| Hid behind blocks / it got stuck | BLOCK_BREAKER (budgeted, blacklisted) |
| Towered / kept height | POUNCE (6-block lunge, 5s cd) |
| Golems/pets fought for you | PET_CLEAVER (targets pets first) |
| Shield turtling | SHIELD_BREAKER (axe-style disable) |

### Theft
On killing you it takes up to `steal_count` (2) items by `steal_priority` (netherite → pearls →
diamonds → ...). It **carries them**; killing it drops everything stolen at its corpse.

## 4. Feedback & telegraphs (no cheap shots)
- Always-on HUD: `THE STALKER  T3  ███░ HUNTING`, four bands (dormant/roaming/HUNTING/RIGHT
  BEHIND YOU), plus "holds N of your items".
- Nameplate = current tier name; chat announcements for spawn, evolution, theft, and win.
- 10s no-aggro grace after every player respawn.

## 5. Balancing rails & death-spiral check
- **The ratchet only turns when you WIN.** Player deaths never tier it up — only Stalker deaths
  do. Losing costs items (recoverable), not difficulty. This is the anti-spiral core.
- Respawn cooldown floor (8 min) guarantees breathers; first spawn on Day 3 protects the opening.
- Block breaking: budget per life, blacklist (chests/obsidian/spawners/etc.), only when stuck.
- Peaceful difficulty = fully dormant. `apex_defeat_ends_challenge` = permanent win state.
- Escape is always real: sneak-radius ping suppression + finite ping cadence.

## 6. Win / Lose framing (stream formats)
- **Main:** "Beat the game while The Stalker hunts me" (it pressures the whole speedrun).
- **Boss-rush:** "Kill THE APEX" — force-feed it kills early, fight the monster you created.
- **Hardcore:** one player death = over; theft becomes irrelevant, tension maximal.

## 7. Tunables
Everything lives in `rules.json` + `tiers.json` (copy to `config/thestalker/` to override, no
rebuild): spawn day/distances, ping cadence + sneak radius, grace, steal count/priority, habit
sampling, break blacklist, all tier stats.

## 8. v1 cut list (deliberate)
- No custom model/skin — renders via the vanilla zombie renderer with a tier nameplate (custom
  look is a v2 polish task). No custom sounds (zombie set is on-theme). Singleplayer only.
  One Stalker (no packs). No cross-dimension pathing intelligence (it re-pings when you return).

## 9. v2 backlog
Custom skin + red-eye glow, heartbeat proximity audio, Nether/End behavior, stat screen
(`/stalker history`), OBS overlay hooks, configurable "it whispers in chat" taunts.
