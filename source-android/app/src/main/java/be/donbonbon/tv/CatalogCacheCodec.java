package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sérialisation du cache catalogue local (1.6.7 / 1.7.4),
 * logique pure testable hors Android.
 *
 * Le catalogue contient des URL de flux pouvant porter des
 * identifiants : ce texte n'est JAMAIS écrit en clair sur le
 * disque. CatalogCache le chiffre en AES-GCM (clé Android
 * Keystore, comme les sources) dans un fichier interne borné.
 * À la réouverture, le catalogue local s'affiche tout de suite
 * pendant que l'actualisation réseau se fait en arrière-plan.
 *
 * Format lignes TSV échappées, plafonds d'entrées au décodage
 * (un cache corrompu ou démesuré est rejeté, jamais fatal).
 */
public final class CatalogCacheCodec {

    static final String MAGIC = "DONBONBON-CATALOG-1";
    /** Plafond du texte sérialisé accepté (avant chiffrement). */
    public static final int MAX_CHARS = 32 * 1024 * 1024;
    static final int MAX_LIVE = 40_000;
    static final int MAX_VOD = 60_000;
    static final int MAX_SERIES = 20_000;
    static final int MAX_EPISODES = 60_000;
    static final int MAX_CATEGORIES = 30_000;

    public static final class Snapshot {
        public String sourceId = "";
        public long savedAtMs;
        public boolean vodComplete;
        public boolean seriesComplete;
        public List<Channel> live = new ArrayList<>();
        public List<Channel> vod = new ArrayList<>();
        public List<Channel> series = new ArrayList<>();
        public Map<String, List<Channel>> episodes = new HashMap<>();
        public Map<String, String> liveCategories = new HashMap<>();
        public Map<String, String> vodCategories = new HashMap<>();
        public Map<String, String> seriesCategories = new HashMap<>();
    }

    private CatalogCacheCodec() {}

    public static String encode(Snapshot snapshot) {
        StringBuilder sb = new StringBuilder();
        sb.append(MAGIC).append('\t')
                .append(escape(snapshot.sourceId)).append('\t')
                .append(snapshot.savedAtMs).append('\t')
                .append(snapshot.vodComplete ? '1' : '0').append('\t')
                .append(snapshot.seriesComplete ? '1' : '0').append('\n');
        appendCategories(sb, 'L', snapshot.liveCategories);
        appendCategories(sb, 'V', snapshot.vodCategories);
        appendCategories(sb, 'S', snapshot.seriesCategories);
        for (Channel c : snapshot.live) appendChannel(sb, 'L', "", c);
        for (Channel c : snapshot.vod) appendChannel(sb, 'V', "", c);
        for (Channel c : snapshot.series) appendChannel(sb, 'S', "", c);
        for (Map.Entry<String, List<Channel>> e
                : snapshot.episodes.entrySet()) {
            for (Channel c : e.getValue()) {
                appendChannel(sb, 'E', e.getKey(), c);
            }
        }
        return sb.toString();
    }

    /** Décode, ou null si le contenu est invalide/démesuré ou
     *  appartient à une autre source. */
    public static Snapshot decode(String text, String expectedSourceId) {
        if (text == null || text.length() > MAX_CHARS) return null;
        try {
            String[] lines = text.split("\n", -1);
            if (lines.length == 0) return null;
            String[] head = lines[0].split("\t", -1);
            if (head.length < 5 || !MAGIC.equals(head[0])) return null;
            Snapshot snapshot = new Snapshot();
            snapshot.sourceId = unescape(head[1]);
            if (expectedSourceId != null
                    && !expectedSourceId.equals(snapshot.sourceId)) {
                return null;
            }
            snapshot.savedAtMs = parseLong(head[2]);
            snapshot.vodComplete = "1".equals(head[3]);
            snapshot.seriesComplete = "1".equals(head[4]);
            int episodes = 0;
            int categories = 0;
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.isEmpty()) continue;
                String[] f = line.split("\t", -1);
                if (f.length < 2) return null;
                char kind = f[0].charAt(0);
                if (kind == 'C') {
                    if (f.length < 4 || ++categories > MAX_CATEGORIES) {
                        return null;
                    }
                    Map<String, String> target = "L".equals(f[1])
                            ? snapshot.liveCategories
                            : "V".equals(f[1])
                                    ? snapshot.vodCategories
                                    : snapshot.seriesCategories;
                    target.put(unescape(f[2]), unescape(f[3]));
                    continue;
                }
                Channel c = parseChannel(f);
                if (c == null) return null;
                switch (kind) {
                    case 'L':
                        if (snapshot.live.size() >= MAX_LIVE) return null;
                        snapshot.live.add(c);
                        break;
                    case 'V':
                        if (snapshot.vod.size() >= MAX_VOD) return null;
                        snapshot.vod.add(c);
                        break;
                    case 'S':
                        if (snapshot.series.size() >= MAX_SERIES) {
                            return null;
                        }
                        snapshot.series.add(c);
                        break;
                    case 'E':
                        if (++episodes > MAX_EPISODES) return null;
                        String containerKey = unescape(f[1]);
                        List<Channel> list =
                                snapshot.episodes.get(containerKey);
                        if (list == null) {
                            list = new ArrayList<>();
                            snapshot.episodes.put(containerKey, list);
                        }
                        list.add(c);
                        break;
                    default:
                        return null;
                }
            }
            return snapshot;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void appendCategories(StringBuilder sb, char kind,
                                         Map<String, String> cats) {
        if (cats == null) return;
        for (Map.Entry<String, String> e : cats.entrySet()) {
            sb.append('C').append('\t').append(kind).append('\t')
                    .append(escape(e.getKey())).append('\t')
                    .append(escape(e.getValue())).append('\n');
        }
    }

    private static void appendChannel(StringBuilder sb, char kind,
                                      String containerKey, Channel c) {
        sb.append(kind).append('\t').append(escape(containerKey));
        appendField(sb, c.name);
        appendField(sb, c.url);
        appendField(sb, c.altUrl);
        appendField(sb, c.logo);
        appendField(sb, c.group);
        appendField(sb, c.tvgId);
        appendField(sb, c.sourceId);
        appendField(sb, c.streamId);
        appendField(sb, c.seriesId);
        appendField(sb, c.categoryId);
        appendField(sb, c.catchupType);
        appendField(sb, c.catchupSource);
        appendField(sb, c.episodeTitle);
        appendField(sb, c.archiveId);
        appendField(sb, c.groupKey);
        sb.append('\t').append(c.vod ? '1' : '0')
                .append('\t').append(c.series ? '1' : '0')
                .append('\t').append(c.groupedSeries ? '1' : '0')
                .append('\t').append(c.groupedArchive ? '1' : '0')
                .append('\t').append(c.archivePack ? '1' : '0')
                .append('\t').append(c.archiveDays)
                .append('\t').append(c.catchupDays)
                .append('\t').append(c.addedAtMs)
                .append('\t').append(c.releaseYear)
                .append('\t').append(c.rating)
                .append('\t').append(c.catalogIndex)
                .append('\t').append(c.seasonNumber)
                .append('\t').append(c.episodeNumber)
                .append('\t').append(c.durationSeconds)
                .append('\t').append(c.groupedEpisodeCount)
                .append('\t').append(c.groupedSeasonCount)
                .append('\t').append(c.yearEnd)
                .append('\n');
    }

    private static Channel parseChannel(String[] f) {
        // kind, containerKey, 15 champs texte, 5 booléens, 12 nombres
        if (f.length < 34) return null;
        Channel c = new Channel();
        c.name = unescape(f[2]);
        c.url = unescape(f[3]);
        c.altUrl = unescape(f[4]);
        c.logo = unescape(f[5]);
        c.group = unescape(f[6]);
        c.tvgId = unescape(f[7]);
        c.sourceId = unescape(f[8]);
        c.streamId = unescape(f[9]);
        c.seriesId = unescape(f[10]);
        c.categoryId = unescape(f[11]);
        c.catchupType = unescape(f[12]);
        c.catchupSource = unescape(f[13]);
        c.episodeTitle = unescape(f[14]);
        c.archiveId = unescape(f[15]);
        c.groupKey = unescape(f[16]);
        c.vod = "1".equals(f[17]);
        c.series = "1".equals(f[18]);
        c.groupedSeries = "1".equals(f[19]);
        c.groupedArchive = "1".equals(f[20]);
        c.archivePack = "1".equals(f[21]);
        c.archiveDays = parseInt(f[22]);
        c.catchupDays = parseInt(f[23]);
        c.addedAtMs = parseLong(f[24]);
        c.releaseYear = parseInt(f[25]);
        c.rating = parseDouble(f[26]);
        c.catalogIndex = parseInt(f[27]);
        c.seasonNumber = parseInt(f[28]);
        c.episodeNumber = parseInt(f[29]);
        c.durationSeconds = parseInt(f[30]);
        c.groupedEpisodeCount = parseInt(f[31]);
        c.groupedSeasonCount = parseInt(f[32]);
        c.yearEnd = parseInt(f[33]);
        return c;
    }

    private static void appendField(StringBuilder sb, String value) {
        sb.append('\t').append(escape(value));
    }

    static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\t", "\\t")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    static String unescape(String value) {
        if (value == null || value.indexOf('\\') < 0) {
            return value == null ? "" : value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                switch (next) {
                    case 't': sb.append('\t'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    default: sb.append(next); break;
                }
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return 0;
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception e) {
            return 0;
        }
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return -1;
        }
    }
}
