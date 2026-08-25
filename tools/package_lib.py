"""Assemble a ready-to-install zip for one Minecraft target.

Called by build-for.py --package. Downloads the exact Fabric API build that
matches the target (cached in dist/_cache) so the zip is self-sufficient.
"""

import hashlib
import shutil
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist"
CACHE = DIST / "_cache"
API_URL = ("https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/"
           "{v}/fabric-api-{v}.jar")


def _fetch_api(api_version: str) -> Path:
    CACHE.mkdir(parents=True, exist_ok=True)
    dest = CACHE / f"fabric-api-{api_version}.jar"
    if dest.exists() and dest.stat().st_size > 0:
        return dest
    url = API_URL.format(v=urllib.parse.quote(api_version, safe=""))
    print(f"   fetching {url}")
    with urllib.request.urlopen(url, timeout=180) as r, open(dest, "wb") as f:
        shutil.copyfileobj(r, f)
    # Maven publishes a .sha1 next to every artifact; verify rather than trust.
    try:
        with urllib.request.urlopen(url + ".sha1", timeout=60) as r:
            want = r.read().decode().split()[0].strip()
        got = hashlib.sha1(dest.read_bytes()).hexdigest()
        print(f"   sha1 {'OK' if got == want else 'MISMATCH'}")
        if got != want:
            dest.unlink(missing_ok=True)
            raise SystemExit("! Fabric API download failed checksum verification")
    except SystemExit:
        raise
    except Exception as e:
        print(f"   (sha1 check skipped: {e})")
    return dest


def build(mc: str, loader: str, api: str, mod_jar: Path, mod_version: str) -> Path:
    import urllib.parse  # noqa: F401  (used via the module-level import below)

    name = f"TheStalker-{mod_version}-mc{mc}"
    stage = DIST / name
    if stage.exists():
        shutil.rmtree(stage)
    (stage / "mods").mkdir(parents=True)
    (stage / "config" / "thestalker" / "skins").mkdir(parents=True)

    api_jar = _fetch_api(api)
    shutil.copy2(mod_jar, stage / "mods" / mod_jar.name)
    shutil.copy2(api_jar, stage / "mods" / api_jar.name)

    (stage / "config" / "thestalker" / "skins" / "README.txt").write_text(
        "Drop ordinary Minecraft skin PNGs here, then pick one in the settings\n"
        "screen (key K, or Mods > The Stalker > Config) under \"Appearance\" and\n"
        "press \"Rescan Skins Folder\".\n\n"
        "  * 64x64 is the normal modern format and works as-is.\n"
        "  * HD skins (128x128, 256x256, ...) work too.\n"
        "  * Old 64x32 skins are converted, but arms and legs become mirrored\n"
        "    copies because that format has no separate left limbs.\n\n"
        "If a skin uses Alex-style 3px arms, turn on \"Slim Arms (Alex)\".\n",
        encoding="utf-8")

    (stage / "INSTALL.txt").write_text(f"""THE STALKER  v{mod_version}
Built for Minecraft Java {mc} (Fabric)

REQUIREMENTS
  Minecraft     {mc}   (this jar declares ~{mc} and will refuse anything else)
  Fabric Loader {loader} or newer
  Fabric API    {api}   (included in mods/)
  Java          25+     (the launcher supplies this)

INSTALL
  1. Install Fabric Loader for {mc}:  https://fabricmc.net/use/installer/
     Choose the Client tab, Minecraft Version {mc}, then Install.

  2. RECOMMENDED: in the launcher, edit the new profile and give it its own
     "Game Directory". Profiles sharing the default .minecraft also share its
     mods folder, and these jars are {mc}-only, so any other Fabric profile
     would fail to start with them present.

  3. Copy BOTH jars from mods/ into that game folder's mods/ folder.

  4. Optional: copy the config/ folder in too, so you can drop a skin in
     before first launch. The mod creates it on first run anyway.

  5. Launch. First run downloads vanilla {mc}, so give it a minute.

USING IT
  * Press K for settings, or use Mod Menu (Mods > The Stalker > Config) if you
    have it installed. Mod Menu is optional; the mod works fine without it.
  * "The Stalker Enabled" at the top of the settings screen is a master switch.
    Turn it off and the mod is completely inert -- nothing spawns, any live
    Stalker is removed, the HUD hides, nothing can be stolen. Your tier, perks
    and stolen items are preserved and return when you switch it back on.
  * Challenge Preset picks the difficulty flavour: Classic, Rookie, Relentless,
    Nightmare, Boss Rush, Speedrun Pressure, No Theft.
  * Appearance > Skin lists PNGs in config/thestalker/skins/.
  * It first appears on day 3 by default. Create the world WITH CHEATS and use
    /stalker spawn to test immediately.

COMMANDS (need cheats; the K keybind works regardless)
  /stalker status | settings | preset <name> | spawn | despawn | tier <n> | reset

WHERE THINGS LIVE
  <game folder>/config/thestalker/settings.json   your settings (portable)
  <game folder>/config/thestalker/skins/          skin PNGs
  <world folder>/thestalker_state.json            tier, perks, stolen items

TROUBLESHOOTING
  "requires minecraft ~{mc}"   -> wrong game version, or the jars landed in a
                                  shared mods folder used by another profile.
  Mod missing from the list    -> Fabric API not in mods/, or you launched a
                                  vanilla profile instead of the Fabric one.
  Skin not listed              -> must be a .png directly in the skins folder;
                                  press "Rescan Skins Folder".
  It never appears             -> default first spawn is day 3, and it is fully
                                  dormant on Peaceful. Use /stalker spawn.
""", encoding="utf-8")

    zip_path = DIST / f"{name}.zip"
    zip_path.unlink(missing_ok=True)
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
        for f in sorted(stage.rglob("*")):
            if f.is_file():
                z.write(f, str(Path(name) / f.relative_to(stage)))

    print(f"PACKAGE OK -> {zip_path}")
    print(f"   {zip_path.stat().st_size:,} bytes")
    return zip_path


import urllib.parse  # noqa: E402  (needed by _fetch_api)
