package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Favoris, récents et reprise de lecture (1.6.20 / 1.7.17) :
 * logique pure, testable hors Android, sans URL ni identifiant.
 *
 * Identité : la clé hashée de {@link Channel#key()} inclut déjà
 * l'id de la source — un même titre sur deux sources donne deux
 * entrées distinctes, et le dédoublonnage se fait par clé.
 */
public final class Library {

    public static final String KIND_DIRECT = "direct";
    public static final String KIND_FILM = "film";
    public static final String KIND_SERIES = "series";
    public static final String KIND_EPISODE = "episode";

    /** En dessous, on repart du début (générique, fausse manip). */
    public static final long RESUME_MIN_MS = 15_000L;
    /** Reste moins que ça avant la fin : considéré comme terminé. */
    public static final long FINISH_REMAINING_MS = 60_000L;
    /** Position minimale pour enregistrer une reprise. */
    public static final long SAVE_MIN_MS = 10_000L;
    /** Récents gardés par source. */
    public static final int MAX_RECENTS_PER_SOURCE = 50;
    /** Plafond global de sécurité, toutes sources confondues. */
    public static final int MAX_RECENTS_TOTAL = 300;

    private Library() {}

    /** Type bibliothèque d'un élément du catalogue. */
    public static String kindOf(Channel c) {
        if (c == null) return KIND_DIRECT;
        if (c.groupedSeries || (c.series && isEmpty(c.url)
                && isEmpty(c.archiveId))) {
            return KIND_SERIES;
        }
        if (c.series && !isEmpty(c.archiveId) && isEmpty(c.url)) {
            // Conteneur série Internet Archive (fichiers résolus
            // à l'ouverture), pas un épisode jouable.
            return KIND_SERIES;
        }
        if (c.series) return KIND_EPISODE;
        if (c.vod) return KIND_FILM;
        return KIND_DIRECT;
    }

    /** Conteneur série (Xtream, regroupée ou Internet Archive). */
    public static boolean isSeriesContainer(Channel c) {
        return KIND_SERIES.equals(kindOf(c));
    }

    /**
     * Reprise de position possible : film ou épisode jouable.
     * Jamais le direct (bord du flux), jamais un conteneur,
     * jamais un replay ponctuel (URL unique, transitoire).
     */
    public static boolean isResumable(Channel c) {
        if (c == null || c.transientPlayback) return false;
        String kind = kindOf(c);
        return (KIND_FILM.equals(kind) || KIND_EPISODE.equals(kind))
                && (!isEmpty(c.url) || !isEmpty(c.archiveId));
    }

    /**
     * Position de reprise effective : 0 = repartir du début.
     * Trop tôt (&lt; 15 s) ou quasi terminé (reste &lt; 60 s ou
     * plus de 95 % vu, durée connue) = début.
     */
    public static long resumePositionMs(long positionMs,
                                        long durationMs) {
        if (positionMs < RESUME_MIN_MS) return 0;
        if (durationMs > 0) {
            if (positionMs >= durationMs) return 0;
            if (durationMs - positionMs < FINISH_REMAINING_MS) return 0;
            if (positionMs * 100L >= durationMs * 95L) return 0;
        }
        return positionMs;
    }

    /** Faut-il enregistrer cette position comme reprise ? */
    public static boolean shouldSaveProgress(long positionMs,
                                             long durationMs) {
        return positionMs >= SAVE_MIN_MS
                && resumePositionMs(positionMs, durationMs) > 0;
    }

    /** Terminé (ou quasi) : la reprise doit être effacée. */
    public static boolean isFinished(long positionMs, long durationMs) {
        return durationMs > 0 && positionMs >= SAVE_MIN_MS
                && resumePositionMs(positionMs, durationMs) == 0
                && positionMs >= RESUME_MIN_MS;
    }

    /** Pourcentage vu (0-100), -1 si durée inconnue. */
    public static int progressPercent(long positionMs, long durationMs) {
        if (durationMs <= 0 || positionMs <= 0) return -1;
        long pct = positionMs * 100L / durationMs;
        return (int) Math.max(0, Math.min(100, pct));
    }

    /** « 23 min », « 1 h 05 », « 45 s » — libellé court reprise. */
    public static String formatPosition(long ms) {
        if (ms <= 0) return "0 s";
        long totalSeconds = ms / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return hours + " h " + (minutes < 10 ? "0" : "") + minutes;
        }
        if (minutes > 0) return minutes + " min";
        return seconds + " s";
    }

    /**
     * Dédoublonnage par clé (source + identité), première
     * occurrence conservée, ordre d'origine préservé. Les
     * doublons exacts d'un catalogue fournisseur (même flux
     * répété) n'apparaissent qu'une fois ; deux qualités/URL
     * différentes restent deux entrées.
     */
    public static List<Channel> dedupe(List<Channel> channels) {
        List<Channel> out = new ArrayList<>();
        if (channels == null) return out;
        Set<String> seen = new HashSet<>();
        for (Channel c : channels) {
            if (c != null && seen.add(c.key())) out.add(c);
        }
        return out;
    }

    /**
     * Filtre « Favoris seulement » d'une section : intersection
     * avec les clés favorites, dédoublonnée, ordre de la liste
     * (tri courant) préservé.
     */
    public static List<Channel> filterFavorites(
            List<Channel> channels, Set<String> favoriteKeys) {
        List<Channel> out = new ArrayList<>();
        if (channels == null || favoriteKeys == null
                || favoriteKeys.isEmpty()) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (Channel c : channels) {
            if (c != null && favoriteKeys.contains(c.key())
                    && seen.add(c.key())) {
                out.add(c);
            }
        }
        return out;
    }

    /** Extension de fichier d'une URL de flux (« mkv », « mp4 »…),
     *  sans paramètres ; "" si indéterminable. Sert à reconstruire
     *  une URL Xtream d'épisode/film depuis son id, sans stocker
     *  l'URL complète (qui contient les identifiants). */
    public static String extensionOf(String url) {
        if (url == null) return "";
        String u = url.trim();
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int slash = u.lastIndexOf('/');
        int dot = u.lastIndexOf('.');
        if (dot <= slash || dot == u.length() - 1) return "";
        String ext = u.substring(dot + 1).toLowerCase(
                java.util.Locale.ROOT);
        if (ext.length() > 5) return "";
        for (int i = 0; i < ext.length(); i++) {
            char ch = ext.charAt(i);
            if (!Character.isLetterOrDigit(ch)) return "";
        }
        return ext;
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }
}
