#!/bin/bash
# Build mod "Fix open card" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . cardfix CardFixPatch modtool.cardfix.Patcher src/org/jfzr/data/dao/CardFix.java
