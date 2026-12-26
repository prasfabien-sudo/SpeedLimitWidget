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
  Bulle flottante par-dessus OsmAnd et les autres applications en place (interrupteur
  « Affichage » de l'écran principal, autorisation « Afficher par-dessus les autres
  applications », position mémorisée) : jauge circulaire compacte inspirée d'un compteur
  (cadran sombre à graduations, vitesse au centre, mention « km/h » et pastille de limite
  blanche cerclée de rouge en haut à droite, arc coloré selon l'état), complétée par une
  pastille d'état. Elle se rafraîchit seule, se recrée si le système retire sa fenêtre et
  passe en « En attente du signal GPS » quand les relevés s'arrêtent. En état normal elle
  n'affiche aucun libellé « OK » (la jauge verte suffit) : seuls les états porteurs
  d'information (excès, limite inconnue, arrêt, attente GPS) sont libellés. C'est une
  superposition indépendante : aucune donnée n'est échangée avec OsmAnd. L'écran principal
  comporte un bloc « Diagnostic » (âge du relevé GPS, tuiles OSM locales installées, état
  de la bulle, présence d'OsmAnd sur l'appareil) pour distinguer un manque de couverture
  d'une panne.
  Le raccourci lanceur « OsmAnd + bulle » et le bouton « Démarrer et ouvrir OsmAnd »
  activent la bulle, démarrent le suivi puis ouvrent OsmAnd (Android ne permettant pas
  de détecter automatiquement le lancement d'une autre application.
  Tuiles OSM téléchargées automatiquement par zone autour de la position (rayon 10 km,
  rechargement quand la position approche à 2 km de la limite couverte) : requêtes
  Overpass à l'exécution avec miroirs et temporisation, fusion des tuiles dans le
  stockage privé. Mise à jour manuelle (bouton « Mettre à jour les tuiles maintenant »,
  indicateur de chargement dans le bouton), vérification périodique quotidienne
  (WorkManager) et réglages (mise à jour automatique, Wi-Fi uniquement, recherche de la
  limite même à l'arrêt). Le Diagnostic indique le nombre de tuiles, la couverture de la
  zone et la date de mise à jour.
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
- Bulle flottante optionnelle par-dessus les autres applications (OsmAnd inclus),
  déplaçable, activable dans l'écran principal ; elle nécessite l'autorisation système
  « Afficher par-dessus les autres applications ». C'est une jauge circulaire (vitesse,
  « km/h », pastille de limite et pastille d'état) ; c'est une superposition indépendante,
  sans communication avec OsmAnd.
- Aucun émoji dans l'interface, icônes vectorielles locales uniquement.

## Prérequis

- Node.js 22 ou plus (pour le pipeline de tuiles ; aucune dépendance npm)
- JDK 17 ou plus (JDK 21 validé)
- SDK Android avec la plateforme `android-36` et `platform-tools`
  (chemin par défaut : `%LOCALAPPDATA%\DobsonAndroidTools\Android\Sdk`)

## Compiler et installer

Le script `deployer.ps1` compile l'APK de débogage puis l'installe sur l'appareil
Android détecté (mobile ou émulateur) :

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
`-ApkPath "C:\chemin\vers\app-debug.apk"`.

La compilation est journalisée dans `deployer-build.log`.

## Tuiles OSM locales

Les limites de vitesse proviennent de tuiles JSON (grille de 0,05°) issues d'OpenStreetMap
(ODbL). L'application télécharge automatiquement les tuiles autour de la position :

- au premier relevé GPS, ou quand la position approche à moins de 2 km de la limite de la
  zone déjà couverte, une requête Overpass récupère les routes limitées dans un rayon de
  10 km autour de la position ;
- seules les tuiles manquantes sont ajoutées, les zones déjà acquises sont conservées ;
- une zone de plus de 30 jours est rafraîchie lors de la vérification périodique
  quotidienne ou de la mise à jour manuelle.

Mises à jour : bouton « Mettre à jour les tuiles maintenant » dans la section « Tuiles OSM
locales » (utilise la dernière position connue ou en acquiert une ponctuellement ; un
indicateur de chargement s'affiche dans le bouton pendant le téléchargement), vérification
périodique quotidienne (WorkManager) ; réglages « Mise à jour automatique des tuiles »,
« Télécharger les tuiles uniquement en Wi-Fi » (par défaut : réseau mobile autorisé,
quelques centaines de Ko par zone) et « Rechercher la limite même à l'arrêt » (activé par
défaut : la limite est cherchée aussi sous 5 km/h). Les serveurs Overpass par défaut sont
`overpass.openstreetmap.fr`, `overpass-api.de`, `overpass.kumi.systems` puis
`maps.mail.ru`, essayés successivement en cas d'erreur ou de réponse inexploitable. Une
réponse trop volumineuse (plus de 8 Mo) est lue en flux borné et l'emprise est alors
découpée automatiquement en quartiers, avec un budget maximal de 64 requêtes par mise à
jour.

L'attribution « © les contributeurs d'OpenStreetMap (ODbL) » est affichée dans
l'application. Le pipeline Node.js (`pipeline/`, `pipeline/README.md`) reste un outil de
développement et de test (génération d'une archive complète pour inspection).

Seules les routes portant une limite explicite dans OpenStreetMap sont présentes (plus
`living_street` à 20 km/h) ; ailleurs, la limite reste « inconnue ».

## Structure du projet

```text
SpeedLimitWidget/
├─ app/                          Application Android (Kotlin, XML Views)
│  └─ src/main/java/fr/speedlimitwidget/
├─ pipeline/                     Pipeline de construction des tuiles OSM (Node.js)
│  └─ build-tiles.mjs            Archive de tuiles (Overpass, GeoJSON seq)
├─ .github/workflows/data.yml    Reconstruction mensuelle des tuiles (GitHub Actions)
├─ deployer.ps1                  Compilation et installation
├─ README.md
└─ AGENTS.md
```

## Données et licence

Les données de limitation de vitesse proviennent d'OpenStreetMap et sont utilisées
sous licence ODbL : « © les contributeurs d'OpenStreetMap (ODbL) ».
