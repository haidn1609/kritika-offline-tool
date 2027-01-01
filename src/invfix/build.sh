#!/bin/bash
# Build mod "Fix expand inventory" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . invfix InvFixPatch modtool.invfix.Patcher src/org/jfzr/modfix/InvFix.java
