#!/usr/bin/env bash
# 一键启动「影视拍摄通告单排期系统」：
#   1) 构建 Vue 前端到 frontend/dist（若已存在且未加 --build 可跳过依赖安装）
#   2) 启动 Spring Boot 后端，自动托管 frontend/dist，浏览器打开 http://localhost:${PORT:-8080}
#
# 用法：
#   ./run.sh              # 首次会 npm install + build，然后启动后端（端口 8080）
#   PORT=8090 ./run.sh    # 8080 被占用时换端口
#   ./run.sh --no-build   # 跳过前端构建（假定 frontend/dist 已存在）
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PORT="${PORT:-8080}"
DO_BUILD=1
for arg in "$@"; do
  case "$arg" in
    --no-build) DO_BUILD=0 ;;
  esac
done

# 选择 JDK 17（Homebrew 常见路径），若系统默认 java 可用也可直接用。
if [ -z "${JAVA_HOME:-}" ]; then
  if [ -d "/opt/homebrew/opt/openjdk@17" ]; then
    export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
  elif [ -d "/usr/lib/jvm/java-17-openjdk" ]; then
    export JAVA_HOME="/usr/lib/jvm/java-17-openjdk"
  fi
fi
echo "使用 JAVA_HOME=${JAVA_HOME:-（系统默认）}，端口=${PORT}"

if [ "$DO_BUILD" -eq 1 ]; then
  echo "==> 构建前端 (Vue 3 + Vite)"
  cd "$ROOT/frontend"
  if [ ! -d node_modules ]; then
    npm install --no-audit --no-fund
  fi
  npm run build
fi

if [ ! -d "$ROOT/frontend/dist" ]; then
  echo "错误：frontend/dist 不存在，请先在 frontend 目录执行 npm install && npm run build" >&2
  exit 1
fi

echo "==> 启动后端 Spring Boot（静态资源目录 ../frontend/dist 由 application.yml 配置）"
cd "$ROOT/backend"
exec mvn spring-boot:run -Dspring-boot.run.arguments="--server.port=${PORT}"
