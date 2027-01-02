#!/bin/bash
# Build mod "Fix essence" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . essfix EssFixPatch modtool.essfix.Patcher src/org/jfzr/data/dao/EssFix.java
