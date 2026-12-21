# Donbonbon TV — code source Android

Lecteur IPTV Android en français, sans publicité, pour les sources
légales de l'utilisateur (playlist M3U ou Xtream Codes) et une source
gratuite optionnelle de playlists publiques. Aucun identifiant n'est
fourni par l'application ; les identifiants saisis par l'utilisateur
restent sur son appareil.

- Package : `be.donbonbon.tv`
- Version : 1.6.5 (versionCode 13)
- Android minimum : 7.0 (API 24) — cible : Android 15 (API 35)
- Téléphone, tablette et Android TV / boîtiers (navigation D-pad)

## Licence

Ce programme est un logiciel libre : vous pouvez le redistribuer et/ou
le modifier selon les termes de la GNU General Public License telle
que publiée par la Free Software Foundation, version 3 de la licence.
Voir le fichier [LICENSE](LICENSE) pour le texte complet, et
[LICENCES.md](LICENCES.md) pour les composants tiers (AndroidX Media3
sous Apache-2.0 ; décodage audio FFmpeg via l'artefact Jellyfin sous
GPL-3.0, utilisé en repli pour AC3/EAC3/DTS sur les boîtiers sans
décodeur matériel).

Ce programme est distribué dans l'espoir qu'il sera utile, mais SANS
AUCUNE GARANTIE ; sans même la garantie implicite de QUALITÉ MARCHANDE
ou d'ADÉQUATION À UN USAGE PARTICULIER. Voir la GNU General Public
License pour plus de détails.

## Construire

Prérequis : JDK 17, Android SDK platform 35, build-tools 35.0.0.

Avec Gradle / Android Studio :

```sh
export JAVA_HOME=/chemin/vers/jdk-17
export ANDROID_HOME=/chemin/vers/android-sdk
gradle :app:assembleDebug
```

Sans Gradle, le script fourni télécharge les dépendances épinglées
depuis Google Maven / Maven Central puis enchaîne aapt2, javac, d8,
zipalign et apksigner :

```sh
export JAVA_HOME=/chemin/vers/jdk-17
export ANDROID_HOME=/chemin/vers/android-sdk
./scripts/build-apk.sh
```

La signature release lit `signing/signing.properties`
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) : ce dossier
n'est **pas** fourni, créez votre propre clé. Sans lui, seul un build
debug/non signé est possible.

Tests logiques hors Android (données factices) :

```sh
JAVA_HOME=/chemin/vers/jdk-17 ./run-tests.sh
```

Note : les icônes PNG de lancement ne sont pas incluses dans ce
dépôt (fichiers binaires) ; l'icône adaptative vectorielle
(`res/mipmap-anydpi-v26/`, API 26+) est fournie. Pour API 24-25,
ajoutez vos `ic_launcher.png` dans les dossiers `mipmap-*dpi`.
