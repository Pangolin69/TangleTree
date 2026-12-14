#!/bin/sh
# Build TangleTree.jar with the JDK alone (Java 17 or newer). No other dependencies.
set -e
cd "$(dirname "$0")"
rm -rf build/classes && mkdir -p build/classes
javac --release 17 -encoding UTF-8 -d build/classes $(find src/main/java -name '*.java')
cp -r src/main/resources/* build/classes/
printf 'Main-Class: fi.helsinki.tangletree.TangleTree\n' > build/manifest.txt
jar cfm TangleTree.jar build/manifest.txt -C build/classes .
echo "built TangleTree.jar  (run: java -jar TangleTree.jar)"
