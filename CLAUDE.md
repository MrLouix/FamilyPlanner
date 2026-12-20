# Consignes pour les sessions Claude

## GitHub Actions : stockage des artefacts

Le compte ne dispose que de 0,5 Go de stockage Actions par mois, partagé entre tous les dépôts privés. En novembre 2026, ce quota a été dépassé par des artefacts lourds conservés 90 jours.

Pour tout workflow créé ou modifié :

- Chaque étape `actions/upload-artifact` fixe `retention-days` : 3 jours au plus pour un binaire (installateur, APK, archive), 7 jours au plus pour des rapports ou des journaux.
- Ne pas envoyer d'artefact si le fichier est déjà publié ailleurs (release, registre de paquets).
- Ne pas envoyer de binaire lourd à chaque push : le limiter à `main`, aux tags ou à `workflow_dispatch` quand c'est possible.
- Éviter de déclencher deux fois le même travail (`push` et `pull_request` sur la même branche).

## Signature sans mot de passe sur le disque

La publication peut se faire depuis la VM dev, où les mots de passe de la clé d'envoi ne sont jamais écrits.

- `keystore.properties` y contient `storeFile`, `keyAlias`, mais pas `storePassword` ni `keyPassword`. Le `.jks` vit dans `~/cles` (droits 600).
- `app/build.gradle.kts` prend alors les mots de passe dans les variables d'environnement `UPLOAD_STORE_PASSWORD` et `UPLOAD_KEY_PASSWORD`. Une valeur présente dans `keystore.properties` reste prioritaire : le PC Windows, qui les y garde, ne change rien.
- Pour publier, le propriétaire tape les mots de passe dans son terminal, puis lance le script habituel :

```bash
read -rsp "Mot de passe du keystore : " UPLOAD_STORE_PASSWORD; echo
read -rsp "Mot de passe de la clé : " UPLOAD_KEY_PASSWORD; echo
export UPLOAD_STORE_PASSWORD UPLOAD_KEY_PASSWORD
tools/release.sh vX.Y.Z
```

- Une session d'assistant ne lit jamais `~/cles`, ne demande pas ces mots de passe, ne les écrit dans aucun fichier et ne lance pas `tools/release.sh` : la publication reste un geste du propriétaire.
- Sans ces variables ni mots de passe dans le fichier, la signature échoue : la version de publication n'est pas signée et `tools/release.sh` s'arrête sur « AAB non signé ».

## Site GitHub Pages

`site/base.css` est le socle commun des sites FamilyPlanner et Sonorama (boutons, tailles, polices, sections, pied de page) : il est identique dans les deux dépôts, toute modification se reporte dans l'autre. Les couleurs et les composants propres à l'appli vont dans `site/theme.css`. Ordre des sections : bandeau d'accueil, point fort, captures, « Et aussi », « Pour démarrer », vie privée et libre, pied de page.
