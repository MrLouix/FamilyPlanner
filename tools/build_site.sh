#!/usr/bin/env bash
# Assemble le site dans _site/ : pages statiques, images reprises de fastlane, confidentialité
# générée depuis PRIVACY.md et PRIVACY.en.md (une seule source). Nécessite : pip install markdown
set -euo pipefail
out=_site
rm -rf "$out"; mkdir -p "$out/img/screenshots" "$out/privacy" "$out/en/privacy"
cp site/index.html site/base.css site/theme.css "$out/"
cp site/en/index.html "$out/en/"
fl=fastlane/metadata/android
cp "$fl/fr-FR/images/icon.png" "$out/img/icon.png"
# Captures : celles du français ; l'anglais les reprend tant qu'il n'a pas les siennes.
cp "$fl"/fr-FR/images/phoneScreenshots/*.png "$out/img/screenshots/"
python3 - <<'PY'
import markdown, pathlib
tpl = pathlib.Path('site/privacy-template.html').read_text()
for md, dest, lang, title, root, home in [
    ('PRIVACY.md', '_site/privacy/index.html', 'fr', 'Politique de confidentialité — Family planner', '../', '../'),
    ('PRIVACY.en.md', '_site/en/privacy/index.html', 'en', 'Privacy policy — Family planner', '../../', '../'),
]:
    body = markdown.markdown(pathlib.Path(md).read_text(), extensions=['extra'])
    html = (tpl.replace('{{LANG}}', lang).replace('{{TITLE}}', title)
               .replace('{{ROOT}}', root).replace('{{HOME}}', home).replace('{{BODY}}', body))
    pathlib.Path(dest).write_text(html)
PY
echo "Site prêt dans $out/"
