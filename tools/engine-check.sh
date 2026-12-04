#!/usr/bin/env bash
# 引擎离线自检：只编译 domain/engine/seed 与 tools/EngineCheck.java（不依赖 Spring），
# 运行后打印排期指标、约束断言与三策略对比。
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -z "${JAVA_HOME:-}" ] && [ -x /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin/javac ]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/javac}"; JAVAC="${JAVAC:-javac}"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/java}"; JAVA="${JAVA:-java}"

OUT="/tmp/cc-engine-check"
rm -rf "$OUT"; mkdir -p "$OUT"
find src/main/java/com/chaopai/callsheet/domain \
     src/main/java/com/chaopai/callsheet/engine \
     src/main/java/com/chaopai/callsheet/seed -name '*.java' > "$OUT/srcs.txt"
echo "tools/EngineCheck.java" >> "$OUT/srcs.txt"
"$JAVAC" -encoding UTF-8 -d "$OUT" @"$OUT/srcs.txt"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$OUT" EngineCheck
