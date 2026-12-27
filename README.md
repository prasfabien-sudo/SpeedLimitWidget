# SpeedLimitWidget

Application Android native qui alerte en cas d'excès de vitesse par rapport à la
limite légale, avec une bulle flottante optionnelle.

Projet indépendant, sans lien avec les projets Athenys ou Dobson Push-To.

## État du projet

- **M1 (terminé)** : espace du dépôt, scaffold Gradle, écran minimal, script de déploiement.
- **M2 (en cours)** : service GPS de premier plan, alertes continues, limites depuis des tuiles OSM locales.
  Service de premier plan, alertes son/vibration (retour réglable « Son », « Vibreur » ou
  « Son et vibreur », trois bips courts sur le canal alarme à chaque excès et à chaque
  rappel, repli sur la sonnerie d'alarme système, canal musique si le volume alarme est
  nul, repli sur le vibreur en mode « Son » quand aucun canal audible n'a de volume,
  bouton « Tester l'alerte »), notification permanente et lecture des tuiles locales en
  place.
- **M3 (retiré)** : le widget d'écran d'accueil (Compact / Détaillé) a été retiré à la
  demande ; la bulle flottante reste la seule interface externe.
- **M4 (en cours)** : bulle flottante optionnelle, pipeline de tuiles OSM et publication.
  Bulle flottante par-dessus les autres applications en place (interrupteur
  « Affichage » de l'écran principal, autorisation « Afficher par-dessus les autres
  applications », position mémorisée) : jauge circulaire compacte inspirée d'un compteur
  (cadran sombre à graduations, vitesse au centre, mention « km/h » et pastille de limite
  blanche en haut à droite, arc coloré selon l'état). Aucun texte d'état n'est affiché :
  l'état se lit aux couleurs de la jauge (nombre et arc rouges en excès, arc orange quand
  la limite est inconnue, gris à l'arrêt, vitesse « -- » en attente du signal GPS). Elle
  se rafraîchit seule et se recrée si le système retire sa fenêtre. C'est une
  superposition indépendante : aucune donnée n'est échangée avec une autre application.
  L'écran principal comporte un bloc « Diagnostic » (âge du relevé GPS, tuiles OSM locales
  installées, état de la bulle) pour distinguer un manque de couverture d'une panne.
  L'application ne dépend d'aucune autre application installée ; le raccourci statique du
  lanceur (appui long sur l'icône) ouvre directement les réglages.
  Le raccourci de l'application (icône du lanceur) affiche directement la bulle sans
  passer par l'écran de réglages : la bulle est activée et le suivi démarré, l'activité
  de lancement se terminant aussitôt. L'écran de réglages n'est ouvert d'emblée que si
  l'autorisation de superposition ou la localisation précise manquent ; il reste
  accessible à tout moment par un appui sur la bulle ou sur la notification permanente.
  Tuiles OSM téléchargées automatiquement par zone autour de la position (rayon 10 km,
  rechargement quand la position approche à 2 km de la limite couverte) : requêtes
  Overpass à l'exécution avec miroirs et temporisation, fusion des tuiles dans le
  stockage privé. Limites lues dans `maxspeed`, `maxspeed:forward` / `maxspeed:backward`
  (limites par sens), `maxspeed:type`, `source:maxspeed`, `zone:maxspeed` et
  `zone:traffic` ; à défaut, limites par défaut françaises déduites (autoroute 130,
  voirie locale urbaine 50 ou rurale 80), réglage « Compléter avec les limites par
  défaut ». Mise à jour manuelle (bouton « Mettre à jour les tuiles maintenant »,
  indicateur de chargement dans le bouton), vérification périodique quotidienne
  (WorkManager) et réglages (mise à jour automatique, Wi-Fi uniquement, recherche de la
  limite même à l'arrêt, limites par défaut). Le Diagnostic indique le nombre de tuiles,
  la couverture de la zone et la date de mise à jour.
  Section « À propos » dans l'écran principal : auteur, boutons « Écrire à l'auteur »,
  « Signaler un bug » et « Proposer une amélioration » (messages `mailto:` préremplis avec
  la version de l'application), adresse de contact affichée et lien de don PayPal.
  Toutes les références à une application de navigation tierce ont été retirées : plus
  aucun lien ni requête de paquet vers une autre application.
  Préparation de la publication F-Droid : licence GPL-3.0-or-later (`LICENSE`),
  métadonnées `fastlane/metadata/android/fr-FR/` et `en-US/`, modèle de métadonnées fdroiddata
  (`fdroid/`). Demande d'inclusion déposée le 27 décembre 2026 sur `fdroid/fdroiddata`
  (merge request !64511, fiche `metadata/fr.speedlimitwidget.yml`) : après la vérification
  d'identité demandée par GitLab aux comptes récents, la CI du fork s'exécute et la demande
  attend la revue d'un mainteneur. Le scanner F-Droid a signalé l'absence de fichier de
  verrouillage pour le `package.json` du pipeline (`dependency file without lock`) :
  `pipeline/package-lock.json` a été ajouté et le commit épinglé dans la fiche mis à jour.
  Deux captures d'écran (écran principal avec la bulle flottante, bas de l'écran avec les
  tuiles OSM, la section À propos et le Diagnostic) sont fournies dans
  `fastlane/metadata/android/fr-FR/images/phoneScreenshots/` et `en-US/images/phoneScreenshots/`.
- M5 : tests, simulation sur émulateur, finitions.

## Principes retenus

- Limites légales issues d'OpenStreetMap (licence ODbL), stockées en tuiles compactes
  dans le téléphone (lisibles hors-ligne) et téléchargées à la demande par zone autour
  de la position via Overpass ; attribution ODbL affichée dans l'interface.
- Alertes continues tant que la vitesse reste au-dessus de la limite + tolérance
  réglable 0 / 1 / 2 / 5 km/h (défaut 0) : cadence réglable 2 / 5 / 10 / 15 / 20 / 30 / 60 s
  ou alerte unique (défaut 15 s). Retour d'alerte réglable : « Son », « Vibreur » ou
  « Son et vibreur » (défaut) ; le bouton « Tester l'alerte » de l'écran principal joue
  immédiatement le retour choisi.
- L'état du suivi affiché par l'écran principal tient compte du service réellement en
  cours d'exécution : un état mémorisé laissé par un processus interrompu est corrigé au
  lancement, et le bouton propose « Démarrer le suivi ».
- Bulle flottante optionnelle par-dessus les autres applications, déplaçable, activable
  dans l'écran principal ; elle nécessite l'autorisation système « Afficher par-dessus les
  autres applications ». Le raccourci de l'application l'affiche directement et l'écran de
  réglages s'ouvre par un appui sur la bulle. C'est une jauge circulaire (vitesse,
  « km/h » et pastille de limite) sans texte d'état ; c'est une superposition
  indépendante, sans communication avec une autre application.
- Aucun émoji dans l'interface, icônes vectorielles locales uniquement.

## Prérequis

- Node.js 22 ou plus (pour le pipeline de tuiles ; aucune dépendance npm)
- JDK 17 ou plus (JDK 21 validé)
- SDK Android avec la plateforme `android-36` et `platform-tools`
  (chemin par défaut : `%LOCALAPPDATA%\DobsonAndroidTools\Android\Sdk`)

## Compiler et installer

Le script `deployer.ps1` compile l'APK de débogage puis l'installe sur l'appareil
Android détecté (mobile ou émulateur). L'APK est produit sous
`app\build\outputs\apk\debug\SpeedLimitWidget.apk` :

```powershell
.\deployer.ps1
```

| Commande | Effet |
|---|---|
| `.\deployer.ps1` | Compilation puis installation sur l'appareil détecté |
| `.\deployer.ps1 -Build` | Compilation seule (`gradlew assembleDebug`) |
| `.\deployer.ps1 -Deploy -Target Emulateur` | Installation seule de l'APK existant |
| `.\deployer.ps1 -Launch` | Ouvre l'application après l'installation |
| `.\deployer.ps1 -Clean -Launch` | Nettoyage, compilation, installation et ouverture |
| `.\deployer.ps1 -Diagnose` | Diagnostic lecture seule (SDK, ADB, appareils, APK, Java) |

Paramètres complémentaires : `-SdkPath "C:\chemin\vers\Android\Sdk"` et
`-ApkPath "C:\chemin\vers\SpeedLimitWidget.apk"`.

La compilation est journalisée dans `deployer-build.log`.

## Tuiles OSM locales

Les limites de vitesse proviennent de tuiles JSON (grille de 0,05°) issues d'OpenStreetMap
(ODbL). L'application télécharge automatiquement les tuiles autour de la position :

- au premier relevé GPS, ou quand la position approche à moins de 2 km de la limite de la
  zone déjà couverte, une requête Overpass récupère les routes concernées dans un rayon de
  10 km autour de la position ;
- seules les tuiles manquantes sont ajoutées, les zones déjà acquises sont conservées ;
- une zone de plus de 30 jours est rafraîchie lors de la vérification périodique
  quotidienne ou de la mise à jour manuelle.

Limites exploitées : `maxspeed`, `maxspeed:forward` / `maxspeed:backward` (limites par
sens, stockées à part dans la tuile), `maxspeed:type`, `source:maxspeed`,
`zone:maxspeed`, `zone:traffic` (codes `FR:urban` 50, `FR:rural` 80, `FR:motorway` 130,
`FR:zone30` 30, `FR:zone20` 20, `walk` 20) et `living_street` à 20 km/h. Lorsque la limite
reste inconnue, elle est complétée par la limite légale par défaut française : autoroute
130 km/h, `residential` / `unclassified` 50 km/h en zone urbaine (éclairage public,
trottoir, riverains ou tag `*:urban`) et 80 km/h hors zone urbaine. Ces limites déduites
sont marquées dans la tuile et signalées dans l'interface (anneau orange sur le panneau de
limite, mention « (par défaut) » dans l'écran principal) ; les autres classes de routes
(`service`, `tertiary`, `secondary`, `primary`, `trunk`, `motorway_link`) restent
« inconnues » car leurs valeurs par défaut sont trop variables.

Mises à jour : bouton « Mettre à jour les tuiles maintenant » dans la section « Tuiles OSM
locales » (utilise la dernière position connue ou en acquiert une ponctuellement ; un
indicateur de chargement s'affiche dans le bouton pendant le téléchargement), vérification
périodique quotidienne (WorkManager) ; réglages « Mise à jour automatique des tuiles »,
« Télécharger les tuiles uniquement en Wi-Fi » (par défaut : réseau mobile autorisé,
quelques centaines de Ko à quelques Mo par zone depuis l'ajout des routes locales sans
limite explicite), « Rechercher la limite même à l'arrêt » (activé par défaut : la limite
est cherchée aussi sous 5 km/h) et « Compléter avec les limites par défaut (50 / 80 / 130) »
(activé par défaut). Les serveurs Overpass par défaut sont `overpass.openstreetmap.fr`,
`overpass-api.de` puis `overpass.kumi.systems`, essayés successivement en
cas d'erreur ou de réponse inexploitable. Une réponse trop volumineuse (plus de 8 Mo) est
lue en flux borné et l'emprise est alors découpée automatiquement en quartiers, avec un
budget maximal de 64 requêtes par mise à jour.

La recherche de la limite pour la position courante suit un ordre de priorité : route
explicite dans le sens de circulation (25 m), route explicite sans contrainte de sens
(25 m), route explicite jusqu'à 50 m, puis limite déduite si le réglage est actif.

L'attribution « © les contributeurs d'OpenStreetMap (ODbL) » est affichée dans
l'application. Le pipeline Node.js (`pipeline/`, `pipeline/README.md`) reste un outil de
développement et de test (génération d'une archive complète pour inspection) et applique
les mêmes règles de sélection et de déduction.

Les routes sans aucun tag de limite et hors des classes couvertes par les limites par
défaut restent « inconnues ».

## Structure du projet

```text
SpeedLimitWidget/
├─ app/                          Application Android (Kotlin, XML Views)
│  └─ src/main/java/fr/speedlimitwidget/
├─ pipeline/                     Pipeline de construction des tuiles OSM (Node.js)
│  └─ build-tiles.mjs            Archive de tuiles (Overpass, GeoJSON seq)
├─ fastlane/metadata/android/    Fiche F-Droid (titre, descriptions, notes de version)
├─ fdroid/                       Modèle de métadonnées fdroiddata et procédure de publication
├─ .github/workflows/data.yml    Reconstruction mensuelle des tuiles (GitHub Actions)
├─ .github/FUNDING.yml           Lien de don PayPal (bouton Sponsor sur GitHub)
├─ LICENSE                       GNU GPL v3 ou ultérieure
├─ deployer.ps1                  Compilation et installation
├─ README.md
└─ AGENTS.md
```

## Installation depuis F-Droid

L'application est préparée pour F-Droid : licence libre GPL-3.0-or-later, aucune
dépendance propriétaire, aucun traqueur, métadonnées prêtes dans
`fastlane/metadata/android/fr-FR/` et modèle de fiche dans
`fdroid/metadata/fr.speedlimitwidget.yml`.

La demande d'inclusion se fait publiquement sur le dépôt `fdroiddata` de F-Droid ; la
procédure pas à pas, les points de conformité et les commandes de vérification sont
décrits dans `fdroid/README.md`. Une fois la fiche publiée, l'installation se fait comme
pour toute application F-Droid (dépôt officiel activé dans l'application F-Droid).

En attendant la publication, l'APK de débogage se compile et s'installe avec
`.\deployer.ps1`.

## Soutenir le projet et contacter l'auteur

- Écrire à l'auteur, signaler un bug ou proposer une amélioration :
  `athenys.astro@gmail.com` (également accessible depuis la section « À propos » de
  l'écran principal, avec des messages préremplis).
- Faire un don via PayPal : <https://paypal.me/fabienpras> (don volontaire, au bénéfice
  de Fabien Pras).
- Signaler un problème ou consulter le code : <https://github.com/prasfabien-sudo/SpeedLimitWidget>.

## Données et licence

Le code de l'application est distribué sous licence GNU General Public License
version 3 ou ultérieure (voir `LICENSE`), © Fabien Pras.

Les données de limitation de vitesse proviennent d'OpenStreetMap et sont utilisées
sous licence ODbL : « © les contributeurs d'OpenStreetMap (ODbL) ».
