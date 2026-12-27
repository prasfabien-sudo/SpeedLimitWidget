# Règles du projet SpeedLimitWidget

## Interface utilisateur

- Ne jamais utiliser d'émojis dans l'interface, y compris dans les libellés, boutons, menus, messages et éléments générés dynamiquement (y compris le widget et la bulle flottante).
- Utiliser des icônes vectorielles locales (VectorDrawable XML dans `app/src/main/res/drawable/`). Ne pas charger de bibliothèque d'icônes ni de ressource distante.
- Garder les icônes accessibles (icônes décoratives masquées aux lecteurs d'écran et icônes informatives dotées d'un intitulé accessible).
- Textes de l'interface en français.

## Version de l'application

- À chaque modification de l'application, incrémenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
- Mettre à jour la section « État du projet » du `README.md` lorsque le jalon ou le comportement change.

## Tests automatisés

- Ne pas exécuter les tests automatisés (`.\gradlew.bat testDebugUnitTest` ou `.\deployer.ps1 -Test` lorsqu'il existera) pendant les développements courants : correctifs, retouches d'interface, refactorings et documentation.
- Les exécuter uniquement lors de la création d'une nouvelle fonctionnalité ou sur demande explicite de l'utilisateur.
- En cas de doute sur la nécessité de lancer les tests, demander l'accord de l'utilisateur avant l'exécution, puis exploiter et rapporter les résultats.

## Dépendances externes

- L'application ne dépend d'aucune autre application installée : ne pas réintroduire de lien, de requête de paquet ou de libellé vers une application tierce (navigation ou autre).
- La publication F-Droid est préparée : pas de dépendance propriétaire, pas de traqueur, licence GPL-3.0-or-later ; mettre à jour `fastlane/metadata/android/fr-FR/` (notes de version par `versionCode`) et `fdroid/metadata/fr.speedlimitwidget.yml` à chaque version.

## Stack et versions

- Kotlin natif, XML Views et Material, sans bibliothèque d'icônes ni framework web.
- Gradle 8.14.3 (wrapper), Android Gradle Plugin 8.13.0, Kotlin 2.2.21, compileSdk/targetSdk 36, minSdk 26.
- Ne pas modifier ces versions sans raison explicite : elles sont alignées sur l'environnement Android validé de la machine.
- Les données de limitation de vitesse proviennent d'OpenStreetMap (ODbL) et restent utilisables hors-ligne une fois téléchargées. Les appels Overpass à l'exécution sont autorisés uniquement pour télécharger les tuiles de la zone autour de la position (rayon 10 km, rechargement à 2 km de la limite, miroirs avec temporisation) ; ne pas appeler les services de tuiles ni Nominatim. L'attribution ODbL reste affichée dans l'interface.
