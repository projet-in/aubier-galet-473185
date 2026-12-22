package be.donbonbon.tv;

import java.util.List;
import java.util.Locale;

/**
 * Dialogue de reprise (1.6.22, étendu en 1.6.23, personnel) :
 * logique pure, testable hors Android.
 *
 * Au reclic sur un film, un épisode ou une série commencés, on
 * propose « Reprendre … à mm:ss » / « Depuis le début … » /
 * « Annuler » au lieu de reprendre automatiquement en silence.
 * Série commencée (1.6.23) : en plus, reprendre l'épisode en
 * cours depuis son début et choisir une saison/un épisode
 * (fiche, sans lecture).
 * Jamais proposé au tout début (&lt; 15 s) ni quasi terminé
 * (reste &lt; 60 s ou plus de 95 % vu) : mêmes seuils que
 * {@link Library#resumePositionMs(long, long)}, la reprise y est
 * déjà effacée et la lecture repart du début / l'écran des
 * épisodes s'ouvre comme avant.
 */
public final class ResumeChoice {

    private ResumeChoice() {}

    /** Position à proposer en reprise, 0 = ne rien proposer. */
    public static long offerPositionMs(long positionMs,
                                       long durationMs) {
        return Library.resumePositionMs(positionMs, durationMs);
    }

    public static boolean shouldOffer(long positionMs,
                                      long durationMs) {
        return offerPositionMs(positionMs, durationMs) > 0;
    }

    /** « 12:34 », « 1:02:03 » — position précise du dialogue. */
    public static String formatClock(long ms) {
        long totalSeconds = Math.max(0, ms) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d",
                    hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    /** « S2E3 » si saison et épisode connus, sinon "". */
    public static String episodeCode(int season, int episode) {
        if (season < 0 || episode <= 0) return "";
        return "S" + season + "E" + episode;
    }

    /** « ▶ Reprendre S2E3 à 12:34 » (code omis si inconnu). */
    public static String seriesResumeLabel(int season, int episode,
                                           long positionMs) {
        String code = episodeCode(season, episode);
        return "▶ Reprendre " + (code.isEmpty() ? "" : code + " ")
                + "à " + formatClock(positionMs);
    }

    /** « ▶ Reprendre à 12:34 » pour un film. */
    public static String filmResumeLabel(long positionMs) {
        return "▶ Reprendre à " + formatClock(positionMs);
    }

    /** « ↺ Reprendre l'épisode en cours depuis le début
     *  (S2E3, à 00:00) » — même épisode, position remise à 0
     *  (code omis si saison/épisode inconnus). */
    public static String seriesEpisodeBeginningLabel(
            int season, int episode) {
        String code = episodeCode(season, episode);
        return "↺ Reprendre l'épisode en cours depuis le début ("
                + (code.isEmpty() ? "" : code + ", ")
                + "à " + formatClock(0) + ")";
    }

    /** « ↺ Depuis le début de la série (S1E1) ». */
    public static String seriesBeginningLabel() {
        return "↺ Depuis le début de la série (S1E1)";
    }

    /** Fiche saisons/épisodes, sans lancer de lecture. */
    public static String chooseSeasonEpisodeLabel() {
        return "☰ Choisir saison/épisode";
    }

    /** « ↺ Depuis le début » pour un film. */
    public static String filmBeginningLabel() {
        return "↺ Depuis le début";
    }

    /** « ↺ Début de l'épisode » pour un épisode individuel. */
    public static String episodeBeginningLabel() {
        return "↺ Début de l'épisode";
    }

    public static String cancelLabel() {
        return "Annuler";
    }

    /**
     * Premier épisode de la série (« Depuis le début de la
     * série ») : S1E1 quand il existe, sinon premier épisode de
     * la première saison régulière, sinon premier groupe
     * (spéciaux / sans saison), épisodes triés par numéro.
     * null si aucun épisode.
     */
    public static Channel firstEpisode(List<Channel> episodes) {
        List<SeriesSeasons.Season> seasons =
                SeriesSeasons.group(episodes);
        if (seasons.isEmpty()) return null;
        int index = SeriesSeasons.defaultSeasonIndex(
                seasons, SeriesSeasons.UNKNOWN);
        if (index < 0) index = 0;
        List<Channel> bucket = seasons.get(index).episodes;
        return bucket.isEmpty() ? null : bucket.get(0);
    }

    /**
     * Retrouve, dans les épisodes chargés d'une série, celui que
     * désigne une entrée récente : clé exacte d'abord (identité
     * par source), sinon id fournisseur (streamId, avec
     * archiveId/seriesId quand ils sont connus), sinon couple
     * saison/épisode unique. La source doit correspondre quand
     * elle est connue des deux côtés : la progression d'une
     * source ne désigne jamais un épisode d'une autre.
     * null si introuvable ou ambigu.
     */
    public static Channel findEpisode(List<Channel> episodes,
                                      String key, String sourceId,
                                      String streamId,
                                      String seriesId,
                                      String archiveId,
                                      int season, int episode) {
        if (episodes == null) return null;
        if (key != null && !key.isEmpty()) {
            for (Channel ep : episodes) {
                if (ep != null && key.equals(ep.key())) return ep;
            }
        }
        if (streamId != null && !streamId.isEmpty()) {
            Channel found = null;
            for (Channel ep : episodes) {
                if (ep == null || !streamId.equals(ep.streamId)) {
                    continue;
                }
                if (!sameSource(ep, sourceId)) continue;
                if (archiveId != null && !archiveId.isEmpty()
                        && !archiveId.equals(ep.archiveId)) continue;
                if (seriesId != null && !seriesId.isEmpty()
                        && ep.seriesId != null
                        && !ep.seriesId.isEmpty()
                        && !seriesId.equals(ep.seriesId)) continue;
                if (found != null) return null;
                found = ep;
            }
            if (found != null) return found;
        }
        if (season >= 0 && episode > 0) {
            Channel found = null;
            for (Channel ep : episodes) {
                if (ep == null || !sameSource(ep, sourceId)) continue;
                if (SeriesSeasons.seasonOf(ep) == season
                        && SeriesSeasons.episodeOf(ep) == episode) {
                    if (found != null) return null;
                    found = ep;
                }
            }
            return found;
        }
        return null;
    }

    private static boolean sameSource(Channel ep, String sourceId) {
        if (sourceId == null || sourceId.isEmpty()
                || ep.sourceId == null || ep.sourceId.isEmpty()) {
            return true;
        }
        return sourceId.equals(ep.sourceId);
    }
}
