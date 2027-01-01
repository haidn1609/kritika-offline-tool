#!/bin/bash
# Build mod "Fix class changer" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . classfix ClassFixPatch modtool.classfix.Patcher src/org/jfzr/modfix/ClassFix.java
