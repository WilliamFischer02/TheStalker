# The Stalker — Claude Code project instructions

Standalone Fabric mod. Owner: William (Goob Entertainment Co.).
Target: **Minecraft Java 26.1.x / 26.2 (Fabric).** Singleplayer, streaming-focused.
Read `DESIGN.md` before changing behavior — the balancing rails in §5 are non-negotiable
(most important: player deaths must NEVER tier The Stalker up).

## Ground rules
1. **Toolchain:** Fabric. Loom 1.15+, Gradle 9.4+, Fabric Loader 0.18.4+, Java 25 for the Gradle JVM. 26.1+ is unobfuscated — use Mojang official names, NOT Yarn names.
2. **Before first build:** pin `minecraft_version`, `loader_version`, `fabric_version` in `gradle.properties` from https://fabricmc.net/develop for William's installed version. If loom fights you, generate a fresh Fabric template project for that exact version and merge `src/` + `resources/` into it.
3. **Architecture:** `core/` is pure Java (brain, ledger, tiers, state, persistence) — fix compile errors ONLY in `mc/` + the two entrypoints. Every likely drift point is flagged with `ADAPTER-NOTE`.
4. **Data over code:** all balance numbers live in `rules.json`/`tiers.json` with `config/thestalker/` overrides. Rebalancing = JSON edits, never recompiles.
5. **Verify loop:** `./gradlew runClient` after every meaningful change.
6. **Ship loop:** `./gradlew build` → copy `build/libs/thestalker-<ver>.jar` (not `-sources`) into `mods/` alongside Fabric API. Print the exact PowerShell copy command when a build succeeds (William is on Windows).
7. Blunt feedback, TL;DR first, checklists.

## Known ADAPTER-NOTE hotspots (expect these to need touching)
- `TheStalkerMod`: `EntityType.Builder...build(key)` signature; `AFTER_DEATH` steal-vs-drop ordering (fallback: `ServerPlayerEvents.ALLOW_DEATH` for the player branch).
- `StalkerEntity`: zombie sun-burn override name (`isSunSensitive`/`shouldBurnInDay`); `hurt` vs `hurtServer` signature; `disableShield` signature.
- `TheStalkerClient`: `ZombieRenderer` generic bound; `HudRenderCallback` → `HudElementRegistry` swap.
- `StalkerSpawner`: `EntityType.create(level, EntitySpawnReason.EVENT)` vs `create(level)`.

## First-session checklist
- [ ] Ask William which exact version his launcher runs; pin `gradle.properties` from fabricmc.net/develop
- [ ] `gradle wrapper` → `./gradlew build`; fix errors ONLY in `mc/` + entrypoints (use the hotspot list above)
- [ ] `./gradlew runClient` → new world, then verify in order:
  - [ ] `/stalker status` prints Tier 1 state; HUD widget shows top-right in "dormant"
  - [ ] `/stalker spawn` → it appears 60–110 blocks out, never in your face; nameplate "The Shadow"; HUD goes "roaming"
  - [ ] Walk away and wait a ping interval → it converges on your last position; sneak-walk 25+ blocks → it loses you
  - [ ] Get seen → chase + HUD "HUNTING"/"RIGHT BEHIND YOU"; melee it with a bow mixed in
  - [ ] Kill it → chat prints the evolution lines incl. an `IT LEARNED:` perk; `thestalker_state.json` appears in the world folder; `/stalker status` shows Tier 2
  - [ ] `/stalker spawn` to skip cooldown → confirm higher HP/speed and the perk actually working (e.g. arrows hitting for less)
  - [ ] Die to it holding a diamond → death message + "IT TOOK..." line; kill it later → diamond drops back
  - [ ] Set difficulty Peaceful → it despawns; back to Normal → returns after cooldown
- [ ] Hot-reload test: copy `tiers.json` to `config/thestalker/tiers.json`, change T1 hp, relaunch, verify
- [ ] Balance pass with William in a real world for 30+ min; tune `rules.json` live

## v2 backlog (do NOT start unprompted)
Custom skin + eye glow, heartbeat proximity audio, `/stalker history`, taunt lines, Nether behavior.
