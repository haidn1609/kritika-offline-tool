#!/bin/bash
# Build mod "Cogwheel's Gear Labyrinth" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . cogwheel CogwheelPatch modtool.cogwheel.Patcher src/org/jfzr/modfix/CogFix.java
