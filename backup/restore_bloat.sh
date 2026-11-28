#!/usr/bin/env bash
# Przywracanie wyłączonych pakietów systemowych na Xiaomi TV Box S (3rd Gen)
ADB="${ADB:-$HOME/.local/platform-tools/adb}"

while read -r line; do
  pkg="${line#package:}"
  [ -n "$pkg" ] && "$ADB" shell "pm enable --user 0 $pkg" 2>/dev/null
done < "$(dirname "$0")/enabled_packages_initial.txt"

"$ADB" shell "settings put global window_animation_scale 1.0; settings put global transition_animation_scale 1.0; settings put global animator_duration_scale 1.0"
echo "Przywrócono domyślne pakiety systemowe."
