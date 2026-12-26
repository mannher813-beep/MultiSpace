# MultiSpace 1.0

Application Android native Kotlin/Jetpack Compose.

## Fonctionnalités de cette première base
- Catalogue des applications lançables installées.
- Recherche et lancement d'applications.
- Barre flottante déplaçable avec raccourcis.
- Autorisation d'affichage par-dessus les autres applications.
- Service au premier plan avec notification persistante.

## Limites importantes
Cette version est un lanceur flottant : elle ne transforme pas arbitrairement les applications tierces en fenêtres intégrées. Le lancement d'une application dans une vraie fenêtre dépend du support multi-fenêtres du système TECNO/Android et de l'application cible. L'intégration Shizuku et les dispositions multi-fenêtres avancées sont prévues pour une version ultérieure.

## Compilation
Le workflow GitHub Actions construit `app-debug.apk` à chaque push sur `main` ou lancement manuel.
- Android SDK 36
- JDK 17
- Gradle 8.9
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21

## Installation
Autoriser l'installation d'applications provenant de la source utilisée, puis installer l'APK debug.
