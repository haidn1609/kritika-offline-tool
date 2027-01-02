#!/bin/bash
# Build mod "Fix add skill point awk" (dùng khung chung ../jarhook)
set -e
cd "$(dirname "$0")"
bash ../jarhook/build_hook.sh . awkpoint AwkPointPatch modtool.awkpoint.Patcher src/org/jfzr/modfix/AwkPoint.java
