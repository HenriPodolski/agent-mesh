#!/usr/bin/env bash
# Renders all Play Store graphics into out/. Needs google-chrome and network (Google Fonts).
set -euo pipefail
cd "$(dirname "$0")"
./check-ui.py
./sync-listings.py --check
src="file://$PWD/src"
shot() { google-chrome --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
  --virtual-time-budget=6000 --window-size="$1" --screenshot="$2" "$3" 2>/dev/null; }
# Google Play rejects icons with transparency, so the icon is rendered on an opaque background.
shot 512,512 out/icon-512.png "$src/icon.svg"
# copy.js key : Play Console locale (matches listing.csv columns)
for pair in en:en-US es:es-419 pt:pt-BR de:de-DE fr:fr-FR it:it-IT ja:ja-JP ko:ko-KR zh:zh-CN ru:ru-RU id:id hi:hi-IN; do
  l=${pair%%:*} loc=${pair#*:} d=out/$loc
  mkdir -p "$d"
  shot 1024,500 "$d/$loc-feature-graphic.png" "$src/feature-graphic.html#$l"
  for n in 1 2 3 4 5 6 7 8; do shot 1080,1920 "$d/$loc-phone-0$n.png" "$src/screenshots.html#$n-$l" & done
  wait
done
find out -name "*.png" | wc -l
