# The Stalker

A singleplayer challenge mod for streaming: **one persistent hunter that evolves every time you
kill it — and learns from HOW you fight.** It pings your location, patrols your favorite places,
steals your best loot when it kills you, and announces every adaptation in chat for the audience.
Kill its Tier 7 form, **THE APEX**, to win.

**Target: Minecraft Java 26.1.x / 26.2 (Fabric).** Requires Fabric API. MIT.

- Full spec: `DESIGN.md`
- All tuning in `rules.json` / `tiers.json` (override via `config/thestalker/` — no rebuild)
- Commands: `/stalker status | spawn | despawn | reset | tier <n>`
- Build/maintain with Claude Code: see `CLAUDE.md`

Architecture: decision logic is pure Java in `core/` (brain, ledger, tiers, persistence);
everything Minecraft-touching is isolated in `mc/` adapters + two entrypoints, so version bumps
only ever touch the adapters.
