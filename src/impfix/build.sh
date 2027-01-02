#!/bin/bash
# Build mod "Fix use imprint item" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . impfix ImpFixPatch modtool.impfix.Patcher src/org/jfzr/feature/ImpFix.java
