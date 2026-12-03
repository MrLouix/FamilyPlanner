#!/usr/bin/env bash
# Fabrique l'AAB signé d'une version taguée et le joint à sa Release en brouillon.
# Usage : tools/release.sh vX.Y.Z
set -euo pipefail
tag="${1:?usage : tools/release.sh vX.Y.Z}"
[ -f keystore.properties ] || { echo "keystore.properties manquant"; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "modifications non commitées"; exit 1; }
[ "$(git rev-parse HEAD)" = "$(git rev-parse "$tag^{commit}")" ] || { echo "HEAD n'est pas $tag"; exit 1; }
[ "$(gh release view "$tag" --json isDraft -q .isDraft)" = true ] || { echo "pas de Release brouillon pour $tag : la CI est-elle passée ?"; exit 1; }

./gradlew clean :app:bundleRelease
aab=app/build/outputs/bundle/release/app-release.aab
alias=$(sed -n 's/^keyAlias=//p' keystore.properties)
jarsigner -verify "$aab" | grep -q "jar verified" || { echo "AAB non signé"; exit 1; }
unzip -l "$aab" | grep -qiE "META-INF/${alias:0:8}\.(RSA|EC|DSA)" || { echo "AAB non signé avec l'alias $alias"; exit 1; }

out=$(mktemp -d)
app=$(basename "$(git rev-parse --show-toplevel)")
cp "$aab" "$out/$app-$tag.aab"
# R8 est désactivé (voir app/build.gradle.kts) : le mapping n'existe que s'il est activé plus tard.
mapping=app/build/outputs/mapping/release/mapping.txt
[ -f "$mapping" ] && cp "$mapping" "$out/$app-$tag-mapping.txt"
(cd "$out" && sha256sum "$app-$tag.aab" > "$app-$tag.aab.sha256")
gh release upload "$tag" "$out"/* --clobber
echo "Prêt : envoyer $out/$app-$tag.aab dans la Play Console."
[ -f "$mapping" ] && echo "Joindre aussi le mapping dans Explorateur d'app bundles."
exit 0
