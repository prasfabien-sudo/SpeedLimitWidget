# SpeedLimitWidget

Application Android native qui alerte en cas d'excès de vitesse par rapport à la
limite légale, avec un widget d'écran d'accueil et une bulle flottante optionnelle.

Projet indépendant, sans lien avec les projets Athenys ou Dobson Push-To.

## État du projet

- **M1 (en cours)** : espace du dépôt, scaffold Gradle, écran minimal, script de déploiement.
- M2 : service GPS de premier plan, alertes continues, limites depuis des tuiles OSM locales.
- M3 : widget d'accueil (Compact / Détaillé) avec configuration à la pose et réglages.
- M4 : bulle flottante optionnelle, pipeline de tuiles OSM et publication.
- M5 : tests, simulation sur émulateur, finitions.

## Principes retenus

- Limites légales issues d'OpenStreetMap (licence ODbL), utilisées **hors-ligne**
  via des tuiles compactes reconstruites mensuellement et publiées dans les Releases
  du dépôt ; aucun appel aux serveurs OSM publics depuis le téléphone.
- Alertes continues tant que la vitesse reste au-dessus de la limite : cadence
  réglable 2 / 5 / 10 / 15 / 20 / 30 / 60 s ou alerte unique (défaut 15 s).
- Widget d'accueil non flottant, contenu sans doublon avec OsmAnd :
  état, dépassement, heure du dernier relevé en option.
- Bulle flottante optionnelle par-dessus les autres applications, déplaçable.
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
