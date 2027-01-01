#!/bin/bash
# Build mod "Fix expand inventory": InvFix.class (chạy trong server) + patcher ASM -> invfix.jar -> nhúng vào InvFixPatch.exe
set -e
cd "$(dirname "$0")"
JDK=/c/Users/Admin/.jdks/corretto-19.0.2/bin
D=../../deps/java
SER=../../../jifeng/bin32/ser
rm -rf out; mkdir -p out/fix out/pat/payload
$JDK/java -jar $D/ecj.jar -17 -nowarn -cp "$SER/app/server.jar;$SER/app/lib/slf4j-api-2.0.13.jar" -d out/fix src/org/jfzr/modfix/InvFix.java
$JDK/java -jar $D/ecj.jar -17 -nowarn -cp "$D/asm-9.11.1.jar;$D/asm-tree-9.11.1.jar" -d out/pat src/modtool/invfix/Patcher.java
cp out/fix/org/jfzr/modfix/InvFix.class out/pat/payload/
(cd out/pat && $JDK/jar xf ../../$D/asm-9.11.1.jar && $JDK/jar xf ../../$D/asm-tree-9.11.1.jar && rm -rf META-INF)
printf "Main-Class: modtool.invfix.Patcher\n" > out/man.txt
$JDK/jar cfm out/invfix.jar out/man.txt -C out/pat .
MSYS_NO_PATHCONV=1 /c/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe -nologo -target:exe -optimize -out:InvFixPatch.exe '-resource:out\invfix.jar,invfix.jar' InvFixPatch.cs
ls -la InvFixPatch.exe
