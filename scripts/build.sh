#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/home/aznic/Environment/zulu21.50.19-ca-fx-jdk21.0.11-linux_x64}"
JAVAC="$JAVA_HOME/bin/javac"

if [ ! -x "$JAVAC" ]; then
  echo "[ERROR] 未找到 javac: $JAVAC"
  exit 1
fi

OUT_DIR="$PROJECT_DIR/out"
TEST_OUT_DIR="$PROJECT_DIR/out-test"
mkdir -p "$OUT_DIR" "$TEST_OUT_DIR"

SRC_FILES=$(find "$PROJECT_DIR/src" -name "*.java" | sort)
CP="$PROJECT_DIR/lib/*"

echo "[BUILD] 编译主程序源码..."
"$JAVAC" -encoding UTF-8 -cp "$CP" -d "$OUT_DIR" $SRC_FILES

TEST_FILES=$(find "$PROJECT_DIR/test" -name "*.java" | sort)
if [ -n "$TEST_FILES" ]; then
  echo "[BUILD] 编译自动化测试..."
  "$JAVAC" -encoding UTF-8 -cp "$OUT_DIR:$CP" -d "$TEST_OUT_DIR" $TEST_FILES
fi

echo "[BUILD] 编译完成！输出目录: $OUT_DIR"
