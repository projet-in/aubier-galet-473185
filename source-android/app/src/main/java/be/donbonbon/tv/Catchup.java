package be.donbonbon.tv;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classification VOD/séries et gabarits de replay M3U. Classe pure,
 * testable hors Android. Les URL produites peuvent contenir des
 * identifiants : jamais journalisées ni affichées.
 */
public final class Catchup {

    private Catchup() {}

    private static final Pattern EPISODE = Pattern.compile(
            "(?i)[ ._-]*S(\\d{1,2})[ ._-]*E(\\d{1,3})\\b.*$");
    private static final Pattern EPISODE_ALT = Pattern.compile(
            "(?i)[ ._-]*(\\d{1,2})x(\\d{1,3})\\b.*$");
    /** « Saison 1 Épisode 2 » / « Season 1 Episode 2 » / « S1 Ep 2 ». */
    private static final Pattern EPISODE_WORDS = Pattern.compile(
            "(?i)[ ._-]*(?:season|saison|s)[ ._-]*(\\d{1,2})[ ._-]*"
                    + "(?:[eéÉ]pisode|ep)[ ._-]*(\\d{1,3})\\b.*$");
    /** « Épisode 5 » / « Episode 5 » / « Ep. 5 » sans saison. */
    private static final Pattern EPISODE_ONLY = Pattern.compile(
            "(?i)[ ._-]*(?:[eéÉ]pisode|ep)[ ._-]*(\\d{1,3})\\b.*$");

    /** Groupe/nom évoquant des films. */
    public static boolean looksLikeVodGroup(String group) {
        String g = norm(group);
        return g.contains("vod") || g.contains("film") || g.contains("movie")
                || g.contains("cinema") || g.contains("cinéma");
    }

    /** Groupe évoquant des séries. */
    public static boolean looksLikeSeriesGroup(String group) {
        String g = norm(group);
        return g.contains("serie") || g.contains("série") || g.contains("series")
                || g.contains("tv show") || g.contains("shows");
    }

    /** Nom d'épisode type « Titre S01E02 … » ou « Titre 1x02 … ». */
    public static boolean looksLikeEpisode(String name) {
        return name != null
                && (EPISODE.matcher(name).find()
                        || EPISODE_ALT.matcher(name).find()
                        || EPISODE_WORDS.matcher(name).find()
                        || EPISODE_ONLY.matcher(name).find());
    }

    /** Titre de la série déduit d'un nom d'épisode, ou le nom tel quel. */
    public static String seriesTitle(String episodeName) {
        if (episodeName == null) return "";
        Matcher m = EPISODE.matcher(episodeName);
        if (m.find()) {
            String title = episodeName.substring(0, m.start()).trim();
            return title.isEmpty() ? episodeName.trim() : title;
        }
        m = EPISODE_ALT.matcher(episodeName);
        if (m.find()) {
            String title = episodeName.substring(0, m.start()).trim();
            return title.isEmpty() ? episodeName.trim() : title;
        }
        m = EPISODE_WORDS.matcher(episodeName);
        if (m.find()) {
            String title = episodeName.substring(0, m.start()).trim();
            return title.isEmpty() ? episodeName.trim() : title;
        }
        m = EPISODE_ONLY.matcher(episodeName);
        if (m.find()) {
            String title = episodeName.substring(0, m.start()).trim();
            return title.isEmpty() ? episodeName.trim() : title;
        }
        return episodeName.trim();
    }

    /** Saison/épisode lisibles, ex. « S01E02 », ou "". */
    public static String episodeLabel(String episodeName) {
        int[] se = seasonEpisode(episodeName);
        if (se[0] < 0) return "";
        return String.format(Locale.ROOT, "S%02dE%02d", se[0], se[1]);
    }

    /**
     * Saison et numéro d'épisode déduits du nom (« Titre S01E02 … » ou
     * « Titre 1x02 … »). {-1, -1} si le nom ne les indique pas ; la
     * saison 0 (spéciaux) est conservée telle quelle.
     */
    public static int[] seasonEpisode(String episodeName) {
        if (episodeName == null) return new int[]{-1, -1};
        Matcher m = EPISODE.matcher(episodeName);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(2))};
        }
        m = EPISODE_ALT.matcher(episodeName);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(2))};
        }
        m = EPISODE_WORDS.matcher(episodeName);
        if (m.find()) {
            return new int[]{Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(2))};
        }
        m = EPISODE_ONLY.matcher(episodeName);
        if (m.find()) {
            return new int[]{-1, Integer.parseInt(m.group(1))};
        }
        return new int[]{-1, -1};
    }

    /**
     * Titre propre de l'épisode : texte après « S01E02 » / « 1x02 »
     * dans le nom, séparateurs retirés, ou "" s'il n'y en a pas.
     */
    public static String episodeTitleSuffix(String episodeName) {
        if (episodeName == null) return "";
        Matcher m = EPISODE.matcher(episodeName);
        if (!m.find()) {
            m = EPISODE_ALT.matcher(episodeName);
            if (!m.find()) {
                m = EPISODE_WORDS.matcher(episodeName);
                if (!m.find()) {
                    m = EPISODE_ONLY.matcher(episodeName);
                    if (!m.find()) return "";
                    String suffix = episodeName.substring(m.end(1)).trim();
                    while (!suffix.isEmpty()
                            && "—–-·:|".indexOf(suffix.charAt(0)) >= 0) {
                        suffix = suffix.substring(1).trim();
                    }
                    return suffix;
                }
            }
        }
        String suffix = episodeName.substring(m.end(2)).trim();
        while (!suffix.isEmpty()
                && "—–-·:|".indexOf(suffix.charAt(0)) >= 0) {
            suffix = suffix.substring(1).trim();
        }
        return suffix;
    }

    /** URL de fichier vidéo (film/épisode) plutôt que flux live. */
    public static boolean looksLikeVideoFile(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        return u.endsWith(".mp4") || u.endsWith(".mkv") || u.endsWith(".avi")
                || u.endsWith(".mov") || u.endsWith(".webm") || u.endsWith(".m4v");
    }

    /**
     * Construit l'URL de replay M3U à partir du gabarit catchup-source.
     * Variables usuelles substituées : {utc}, {utcend}, {timestamp},
     * {duration} (secondes), {duration-minutes}, {start} et {end}
     * (yyyyMMddHHmmss UTC), {Y} {m} {d} {H} {M} {S} (UTC),
     * {lutc} (heure locale), {offset} (secondes écoulées depuis le début).
     * Sans gabarit, repli sur l'URL live avec paramètres utc/duration
     * pour les types « append »/« shift » quand ils sont déclarés.
     *
     * @return URL de replay, ou "" si la chaîne ne propose pas de replay
     */
    public static String catchupUrl(Channel c, long startMs, long durationMs,
                                    long nowMs) {
        if (c == null || !c.hasReplay()) return "";
        long startSec = startMs / 1000;
        long durationSec = Math.max(60, durationMs / 1000);
        long endSec = startSec + durationSec;
        String template = c.catchupSource == null ? "" : c.catchupSource.trim();
        if (!template.isEmpty()) {
            String url = template;
            url = url.replace("{utc}", Long.toString(startSec));
            url = url.replace("{timestamp}", Long.toString(startSec));
            url = url.replace("{utcend}", Long.toString(endSec));
            url = url.replace("{duration-minutes}",
                    Long.toString(Math.max(1, durationSec / 60)));
            url = url.replace("{duration}", Long.toString(durationSec));
            url = url.replace("{offset}",
                    Long.toString(Math.max(0, nowMs / 1000 - startSec)));
            url = url.replace("{start}", formatUtc(startMs, "yyyyMMddHHmmss"));
            url = url.replace("{end}", formatUtc(startMs + durationMs, "yyyyMMddHHmmss"));
            url = url.replace("{lutc}", formatLocal(startMs, "yyyyMMddHHmmss"));
            url = url.replace("{Y}", formatUtc(startMs, "yyyy"));
            url = url.replace("{m}", formatUtc(startMs, "MM"));
            url = url.replace("{d}", formatUtc(startMs, "dd"));
            url = url.replace("{H}", formatUtc(startMs, "HH"));
            url = url.replace("{M}", formatUtc(startMs, "mm"));
            url = url.replace("{S}", formatUtc(startMs, "ss"));
            return url;
        }
        String type = c.catchupType == null ? ""
                : c.catchupType.trim().toLowerCase(Locale.ROOT);
        if (("append".equals(type) || "shift".equals(type)
                || "default".equals(type)) && !c.url.isEmpty()) {
            String sep = c.url.contains("?") ? "&" : "?";
            return c.url + sep + "utc=" + startSec + "&lutc=" + startSec
                    + "&duration=" + durationSec;
        }
        return "";
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private static String formatUtc(long ms, String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    private static String formatLocal(long ms, String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(new Date(ms));
    }
}
