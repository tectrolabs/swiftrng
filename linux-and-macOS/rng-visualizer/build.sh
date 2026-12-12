#!/bin/sh
# Builds build/rng-visualizer.jar. "./build.sh run [options]" also starts it, "./build.sh test" tests it.
set -e
root=$(cd "$(dirname "$0")" && pwd)

has_jdk() {
    [ -x "$1/bin/javac" ] && [ -x "$1/bin/jar" ] && [ -x "$1/bin/java" ]
}

find_jdk() {
    if [ -n "$JAVA_HOME" ] && has_jdk "$JAVA_HOME"; then
        echo "$JAVA_HOME"
        return
    fi
    if [ -x /usr/libexec/java_home ] && home=$(/usr/libexec/java_home 2>/dev/null) && has_jdk "$home"; then
        echo "$home"
        return
    fi
    # On macOS /usr/bin/javac is only a stub when no JDK is installed, so check that it runs.
    if javac -version >/dev/null 2>&1; then
        bin=$(dirname "$(command -v javac)")
        echo "${bin%/bin}"
        return
    fi
    for home in /opt/homebrew/opt/openjdk*/libexec/openjdk.jdk/Contents/Home \
        /usr/local/opt/openjdk*/libexec/openjdk.jdk/Contents/Home \
        /Applications/Eclipse.app/Contents/Eclipse/plugins/org.eclipse.justj.openjdk.*/jre; do
        if has_jdk "$home"; then
            echo "$home"
            return
        fi
    done
}

JDK=$(find_jdk)
if [ -z "$JDK" ]; then
    echo "No JDK found. Install one or set JAVA_HOME. To install: sudo apt install default-jdk (Ubuntu, Debian)," >&2
    echo "brew install openjdk (macOS) or pkg install openjdk17 (FreeBSD)." >&2
    exit 1
fi

mkdir -p "$root/build"
work=$(mktemp -d "$root/build/work.XXXXXX")
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes"
"$JDK/bin/javac" --release 11 -encoding UTF-8 -Xlint:all -Xlint:-serial -d "$work/classes" "$root"/src/*.java
"$JDK/bin/jar" --create --file "$work/app.jar" --main-class RngVisualizer -C "$work/classes" .
mv -f "$work/app.jar" "$root/build/rng-visualizer.jar"
rm -rf "$work"
echo "Built $root/build/rng-visualizer.jar with $JDK"

if [ "$1" = "test" ]; then
    rm -rf "$root/build/test"
    mkdir -p "$root/build/test"
    "$JDK/bin/javac" -encoding UTF-8 -cp "$root/build/rng-visualizer.jar" -d "$root/build/test" "$root"/tests/*.java
    "$JDK/bin/java" -Djava.awt.headless=true -cp "$root/build/rng-visualizer.jar:$root/build/test" Sp80022Test
    exec "$JDK/bin/java" -cp "$root/build/rng-visualizer.jar:$root/build/test" CoreTest
fi

if [ "$1" = "run" ]; then
    shift
    exec "$JDK/bin/java" -jar "$root/build/rng-visualizer.jar" "$@"
fi
