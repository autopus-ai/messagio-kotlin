#!/bin/sh
# Builds io.messag:messagio-kotlin in the Maven repository layout. Kotlin has no javadoc tool of
# its own here, so the javadoc jar Maven Central requires carries the README.
#   sh .github/release/build.sh <version> <layout dir>
set -eu
version=$1
layout=$2
dir="$layout/io/messag/messagio-kotlin/$version"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT HUP INT TERM
mkdir -p "$dir" "$work/javadoc"
sh gradlew --no-daemon --console=plain jar kotlinSourcesJar
cp "build/libs/messagio-kotlin-$version.jar" "build/libs/messagio-kotlin-$version-sources.jar" "$dir/"
cp README.md "$work/javadoc/README.md"
jar --create --file "$dir/messagio-kotlin-$version-javadoc.jar" --date=2000-01-01T00:00:00Z -C "$work/javadoc" .
sed "s/@VERSION@/$version/g" pom.template.xml > "$dir/messagio-kotlin-$version.pom"
ls -1 "$dir"
