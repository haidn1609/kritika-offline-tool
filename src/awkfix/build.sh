#!/bin/bash
# Build mod "Fix awk" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . awkfix AwkFixPatch modtool.awkfix.Patcher src/org/jfzr/data/dao/AwkFix.java
