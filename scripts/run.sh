#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/home/aznic/Environment/zulu21.50.19-ca-fx-jdk21.0.11-linux_x64}"
JAVA="$JAVA_HOME/bin/java"

if [ ! -d "$PROJECT_DIR/out" ]; then
  "$PROJECT_DIR/scripts/build.sh"
fi

echo "[RUN] 启动智慧星城停车场管理系统..."
exec "$JAVA" \
  -Dfile.encoding=UTF-8 \
  -Dparking.home="$PROJECT_DIR" \
  -cp "$PROJECT_DIR/out:$PROJECT_DIR/lib/*" \
  com.parking.MainLauncher "$@"
