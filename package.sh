#!/bin/sh
# Native installer with a bundled Java runtime (run on the target OS; needs JDK 17+ with jpackage).
#   macOS: .dmg   Windows: .msi (needs WiX)   Linux: .deb
set -e
cd "$(dirname "$0")"
./build.sh
rm -rf dist && mkdir -p dist/input && cp TangleTree.jar dist/input/
case "$(uname -s)" in
  Darwin) ICON=packaging/TangleTree.icns; TYPE=dmg ;;
  Linux)  ICON=packaging/tangletree_512.png; TYPE=deb ;;
  *)      ICON=packaging/TangleTree.ico; TYPE=msi ;;
esac
jpackage --name TangleTree --app-version 1.0.0 --vendor "University of Helsinki" \
  --description "Coloured tanglegrams of phylogenetic trees" \
  --input dist/input --main-jar TangleTree.jar --main-class fi.helsinki.tangletree.TangleTree \
  --icon "$ICON" --type "$TYPE" --dest dist
