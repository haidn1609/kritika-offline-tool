#!/bin/bash
# Build mod "Fix pet" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . petfix PetFixPatch modtool.petfix.Patcher src/org/jfzr/modfix/PetFix.java src/org/jfzr/protocol/PetFixWire.java
