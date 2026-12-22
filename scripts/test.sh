#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/home/aznic/Environment/zulu21.50.19-ca-fx-jdk21.0.11-linux_x64}"
JAVA="$JAVA_HOME/bin/java"

"$PROJECT_DIR/scripts/build.sh"

echo "[TEST] 运行自动化业务与车牌识别测试套件..."
"$JAVA" \
  -Dfile.encoding=UTF-8 \
  -Djava.awt.headless=true \
  -cp "$PROJECT_DIR/out:$PROJECT_DIR/out-test:$PROJECT_DIR/lib/*" \
  com.parking.SelfTestRunner
