#!/bin/bash
# 16 类识别填充回归测试（纯 JVM，直接编译工程里的真实源码）
# 依赖：JDK 17+、Kotlin 编译器（kotlin-compiler-embeddable）、kotlin-stdlib、
#       javax.inject、kotlinx-coroutines-core-jvm。脚本会自动在 ~/.gradle 缓存里查找。
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
PROJ="$(cd "$HERE/../.." && pwd)/app/src/main/java/com/example/memonow"
M2="${GRADLE_CACHE:-$HOME/.gradle/caches/modules-2/files-2.1}"
WORK="$HERE/.work"; SRC="$WORK/src"; OUT="$WORK/out"
mkdir -p "$SRC"
cp "$PROJ/model/Card.kt" "$SRC/Card.kt"
cp "$PROJ/model/CardEdit.kt" "$SRC/CardEdit.kt"
cp "$PROJ/extraction/TextParser.kt" "$SRC/TextParser.kt"
cp "$PROJ/extraction/CourierParser.kt" "$SRC/CourierParser.kt"
cp "$PROJ/extraction/SmartParser.kt" "$SRC/SmartParser.kt"
cp "$PROJ/intake/EntityExtractor.kt" "$SRC/EntityExtractor.kt"
cp "$PROJ/intake/NotificationText.kt" "$SRC/NotificationText.kt"
cp "$PROJ/intake/OcrTextCleaner.kt" "$SRC/OcrTextCleaner.kt"
cp "$PROJ/intake/SmsIntake.kt" "$SRC/SmsIntake.kt"
# B03/B05 回归需要：真实 DraftRecognizer（此前漏编译）与短信入库链路（CardDao / CardRepository / CardEntity）
cp "$PROJ/intake/DraftRecognizer.kt" "$SRC/DraftRecognizer.kt"
cp "$PROJ/data/CardEntity.kt" "$SRC/CardEntity.kt"
cp "$PROJ/data/CardDao.kt" "$SRC/CardDao.kt"
cp "$PROJ/data/CardRepository.kt" "$SRC/CardRepository.kt"
cp "$HERE"/stubs/Stub*.kt "$SRC/"
cp "$HERE/src/Main.kt" "$HERE/src/Integration.kt" "$HERE/src/EditTest.kt" "$HERE/src/TitleTest.kt" "$HERE/src/NoticeFixTest.kt" "$HERE/src/RealSmsTest.kt" "$HERE/src/OcrNoiseTest.kt" "$HERE/src/CourierTest.kt" "$HERE/src/SmsRuleTest.kt" "$HERE/src/FullFixRegression.kt" "$SRC/"

COMPILER_CP=$(find "$M2/org.jetbrains.kotlin" "$M2/org.jetbrains.kotlinx" "$M2/org.jetbrains.intellij.deps" "$M2/org.jetbrains/annotations" -name "*.jar" 2>/dev/null | sort | tr '\n' ':')
STDLIB=$(find "$M2/org.jetbrains.kotlin/kotlin-stdlib" -name "kotlin-stdlib-2.0.21.jar" 2>/dev/null | head -1)
[ -z "$STDLIB" ] && STDLIB=$(find "$M2/org.jetbrains.kotlin/kotlin-stdlib" -name "*.jar" 2>/dev/null | sort | tail -1)
INJECT=$(find "$M2/javax.inject" -name "*.jar" 2>/dev/null | head -1)
COROUTINES=$(find "$M2/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm" -name "*.jar" 2>/dev/null | sort | tail -1)
SER_JSON=$(find "$M2/org.jetbrains.kotlinx/kotlinx-serialization-json-jvm" -name "*.jar" 2>/dev/null | sort | tail -1)
SER_CORE=$(find "$M2/org.jetbrains.kotlinx/kotlinx-serialization-core-jvm" -name "*.jar" 2>/dev/null | sort | tail -1)
RUNTIME_CP="$STDLIB:$INJECT:$COROUTINES:$SER_JSON:$SER_CORE"

rm -rf "$OUT"; mkdir -p "$OUT"
java -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 17 -classpath "$RUNTIME_CP" -d "$OUT" \
  "$SRC/Card.kt" "$SRC/CardEdit.kt" "$SRC/TextParser.kt" "$SRC/CourierParser.kt" "$SRC/EntityExtractor.kt" "$SRC/SmartParser.kt" "$SRC/NotificationText.kt" "$SRC/OcrTextCleaner.kt" "$SRC/SmsIntake.kt" "$SRC/DraftRecognizer.kt" "$SRC/CardEntity.kt" "$SRC/CardDao.kt" "$SRC/CardRepository.kt" \
  "$SRC/StubAndroid.kt" "$SRC/StubNet.kt" "$SRC/StubHilt.kt" "$SRC/StubApp.kt" "$SRC/StubOcr.kt" "$SRC/StubRoom.kt" "$SRC/StubSchedule.kt" \
  "$SRC/Main.kt" "$SRC/Integration.kt" "$SRC/EditTest.kt" "$SRC/TitleTest.kt" "$SRC/NoticeFixTest.kt" "$SRC/RealSmsTest.kt" "$SRC/OcrNoiseTest.kt" "$SRC/CourierTest.kt" "$SRC/SmsRuleTest.kt" "$SRC/FullFixRegression.kt" 2>&1 | grep -vE "^warning: unable to find|^info: kotlinc" || true
echo "########## 16 类字段填充回归 ##########"
java -cp "$OUT:$RUNTIME_CP" test.ParserTest
echo ""
echo "########## 集成链路 ##########"
java -cp "$OUT:$RUNTIME_CP" test.IntegrationTest
echo ""
echo "########## 修改卡片语义 ##########"
java -cp "$OUT:$RUNTIME_CP" test.EditTest
echo ""
echo "########## 16 类标题推导 ##########"
java -cp "$OUT:$RUNTIME_CP" test.TitleTest
echo ""
echo "########## OCR 取件码净化 / 短信通知正文 ##########"
java -cp "$OUT:$RUNTIME_CP" test.NoticeFixTest
echo ""
echo "########## 用户真实快递短信 / 网络公开模板 ##########"
java -cp "$OUT:$RUNTIME_CP" test.RealSmsTest
echo ""
echo "########## 整屏 OCR 噪声清洗 / 取件码兜底收紧 ##########"
java -cp "$OUT:$RUNTIME_CP" test.OcrNoiseTest
echo ""
echo "########## 快递公司名称 → 卡片标题 ##########"
java -cp "$OUT:$RUNTIME_CP" test.CourierTest
echo ""
echo "########## 短信实时识别 / 规则扩容 / 去重 ##########"
java -cp "$OUT:$RUNTIME_CP" test.SmsRuleTest

echo ""
echo "########## B01–B13 全修固化回归（21 后端样本 + 48 类样本 + 契约 + UI 源码级） ##########"
java -Dproj.src="$PROJ" -cp "$OUT:$RUNTIME_CP" test.FullFixRegression
