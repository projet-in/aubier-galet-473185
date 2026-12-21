# Licences tierces — Donbonbon TV

- **AndroidX Media3** (ExoPlayer, UI, HLS…) : Apache License 2.0.
  https://github.com/androidx/media
- **Décodage audio logiciel FFmpeg** : artefact
  `org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1` (Jellyfin),
  distribué sous **GNU General Public License v3.0**
  (https://www.gnu.org/licenses/gpl-3.0.txt), intégrant FFmpeg
  (https://ffmpeg.org/legal.html). Source du composant :
  https://github.com/jellyfin/jellyfin-androidx-media
  Il sert uniquement de repli pour décoder AC3/EAC3/DTS sur les
  boîtiers sans décodeur matériel (ex. Formuler Z10 SE).

⚠️ Obligation GPL-3.0 : toute distribution publique de l'APK/AAB
contenant ce composant (GitHub, Play Store…) impose de fournir le
code source correspondant de l'application sous GPL-3.0, ou de
retirer le composant avant publication. À décider avant toute
publication ; l'usage personnel/test n'est pas une distribution
publique.

## Donbonbon TV

Le code source de Donbonbon TV dans ce dossier est distribué sous
**GNU General Public License v3.0** (voir [LICENSE](LICENSE)),
conformément à l'obligation ci-dessus pour la distribution publique
des binaires contenant le décodeur FFmpeg GPL-3.0.
