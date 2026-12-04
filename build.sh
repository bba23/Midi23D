#!/usr/bin/env bash
# Builds Midi23D without Maven.
#
#   ./build.sh          -> dist/Midi23D.jar               (run with: java -jar dist/Midi23D.jar)
#   ./build.sh --exe    -> also dist/Midi23D-windows/Midi23D.exe and dist/Midi23D-windows.zip
#
# Needs: a JDK 17 or newer (javac, jar, jpackage) and curl.
# On Windows run it from Git Bash. The --exe option builds an app for the OS it runs on
# (a Windows .exe on Windows).
set -euo pipefail

cd "$(dirname "$0")"

MAKE_EXE=0
for arg in "$@"; do
	case "$arg" in
		--exe) MAKE_EXE=1 ;;
		-h|--help) sed -n '2,9p' "$0"; exit 0 ;;
		*) echo "Unknown option: $arg" >&2; exit 1 ;;
	esac
done

for tool in javac jar curl; do
	command -v "$tool" >/dev/null 2>&1 || { echo "Error: '$tool' not found. Install a JDK 17+ (https://adoptium.net) and curl." >&2; exit 1; }
done

MAVEN=https://repo1.maven.org/maven2
LIBS=(
	"com/formdev/flatlaf/3.4.1/flatlaf-3.4.1.jar"
	"com/googlecode/soundlibs/jlayer/1.0.1.4/jlayer-1.0.1.4.jar"
	"com/github/wendykierp/JTransforms/3.1/JTransforms-3.1-with-dependencies.jar"
)

BUILD=build
LIB="$BUILD/lib"
CLASSES="$BUILD/classes"
STAGE="$BUILD/stage"
DIST=dist

echo "== Downloading libraries"
mkdir -p "$LIB"
for path in "${LIBS[@]}"; do
	file="$LIB/$(basename "$path")"
	if [ ! -s "$file" ]; then
		echo "   $(basename "$path")"
		curl -fsSL -o "$file.part" "$MAVEN/$path"
		mv "$file.part" "$file"
	fi
done

echo "== Compiling"
rm -rf "$CLASSES" "$STAGE"
mkdir -p "$CLASSES" "$STAGE" "$DIST"
find src -name '*.java' > "$BUILD/sources.txt"
javac --release 8 -nowarn -Xlint:-options -encoding UTF-8 -cp "$LIB/*" -d "$CLASSES" @"$BUILD/sources.txt"

echo "== Packing dist/Midi23D.jar"
# One self-contained jar: libraries first, then our classes and resources.
for jarfile in "$LIB"/*.jar; do
	(cd "$STAGE" && jar xf "../lib/$(basename "$jarfile")")
done
rm -f "$STAGE"/META-INF/MANIFEST.MF "$STAGE"/META-INF/*.SF "$STAGE"/META-INF/*.RSA "$STAGE"/META-INF/*.DSA "$STAGE"/module-info.class
cp -r "$CLASSES"/. "$STAGE"/
cp -r res/. "$STAGE"/
cat > "$BUILD/manifest.txt" <<'EOF'
Main-Class: org.warp.midito3d.Main
Multi-Release: true
Enable-Native-Access: ALL-UNNAMED
Implementation-Title: Midi23D (Bambu Lab P1S CoreXY support)
EOF
rm -f "$DIST/Midi23D.jar"
jar cfm "$DIST/Midi23D.jar" "$BUILD/manifest.txt" -C "$STAGE" .
echo "   $DIST/Midi23D.jar"

if [ "$MAKE_EXE" = 1 ]; then
	command -v jpackage >/dev/null 2>&1 || { echo "Error: 'jpackage' not found (it comes with JDK 17+)." >&2; exit 1; }
	echo "== Building the app with jpackage"
	rm -rf "$BUILD/pkg" "$DIST/Midi23D-windows" "$DIST/Midi23D" "$DIST/Midi23D-windows.zip"
	mkdir -p "$BUILD/pkg"
	cp "$DIST/Midi23D.jar" "$BUILD/pkg/"
	jpackage --type app-image --name Midi23D --input "$BUILD/pkg" --main-jar Midi23D.jar \
		--main-class org.warp.midito3d.Main \
		--dest "$DIST"
	mv "$DIST/Midi23D" "$DIST/Midi23D-windows"
	echo "== Zipping dist/Midi23D-windows.zip"
	if command -v zip >/dev/null 2>&1; then
		(cd "$DIST" && zip -qr Midi23D-windows.zip Midi23D-windows)
	elif command -v powershell.exe >/dev/null 2>&1; then
		powershell.exe -NoProfile -Command "Compress-Archive -Path '$DIST/Midi23D-windows' -DestinationPath '$DIST/Midi23D-windows.zip' -Force"
	else
		echo "   (no zip tool found, skipped)"
	fi
	echo "   $DIST/Midi23D-windows/Midi23D.exe"
fi

echo "== Done"
