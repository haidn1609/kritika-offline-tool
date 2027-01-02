#!/bin/bash
# Build mod "Fix training" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . trainfix TrainFixPatch modtool.trainfix.Patcher src/org/jfzr/modfix/TrainFix.java
