#!/bin/zsh
# Vanilla 1.8.9 against Gooseify, with and without its speed mods: three rounds in two saved worlds, one after another.
# About 17 minutes. Leave the computer alone while it runs, or the numbers move.
#
#   node tools/bench/worlds.mjs > worlds.txt && node tools/playtest.mjs worlds.txt <folder> 300     once, to make the worlds
#   zsh tools/bench/run.sh > results.txt && node site/bench.mjs results.txt
cd "${0:A:h}/../.."
export PLAYTEST_INSTALLED=1
data=launcher/src-tauri/target/playtest
speed=(argentum argentum-extras cera sarcio asynclogger exploint slipstream)

# Turns the speed mods on or off, the way the launcher's switches do. Dynamic FPS only matters in the background.
mods() {
  python3 - "$data/mods.json" "$1" $speed <<'P'
import json, sys
path, state, *speed = sys.argv[1:]
mods = json.load(open(path))
mods["overrides"] = {"dynamic_fps": False} | ({} if state == "on" else {m: False for m in speed})
json.dump(mods, open(path, "w"))
P
}

for round in 1 2 3; do
  for scene in "void harness-void" "natural harness-2151901553968352745"; do
    name=${scene%% *}
    echo "round $round vanilla $(python3 tools/bench/vanilla.py ${scene##* } 20 15)"
    for state in off on; do
      mods $state
      echo "round $round $state $name $(node tools/playtest.mjs tools/bench/$name.txt tools/bench/build/pictures 80 2>&1 | grep -E "FPS $name|failed")"
    done
  done
done
