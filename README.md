# MultiSpace 1.1

Application Android native Kotlin/Jetpack Compose.

## Fonctionnalités
- Catalogue asynchrone des applications lançables installées (recherche par nom ou paquet, filtres **Toutes / Favoris / Récentes**, icônes mises en cache).
- **Favoris épinglables et réordonnables** persistés localement, affichés en priorité dans la barre flottante.
- **Barre flottante améliorée** :
  - mode **bulle discrète** aimantée aux bords de l'écran et **panneau vertical dépliable** scrollable ;
  - vraies icônes d'applications, bouton retour vers MultiSpace, repli et fermeture rapide ;
  - position mémorisée, limites d'écran respectées, opacité réglable et lancement optionnel en mode adjacent (`FLAG_ACTIVITY_LAUNCH_ADJACENT`).
- **Tuile des Réglages rapides** (`TileService`) pour activer/désactiver la barre depuis n'importe quel écran.
- **Notification persistante interactive** (appui pour rouvrir MultiSpace + action **Arrêter**).
- Interface **edge-to-edge** compatible Android 15, thème sombre natif, icône adaptative et raccourci d'exclusion d'optimisation batterie (utile sur TECNO/HiOS).

## Limites importantes
Cette version est un lanceur flottant : elle ne transforme pas arbitrairement les applications tierces en fenêtres intégrées. Le lancement d'une application en mode adjacent/fenêtre dépend du support multi-fenêtres du système TECNO/Android et de l'application cible. L'intégration Shizuku et les dispositions multi-fenêtres avancées sont prévues pour une version ultérieure.

## Compilation
Le workflow GitHub Actions construit `app-debug.apk` à chaque push sur `main` ou lancement manuel.
- Android SDK 36 (`targetSdk = 35`, `minSdk = 24`)
- JDK 17
- Gradle 8.9
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21

## Installation
Autoriser l'installation d'applications provenant de la source utilisée, puis installer l'APK debug.
