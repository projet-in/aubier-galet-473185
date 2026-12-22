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
 * Depuis 1.6.8 / 1.7.5, le cache n'est utilisé que s'il est
 * cohérent (voir isUsableComplete) : ligne de fin avec les
 * comptes exacts (troncature détectée), champs bornés.
 * 1.6.27 : un cache partiel intègre (ex. Films en échec lors
 * du dernier chargement, Direct/Séries présents) est aussi
 * restauré et affiché immédiatement, l'actualisation
 * arrière-plan complète — jamais d'écran vide si un cache
 * intègre existe. Sinon, écran de chargement et catalogue
 * réseau, point.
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
        /** Ligne de fin présente et comptes exacts (anti-troncature). */
        public boolean integrityVerified;
    }

    /**
     * Cache utilisable comme catalogue de repli/restauration ?
     * Exige : bonne source, intégrité vérifiée, au moins une
     * section non vide, plafonds respectés. Films/Séries
     * incomplets acceptés depuis 1.6.27 (restaurés tels quels,
     * complétés par l'actualisation) ; tronqué ou ancien format
     * (sans ligne de fin) toujours refusé.
     */
    public static boolean isUsableComplete(Snapshot snapshot,
                                           String expectedSourceId) {
        if (snapshot == null || !snapshot.integrityVerified) return false;
        if (expectedSourceId == null
                || !expectedSourceId.equals(snapshot.sourceId)) {
            return false;
        }
        if (snapshot.live == null || snapshot.vod == null
                || snapshot.series == null
                || snapshot.episodes == null) {
            return false;
        }
        if (snapshot.live.size() > MAX_LIVE
                || snapshot.vod.size() > MAX_VOD
                || snapshot.series.size() > MAX_SERIES) {
            return false;
        }
        int episodes = 0;
        for (List<Channel> list : snapshot.episodes.values()) {
            if (list == null) return false;
            episodes += list.size();
            if (episodes > MAX_EPISODES) return false;
        }
        return !snapshot.live.isEmpty() || !snapshot.vod.isEmpty()
                || !snapshot.series.isEmpty();
    }

    /** Fraîcheur par défaut pour la reprise rapide : 6 heures. */
    public static final long DEFAULT_FRESH_MAX_AGE_MS =
            6L * 60 * 60 * 1000;

    /**
     * Cache assez récent pour être affiché immédiatement à la
     * réouverture, reconnexion et actualisation en arrière-plan
     * (reprise rapide) ? Exige un cache complet utilisable et un
     * âge dans la fenêtre ; maxAgeMs <= 0 = reprise désactivée
     * (toujours bloquant). Une horloge légèrement en avance
     * (savedAt futur de quelques minutes) reste acceptée.
     */
    public static boolean isFresh(Snapshot snapshot,
                                  String expectedSourceId,
                                  long nowMs, long maxAgeMs) {
        if (maxAgeMs <= 0) return false;
        if (!isUsableComplete(snapshot, expectedSourceId)) {
            return false;
        }
        long age = nowMs - snapshot.savedAtMs;
        return age >= -5L * 60 * 1000 && age <= maxAgeMs;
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
        int episodeCount = 0;
        for (Map.Entry<String, List<Channel>> e
                : snapshot.episodes.entrySet()) {
            for (Channel c : e.getValue()) {
                appendChannel(sb, 'E', e.getKey(), c);
                episodeCount++;
            }
        }
        int categoryCount = sizeOf(snapshot.liveCategories)
                + sizeOf(snapshot.vodCategories)
                + sizeOf(snapshot.seriesCategories);
        // Ligne de fin : comptes exacts, une troncature ou une
        // écriture interrompue rend le cache inutilisable.
        sb.append("END").append('\t')
                .append(snapshot.live.size()).append('\t')
                .append(snapshot.vod.size()).append('\t')
                .append(snapshot.series.size()).append('\t')
                .append(episodeCount).append('\t')
                .append(categoryCount).append('\n');
        return sb.toString();
    }

    /** Décode, ou null si le contenu est invalide/démesuré ou
     *  appartient à une autre source. */
    public static Snapshot decode(String text, String expectedSourceId) {
        if (text == null || text.length() > MAX_CHARS) return null;
        return decodeStream(new java.io.BufferedReader(
                new java.io.StringReader(text)), expectedSourceId);
    }

    /**
     * Décode en flux, ligne par ligne (1.6.12) : avant, le texte
     * entier + son découpage en lignes coexistaient en mémoire
     * avec le catalogue décodé — pic mémoire au démarrage,
     * suspect du crash smartphone 1.6.11 (reprise cache). Ici
     * seule la ligne courante est retenue, borne totale comptée.
     * Tout échec (format, comptes, mémoire) rend null : le
     * chargement réseau bloquant prend le relais, jamais un
     * crash au démarrage.
     */
    public static Snapshot decodeStream(java.io.BufferedReader reader,
                                  String expectedSourceId) {
        try {
            long totalChars = 0;
            String first = reader.readLine();
            if (first == null) return null;
            totalChars += first.length() + 1;
            String[] head = first.split("\t", -1);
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
            boolean seenEnd = false;
            String line;
            while ((line = reader.readLine()) != null) {
                totalChars += line.length() + 1;
                if (totalChars > MAX_CHARS) return null;
                if (line.isEmpty()) continue;
                if (seenEnd) return null;
                String[] f = line.split("\t", -1);
                if (f.length < 2) return null;
                if ("END".equals(f[0])) {
                    if (f.length < 6) return null;
                    snapshot.integrityVerified =
                            parseInt(f[1]) == snapshot.live.size()
                            && parseInt(f[2]) == snapshot.vod.size()
                            && parseInt(f[3]) == snapshot.series.size()
                            && parseInt(f[4]) == episodes
                            && parseInt(f[5]) == categories;
                    if (!snapshot.integrityVerified) return null;
                    seenEnd = true;
                    continue;
                }
                char kind = f[0].charAt(0);
                if (kind == 'C') {
                    if (f.length < 4 || ++categories > MAX_CATEGORIES) {
                        return null;
                    }
                    if (f[2].length() > 512 || f[3].length() > 1024) {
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
            return seenEnd ? snapshot : snapshot;
        } catch (Throwable e) {
            // Format, lecture ou mémoire : cache ignoré, jamais fatal.
            return null;
        }
    }

    private static int sizeOf(Map<String, String> map) {
        return map == null ? 0 : map.size();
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
                .append('\t').append(c.yearEnd);
        // Fiche film/série (1.6.24) : champs ajoutés en fin de
        // ligne, un ancien cache sans eux reste lisible.
        appendField(sb, c.cast);
        appendField(sb, c.director);
        appendField(sb, c.genre);
        // Stalker (1.6.29) : fin de ligne, ancien cache lisible.
        appendField(sb, c.stalkerCmd);
        appendField(sb, c.stalkerType);
        appendField(sb, c.stalkerEpisodes);
        sb.append('\n');
    }

    private static Channel parseChannel(String[] f) {
        // kind, containerKey, 15 champs texte, 5 booléens, 12 nombres
        if (f.length < 34) return null;
        // Champs bornés : un cache trafiqué ne doit pas gonfler
        // la mémoire (mêmes ordres de grandeur que les parseurs).
        if (f[1].length() > 1024) return null;
        for (int i = 2; i <= 16; i++) {
            if (f[i].length() > 8192) return null;
        }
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
        if (f.length > 36) {
            if (f[34].length() > 4096 || f[35].length() > 1024
                    || f[36].length() > 1024) return null;
            c.cast = unescape(f[34]);
            c.director = unescape(f[35]);
            c.genre = unescape(f[36]);
        }
        if (f.length > 39) {
            if (f[37].length() > 8192 || f[38].length() > 64
                    || f[39].length() > 8192) return null;
            c.stalkerCmd = unescape(f[37]);
            c.stalkerType = unescape(f[38]);
            c.stalkerEpisodes = unescape(f[39]);
        }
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
