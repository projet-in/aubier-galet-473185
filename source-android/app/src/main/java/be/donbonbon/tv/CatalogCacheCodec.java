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
 * 1.6.34 : format v2 par section (direct/films/séries/
 * épisodes), en flux ligne par ligne, découpé en chunks
 * bornés compressés puis chiffrés par CatalogCache, meta
 * atomique en dernier (point de validation par section).
 * Avant, tout le catalogue était encodé en un seul texte
 * (StringBuilder + String + octets : plusieurs copies d'un
 * texte de dizaines de Mio) puis abandonné en silence si
 * le texte dépassait MAX_CHARS — sur Formuler (Films 42 127,
 * Séries 13 686, cast jusqu'à 1 000 caractères par entrée),
 * plafond dépassé ou mémoire épuisée pendant l'encodage,
 * aucun cache écrit, reconnexion imposée à la réouverture.
 * Le texte entier du catalogue n'existe plus jamais en
 * mémoire ; une section en échec n'empêche ni l'écriture ni
 * la restauration des autres. L'ancien format v1 reste lu.
 *
 * Format lignes TSV échappées, plafonds d'entrées au décodage
 * (un cache corrompu ou démesuré est rejeté, jamais fatal).
 */
public final class CatalogCacheCodec {

    static final String MAGIC = "DONBONBON-CATALOG-1";
    static final String MAGIC2 = "DONBONBON-CATALOG-2";
    /** Plafond du texte sérialisé v1 accepté (ancien format,
     *  lecture seulement depuis 1.6.34 ; plus aucune écriture
     *  tout-ou-rien sous ce plafond). */
    public static final int MAX_CHARS = 32 * 1024 * 1024;
    static final int MAX_LIVE = 40_000;
    static final int MAX_VOD = 60_000;
    static final int MAX_SERIES = 20_000;
    static final int MAX_EPISODES = 60_000;
    static final int MAX_CATEGORIES = 30_000;

    // ---- Format v2 par section (1.6.34) ----
    public static final int SECTION_DIRECT = 0;
    public static final int SECTION_FILMS = 1;
    public static final int SECTION_SERIES = 2;
    public static final int SECTION_EPISODES = 3;
    public static final int SECTIONS = 4;
    /** Noms de section pour journal/fichiers (jamais d'URL). */
    public static final String[] SECTION_NAMES =
            {"direct", "films", "series", "episodes"};
    /** Bornes d'un chunk : entrées et caractères en clair.
     *  Un chunk = un fichier compressé+chiffré ; la mémoire
     *  d'écriture/lecture est bornée par le chunk, jamais par
     *  le catalogue entier. */
    public static final int MAX_CHUNK_ENTRIES = 2_000;
    public static final int MAX_CHUNK_CHARS = 2_000_000;
    public static final int MAX_CHUNKS_PER_SECTION = 256;
    /** Plafond texte en clair par section (streaming : ce
     *  plafond borne le disque, pas la mémoire). Films
     *  42 127 entrées avec cast long restent largement
     *  dessous ; au-delà, seule cette section est refusée,
     *  journalisée, les autres sont conservées. */
    public static final long MAX_SECTION_CHARS =
            128L * 1024 * 1024;
    /** Longueur maximale d'une ligne cache (1.6.35) : les
     *  champs écrits sont bornés à l'écriture (somme très
     *  inférieure) ; une ligne sans fin (gzip corrompu/bombe)
     *  est rejetée dès ce plafond au lieu d'être accumulée
     *  par readLine() jusqu'à épuisement mémoire/délai. */
    public static final int MAX_LINE_CHARS = 262_144;

    /**
     * Décision cache avant lecture des chunks (1.6.35),
     * logique pure : absent / illisible / vide sortent
     * immédiatement vers la connexion, présent plausible
     * seul entre en lecture bornée.
     *
     * @param metaPresent fichier meta v2 présent
     * @param metaReadable meta décodée et de la bonne source
     * @param legacyPresent ancien fichier v1 plausible
     * @param totalCount entrées direct+films+séries de la meta
     * @param sectionsWithChunks sections dont tous les chunks
     *        sont présents avec une taille plausible
     */
    public static String cacheDecision(boolean metaPresent,
                                       boolean metaReadable,
                                       boolean legacyPresent,
                                       int totalCount,
                                       int sectionsWithChunks) {
        if (!metaPresent && !legacyPresent) return "absent";
        if (!metaReadable) {
            // Meta illisible mais ancien format présent :
            // lecture v1 bornée en repli, sinon illisible.
            return legacyPresent ? "present" : "illisible";
        }
        if (totalCount <= 0) return "vide";
        if (sectionsWithChunks <= 0) return "illisible";
        return "present";
    }

    /**
     * Lecteur de lignes borné + deadline (1.6.35) : remplace
     * BufferedReader.readLine() sans borne dans le décodage
     * cache. Rend null à EOF, lève IllegalStateException si
     * ligne trop longue, deadline dépassée ou fil interrompu
     * (abandon watchdog/annulation) — l'appelant rejette la
     * section/le cache et enchaîne immédiatement.
     */
    static final class BoundedLines {
        private final java.io.BufferedReader reader;
        private final long deadlineMs;
        private final char[] buffer = new char[8192];
        private int pos;
        private int end;
        private boolean eof;

        BoundedLines(java.io.BufferedReader reader,
                     long deadlineMs) {
            this.reader = reader;
            this.deadlineMs = deadlineMs;
        }

        private void checkDeadline() {
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("interrompu");
            }
            if (deadlineMs > 0
                    && System.currentTimeMillis() > deadlineMs) {
                throw new IllegalStateException("delai-cache");
            }
        }

        String readLine() throws java.io.IOException {
            checkDeadline();
            StringBuilder line = null;
            while (true) {
                if (pos >= end) {
                    if (eof) {
                        return line == null ? null
                                : line.toString();
                    }
                    checkDeadline();
                    end = reader.read(buffer);
                    pos = 0;
                    if (end < 0) {
                        eof = true;
                        end = 0;
                        return line == null ? null
                                : line.toString();
                    }
                }
                int start = pos;
                while (pos < end && buffer[pos] != '\n') {
                    pos++;
                }
                int length = pos - start;
                if (length > 0) {
                    if (line == null) {
                        line = new StringBuilder(
                                Math.min(length, 1024));
                    }
                    if (line.length() + length
                            > MAX_LINE_CHARS) {
                        throw new IllegalStateException(
                                "ligne-cache-trop-longue");
                    }
                    line.append(buffer, start, length);
                }
                if (pos < end && buffer[pos] == '\n') {
                    pos++;
                    String result = line == null ? ""
                            : line.toString();
                    if (result.endsWith("\r")) {
                        result = result.substring(
                                0, result.length() - 1);
                    }
                    return result;
                }
            }
        }
    }

    public static int maxEntries(int section) {
        switch (section) {
            case SECTION_DIRECT: return MAX_LIVE;
            case SECTION_FILMS: return MAX_VOD;
            case SECTION_SERIES: return MAX_SERIES;
            default: return MAX_EPISODES;
        }
    }

    static char sectionKind(int section) {
        switch (section) {
            case SECTION_DIRECT: return 'L';
            case SECTION_FILMS: return 'V';
            case SECTION_SERIES: return 'S';
            default: return 'E';
        }
    }

    /** Description d'une section persistée (meta v2). */
    public static final class SectionMeta {
        public int section;
        public long generation;
        public int count;
        public int categories;
        public int chunks;
        public long plainChars;
        public long fileBytes;
        public boolean complete;
        public long savedAtMs;
    }

    /** Meta v2 : point de validation atomique du cache.
     *  Chaque section y est remplacée indépendamment, dès
     *  qu'elle est chargée ; un crash pendant l'écriture
     *  d'une section laisse l'ancienne meta (et l'ancienne
     *  génération de chunks) intacte. */
    public static final class Meta {
        public String sourceId = "";
        public long savedAtMs;
        public final SectionMeta[] sections =
                new SectionMeta[SECTIONS];
    }

    public static String encodeMeta(Meta meta) {
        StringBuilder sb = new StringBuilder();
        sb.append(MAGIC2).append('\t')
                .append(escape(meta.sourceId)).append('\t')
                .append(meta.savedAtMs).append('\n');
        int present = 0;
        for (SectionMeta s : meta.sections) {
            if (s == null) continue;
            present++;
            sb.append('S').append('\t').append(s.section)
                    .append('\t').append(s.generation)
                    .append('\t').append(s.count)
                    .append('\t').append(s.categories)
                    .append('\t').append(s.chunks)
                    .append('\t').append(s.plainChars)
                    .append('\t').append(s.fileBytes)
                    .append('\t').append(s.complete ? '1' : '0')
                    .append('\t').append(s.savedAtMs)
                    .append('\n');
        }
        sb.append("END").append('\t').append(present).append('\n');
        return sb.toString();
    }

    /** Meta décodée, ou null si invalide/démesurée/autre source. */
    public static Meta decodeMeta(String text,
                                  String expectedSourceId) {
        try {
            if (text == null || text.length() > 65_536) return null;
            String[] lines = text.split("\n", -1);
            if (lines.length < 2) return null;
            String[] head = lines[0].split("\t", -1);
            if (head.length < 3 || !MAGIC2.equals(head[0])) {
                return null;
            }
            Meta meta = new Meta();
            meta.sourceId = unescape(head[1]);
            if (expectedSourceId != null
                    && !expectedSourceId.equals(meta.sourceId)) {
                return null;
            }
            meta.savedAtMs = parseLong(head[2]);
            int present = 0;
            boolean seenEnd = false;
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.isEmpty()) continue;
                if (seenEnd) return null;
                String[] f = line.split("\t", -1);
                if ("END".equals(f[0])) {
                    if (f.length < 2
                            || parseInt(f[1]) != present) {
                        return null;
                    }
                    seenEnd = true;
                    continue;
                }
                if (!"S".equals(f[0]) || f.length < 10) return null;
                SectionMeta s = new SectionMeta();
                s.section = parseInt(f[1]);
                if (s.section < 0 || s.section >= SECTIONS
                        || meta.sections[s.section] != null) {
                    return null;
                }
                s.generation = parseLong(f[2]);
                s.count = parseInt(f[3]);
                s.categories = parseInt(f[4]);
                s.chunks = parseInt(f[5]);
                s.plainChars = parseLong(f[6]);
                s.fileBytes = parseLong(f[7]);
                s.complete = "1".equals(f[8]);
                s.savedAtMs = parseLong(f[9]);
                if (s.generation <= 0 || s.count < 0
                        || s.count > maxEntries(s.section)
                        || s.categories < 0
                        || s.categories > MAX_CATEGORIES
                        || s.chunks < 0
                        || s.chunks > MAX_CHUNKS_PER_SECTION
                        || s.plainChars < 0
                        || s.plainChars > MAX_SECTION_CHARS
                        || s.fileBytes < 0) {
                    return null;
                }
                meta.sections[s.section] = s;
                present++;
            }
            return seenEnd ? meta : null;
        } catch (Throwable e) {
            return null;
        }
    }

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
        /** Ligne de fin présente et comptes exacts (anti-troncature).
         *  V2 : au moins une section entièrement validée. */
        public boolean integrityVerified;
        /** V2 : sections validées une à une (une section
         *  illisible est vidée, les autres restent utilisables). */
        public final boolean[] sectionOk = new boolean[SECTIONS];
    }

    /** Liste d'une section du snapshot (épisodes aplatis à part). */
    public static List<Channel> sectionList(Snapshot snapshot,
                                            int section) {
        switch (section) {
            case SECTION_DIRECT: return snapshot.live;
            case SECTION_FILMS: return snapshot.vod;
            case SECTION_SERIES: return snapshot.series;
            default: return null;
        }
    }

    public static Map<String, String> sectionCategories(
            Snapshot snapshot, int section) {
        switch (section) {
            case SECTION_DIRECT: return snapshot.liveCategories;
            case SECTION_FILMS: return snapshot.vodCategories;
            case SECTION_SERIES: return snapshot.seriesCategories;
            default: return null;
        }
    }

    public static int sectionCount(Snapshot snapshot, int section) {
        if (snapshot == null) return 0;
        if (section == SECTION_EPISODES) {
            int total = 0;
            if (snapshot.episodes != null) {
                for (List<Channel> list
                        : snapshot.episodes.values()) {
                    if (list != null) total += list.size();
                }
            }
            return total;
        }
        List<Channel> list = sectionList(snapshot, section);
        return list == null ? 0 : list.size();
    }

    /**
     * Encodage en flux d'une section, une ligne à la fois
     * (1.6.34) : catégories d'abord, puis entrées, jamais le
     * texte de la section entière en mémoire. Les champs
     * sont bornés aux mêmes limites que le décodage (un champ
     * pathologique est tronqué, pas toute la section perdue).
     */
    public static final class SectionEncoder {
        private final Snapshot snapshot;
        private final int section;
        private final java.util.Iterator<Map.Entry<String, String>>
                categoryIt;
        private final java.util.Iterator<Channel> channelIt;
        private final java.util.Iterator<
                Map.Entry<String, List<Channel>>> episodeIt;
        private String episodeKey = "";
        private java.util.Iterator<Channel> episodeChannels;
        public int count;
        public int categories;
        public long plainChars;

        public SectionEncoder(Snapshot snapshot, int section) {
            this.snapshot = snapshot;
            this.section = section;
            Map<String, String> cats =
                    sectionCategories(snapshot, section);
            categoryIt = cats == null ? null
                    : cats.entrySet().iterator();
            List<Channel> list = sectionList(snapshot, section);
            channelIt = list == null ? null : list.iterator();
            episodeIt = section == SECTION_EPISODES
                    && snapshot.episodes != null
                    ? snapshot.episodes.entrySet().iterator()
                    : null;
        }

        /** En-tête d'un chunk (validation source/section/ordre). */
        public String headerLine(int chunkIndex) {
            return MAGIC2 + "\t" + section + "\t" + chunkIndex
                    + "\t" + escape(snapshot.sourceId)
                    + "\t" + snapshot.savedAtMs + "\n";
        }

        /** Ligne suivante (catégorie ou entrée), ou null. */
        public String nextLine() {
            while (categoryIt != null && categoryIt.hasNext()
                    && categories >= MAX_CATEGORIES) {
                // Catégories excédentaires ignorées, jamais
                // la section entière (itératif, pas de
                // récursion sur un catalogue pathologique).
                categoryIt.next();
            }
            if (categoryIt != null && categoryIt.hasNext()) {
                Map.Entry<String, String> e = categoryIt.next();
                categories++;
                StringBuilder sb = new StringBuilder();
                sb.append('C').append('\t')
                        .append(sectionKind(section)).append('\t')
                        .append(boundedEscape(e.getKey(), 512))
                        .append('\t')
                        .append(boundedEscape(e.getValue(), 1024))
                        .append('\n');
                plainChars += sb.length();
                return sb.toString();
            }
            Channel channel = null;
            String containerKey = "";
            if (section == SECTION_EPISODES) {
                while (episodeChannels == null
                        || !episodeChannels.hasNext()) {
                    if (episodeIt == null || !episodeIt.hasNext()) {
                        return null;
                    }
                    Map.Entry<String, List<Channel>> e =
                            episodeIt.next();
                    episodeKey = e.getKey() == null
                            ? "" : e.getKey();
                    episodeChannels = e.getValue() == null
                            ? java.util.Collections
                                    .<Channel>emptyList().iterator()
                            : e.getValue().iterator();
                }
                channel = episodeChannels.next();
                containerKey = episodeKey;
            } else {
                if (channelIt == null || !channelIt.hasNext()) {
                    return null;
                }
                channel = channelIt.next();
            }
            if (count >= maxEntries(section)) return null;
            count++;
            StringBuilder sb = new StringBuilder(512);
            appendChannel(sb, sectionKind(section),
                    containerKey, channel);
            plainChars += sb.length();
            return sb.toString();
        }
    }

    /**
     * Décode un chunk v2 en flux dans le snapshot. Valide
     * en-tête, section, comptes de fin et lit jusqu'à EOF
     * (vérification gzip + tag GCM par l'appelant). Bornes :
     * chunk, section, catégories. False = chunk/section
     * illisible (l'appelant vide cette seule section).
     * counters = {entrées section, catégories section}.
     */
    public static boolean decodeChunk(
            java.io.BufferedReader reader, String expectedSourceId,
            int section, int chunkIndex, Snapshot snapshot,
            int[] counters) {
        return decodeChunk(reader, expectedSourceId, section,
                chunkIndex, snapshot, counters, 0L);
    }

    /** Comme ci-dessus, avec date limite absolue de lecture
     *  (0 = aucune) et lignes bornées (1.6.35). */
    public static boolean decodeChunk(
            java.io.BufferedReader reader, String expectedSourceId,
            int section, int chunkIndex, Snapshot snapshot,
            int[] counters, long deadlineMs) {
        try {
            BoundedLines lines =
                    new BoundedLines(reader, deadlineMs);
            String first = lines.readLine();
            if (first == null) return false;
            long chunkChars = first.length() + 1L;
            String[] head = first.split("\t", -1);
            if (head.length < 5 || !MAGIC2.equals(head[0])
                    || parseInt(head[1]) != section
                    || parseInt(head[2]) != chunkIndex
                    || (expectedSourceId != null
                            && !expectedSourceId.equals(
                                    unescape(head[3])))) {
                return false;
            }
            int chunkEntries = 0;
            int chunkCategories = 0;
            boolean seenEnd = false;
            String line;
            while ((line = lines.readLine()) != null) {
                chunkChars += line.length() + 1L;
                if (chunkChars > MAX_CHUNK_CHARS + 65_536L) {
                    return false;
                }
                if (line.isEmpty()) continue;
                if (seenEnd) return false;
                String[] f = line.split("\t", -1);
                if (f.length < 2) return false;
                if ("ENDCHUNK".equals(f[0])) {
                    if (f.length < 3
                            || parseInt(f[1]) != chunkEntries
                            || parseInt(f[2]) != chunkCategories) {
                        return false;
                    }
                    seenEnd = true;
                    continue;
                }
                char kind = f[0].charAt(0);
                if (kind == 'C') {
                    if (section == SECTION_EPISODES
                            || f.length < 4
                            || f[1].length() != 1
                            || f[1].charAt(0)
                                    != sectionKind(section)
                            || f[2].length() > 512
                            || f[3].length() > 1024
                            || counters[1] + 1 > MAX_CATEGORIES) {
                        return false;
                    }
                    sectionCategories(snapshot, section)
                            .put(unescape(f[2]), unescape(f[3]));
                    counters[1]++;
                    chunkCategories++;
                    continue;
                }
                if (kind != sectionKind(section)
                        || chunkEntries + 1 > MAX_CHUNK_ENTRIES
                        || counters[0] + 1 > maxEntries(section)) {
                    return false;
                }
                Channel c = parseChannel(f);
                if (c == null) return false;
                if (section == SECTION_EPISODES) {
                    String key = unescape(f[1]);
                    List<Channel> list = snapshot.episodes.get(key);
                    if (list == null) {
                        list = new ArrayList<>();
                        snapshot.episodes.put(key, list);
                    }
                    list.add(c);
                } else {
                    sectionList(snapshot, section).add(c);
                }
                counters[0]++;
                chunkEntries++;
            }
            return seenEnd;
        } catch (Throwable e) {
            // Format, lecture, gzip/GCM, mémoire : section
            // illisible, jamais un crash au démarrage.
            return false;
        }
    }

    /** Vide une section (lecture v2 en échec) sans toucher
     *  aux autres. */
    public static void clearSection(Snapshot snapshot, int section) {
        if (snapshot == null) return;
        List<Channel> list = sectionList(snapshot, section);
        if (list != null) list.clear();
        Map<String, String> cats =
                sectionCategories(snapshot, section);
        if (cats != null) cats.clear();
        if (section == SECTION_EPISODES
                && snapshot.episodes != null) {
            snapshot.episodes.clear();
        }
        snapshot.sectionOk[section] = false;
    }

    /**
     * Ligne de journal cache sanitisée par construction
     * (1.6.34) : section, succès/échec, nombre, tailles,
     * chunks, durée, classe d'erreur seulement — jamais
     * d'URL, d'identifiant ni de nom de source.
     */
    public static String logLine(String action, int section,
                                 boolean ok, int count,
                                 long plainChars, long fileBytes,
                                 int chunks, long durationMs,
                                 Throwable error) {
        String errorName = "-";
        if (error != null) {
            String name = error.getClass().getSimpleName();
            if (name != null && name.matches("[A-Za-z0-9_.$]+")) {
                errorName = name;
            } else {
                errorName = "erreur";
            }
        }
        return "cache " + action
                + " section=" + (section >= 0 && section < SECTIONS
                        ? SECTION_NAMES[section] : "-")
                + " ok=" + (ok ? "oui" : "non")
                + " nombre=" + count
                + " caracteres=" + plainChars
                + " octets=" + fileBytes
                + " chunks=" + chunks
                + " duree_ms=" + Math.max(0L, durationMs)
                + " erreur=" + errorName;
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

    /**
     * Ancien encodage v1 tout-en-un-texte. Conservé pour les
     * tests et la compatibilité de format ; plus jamais
     * utilisé en production (1.6.34 : texte entier en mémoire
     * = plafond/OOM sur gros catalogue, voir en-tête).
     */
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
        return decodeStream(reader, expectedSourceId, 0L);
    }

    /** Comme ci-dessus, avec date limite absolue de lecture
     *  (0 = aucune) et lignes bornées (1.6.35). */
    public static Snapshot decodeStream(java.io.BufferedReader reader,
                                  String expectedSourceId,
                                  long deadlineMs) {
        try {
            BoundedLines lines =
                    new BoundedLines(reader, deadlineMs);
            long totalChars = 0;
            String first = lines.readLine();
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
            while ((line = lines.readLine()) != null) {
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
            if (seenEnd && snapshot.integrityVerified) {
                for (int i = 0; i < SECTIONS; i++) {
                    snapshot.sectionOk[i] = true;
                }
            }
            return snapshot;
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
                    .append(boundedEscape(e.getKey(), 512)).append('\t')
                    .append(boundedEscape(e.getValue(), 1024))
                    .append('\n');
        }
    }

    private static void appendChannel(StringBuilder sb, char kind,
                                      String containerKey, Channel c) {
        // Champs bornés aux limites du décodage (1.6.34) :
        // un champ démesuré est tronqué à l'écriture au lieu
        // de rendre tout le cache illisible à la relecture.
        sb.append(kind).append('\t')
                .append(boundedEscape(containerKey, 1024));
        appendField(sb, c.name, 8192);
        appendField(sb, c.url, 8192);
        appendField(sb, c.altUrl, 8192);
        appendField(sb, c.logo, 8192);
        appendField(sb, c.group, 8192);
        appendField(sb, c.tvgId, 8192);
        appendField(sb, c.sourceId, 8192);
        appendField(sb, c.streamId, 8192);
        appendField(sb, c.seriesId, 8192);
        appendField(sb, c.categoryId, 8192);
        appendField(sb, c.catchupType, 8192);
        appendField(sb, c.catchupSource, 8192);
        appendField(sb, c.episodeTitle, 8192);
        appendField(sb, c.archiveId, 8192);
        appendField(sb, c.groupKey, 8192);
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
        appendField(sb, c.cast, 4096);
        appendField(sb, c.director, 1024);
        appendField(sb, c.genre, 1024);
        // Stalker (1.6.29) : fin de ligne, ancien cache lisible.
        appendField(sb, c.stalkerCmd, 8192);
        appendField(sb, c.stalkerType, 64);
        appendField(sb, c.stalkerEpisodes, 8192);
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

    private static void appendField(StringBuilder sb, String value,
                                    int maxChars) {
        sb.append('\t').append(boundedEscape(value, maxChars));
    }

    /** Échappe puis borne à maxChars (limite du décodage). */
    static String boundedEscape(String value, int maxChars) {
        String escaped = escape(value);
        return escaped.length() <= maxChars ? escaped
                : escaped.substring(0, maxChars);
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
