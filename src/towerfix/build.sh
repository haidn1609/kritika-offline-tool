#!/bin/bash
# Build mod "Fix tower reward" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . towerfix TowerFixPatch modtool.towerfix.Patcher src/org/jfzr/protocol/TowerFix.java
