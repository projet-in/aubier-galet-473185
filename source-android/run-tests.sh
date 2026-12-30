#!/usr/bin/env bash
# Tests logiques hors Android (parseur M3U, URL Xtream) avec données factices.
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk-17.0.21.1+2}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$OUT" \
  app/src/main/java/be/donbonbon/tv/Channel.java \
  app/src/main/java/be/donbonbon/tv/Library.java \
  app/src/main/java/be/donbonbon/tv/CatalogFilter.java \
  app/src/main/java/be/donbonbon/tv/CatalogRows.java \
  app/src/main/java/be/donbonbon/tv/CatalogRowWindow.java \
  app/src/main/java/be/donbonbon/tv/StalkerProtocol.java \
  app/src/main/java/be/donbonbon/tv/CatalogLayout.java \
  app/src/main/java/be/donbonbon/tv/PreviewPolicy.java \
  app/src/main/java/be/donbonbon/tv/PhoneLayout.java \
  app/src/main/java/be/donbonbon/tv/MobileLayoutPolicy.java \
  app/src/main/java/be/donbonbon/tv/PosterPolicy.java \
  app/src/main/java/be/donbonbon/tv/CatalogLoadProgress.java \
  app/src/main/java/be/donbonbon/tv/CatalogFetch.java \
  app/src/main/java/be/donbonbon/tv/LoadWatchdog.java \
  app/src/main/java/be/donbonbon/tv/LoadCoordinator.java \
  app/src/main/java/be/donbonbon/tv/DiagnosticLog.java \
  app/src/main/java/be/donbonbon/tv/SourceConnection.java \
  app/src/main/java/be/donbonbon/tv/Net.java \
  app/src/main/java/be/donbonbon/tv/CatalogLoadGate.java \
  app/src/main/java/be/donbonbon/tv/CatalogRestorePolicy.java \
  app/src/main/java/be/donbonbon/tv/SessionPolicy.java \
  app/src/main/java/be/donbonbon/tv/CatalogCacheCodec.java \
  app/src/main/java/be/donbonbon/tv/SessionMarker.java \
  app/src/main/java/be/donbonbon/tv/Catchup.java \
  app/src/main/java/be/donbonbon/tv/Epg.java \
  app/src/main/java/be/donbonbon/tv/FreeSource.java \
  app/src/main/java/be/donbonbon/tv/InternetArchive.java \
  app/src/main/java/be/donbonbon/tv/M3uParser.java \
  app/src/main/java/be/donbonbon/tv/SeriesSeasons.java \
  app/src/main/java/be/donbonbon/tv/SeriesGrouping.java \
  app/src/main/java/be/donbonbon/tv/UpdateChecker.java \
  app/src/main/java/be/donbonbon/tv/XtreamUrls.java \
  app/src/main/java/be/donbonbon/tv/SourceCredentials.java \
  app/src/main/java/be/donbonbon/tv/AudioTrackChoice.java \
  app/src/main/java/be/donbonbon/tv/SubtitleTrackChoice.java \
  app/src/main/java/be/donbonbon/tv/SourceImport.java \
  app/src/main/java/be/donbonbon/tv/VideoLayout.java \
  app/src/main/java/be/donbonbon/tv/PlayerBarPolicy.java \
  app/src/main/java/be/donbonbon/tv/PlayerSeekPolicy.java \
  app/src/main/java/be/donbonbon/tv/PlayerSubtitleStyle.java \
  app/src/main/java/be/donbonbon/tv/SafeStartup.java \
  app/src/main/java/be/donbonbon/tv/ResumeChoice.java \
  app/src/main/java/be/donbonbon/tv/EpisodePickerNav.java \
  app/src/main/java/be/donbonbon/tv/CategoryLanguageSort.java \
  app/src/main/java/be/donbonbon/tv/TitleInfo.java \
  app/src/main/java/be/donbonbon/tv/FluidityPolicy.java \
  app/src/main/java/be/donbonbon/tv/CatalogPosition.java \
  app/src/main/java/be/donbonbon/tv/TvFeatures.java \
  app/src/main/java/be/donbonbon/tv/RemoteKeys.java \
  app/src/main/java/be/donbonbon/tv/EpgGrid.java \
  app/src/main/java/be/donbonbon/tv/FavoriteGroups.java \
  app/src/main/java/be/donbonbon/tv/FavoritePersistence.java \
  app/src/main/java/be/donbonbon/tv/FavoriteFileStore.java \
  app/src/main/java/be/donbonbon/tv/AdultChannels.java \
  app/src/main/java/be/donbonbon/tv/LoadingNav.java \
  app/src/main/java/be/donbonbon/tv/RamInfo.java \
  app/src/main/java/be/donbonbon/tv/PlayerMainMenu.java \
  app/src/main/java/be/donbonbon/tv/EpgLoadPolicy.java \
  app/src/main/java/be/donbonbon/tv/DialogNavPolicy.java \
  app/src/main/java/be/donbonbon/tv/VideoSurfacePolicy.java \
  app/src/main/java/be/donbonbon/tv/UiWatchdogPolicy.java \
  app/src/main/java/be/donbonbon/tv/PlayerWatchdog.java \
  app/src/main/java/be/donbonbon/tv/DvbTuner.java \
  app/src/main/java/be/donbonbon/tv/IdleCatalogPolicy.java \
  tools-test/TestMain.java
"$JAVA_HOME/bin/java" -cp "$OUT" TestMain
