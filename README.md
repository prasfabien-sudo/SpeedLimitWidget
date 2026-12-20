# SpeedLimitWidget

Application Android native qui alerte en cas d'excès de vitesse par rapport à la
limite légale, avec un widget d'écran d'accueil et une bulle flottante optionnelle.

Projet indépendant, sans lien avec les projets Athenys ou Dobson Push-To.

## État du projet

- **M1 (terminé)** : espace du dépôt, scaffold Gradle, écran minimal, script de déploiement.
- **M2 (en cours)** : service GPS de premier plan, alertes continues, limites depuis des tuiles OSM locales.
  Service de premier plan, alertes son/vibration, notification permanente et lecture des tuiles
  locales en place ; les tuiles réelles arrivent avec le pipeline M4.
- **M3 (en cours)** : widget d'accueil (Compact / Détaillé) avec configuration à la pose et réglages.
  Widget Compact / Détaillé, configuration à la pose et section Widget de l'écran principal en place.
- **M4 (en cours)** : bulle flottante optionnelle, pipeline de tuiles OSM et publication.
  Bulle flottante par-dessus OsmAnd et les autres applications en place (interrupteur
  « Affichage » de l'écran principal, autorisation « Afficher par-dessus les autres
  applications », position mémorisée) : elle affiche l'état du contrôle, la vitesse et la
  limite, se rafraîchit seule, se recrée si le système retire sa fenêtre et passe en
  « En attente du signal GPS » quand les relevés s'arrêtent. C'est une superposition
  indépendante : aucune donnée n'est échangée avec OsmAnd. L'écran principal comporte un
  bloc « Diagnostic » (âge du relevé GPS, tuiles OSM locales installées, état de la bulle,
  présence d'OsmAnd sur l'appareil) pour distinguer un manque de couverture d'une panne.
  Le raccourci lanceur « OsmAnd + bulle » et le bouton « Démarrer et ouvrir OsmAnd »
  activent la bulle, démarrent le suivi puis ouvrent OsmAnd (Android ne permettant pas
  de détecter automatiquement le lancement d'une autre application. Pipeline de tuiles
  et publication à venir.
- M5 : tests, simulation sur émulateur, finitions.

## Principes retenus

- Limites légales issues d'OpenStreetMap (licence ODbL), utilisées **hors-ligne**
  via des tuiles compactes reconstruites mensuellement et publiées dans les Releases
  du dépôt ; aucun appel aux serveurs OSM publics depuis le téléphone.
- Alertes continues tant que la vitesse reste au-dessus de la limite : cadence
  réglable 2 / 5 / 10 / 15 / 20 / 30 / 60 s ou alerte unique (défaut 15 s).
- Widget d'accueil non flottant, contenu sans doublon avec OsmAnd :
  état, dépassement, heure du dernier relevé en option.
- Bulle flottante optionnelle par-dessus les autres applications (OsmAnd inclus),
  déplaçable, activable dans l'écran principal ; elle nécessite l'autorisation système
  « Afficher par-dessus les autres applications ». Elle affiche l'état, la vitesse et la
  limite ; c'est une superposition indépendante, sans communication avec OsmAnd.
- Aucun émoji dans l'interface, icônes vectorielles locales uniquement.

## Prérequis

- Node.js et npm (pour le pipeline de tuiles, à partir de M4)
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

## Structure du projet

```text
SpeedLimitWidget/
├─ app/                          Application Android (Kotlin, XML Views)
│  └─ src/main/java/fr/speedlimitwidget/
├─ pipeline/                     Pipeline de construction des tuiles OSM (M4)
├─ .github/workflows/data.yml    Reconstruction mensuelle des tuiles (M4)
├─ deployer.ps1                  Compilation et installation
├─ README.md
└─ AGENTS.md
```

## Données et licence

Les données de limitation de vitesse proviennent d'OpenStreetMap et sont utilisées
sous licence ODbL : « © les contributeurs d'OpenStreetMap (ODbL) ».
