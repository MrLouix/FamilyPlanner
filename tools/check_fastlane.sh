#!/usr/bin/env bash
# Vérifie la fiche fastlane : fichiers présents et limites de la Play Console.
set -euo pipefail
export LC_ALL=C.UTF-8
fail=0
check() { # fichier limite
  [ -f "$1" ] || { echo "::error file=$1::fichier manquant"; fail=1; return; }
  n=$(printf %s "$(cat "$1")" | wc -m)
  [ "$n" -le "$2" ] || { echo "::error file=$1::$n caractères (max $2)"; fail=1; }
}
for dir in fastlane/metadata/android/*/; do
  check "${dir}title.txt" 30
  check "${dir}short_description.txt" 80
  check "${dir}full_description.txt" 4000
  for c in "${dir}"changelogs/*.txt; do [ -e "$c" ] && check "$c" 500; done
done
exit "$fail"
