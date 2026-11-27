#!/usr/bin/env bash
# 离线构建可运行的 fat jar（对齐正式发布版 app.jar 的布局）。
#
# 为什么不用 maven-assembly / shade / javafx:jlink：这些插件在本机 ~/.m2 里都没有缓存，
# 离线拿不到（连 maven-jar-plugin:3.5.0 都缺，`mvn -o package` 直接失败）。
# 而正式版的 app.jar 就是把依赖平铺进单个 jar + Main-Class 的普通 fat jar，
# JDK 自带的 `jar` 工具完全能复刻，零新增依赖。
#
# Main-Class 用 com.sojourners.chess.Main 而不是 App：Main 故意不 extends Application
# （只调 Application.launch(App.class)），这样 `java -jar` 才不会撞
# "JavaFX runtime components are missing" 那道检查。
set -euo pipefail

cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-E:/yxxxxxzb/tools/jdk-21}"
# bash 的 PATH 用 MSYS 风格 /e/...，Windows 风格在 Git Bash 里找不到可执行文件（同 verify.sh）。
export PATH="$JAVA_HOME/bin:/e/yxxxxxzb/tools/maven-3.9.16/bin:$PATH"
export MAVEN_OPTS="${MAVEN_OPTS:-} -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dfile.encoding=UTF-8"
JAR="$JAVA_HOME/bin/jar"
if [ -z "${M2:-}" ]; then
  M2="D:/CodexCaches/xiangqi-studio/maven"
  [ -d "$M2" ] || M2="$USERPROFILE/.m2/repository"
fi
J="$M2/org/openjfx"
JV=23.0.1

mvn -o -B "-Dmaven.repo.local=$M2" compile

STAGE=target/fat-stage
rm -rf "$STAGE" && mkdir -p "$STAGE"
cp -r target/classes/. "$STAGE/"

# pom.xml 里 compile 作用域的依赖，逐个平铺解包。
LIBS=(
  "$J/javafx-base/$JV/javafx-base-$JV.jar"
  "$J/javafx-base/$JV/javafx-base-$JV-win.jar"
  "$J/javafx-graphics/$JV/javafx-graphics-$JV.jar"
  "$J/javafx-graphics/$JV/javafx-graphics-$JV-win.jar"
  "$J/javafx-controls/$JV/javafx-controls-$JV.jar"
  "$J/javafx-controls/$JV/javafx-controls-$JV-win.jar"
  "$J/javafx-fxml/$JV/javafx-fxml-$JV.jar"
  "$J/javafx-fxml/$JV/javafx-fxml-$JV-win.jar"
  "$J/javafx-media/$JV/javafx-media-$JV.jar"
  "$J/javafx-media/$JV/javafx-media-$JV-win.jar"
  "$J/javafx-swing/$JV/javafx-swing-$JV.jar"
  "$J/javafx-swing/$JV/javafx-swing-$JV-win.jar"
  "$M2/org/xerial/sqlite-jdbc/3.54.1.0/sqlite-jdbc-3.54.1.0.jar"
  "$M2/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar"
  "$M2/net/java/dev/jna/jna/5.15.0/jna-5.15.0.jar"
  "$M2/net/java/dev/jna/jna-platform/5.15.0/jna-platform-5.15.0.jar"
  "$M2/com/1stleg/jnativehook/2.1.0/jnativehook-2.1.0.jar"
  "$M2/com/microsoft/onnxruntime/onnxruntime/1.19.2/onnxruntime-1.19.2.jar"
)

for lib in "${LIBS[@]}"; do
  [ -f "$lib" ] || { echo "缺少依赖 jar：$lib"; exit 1; }
  (cd "$STAGE" && "$JAR" --extract --file "$lib")
done

# module-info 与签名文件不能进 fat jar：前者会让 jar 变成模块并和 classpath 模式打架，
# 后者在非签名 jar 里会触发 SecurityException。
rm -f "$STAGE/module-info.class"
find "$STAGE/META-INF" -maxdepth 1 \( -name '*.SF' -o -name '*.RSA' -o -name '*.DSA' \) -delete 2>/dev/null || true

"$JAR" --create --file target/app.jar \
  --main-class com.sojourners.chess.Main \
  -C "$STAGE" .

# 构建自检：少了任何一条，产出的都是"看起来成功了但一启动就崩"的 jar。
for probe in "com/sojourners/chess/Main.class" \
             "com/sojourners/chess/domain/engine/Engine.class" \
             "com/sojourners/chess/persistence/FqnMap.class" \
             "javafx/scene/control/Button.class" \
             "javafx.properties" "glass.dll" "com/sun/jna/win32-x86/jnidispatch.dll" \
             "org/sqlite/SQLiteConnection.class" "ai/onnxruntime/OrtSession.class" \
             "book/standard.book" "book/trained.book"; do
  "$JAR" --list --file target/app.jar | grep -qx "$probe" \
    || { echo "自检失败：fat jar 里没有 $probe"; exit 1; }
done

echo "built: $(pwd)/target/app.jar"
