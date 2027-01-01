#!/bin/bash
# Build một mod hook vá server.jar: bash build_hook.sh <thư mục mod> <mod id> <ExeName> <MainClass> <java server-side...>
# Thư mục mod chứa: src/ (java patcher + java server-side), <ExeName>.cs
set -e
MOD=$(cd "$1" && pwd -W); ID=$2; EXE=$3; MAIN=$4; shift 4
HERE=$(cd "$(dirname "$0")" && pwd -W)
JDK=/c/Users/Admin/.jdks/corretto-19.0.2/bin
D=$HERE/../../deps/java
SER=$HERE/../../../jifeng/bin32/ser
cd "$MOD"
rm -rf out; mkdir -p out/fix out/pat/payload
# class chạy trong server (biên dịch với server.jar)
$JDK/java -jar $D/ecj.jar -17 -nowarn -cp "$SER/app/server.jar;$SER/app/lib/slf4j-api-2.0.13.jar;$SER/app/lib/netty-common-4.2.5.Final.jar;$SER/app/lib/netty-transport-4.2.5.Final.jar" -d out/fix "$@"
# patcher + khung JarHook
$JDK/java -jar $D/ecj.jar -17 -nowarn -cp "$D/asm-9.11.1.jar;$D/asm-tree-9.11.1.jar" -d out/pat $HERE/src/modtool/jarhook/JarHook.java $(find src/modtool -name "*.java")
cp -r out/fix/. out/pat/payload/ && (cd out/fix && find . -name "*.class" | sed "s#^\./##" > ../pat/payload/list.txt)
(cd out/pat && $JDK/jar xf $D/asm-9.11.1.jar && $JDK/jar xf $D/asm-tree-9.11.1.jar && rm -rf META-INF module-info.class)
printf "$ID" > out/id.txt
printf "Main-Class: $MAIN\n" > out/man.txt
$JDK/jar cfm out/hook.jar out/man.txt -C out/pat .
MSYS_NO_PATHCONV=1 /c/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe -nologo -target:exe -optimize -out:$EXE.exe '-resource:out\hook.jar,hook.jar' '-resource:out\id.txt,id.txt' "$(cygpath -w "$HERE/HookRunner.cs")"
ls -la $EXE.exe
