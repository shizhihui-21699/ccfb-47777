#!/usr/bin/env bash
# 构建拍摄通告系统后端（需要 JDK 17+ 与 Maven；优先使用 Homebrew 的 openjdk@17）
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${JAVA_HOME:-}" ] && [ -x /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin/javac ]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
echo "Using JAVA_HOME=${JAVA_HOME:-（系统默认 java）}"
if [ -n "${JAVA_HOME:-}" ]; then "$JAVA_HOME/bin/java" -version 2>&1 | head -1 || true; else java -version 2>&1 | head -1 || true; fi

mvn -q -DskipTests package
echo "Build OK -> target/callsheet-1.0.0.jar"
