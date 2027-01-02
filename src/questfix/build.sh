#!/bin/bash
# Build mod "Fix crash main quest" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . questfix QuestFixPatch modtool.questfix.Patcher src/org/jfzr/modfix/QuestFix.java
