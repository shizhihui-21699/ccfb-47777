#!/usr/bin/env bash
# 启动拍摄通告系统：http://localhost:18090
# 端口可用 SERVER_PORT=8080 ./run.sh 覆盖
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${JAVA_HOME:-}" ] && [ -x /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin/java ]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi

JAR="target/callsheet-1.0.0.jar"
if [ ! -f "$JAR" ]; then
  echo "jar 不存在，先执行 ./build.sh"
  exit 1
fi

if [ -n "${JAVA_HOME:-}" ]; then JAVA_BIN="$JAVA_HOME/bin/java"; else JAVA_BIN="java"; fi

PORT="${SERVER_PORT:-18090}"
echo "启动拍摄通告系统： http://localhost:${PORT}"
exec "$JAVA_BIN" -jar "$JAR" --server.port="$PORT"
