# Soumission F-Droid

Ce dossier ne participe pas à la compilation de l'application : il contient le modèle de
métadonnées et la procédure de publication sur F-Droid.

## Script de préparation et de soumission

Le script `deployer-fdroid.ps1`, à la racine du dépôt, automatise la préparation de la
demande (PowerShell 5.1, aucun outil externe requis) :

| Commande | Effet |
|---|---|
| `.\deployer-fdroid.ps1 -Diagnose` | État lecture seule (git, version, fichiers, outils) |
| `.\deployer-fdroid.ps1 -Check` | Contrôles seuls, aucune écriture |
| `.\deployer-fdroid.ps1` | Contrôles, mise à jour du YAML (version, `versionCode`, commit) et génération de `dist/fdroid/` |
| `.\deployer-fdroid.ps1 -Tag -Push` | Crée le tag `v<versionName>` et le pousse ; passe `UpdateCheckMode` à `Tags` |
| `.\deployer-fdroid.ps1 -BuildRelease` | Ajoute `gradlew assembleRelease` avant les contrôles |
| `.\deployer-fdroid.ps1 -FdroidDataPath <clone> -Submit [-Push]` | Copie la fiche dans un clone local de `fdroiddata` (ou du fork), crée la branche `add-fr.speedlimitwidget`, commite et pousse |

Le journal est écrit dans `deployer-fdroid.log`. Le dossier `dist/fdroid/` contient la
fiche prête pour `fdroiddata` (`fr.speedlimitwidget.yml`), `MR_DESCRIPTION.md`,
`changelog.txt` et `PROCEDURE.md` (rappel des étapes).

## Contenu du dépôt attendu par F-Droid

- `LICENSE` : GNU GPL v3 ou ultérieure (licence du code, déclarée dans le dépôt fdroiddata
  par `License: GPL-3.0-or-later`).
- `fastlane/metadata/android/fr-FR/` : titre, résumé court (80 caractères au maximum),
  description complète, notes de version par `versionCode` (`changelogs/19.txt`) et captures
  d'écran (`images/phoneScreenshots/`).
- `fdroid/metadata/fr.speedlimitwidget.yml` : métadonnées à copier dans le dépôt
  `fdroiddata` (catégorie, licence, auteur, adresse de contact, lien de don, dépôt source,
  bloc `Builds`).

## Procédure manuelle

1. Publier le commit de la version à proposer sur GitHub
   (`https://github.com/prasfabien-sudo/SpeedLimitWidget`), puis récupérer son empreinte :
   `git rev-parse HEAD`.
2. Créer le tag de version si souhaité (`git tag v0.9.0` puis `git push origin v0.9.0`) et
   adapter `UpdateCheckMode` dans le modèle.
3. Remplir `commit:` dans `fdroid/metadata/fr.speedlimitwidget.yml` avec cette empreinte et
   vérifier `CurrentVersion` / `CurrentVersionCode`.
4. Forcer le dépôt `fdroiddata` (GitLab), créer `metadata/fr.speedlimitwidget.yml` à partir
   du modèle et ouvrir une *merge request*.
   Variante : ouvrir d'abord une demande d'ajout (RFP) via le formulaire d'issue
   « App inclusion request » du projet `fdroiddata`
   (`https://gitlab.com/fdroid/fdroiddata/-/issues/new?issuable_template=App_Inclusion_Request`).
5. Vérifier localement les métadonnées : `./fdroid lint fr.speedlimitwidget` (nécessite le
   dépôt `fdroiddata` cloné et l'environnement `fdroidserver`). Sans ces outils, la CI de la
   merge request exécute elle-même `fdroid lint` et la vérification de build.
6. Attendre la revue : un mainteneur F-Droid compile et signe l'APK ; les versions suivantes
   sont publiées à chaque incrément de `versionCode` (ou automatiquement quand
   `UpdateCheckMode` est actif).

## Points de conformité vérifiés

- Aucune dépendance propriétaire : ni Google Play Services, ni Firebase, ni bibliothèque
  d'analyse ou de publicité. Dépendances uniquement AndroidX, Material Components et
  WorkManager (Apache-2.0).
- Aucune permission d'accessibilité, aucun service d'accessibilité, aucun traqueur.
- Réseau utilisé uniquement pour télécharger les tuiles de limites depuis trois miroirs
  Overpass ouverts (`overpass.openstreetmap.fr`, `overpass-api.de`,
  `overpass.kumi.systems`) ; le miroir opéré par un service propriétaire a été retiré.
- La configuration réseau de débogage (`app/src/debug/res/xml/network_security_config.xml`)
  ne s'applique qu'au type de build `debug` ; le build de version est en HTTPS par défaut.
- Données de limitation de vitesse : OpenStreetMap, licence ODbL, attribution affichée dans
  l'application (aucun contenu non libre embarqué).
- L'application ne dépend d'aucune autre application installée.

## Après la première publication

- Ajouter les captures d'écran (PNG, deux au minimum : écran principal et bulle flottante)
  dans `fastlane/metadata/android/fr-FR/images/phoneScreenshots/` en les nommant `1.png`,
  `2.png`, `3.png` dans l'ordre d'affichage.
- Renseigner l'adresse de contact et le lien de don dans la fiche F-Droid (déjà fournis par
  le modèle : `AuthorEmail`, `Donate`).
