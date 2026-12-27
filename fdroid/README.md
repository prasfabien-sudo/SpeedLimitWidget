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
| `.\deployer-fdroid.ps1 -Tag -Push` | Crée le tag `v<versionName>` et le pousse ; passe `UpdateCheckMode` à `Tags` et `AutoUpdateMode` à `Version` |
| `.\deployer-fdroid.ps1 -BuildRelease` | Ajoute `gradlew assembleRelease` avant les contrôles |
| `.\deployer-fdroid.ps1 -FdroidDataPath <clone> -Submit [-Push]` | Copie la fiche dans un clone local de `fdroiddata` (ou du fork), crée la branche `add-fr.speedlimitwidget`, commite et pousse |

Le journal est écrit dans `deployer-fdroid.log`. Le dossier `dist/fdroid/` contient la
fiche prête pour `fdroiddata` (`fr.speedlimitwidget.yml`), `MR_DESCRIPTION.md`,
`changelog.txt` et `PROCEDURE.md` (rappel des étapes).

## Contenu du dépôt attendu par F-Droid

- `LICENSE` : GNU GPL v3 ou ultérieure (licence du code, déclarée dans le dépôt fdroiddata
  par `License: GPL-3.0-or-later`).
- `fastlane/metadata/android/fr-FR/` **et** `en-US/` : titre, résumé court (80 caractères au
  maximum, sans point final), description complète, note de version par `versionCode`
  (`changelogs/19.txt`, 500 caractères au maximum). Le modèle de merge request F-Droid exige
  la locale `en-US`. Deux captures d'écran sont fournies dans `fr-FR/images/phoneScreenshots/`
  et `en-US/images/phoneScreenshots/` (`1.png` écran principal avec la bulle flottante,
  `2.png` bas de l'écran : tuiles OSM, À propos, Diagnostic) ; F-Droid les lit au commit
  épinglé dans la fiche.
- Un tag par version (`v0.9.0` pour `versionName = "0.9.0"`), poussé sur GitHub.
- `fdroid/metadata/fr.speedlimitwidget.yml` : métadonnées à copier dans le dépôt `fdroiddata`
  (catégorie `Navigation`, licence, auteur, adresse de contact, lien de don, dépôt source,
  bloc `Builds`, mise à jour automatique par tags).

## Procédure détaillée (merge request)

### 1. Préparer la version dans le dépôt source

1. Incrémenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Écrire la note de version `fastlane/metadata/android/fr-FR/changelogs/<versionCode>.txt`
   et son équivalent `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`
   (500 caractères au maximum chacune).
3. Committer et pousser : `git push origin main`.
4. Créer et pousser le tag : `.\deployer-fdroid.ps1 -Tag -Push` (ou `git tag v0.9.0` puis
   `git push origin v0.9.0`).
5. Mettre à jour la fiche : `.\deployer-fdroid.ps1` (contrôles, `commit` et version dans le
   YAML, génération de `dist/fdroid/`).

### 2. Créer le compte GitLab et forker

1. Compte : <https://gitlab.com/users/sign_up>.
2. Ouvrir <https://gitlab.com/fdroid/fdroiddata>, bouton **Fork**, choisir son espace
   personnel, visibilité **Public**, puis **Fork project**.
   Le fork est ensuite à l'adresse `https://gitlab.com/<votre_compte>/fdroiddata`.

### 3. Ajouter `metadata/fr.speedlimitwidget.yml` (deux méthodes)

**Méthode A, dans le navigateur (aucune ligne de commande)**

1. Ouvrir le fork.
2. Menu **Code > Branches > New branch** : nom `add-fr.speedlimitwidget`, créer depuis
   `master`.
3. Ouvrir le dossier `metadata`, cliquer sur **+** puis **New file**.
4. Nom du fichier : `fr.speedlimitwidget.yml`.
5. Coller le contenu de `dist/fdroid/fr.speedlimitwidget.yml`.
6. Message de commit `New app: fr.speedlimitwidget`, choisir la branche
   `add-fr.speedlimitwidget`, puis **Commit changes**.
7. Attendre la CI du fork : menu **Build > Pipelines** (elle exécute `fdroid lint`).

**Méthode B, avec le script**

1. Cloner le fork :
   `git clone https://gitlab.com/<votre_compte>/fdroiddata.git C:\Loisirs\fdroiddata`
2. Lancer : `.\deployer-fdroid.ps1 -FdroidDataPath C:\Loisirs\fdroiddata -Submit -Push`
3. Si Git demande un mot de passe : créer un jeton dans GitLab (**avatar > Preferences >
   Access tokens > Add new token**, scope `write_repository`) et l'utiliser comme mot de
   passe (utilisateur = nom GitLab).

### 4. Ouvrir la merge request

1. Ouvrir <https://gitlab.com/fdroid/fdroiddata/-/merge_requests/new>.
2. Source : **Change source branch** → votre fork, branche `add-fr.speedlimitwidget`.
   Cible : `fdroid/fdroiddata`, branche `master`.
3. Titre : `New app: SpeedLimitWidget`.
4. Description : choisir le modèle **Default** de `fdroiddata`, cocher les cases et
   reprendre le contenu de `dist/fdroid/MR_DESCRIPTION.md` dans la section
   « Abstract for new app inclusion ».
5. Cliquer **Create merge request**.

### 5. Suivre la demande

- La CI de la merge request exécute `fdroid lint` et la vérification de build ; corriger les
  erreurs en modifiant le fichier dans le fork (la merge request se met à jour).
- Répondre aux questions des mainteneurs dans la merge request (les réponses arrivent par
  e-mail).
- À la fusion, le serveur de build F-Droid compile et **signe** l'APK ; l'application
  apparaît dans le dépôt principal sous 24 à 48 h environ, puis sur le site f-droid.org.
- Point de politique : la politique d'inclusion demande une application maintenue en public
  depuis au moins 6 mois ; des exceptions existent (auteur déjà mainteneur d'applications
  F-Droid, application ayant déjà des utilisateurs…). Si le dépôt est plus récent, le
  déclarer honnêtement dans la description de la merge request.

### Variante : demande d'inclusion (RFP) sans merge request

Ouvrir une issue dans le dépôt `fdroid/rfp` : <https://gitlab.com/fdroid/rfp/-/issues> en
remplissant le modèle (nom, identifiant `fr.speedlimitwidget`, dépôt source, commit,
version, licence, catégorie, résumé). Un contributeur rédige alors la fiche ; c'est plus
lent.

### Vérification locale de la fiche

`./fdroid lint fr.speedlimitwidget` (nécessite un clone de `fdroiddata` et `fdroidserver`,
non requis sur Windows : la CI de la merge request effectue ce contrôle).

## Dépannage

### La pipeline échoue immédiatement, sans aucun job

Page de la pipeline : « Unable to run pipeline — Identity verification is required in
order to run CI jobs ». GitLab bloque l'exécution de la CI pour les comptes récents non
vérifiés (anti-abus). Ce n'est pas une erreur de la fiche de métadonnées.

Ne pas ajouter de numéro de téléphone ni de carte bancaire (recommandation du modèle de
merge request F-Droid) : laisser un commentaire dans la merge request pour demander à un
mainteneur de lancer la CI. Texte à poster :

> Hello, the CI pipeline in my fork fails immediately with no jobs: "Unable to run
> pipeline — Identity verification is required in order to run CI jobs" (new GitLab
> account). I have not added any phone number or credit card, as advised in the merge
> request template. Could a maintainer please trigger the CI for this merge request?
> Thanks.

Une fois l'identité vérifiée (page GitLab « Verify your identity »), une nouvelle pipeline
s'exécute normalement, mais GitLab ne relance pas celle qui a échoué : il n'y a pas de bouton
« Retry » sur une pipeline sans job. Pousser un commit sur la branche
`add-fr.speedlimitwidget` déclenche une nouvelle pipeline de merge request :

```powershell
git -C C:\Loisirs\fdroiddata commit --amend --no-edit --date=now
git -C C:\Loisirs\fdroiddata push --force-with-lease origin add-fr.speedlimitwidget
```

Ne pas utiliser « Run pipeline » : les règles de `.gitlab-ci.yml` de `fdroiddata` réservent les
jobs aux pipelines de merge request quand une merge request est ouverte
(`$CI_COMMIT_BRANCH && $CI_OPEN_MERGE_REQUESTS`), un pipeline de branche lancé à la main reste
donc sans job.

### La merge request reste au statut « failed »

Tant qu'un mainteneur n'a pas relancé la CI, la merge request garde une croix rouge : c'est le pipeline
vide du fork (voir ci-dessus) qui échoue instantanément, pas un défaut de la fiche. La demande n'a
aucun conflit (`has_conflicts: false`, `blocking_discussions_resolved: true`) : seule la CI manque.
Pour vérifier qu'aucun job n'a été créé :
`https://gitlab.com/api/v4/projects/<id du fork>/pipelines/<id du pipeline>/jobs` renvoie `[]`.
Le commentaire de demande de relance ci-dessus suffit à ce stade : la balle est dans le camp des
mainteneurs. Un second commentaire courtois, une fois la forme de la fiche vérifiée (voir ci-dessous),
et une demande sur le salon Matrix `#fdroid:f-droid.org` ou IRC `#fdroid` accélèrent la relance.
Le blocage disparaît définitivement dès que la vérification d'identité GitLab est faite : pousser
alors un nouveau commit sur la branche pour obtenir une pipeline complète (voir ci-dessus).

### La CI signale « These files need rewritemeta »

Le job `fdroid rewritemeta` réécrit la fiche et échoue si le résultat diffère du fichier versionné :
l'ordre des clés et les lignes vides sont imposés. Ordre attendu, à respecter dans
`fdroid/metadata/fr.speedlimitwidget.yml` comme dans la copie du fork :

1. `Categories`, `License`, `AuthorName`, `AuthorEmail`, `WebSite`, `SourceCode`, `IssueTracker`,
   `Donate` ;
2. ligne vide, puis `Name` et `AutoName` ;
3. ligne vide, puis `RepoType` et `Repo` ;
4. ligne vide, puis `Builds` ;
5. ligne vide, puis `AutoUpdateMode`, `UpdateCheckMode`, `CurrentVersion`, `CurrentVersionCode`.

Aucune ligne de commentaire ne doit être copiée dans `fdroiddata` (le script les retire). Après
correction de la copie du fork, committer et pousser la branche `add-fr.speedlimitwidget` pour que la
merge request soit à jour.

### La CI signale « Found dependency file without lock »

Le scanner de F-Droid exige un fichier de verrouillage à côté de chaque manifeste de
dépendances (`package.json` → `package-lock.json`, `yarn.lock`, `pnpm-lock.yaml` ou
`bun.lock`). Sans lui, le job `fdroid build` s'arrête sur « Found dependency file without
lock at pipeline/package.json » puis « Could not build app fr.speedlimitwidget: Can't build
due to 1 error while scanning ». Le pipeline de tuiles n'ayant aucune dépendance npm,
`npm install --package-lock-only` exécuté dans `pipeline/` produit un verrou minimal à
committer avec `package.json`.

Toute correction de ce type ajoute un commit : mettre à jour `commit:` dans
`metadata/fr.speedlimitwidget.yml` (dans le dépôt source et dans le fork), pousser la branche
`add-fr.speedlimitwidget` pour relancer la CI, puis éditer la ligne `Commit:` de la
description de la merge request.

### La description de la merge request contient des artefacts `\n`

Recoller le contenu de `dist/fdroid/MR_DESCRIPTION.md` avec le bouton **Edit** de la
merge request, en collant du texte brut (sans échappement). Vérifier aussi le titre :
`New app: SpeedLimitWidget`.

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

- Les captures d'écran sont déjà en place (`fastlane/metadata/android/fr-FR/images/phoneScreenshots/`
  et `en-US/images/phoneScreenshots/`, `1.png` et `2.png`, 1080x2400) : les remplacer ou en
  ajouter (`3.png`…) lors d'une version ultérieure, puis ré-épinguer le commit dans la fiche.
  Elles sont publiées telles quelles : ne rien y laisser de personnel (position, adresse).
- Renseigner l'adresse de contact et le lien de don dans la fiche F-Droid (déjà fournis par
  le modèle : `AuthorEmail`, `Donate`).
