# The Stalker

A singleplayer challenge mod for streaming: **one persistent hunter that evolves every time you
kill it — and learns from HOW you fight.** It pings your location, patrols your favorite places,
steals your best loot when it kills you, and announces every adaptation in chat for the audience.
Kill its Tier 7 form, **THE APEX**, to win.

**Target: Minecraft Java 26.1.x / 26.2 (Fabric).** Requires Fabric API. MIT.

- Full spec: `DESIGN.md`
- All tuning in `rules.json` / `tiers.json` (override via `config/thestalker/` — no rebuild)
- Commands: `/stalker status | settings | preset <id> | spawn | despawn | reset | tier <n>`
- Build/maintain with Claude Code: see `CLAUDE.md`

Architecture: decision logic is pure Java in `core/` (brain, ledger, tiers, persistence);
everything Minecraft-touching is isolated in `mc/` adapters + two entrypoints, so version bumps
only ever touch the adapters.

---

# Installing the mod

## TL;DR

```powershell
# 1. build (from the repo root)
python tools/build-for.py 26.1.1 --package

# 2. install Fabric Loader for 26.1.1 via https://fabricmc.net/use/installer/
#    and point the launcher profile at its own game directory, e.g. C:\stalker

# 3. drop the two jars in
Copy-Item .\dist\TheStalker-0.1.0-mc26.1.1\mods\*.jar C:\stalker\mods\

# 4. launch once, then put a skin PNG here and pick it in-game with K
#    C:\stalker\config\thestalker\skins\myskin.png
```

## What version this builds for

`gradle.properties` is pinned to:

| | version |
|---|---|
| Minecraft | `26.1.1` |
| Fabric Loader | `0.19.3` |
| Fabric API | `0.145.4+26.1.1` |
| Loom | `1.17.19` |
| Gradle | `9.7.1` (wrapper) |
| Java (to build) | **JDK 25** |

The jar writes `"minecraft": "~26.1.1"` into its `fabric.mod.json`, so it will **refuse to load on
any other Minecraft version** rather than crash halfway through world load. That is deliberate.
Build a separate jar per target — see [Building for a different Minecraft version](#building-for-a-different-minecraft-version).

> `0.145.4+26.1.1` is the last Fabric API build published for 26.1.1 — that branch is frozen.
> 26.1.2 tops out at `0.155.2+26.1.2`; 26.2 is the live branch.

## Step 1 — Prerequisites

- **JDK 25** on the machine you build on. Verify with `java -version` — it must print `25.x`.
  If your `JAVA_HOME` points at an older JDK the Gradle build fails immediately.
- **Python 3** if you want `tools/build-for.py` (recommended). Plain Gradle works without it.
- The Minecraft **launcher**, with vanilla `26.1.1` runnable at least once.

## Step 2 — Build the jar

**Recommended — the packaging script.** It resolves the right Fabric Loader/API for the target,
builds, stamps the version into the filename, and assembles a ready-to-install folder + zip with a
matching Fabric API jar already in it:

```powershell
python tools/build-for.py 26.1.1 --package
```

Output:

```
dist\thestalker-0.1.0-mc26.1.1.jar          <- the mod, version-stamped
dist\TheStalker-0.1.0-mc26.1.1\             <- ready-to-copy folder
    mods\thestalker-0.1.0-mc26.1.1.jar
    mods\fabric-api-0.145.4+26.1.1.jar
    config\thestalker\skins\README.txt
    INSTALL.txt
dist\TheStalker-0.1.0-mc26.1.1.zip          <- the same, zipped, for sharing
```

Useful flags: `--dry-run` (resolve versions, don't build), `--list` (show Minecraft versions Fabric
supports), `--loader` / `--api` / `--loom` / `--range` (override any resolved version).

**Plain Gradle** if you'd rather not use the script — and the fastest route if you already have
Fabric API, since it builds straight from the versions pinned in `gradle.properties` without
re-resolving anything over the network:

```powershell
.\gradlew build
```

That leaves `build\libs\thestalker-0.1.0.jar`. **Use that one — not `thestalker-0.1.0-sources.jar`.**
With plain Gradle you have to download Fabric API yourself (see step 4).

> There is no `remapJar` step: Minecraft 26.1+ ships unobfuscated, so the plain `jar` output is the
> shippable artifact.

### The repo never contains a built jar

`build/` and `dist/` are in `.gitignore`, so a jar you built on one machine is **not** in the repo and
does not follow a `git clone` to another one. The only `.jar` tracked here is
`gradle/wrapper/gradle-wrapper.jar`, which is Gradle's own bootstrap file — not the mod.

Moving to a new machine means either copying `build\libs\thestalker-0.1.0.jar` off the old one, or
cloning and running `.\gradlew build` again. First build on a fresh machine takes a few minutes
because Gradle, Loom and the Minecraft dependencies download; after that it is seconds.

## Step 3 — Install Fabric Loader

1. Get the installer: <https://fabricmc.net/use/installer/>
2. **Client** tab → Minecraft Version **26.1.1** → Loader **0.19.3 or newer** → Install.
3. Open the launcher. A new **fabric-loader-26.1.1** profile appears.

## Step 4 — Give the profile its own game directory (strongly recommended)

In the launcher: **Installations → your Fabric profile → ⋯ → Edit → More Options → Game Directory**,
and point it somewhere of its own, e.g. `C:\stalker`.

Why this matters: every profile sharing the default `%APPDATA%\.minecraft` also shares its `mods`
folder. These jars are pinned to one Minecraft version, so any *other* Fabric profile would fail to
start with them present. A dedicated folder keeps this run isolated — and it keeps your Stalker
config and skins separate from your other packs.

From here on, **`<game folder>`** means whatever you set here (`C:\stalker`, or `%APPDATA%\.minecraft`
if you skipped this step).

## Step 5 — Copy the mods in

Launch the profile once and quit, so `<game folder>\mods\` exists. Then:

```powershell
# if you used --package (Fabric API is already in there):
Copy-Item .\dist\TheStalker-0.1.0-mc26.1.1\mods\*.jar C:\stalker\mods\

# if you used plain .\gradlew build (mod jar only):
Copy-Item .\build\libs\thestalker-0.1.0.jar C:\stalker\mods\
```

`<game folder>\mods\` must end up containing:

| jar | required? |
|---|---|
| `thestalker-0.1.0-mc26.1.1.jar` | yes |
| `fabric-api-0.145.4+26.1.1.jar` | **yes** — download from [Modrinth](https://modrinth.com/mod/fabric-api) or [CurseForge](https://www.curseforge.com/minecraft/mc-mods/fabric-api) if you built with plain Gradle |
| `modmenu-18.0.0.jar` | optional — adds *Mods → The Stalker → Config*. The mod is fully usable without it (press **K**). |

## Step 6 — Running alongside your other mods

The Stalker is a standalone Fabric mod with no dependencies beyond Fabric API, and it registers
exactly one entity, one HUD element, one keybind (**K**) and one command tree (`/stalker`). Adding
it to an existing 26.1.1 Fabric pack is normally a drop-in.

Things worth knowing when mixing:

- **Every mod in the folder must target 26.1.1.** A jar built for another version is the #1 cause of
  "the game won't start".
- **Keybind collisions.** If another mod already uses **K**, rebind either one under
  *Options → Controls → The Stalker*.
- **HUD mods.** The threat widget draws last (on top of the vanilla HUD), top-right. If a HUD-layout
  mod overlaps it, move the other mod's element.
- **Shaders / resource packs** are fine — the Stalker renders with the stock vanilla `PlayerModel`,
  so it lights and shades exactly like a player does.
- **Mob-behavior mods** that globally retarget or repath hostile mobs can interfere with its AI.
  If it starts acting dumb, test with only The Stalker + Fabric API before filing it as a bug.

## Step 7 — Verify it loaded

Launch, create a world **with cheats enabled**, and run:

```
/stalker status
```

You should get a Tier 1 readout, and the threat widget should sit top-right showing *dormant*.
Then `/stalker spawn` — it appears 60–110 blocks out, nameplate **The Shadow**, and the HUD flips to
*roaming*.

By default it first arrives on **day 3**, and it is fully dormant on **Peaceful**. `/stalker spawn`
skips the wait.

---

# Installing a skin for The Stalker

The Stalker renders with the real vanilla player model, so it takes **any ordinary Minecraft skin
PNG**. This is a client-side cosmetic — it changes nothing about behavior, and it is not stored in
your world.

## Step 1 — Find the skins folder

```
<game folder>\config\thestalker\skins\
```

Concretely: `C:\stalker\config\thestalker\skins\` with a dedicated game directory, or
`%APPDATA%\.minecraft\config\thestalker\skins\` without one.

The mod **creates this folder on first launch** (along with a `README.txt` inside it). If it isn't
there yet, launch the game once — or just create the folders by hand, the names have to match
exactly.

## Step 2 — Drop the PNG in

Copy your skin file straight into that folder:

```powershell
Copy-Item C:\Users\William\Downloads\myskin.png C:\stalker\config\thestalker\skins\
```

Rules the loader actually enforces:

- **Directly in `skins\`** — files in subfolders are not scanned.
- **`.png` extension** (case doesn't matter; `.PNG` works).
- The name you give the file is the name you'll see in the settings screen, extension included.
  `theshadow.png` shows up as `theshadow.png`.

Supported image sizes:

| size | result |
|---|---|
| **64×64** | The normal modern format. Used as-is. **Prefer this.** |
| **128×128, 256×256, …** (square, multiple of 64) | HD skins. Used as-is. |
| **64×32** | Legacy format. Auto-converted — but that format has no separate left limbs, so the left arm and leg become **mirrored copies** of the right. Use a 64×64 skin if you have the choice. |
| anything else | Rejected. The log prints `[thestalker] unusable skin <name>: expected a 64x64 (or HD square) skin, got <w>x<h>`. |

It must be the **raw skin file** — the flat texture sheet you'd upload to your Minecraft profile —
not a screenshot or a 3D preview render from a skin site. On sites like NameMC that's the
"Download" button, not the image on the page.

The outer **hat / jacket / sleeve / pant overlay layer is rendered**, so skins that rely on the
second layer look correct. The cape layer is not.

## Step 3 — Select it in game

1. Press **K** in game (or *Mods → The Stalker → Config* with Mod Menu installed).
2. Scroll to the **Appearance** section.
3. Click **Rescan Skins Folder** if you added the file while the game was already running — no
   restart needed.
4. Click **Skin** to cycle through `(default)` and every PNG in the folder. **It applies the moment
   you click it**, so if a Stalker is on screen you'll see the change live.
5. If your skin uses Alex-style **3-pixel arms**, turn on **Slim Arms (Alex)**. This cannot be
   detected from the image, so you have to set it to match your skin.
6. Press **Done** (or Esc) to save.

Your choice is written to `<game folder>\config\thestalker\settings.json`:

```json
{
  "skin": "myskin.png",
  "slim_arms": false
}
```

It reloads automatically on every launch. `(default)` puts it back on the vanilla default skin.

Changing the **Challenge Preset** never touches your skin or arm setting, and neither does the
**Reset** button in the settings screen — Reset is for difficulty only.

## Skin troubleshooting

| symptom | cause |
|---|---|
| Skin isn't in the dropdown | Not a `.png`, or it's in a subfolder, or you haven't pressed **Rescan Skins Folder**. |
| Picked it, nothing changed | Check the log for `[thestalker] unusable skin` — wrong image dimensions. `[thestalker] skin applied: <name> (64x64)` confirms it worked. |
| Arms look too fat / too thin | Toggle **Slim Arms (Alex)**. |
| Left arm and leg mirror the right | You used a legacy 64×32 skin. Convert it to 64×64. |
| Skin resets to default on launch | The PNG was renamed, moved or deleted after you selected it. The name in `settings.json` must still match a file in the folder. |
| Whole body is one flat color | You saved a preview render, not the skin sheet. |

---

# Where everything lives

```
<game folder>\
  mods\
    thestalker-0.1.0-mc26.1.1.jar
    fabric-api-0.145.4+26.1.1.jar
  config\thestalker\
    settings.json          your settings, incl. skin choice (portable between worlds)
    skins\                 your skin PNGs
    rules.json             OPTIONAL override of the bundled balance data
    tiers.json             OPTIONAL override of the bundled tier table
    presets.json           OPTIONAL override / extra challenge presets
  saves\<world>\
    thestalker_state.json  tier, perks, memory, stolen items — per world
```

`rules.json` / `tiers.json` / `presets.json` are shipped inside the jar and read from there by
default. Dropping a copy in `config\thestalker\` overrides the bundled one, so you can rebalance
without rebuilding. The mod never writes to those three files.

# Playing it

- **K** — settings screen. Works with or without cheats.
- **The Stalker Enabled** — master switch at the top. Off means completely inert: nothing spawns,
  a live Stalker is removed, the HUD hides, nothing can be stolen. Your tier, perks and stolen items
  are kept and come back when you re-enable it.
- **Challenge Preset** — `CLASSIC`, `ROOKIE`, `RELENTLESS`, `NIGHTMARE`, `BOSS_RUSH`, `SPEEDRUN`,
  `STALKER_ONLY` (no theft). Hand-tweaking any knob flips the label to `CUSTOM`.

Commands (need cheats — the **K** keybind does not):

```
/stalker status          current tier, mode, perks, stolen items
/stalker settings        print the live settings
/stalker preset <id>     switch challenge preset
/stalker spawn           clear the respawn timer — it comes now
/stalker despawn         remove the live one
/stalker tier <n>        jump to a tier
/stalker reset           wipe tier, perks and memory
```

# Building for a different Minecraft version

```powershell
python tools/build-for.py --list          # what Fabric supports right now
python tools/build-for.py 26.2            # build for 26.2
python tools/build-for.py 26.1.2 --range ">=26.1.2 <26.2"
```

The script always produces a *correctly pinned* build, but it can't invent source compatibility.
26.1+ is unobfuscated and Mojang reorganises packages between releases, so if the target moved
something the mod touches, the compile fails and the script prints the offending lines. Those are
always in `mc/` or the two entrypoints — `core/` never needs to change. `CLAUDE.md` lists the known
drift points.

# Install troubleshooting

| symptom | cause |
|---|---|
| `requires minecraft ~26.1.1` on startup | Wrong game version, or the jars landed in a `mods` folder shared with another profile. Give the profile its own game directory. |
| The Stalker missing from the mod list | Fabric API isn't in `mods\`, or you launched the vanilla profile instead of the Fabric one. |
| Game won't start at all | Another mod in the folder targets a different Minecraft version. Remove everything but `thestalker` + `fabric-api` and add mods back one at a time. |
| Gradle build fails immediately | `JAVA_HOME` points at a JDK older than 25. |
| It never shows up in game | Default first spawn is **day 3**, and it's fully dormant on **Peaceful**. Use `/stalker spawn`. |
| `/stalker` is an unknown command | The world was created without cheats. Use **K** for settings, or open to LAN with cheats on. |
| No HUD widget | Master switch is off, or another HUD mod is drawing over the top-right corner. |
