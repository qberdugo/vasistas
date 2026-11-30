#!/bin/sh
# Builds build/vasistas.jar (Java 21 bytecode) and runs the tests.
# Needs a JDK 21 or newer: set JAVA_HOME, or have javac on the PATH.
# The jar includes FlatLaf (Apache License 2.0), fetched once from Maven
# Central into build/deps and checked against the SHA-256 below; set
# RAC_FLATLAF_JAR to use a copy you already have.
# Optional: RAC_TEST_VENDOR_KVM / RAC_TEST_VENDOR_VM point at the card's
# avctKVM.jar / avctVM.jar to also test against HP's classes.
set -eu
cd "$(dirname "$0")"

bin=${JAVA_HOME:+$JAVA_HOME/bin/}
javac=${bin}javac
jar=${bin}jar
java=${bin}java

flatlaf_version=3.8
flatlaf_sha256=8d8489dee6b9512a669be7670fd2d010f6a7dcfb23b622329ce3c61f8529e76b
flatlaf=${RAC_FLATLAF_JAR:-build/deps/flatlaf-$flatlaf_version.jar}

case "$(uname -s)" in
    CYGWIN* | MINGW* | MSYS*) sep=';' ;;
    *) sep=':' ;;
esac

sha256() {
    if command -v shasum >/dev/null 2>&1; then
        shasum -a 256 "$1" | cut -d' ' -f1
    else
        sha256sum "$1" | cut -d' ' -f1
    fi
}

if [ ! -f "$flatlaf" ]; then
    mkdir -p "$(dirname "$flatlaf")"
    echo "Fetching FlatLaf $flatlaf_version from Maven Central..."
    curl -fsSL --max-time 120 -o "$flatlaf.part" \
        "https://repo1.maven.org/maven2/com/formdev/flatlaf/$flatlaf_version/flatlaf-$flatlaf_version.jar"
    mv "$flatlaf.part" "$flatlaf"
fi
if [ "$(sha256 "$flatlaf")" != "$flatlaf_sha256" ]; then
    echo "build.sh: $flatlaf is not FlatLaf $flatlaf_version (its SHA-256 differs)" >&2
    exit 1
fi
flatlaf=$(cd "$(dirname "$flatlaf")" && pwd)/$(basename "$flatlaf")

# JavaRuntime.MINIMUM names the same version.
if ! "$javac" --release 21 -version >/dev/null 2>&1; then
    echo "build.sh: needs a JDK 21 or newer ($javac cannot build for Java 21)" >&2
    exit 1
fi
flags="--release 21 -encoding UTF-8 -Xlint:all,-options,-serial"

tests_tmp=build/tmp/tests
rm -rf build/stubs build/classes build/test-classes "$tests_tmp"
mkdir -p build/stubs build/classes build/test-classes "$tests_tmp"

# shellcheck disable=SC2086
"$javac" $flags -d build/stubs $(find src/stubs/java -name '*.java')
# shellcheck disable=SC2086
"$javac" $flags -cp build/stubs -d build/classes $(find src/main/java -name '*.java')

if [ -n "$(find build/classes -path '*/com/avocent/*' -print -quit)" ]; then
    echo "build.sh: vendor stub classes ended up in build/classes" >&2
    exit 1
fi

(cd build/classes && "$jar" xf "$flatlaf")
rm -f build/classes/META-INF/MANIFEST.MF
find build/classes -name module-info.class -delete
mv build/classes/META-INF/LICENSE build/classes/META-INF/LICENSE-FlatLaf.txt
printf 'Main-Class: net.noumezon.rac.Main\nMulti-Release: true\n' >build/manifest.txt
"$jar" cfm build/vasistas.jar build/manifest.txt -C build/classes .

# shellcheck disable=SC2086
"$javac" $flags -cp "build/classes${sep}build/stubs" -d build/test-classes $(find src/test/java -name '*.java')
"$java" -Djava.awt.headless=true -Djava.io.tmpdir="$tests_tmp" \
    -cp "build/test-classes${sep}build/classes${sep}build/stubs" net.noumezon.rac.TestRunner
rm -rf "$tests_tmp"

echo "Built build/vasistas.jar"
