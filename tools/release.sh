#!/usr/bin/env bash
# Fabrique l'AAB signé d'une version taguée, le joint à sa Release en brouillon, puis l'envoie sur le Play Store
# si `playServiceAccount` est renseigné dans keystore.properties (sinon : envoi à la main dans la Console).
# Se lance en local, après le passage du workflow Release : la clé d'envoi et le compte de service restent ici.
# Usage : tools/release.sh vX.Y.Z [piste]   (piste : alpha par défaut = test fermé ; internal, beta, production,
#         ou le nom d'une piste de test fermé personnalisée)
#         PLAY_STATUS=draft tools/release.sh vX.Y.Z   pour créer la version sans la déployer
set -euo pipefail
tag="${1:?usage : tools/release.sh vX.Y.Z [piste]}"
track="${2:-alpha}"
[ -f keystore.properties ] || { echo "keystore.properties manquant"; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "modifications non commitées"; exit 1; }
[ "$(git rev-parse HEAD)" = "$(git rev-parse "$tag^{commit}")" ] || { echo "HEAD n'est pas $tag"; exit 1; }
[ "$(gh release view "$tag" --json isDraft -q .isDraft)" = true ] || { echo "pas de Release brouillon pour $tag : la CI est-elle passée ?"; exit 1; }

./gradlew clean :app:bundleRelease :app:writeReleaseVersion
read -r name code < app/build/release-version.txt
[ "$tag" = "v$name" ] || { echo "tag $tag ≠ versionName $name"; exit 1; }
aab=app/build/outputs/bundle/release/app-release.aab
alias=$(sed -n 's/^keyAlias=//p' keystore.properties)
jarsigner -verify "$aab" | grep -q "jar verified" || { echo "AAB non signé"; exit 1; }
unzip -l "$aab" | grep -qiE "META-INF/${alias:0:8}\.(RSA|EC|DSA)" || { echo "AAB non signé avec l'alias $alias"; exit 1; }

out=$(mktemp -d)
app=$(basename "$(git rev-parse --show-toplevel)")
cp "$aab" "$out/$app-$tag.aab"
# R8 est désactivé (voir app/build.gradle.kts) : le mapping n'existe que s'il est activé plus tard.
mapping=app/build/outputs/mapping/release/mapping.txt
mapping_args=()
if [ -f "$mapping" ]; then
  cp "$mapping" "$out/$app-$tag-mapping.txt"
  mapping_args=(--mapping "$out/$app-$tag-mapping.txt")
fi
(cd "$out" && sha256sum "$app-$tag.aab" > "$app-$tag.aab.sha256")
gh release upload "$tag" "$out"/* --clobber

service_account=$(sed -n 's/^playServiceAccount=//p' keystore.properties)
if [ -z "$service_account" ]; then
  echo "Prêt : envoyer $out/$app-$tag.aab dans la Play Console (playServiceAccount absent de keystore.properties : pas d'envoi automatique)."
  [ -f "$mapping" ] && echo "Joindre aussi le mapping dans Explorateur d'app bundles."
  exit 0
fi

python3 tools/play_upload.py --aab "$out/$app-$tag.aab" ${mapping_args[@]+"${mapping_args[@]}"} \
  --version-code "$code" --name "$tag" --track "$track" --status "${PLAY_STATUS:-completed}"
echo "Fait : $tag ($code) sur la piste $track. La Release GitHub reste en brouillon : la publier une fois la version validée."
exit 0
