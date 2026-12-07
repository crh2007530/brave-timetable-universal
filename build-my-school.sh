#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f "./school.json" ]; then
  echo "未找到根目录 school.json" >&2
  exit 1
fi

if [ -z "${JAVA_HOME:-}" ] || [ -z "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ]; then
  echo "未检测到本机 JDK 21 或 Android SDK。"
  echo "推荐直接把改好的 school.json 推送到你的 GitHub Fork 仓库，GitHub Actions 会免费云端编译专属 APK！"
  exit 1
fi

SCHOOL_ID=$(python3 -c 'import json,re; d=json.load(open("school.json",encoding="utf-8")); s=re.sub("[^a-z0-9]","",d.get("id","universal").lower()); print(s if s and s[0].isalpha() else ("s"+s if s else "universal"))')
echo "=== 正在为 school.json ($SCHOOL_ID) 构建专属 APK ==="

./gradlew :androidApp:assembleDebug --no-daemon

APK=$(ls -t androidApp/build/outputs/apk/debug/*arm64-v8a*.apk | head -n 1)
OUT="./brave-timetable-${SCHOOL_ID}-arm64.apk"
cp -f "$APK" "$OUT"
echo "=== 构建成功：$OUT ==="
