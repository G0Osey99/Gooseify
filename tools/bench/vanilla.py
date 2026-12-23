#!/usr/bin/env python3
"""Measures Mojang's 1.8.9 in one of the playtest's saved worlds. See tools/bench/run.sh.

    python3 tools/bench/vanilla.py <saved world> <warm-up seconds> <seconds> [-Dpicture=<folder> -Dyaw=<n> -Dpitch=<n>]

Uses the files the Minecraft launcher and Gradle have already downloaded, and a Java 8 given as JAVA8.
macOS only. The world is copied first, so the original stays as it was.
"""
import glob
import json
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / "tools/bench/build"
PLAYTEST = ROOT / "launcher/src-tauri/target/playtest"
MINECRAFT = Path.home() / "Library/Application Support/minecraft"
GRADLE = Path.home() / ".gradle/caches/modules-2/files-2.1"
JAVA = Path(os.environ.get("JAVA8") or subprocess.run(["/usr/libexec/java_home", "-v", "1.8"], capture_output=True, text=True).stdout.strip()) / "bin"
# What Mojang's launcher passes for 1.8.9.
MEMORY = "-Xmx2G -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M".split()


def find(path: str) -> str:
    own = MINECRAFT / "libraries" / path
    found = [str(own)] if own.exists() else glob.glob(f"{GRADLE}/*/*/*/*/{Path(path).name}")
    if not found:
        sys.exit(f"Missing {path}. Start 1.8.9 once from the Minecraft launcher")
    return found[0]


def libraries() -> list[str]:
    version = json.loads((MINECRAFT / "versions/1.8.9/1.8.9.json").read_text())
    jars = []
    for library in version["libraries"]:
        allowed = "rules" not in library
        for rule in library.get("rules", []):
            if rule.get("os", {}).get("name", "osx") == "osx":
                allowed = rule["action"] == "allow"
        if not allowed:
            continue
        downloads = library["downloads"]
        if "artifact" in downloads:
            jars.append(find(downloads["artifact"]["path"]))
        natives = downloads.get("classifiers", {}).get(library.get("natives", {}).get("osx"))
        if natives:
            with zipfile.ZipFile(find(natives["path"])) as jar:
                jar.extractall(WORK / "natives", [n for n in jar.namelist() if not n.startswith("META-INF")])
    return jars


def unsigned() -> str:
    """The game without its signature, or Java refuses our class beside it. Every class is the same."""
    out = WORK / "1.8.9.jar"
    if not out.exists():
        with zipfile.ZipFile(MINECRAFT / "versions/1.8.9/1.8.9.jar") as jar, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as copy:
            for entry in jar.infolist():
                if not entry.filename.startswith("META-INF/"):
                    copy.writestr(entry, jar.read(entry))
    return str(out)


def main() -> None:
    world, warm, seconds, *options = sys.argv[1:]
    game = WORK / "game"
    shutil.rmtree(game, ignore_errors=True)
    shutil.copytree(PLAYTEST / "game/saves" / world, game / "saves" / world)
    shutil.copy(PLAYTEST / "game/options.txt", game)
    classes = [str(WORK / "classes"), *libraries(), unsigned()]
    (WORK / "classes").mkdir(exist_ok=True)
    subprocess.run([JAVA / "javac", "-nowarn", "-cp", ":".join(classes), "-d", classes[0], ROOT / "tools/bench/VanillaBench.java"], check=True)
    # A picture is for looking at, so it is larger than the window that gets measured.
    size = ["1720", "1000"] if any(o.startswith("-Dpicture") for o in options) else ["1280", "720"]
    run = subprocess.run(
        [JAVA / "java", "-Xdock:name=VanillaBench", *MEMORY, *options, f"-Djava.library.path={WORK / 'natives'}", "-cp", ":".join(classes), "VanillaBench",
         world, warm, seconds, "36", "--username", "Player", "--version", "1.8.9", "--gameDir", game, "--assetsDir", PLAYTEST / "assets",
         "--assetIndex", "1.8", "--accessToken", "0", "--userProperties", "{}", "--width", size[0], "--height", size[1]],
        cwd=WORK, capture_output=True, text=True, timeout=int(warm) + int(seconds) + 90)
    lines = [line for line in run.stdout.splitlines() if "[bench]" in line]
    if not lines and not any(o.startswith("-Dpicture") for o in options):
        sys.exit(run.stdout[-1500:] + run.stderr[-1500:])
    print(world, *lines)


main()
