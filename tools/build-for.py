#!/usr/bin/env python3
"""
Build The Stalker for a given Minecraft version.

    python tools/build-for.py 26.1.1
    python tools/build-for.py 26.2
    python tools/build-for.py 26.1.2 --range ">=26.1.2 <26.2"
    python tools/build-for.py --list

It resolves the correct Fabric Loader and Fabric API for the target from
meta.fabricmc.net / maven.fabricmc.net, builds, and drops a version-stamped jar
in dist/.

WHAT THIS CAN AND CANNOT DO
---------------------------
It always produces a CORRECTLY PINNED build, but it cannot invent source
compatibility. Minecraft 26.1+ ships unobfuscated and Mojang reorganises
packages between releases (Zombie moved to ...monster.zombie.Zombie in 26.1,
ResourceLocation became Identifier, GuiGraphics became GuiGraphicsExtractor).
If the target version moved something this mod touches, the compile fails and
the errors are printed. That is a real answer, not a tooling bug: the adapter
code in mc/ needs updating for that version. core/ never needs to change.

There is deliberately no "one jar for every version". A jar declares the range
it was built for, so on a version it was not built for Fabric refuses it with a
clear message instead of crashing halfway through world load.
"""

import argparse
import json
import re
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
META_GAME = "https://meta.fabricmc.net/v2/versions/game"
META_LOADER = "https://meta.fabricmc.net/v2/versions/loader/{}"
API_META = ("https://maven.fabricmc.net/net/fabricmc/fabric-api/"
            "fabric-api/maven-metadata.xml")


def fetch(url: str, timeout: int = 30) -> bytes:
    with urllib.request.urlopen(url, timeout=timeout) as r:
        return r.read()


def game_versions():
    return json.loads(fetch(META_GAME))


def resolve_loader(mc: str) -> str:
    """Newest stable loader that supports this game version."""
    data = json.loads(fetch(META_LOADER.format(mc)))
    if not data:
        raise SystemExit(f"! Fabric has no loader builds for Minecraft {mc}")
    for entry in data:
        if entry["loader"].get("stable"):
            return entry["loader"]["version"]
    return data[0]["loader"]["version"]


def _key(v: str):
    """Sort 0.9.10 above 0.9.2 (numeric, not lexicographic)."""
    return [int(x) if x.isdigit() else x for x in re.split(r"[.\-+]", v)]


def resolve_api(mc: str) -> str:
    """Newest fabric-api build published for exactly this game version."""
    xml = fetch(API_META).decode("utf-8", "replace")
    all_versions = re.findall(r"<version>([^<]+)</version>", xml)
    exact = [v for v in all_versions if v.endswith("+" + mc)]
    if not exact:
        near = sorted({v.split("+", 1)[1] for v in all_versions if "+" in v},
                      key=_key)[-8:]
        raise SystemExit(
            f"! No Fabric API build exists for Minecraft {mc}.\n"
            f"  Fabric API targets seen recently: {', '.join(near)}\n"
            f"  Pass --api <version> to force one, but expect breakage.")
    return sorted(exact, key=_key)[-1]


def main() -> int:
    ap = argparse.ArgumentParser(description="Build The Stalker for a Minecraft version.")
    ap.add_argument("mc_version", nargs="?", help="e.g. 26.1.1")
    ap.add_argument("--loader", help="override Fabric Loader version")
    ap.add_argument("--api", help="override Fabric API version")
    ap.add_argument("--loom", help="override Loom version")
    ap.add_argument("--range", dest="mc_range",
                    help='fabric.mod.json minecraft range (default "~<version>")')
    ap.add_argument("--list", action="store_true",
                    help="list recent Minecraft versions Fabric supports")
    ap.add_argument("--dry-run", action="store_true",
                    help="resolve and print versions without building")
    ap.add_argument("--package", action="store_true",
                    help="also assemble a ready-to-install zip with matching Fabric API")
    args = ap.parse_args()

    if args.list:
        print("Recent versions Fabric supports (stable marked *):")
        for v in game_versions()[:25]:
            print(f"   {'*' if v['stable'] else ' '} {v['version']}")
        return 0

    if not args.mc_version:
        ap.error("give a Minecraft version, or --list")

    mc = args.mc_version
    known = {v["version"] for v in game_versions()}
    if mc not in known:
        print(f"! Fabric does not list Minecraft {mc}. Use --list to see valid targets.")
        return 2

    print(f"Resolving toolchain for Minecraft {mc} ...")
    loader = args.loader or resolve_loader(mc)
    api = args.api or resolve_api(mc)
    loom = args.loom or "1.17.19"
    mc_range = args.mc_range or f"~{mc}"

    print(f"   loader     {loader}")
    print(f"   fabric-api {api}")
    print(f"   loom       {loom}")
    print(f"   mod range  {mc_range}")
    if args.dry_run:
        return 0

    gradlew = ROOT / ("gradlew.bat" if sys.platform == "win32" else "gradlew")
    cmd = [
        str(gradlew), "clean", "stampedJar", "--console=plain",
        f"-Pminecraft_version={mc}",
        f"-Ploader_version={loader}",
        f"-Pfabric_version={api}",
        f"-Ploom_version={loom}",
        f"-Pmc_range={mc_range}",
    ]
    print("\n$ " + " ".join(cmd[1:]) + "\n")
    proc = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True)
    out = proc.stdout + proc.stderr

    if proc.returncode == 0:
        jar = ROOT / "dist" / f"thestalker-{mod_version()}-mc{mc}.jar"
        print(f"BUILD OK -> {jar}")
        print(f"   {jar.stat().st_size:,} bytes" if jar.exists() else "   (jar not found?)")
        if args.package:
            sys.path.insert(0, str(Path(__file__).resolve().parent))
            import package_lib
            package_lib.build(mc, loader, api, jar, mod_version())
        return 0

    print("BUILD FAILED for Minecraft " + mc)
    errors = [l for l in out.splitlines() if "error:" in l or "FAILURE:" in l]
    if errors:
        print("\nFirst errors (these are the mc/ adapter points that moved):")
        for line in errors[:25]:
            print("   " + line.strip())
        print("\nEverything above is in mc/ or the two entrypoints. core/ does not "
              "need to change -- that is the point of the split.")
    else:
        print(out[-3000:])
    return 1


def mod_version() -> str:
    text = (ROOT / "gradle.properties").read_text(encoding="utf-8")
    m = re.search(r"^mod_version=(.+)$", text, re.M)
    return m.group(1).strip() if m else "0.0.0"


if __name__ == "__main__":
    sys.exit(main())
