package be.donbonbon.tv;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catalogue Internet Archive de la source gratuite (1.5.0) :
 * « Internet Archive — films et séries classiques / domaine public ».
 *
 * <p>API publique archive.org, sans clé ni compte :
 * {@code advancedsearch.php} pour la recherche paginée (collections
 * {@code feature_films} et {@code classic_tv}, vérifiées le
 * 2026-12-19) et {@code metadata/{identifier}} pour choisir le
 * fichier vidéo jouable d'un item au moment de l'ouvrir. On ne charge
 * jamais les dizaines de milliers d'items en mémoire : pages bornées
 * de {@link #PAGE_SIZE} résultats, métadonnées d'un seul item à la
 * fois.
 *
 * <p>Classe pure, testable hors Android, sans accès réseau : les URL
 * sont construites ici, le téléchargement borné reste dans
 * MainActivity/Net, le parsing (JSON minimal borné) est ici.
 * Aucun contenu payant, aucun contournement : seuls les fichiers
 * publics de l'item sont proposés.
 */
public final class InternetArchive {

    private InternetArchive() {}

    public static final String LABEL =
            "Internet Archive — films et séries classiques / domaine public";
    public static final String FILMS_GROUP =
            "Internet Archive • Films classiques";
    public static final String SERIES_GROUP =
            "Internet Archive • Séries classiques";
    public static final String FILMS_COLLECTION = "feature_films";
    public static final String SERIES_COLLECTION = "classic_tv";
    /** Résultats par page API : pagination bornée, jamais tout le catalogue. */
    public static final int PAGE_SIZE = 100;
    /** Plafond d'épisodes/parties lus depuis les métadonnées d'un item. */
    public static final int MAX_FILES = 3000;

    private static final String SEARCH_BASE =
            "https://archive.org/advancedsearch.php";
    private static final Pattern SEASON_FOLDER = Pattern.compile(
            "(?i)season[ ._-]*(\\d{1,2})");
    private static final Pattern LEADING_EPISODE = Pattern.compile(
            "^\\s*(\\d{1,3})\\s*[-–—.]\\s*");
    private static final Pattern DERIVATIVE_SUFFIX = Pattern.compile(
            "(?i)(_512kb|\\.ia|_h264|_mpeg4|_512kb_ia)$");

    // ------------------------------------------------------------- URL API

    /**
     * URL de recherche paginée. {@code sort} reprend les tris
     * Films/Séries existants (derniers ajouts = date de publication
     * archive.org, année, A → Z, note moyenne) ; {@code year} > 0
     * filtre par année côté API. La recherche porte sur le titre,
     * mot par mot, sans accents ni caractères spéciaux Lucene.
     */
    public static String searchUrl(boolean series, String query, String sort,
                                   int year, int page) {
        String collection = series ? SERIES_COLLECTION : FILMS_COLLECTION;
        StringBuilder q = new StringBuilder("mediatype:movies AND collection:")
                .append(collection);
        List<String> terms = queryTerms(query);
        if (!terms.isEmpty()) {
            q.append(" AND title:(");
            for (int i = 0; i < terms.size(); i++) {
                if (i > 0) q.append(" AND ");
                q.append(terms.get(i));
            }
            q.append(')');
        }
        if (year > 0) q.append(" AND year:").append(year);
        String apiSort;
        if (CatalogFilter.SORT_RELEASE_DESC.equals(sort)
                || CatalogFilter.SORT_YEAR_DESC.equals(sort)) {
            apiSort = "year desc"; // dernier sorti d'abord
        } else if (CatalogFilter.SORT_OLDEST.equals(sort)) {
            apiSort = "publicdate asc";
        } else if (CatalogFilter.SORT_YEAR_ASC.equals(sort)) apiSort = "year asc";
        else if (CatalogFilter.SORT_ALPHA.equals(sort)) apiSort = "titleSorter asc";
        else if (CatalogFilter.SORT_RATING.equals(sort)) apiSort = "avg_rating desc";
        else apiSort = "publicdate desc"; // derniers ajouts
        int safePage = Math.max(1, page);
        return SEARCH_BASE
                + "?q=" + encode(q.toString())
                + "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year"
                + "&fl%5B%5D=publicdate&fl%5B%5D=avg_rating"
                + "&rows=" + PAGE_SIZE
                + "&page=" + safePage
                + "&sort%5B%5D=" + encode(apiSort)
                + "&output=json";
    }

    /** Mots de recherche sûrs pour Lucene : alphanumériques, 8 max. */
    static List<String> queryTerms(String query) {
        List<String> terms = new ArrayList<>();
        String normalized = CatalogFilter.normalize(query);
        if (normalized.isEmpty()) return terms;
        for (String term : normalized.split(" ")) {
            if (term.isEmpty()) continue;
            terms.add(term);
            if (terms.size() >= 8) break;
        }
        return terms;
    }

    public static String metadataUrl(String identifier) {
        return "https://archive.org/metadata/" + encodePathSegment(identifier);
    }

    public static String thumbnailUrl(String identifier) {
        return "https://archive.org/services/img/"
                + encodePathSegment(identifier);
    }

    /** URL publique du fichier, chaque segment encodé (sous-dossiers inclus). */
    public static String downloadUrl(String identifier, String fileName) {
        StringBuilder out = new StringBuilder("https://archive.org/download/")
                .append(encodePathSegment(identifier));
        for (String segment : String.valueOf(fileName).split("/")) {
            if (!segment.isEmpty()) {
                out.append('/').append(encodePathSegment(segment));
            }
        }
        return out.toString();
    }

    /** Encodage pour paramètre de requête (espace = %20, jamais +). */
    static String encode(String value) {
        return encodePathSegment(value);
    }

    static String encodePathSegment(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            boolean unreserved = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~';
            if (unreserved) out.append((char) c);
            else out.append(String.format(Locale.ROOT, "%%%02X", c));
        }
        return out.toString();
    }

    // -------------------------------------------------------- Recherche API

    public static final class SearchResult {
        public final List<Channel> channels = new ArrayList<>();
        public int total = 0;
        public int page = 1;

        public boolean hasMore() {
            return (long) page * PAGE_SIZE < total;
        }
    }

    /**
     * Parse une page de résultats advancedsearch en éléments de
     * catalogue (sans URL de lecture : elle sera résolue à
     * l'ouverture via les métadonnées, pour ne pas appeler l'API
     * item par item). Lève {@link IOException} si la réponse est
     * illisible : l'appelant affiche un échec non fatal.
     */
    public static SearchResult parseSearch(String json, boolean series,
                                           String sourceId, int page)
            throws IOException {
        Object root = Json.parse(json, 4_000_000);
        Map<String, Object> rootMap = asMap(root);
        Map<String, Object> response = asMap(
                rootMap == null ? null : rootMap.get("response"));
        if (response == null) {
            throw new IOException("Réponse Internet Archive illisible.");
        }
        SearchResult out = new SearchResult();
        out.page = Math.max(1, page);
        out.total = (int) Math.min(Integer.MAX_VALUE,
                Math.max(0, asLong(response.get("numFound"))));
        List<Object> docs = asList(response.get("docs"));
        if (docs == null) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (Object docObj : docs) {
            Map<String, Object> doc = asMap(docObj);
            if (doc == null) continue;
            String identifier = firstString(doc.get("identifier")).trim();
            if (identifier.isEmpty() || !seen.add(identifier)) continue;
            String title = firstString(doc.get("title")).trim();
            if (title.isEmpty()) title = identifier;
            Channel c = new Channel();
            c.name = title;
            c.archiveId = identifier;
            c.sourceId = sourceId == null ? "" : sourceId;
            c.group = series ? SERIES_GROUP : FILMS_GROUP;
            c.logo = thumbnailUrl(identifier);
            c.vod = !series;
            c.series = series;
            int year = (int) asLong(firstValue(doc.get("year")));
            if (year < 1800 || year > 2099) {
                year = CatalogFilter.extractYear(title);
            }
            c.releaseYear = year >= 1800 && year <= 2099 ? year : 0;
            c.addedAtMs = CatalogFilter.parseDateMs(
                    firstString(doc.get("publicdate")));
            double rating = asDouble(firstValue(doc.get("avg_rating")));
            // avg_rating archive.org est sur 5 : normalisé sur 10.
            c.rating = rating > 0 && rating <= 5 ? rating * 2.0 : -1;
            out.channels.add(c);
            if (out.channels.size() >= PAGE_SIZE) break;
        }
        return out;
    }

    // ------------------------------------------------------- Métadonnées item

    /**
     * Fichiers vidéo jouables d'un item, meilleur format par partie :
     * pour un film, 1 élément (ou plusieurs parties) ; pour une série
     * classique, un élément par épisode avec saison/numéro déduits du
     * nom de fichier quand il les indique (« S01E02 », dossier
     * « Season 1/001 - … »), sinon sans saison — rien d'inventé.
     * Liste vide si aucun fichier jouable.
     */
    public static List<Channel> playableFiles(String metadataJson,
                                              Channel container)
            throws IOException {
        Object root = Json.parse(metadataJson, 16_000_000);
        Map<String, Object> rootMap = asMap(root);
        List<Object> files = asList(
                rootMap == null ? null : rootMap.get("files"));
        List<Channel> out = new ArrayList<>();
        if (files == null || container == null
                || container.archiveId == null
                || container.archiveId.isEmpty()) {
            return out;
        }
        // Meilleur fichier par partie (dérivés _512kb/.ia/ogv écartés
        // au profit du mp4 h.264 de la même partie).
        Map<String, FileCandidate> bestByStem = new LinkedHashMap<>();
        for (Object fileObj : files) {
            Map<String, Object> file = asMap(fileObj);
            if (file == null) continue;
            String name = firstString(file.get("name")).trim();
            if (!isVideoFile(name)) continue;
            FileCandidate candidate = new FileCandidate(name,
                    firstString(file.get("format")),
                    asLong(file.get("size")),
                    parseLengthSeconds(firstValue(file.get("length"))));
            String stem = stemOf(name);
            FileCandidate current = bestByStem.get(stem);
            if (current == null || candidate.score() > current.score()
                    || (candidate.score() == current.score()
                            && candidate.size > current.size)) {
                bestByStem.put(stem, candidate);
            }
        }
        List<FileCandidate> chosen = new ArrayList<>(bestByStem.values());
        // Bandes-annonces/extraits écartés dès qu'un vrai fichier existe.
        boolean hasReal = false;
        for (FileCandidate f : chosen) {
            if (!f.isTrailerLike()) { hasReal = true; break; }
        }
        if (hasReal) chosen.removeIf(FileCandidate::isTrailerLike);
        chosen.sort(Comparator.comparing(
                (FileCandidate f) -> baseName(f.name)
                        .toLowerCase(Locale.ROOT))
                .thenComparing(f -> f.name.toLowerCase(Locale.ROOT)));
        for (FileCandidate f : chosen) {
            Channel c = new Channel();
            c.archiveId = container.archiveId;
            c.streamId = f.name;
            c.sourceId = container.sourceId;
            c.group = container.group;
            c.logo = container.logo;
            c.series = container.series;
            c.vod = container.vod;
            c.releaseYear = container.releaseYear;
            c.url = downloadUrl(container.archiveId, f.name);
            c.durationSeconds = f.durationSeconds;
            String base = baseName(f.name);
            int[] se = Catchup.seasonEpisode(base);
            if (se[0] < 0) {
                Matcher folder = SEASON_FOLDER.matcher(f.name);
                if (folder.find()) {
                    se[0] = Integer.parseInt(folder.group(1));
                    Matcher leading = LEADING_EPISODE.matcher(base);
                    if (leading.find()) {
                        se[1] = Integer.parseInt(leading.group(1));
                    }
                }
            }
            c.seasonNumber = se[0];
            c.episodeNumber = se[1];
            String suffix = Catchup.episodeTitleSuffix(base);
            c.episodeTitle = cleanFileTitle(
                    suffix.isEmpty() ? stripExtension(base) : suffix);
            c.name = container.series
                    ? container.name + " " + stripExtension(base)
                    : container.name;
            c.catalogIndex = out.size();
            out.add(c);
            if (out.size() >= MAX_FILES) break;
        }
        if (out.size() == 1) {
            // Item en un seul fichier (film ou épisode) : même clé
            // que l'item du catalogue (favoris/récents avant et
            // après résolution, saison du dernier regardé).
            out.get(0).streamId = "";
        }
        return out;
    }

    private static final class FileCandidate {
        final String name;
        final String format;
        final long size;
        final int durationSeconds;

        FileCandidate(String name, String format, long size,
                      int durationSeconds) {
            this.name = name;
            this.format = format == null ? "" : format;
            this.size = size;
            this.durationSeconds = durationSeconds;
        }

        boolean isTrailerLike() {
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.contains("trailer") || lower.contains("sample")
                    || lower.contains("preview");
        }

        /** mp4 h.264 d'abord, dérivés légers et bandes-annonces en dernier. */
        int score() {
            String lower = name.toLowerCase(Locale.ROOT);
            String fmt = format.toLowerCase(Locale.ROOT);
            int score;
            if (lower.endsWith(".mp4")) score = 100;
            else if (lower.endsWith(".m4v")) score = 90;
            else if (lower.endsWith(".webm")) score = 70;
            else if (lower.endsWith(".mov")) score = 60;
            else if (lower.endsWith(".mkv")) score = 50;
            else if (lower.endsWith(".ogv")) score = 40;
            else if (lower.endsWith(".avi")) score = 30;
            else score = 20; // .mpg/.mpeg
            if (fmt.contains("h.264") || fmt.contains("h264")) score += 30;
            else if (fmt.contains("mpeg4")) score += 20;
            if (fmt.contains("512kb") || lower.contains("_512kb")) score -= 40;
            if (lower.contains(".ia.")) score -= 15;
            if (lower.contains("trailer") || lower.contains("sample")
                    || lower.contains("preview")) score -= 100;
            return score;
        }
    }

    static boolean isVideoFile(String name) {
        if (name == null) return false;
        String lower = name.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp4") || lower.endsWith(".m4v")
                || lower.endsWith(".webm") || lower.endsWith(".ogv")
                || lower.endsWith(".mov") || lower.endsWith(".mkv")
                || lower.endsWith(".avi") || lower.endsWith(".mpg")
                || lower.endsWith(".mpeg");
    }

    /** Partie d'un fichier : chemin sans extension ni suffixe de dérivé. */
    static String stemOf(String name) {
        String stem = stripExtension(name.trim());
        Matcher m = DERIVATIVE_SUFFIX.matcher(stem);
        while (m.find()) {
            stem = stem.substring(0, m.start());
            m = DERIVATIVE_SUFFIX.matcher(stem);
        }
        return stem.toLowerCase(Locale.ROOT);
    }

    private static String baseName(String name) {
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        int slash = name.lastIndexOf('/');
        return dot > slash && dot > 0 ? name.substring(0, dot) : name;
    }

    private static String cleanFileTitle(String title) {
        return title.replace('_', ' ').replaceAll("\\s+", " ").trim();
    }

    /** Durée archive.org : secondes (nombre) ou « mm:ss » / « hh:mm:ss ». */
    static int parseLengthSeconds(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) {
            double seconds = ((Number) value).doubleValue();
            return seconds > 0 && seconds < 24 * 3600
                    ? (int) Math.round(seconds) : 0;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) return 0;
        if (text.contains(":")) {
            return SeriesSeasons.parseDurationSeconds(text);
        }
        try {
            double seconds = Double.parseDouble(text);
            return seconds > 0 && seconds < 24 * 3600
                    ? (int) Math.round(seconds) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // --------------------------------------------------- Valeurs JSON souples

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object value) {
        return value instanceof List ? (List<Object>) value : null;
    }

    /** Premier élément si liste (champs archive.org parfois multiples). */
    private static Object firstValue(Object value) {
        List<Object> list = asList(value);
        if (list != null) return list.isEmpty() ? null : list.get(0);
        return value;
    }

    private static String firstString(Object value) {
        Object first = firstValue(value);
        return first == null ? "" : String.valueOf(first);
    }

    private static long asLong(Object value) {
        Object first = firstValue(value);
        if (first instanceof Number) return ((Number) first).longValue();
        if (first == null) return 0;
        try {
            return Math.round(Double.parseDouble(
                    String.valueOf(first).trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double asDouble(Object value) {
        Object first = firstValue(value);
        if (first instanceof Number) return ((Number) first).doubleValue();
        if (first == null) return -1;
        try {
            return Double.parseDouble(String.valueOf(first).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Parseur JSON minimal et borné (objets, tableaux, chaînes,
     * nombres, booléens, null), pour rester testable hors Android
     * sans dépendance. Entrée plafonnée, profondeur plafonnée.
     */
    static final class Json {
        private final String text;
        private int pos;

        private Json(String text) {
            this.text = text;
        }

        static Object parse(String json, int maxChars) throws IOException {
            if (json == null || json.isEmpty() || json.length() > maxChars) {
                throw new IOException("Réponse Internet Archive illisible.");
            }
            Json parser = new Json(json);
            Object value = parser.value(0);
            parser.skipWhitespace();
            if (parser.pos != parser.text.length()) {
                throw new IOException("Réponse Internet Archive illisible.");
            }
            return value;
        }

        private IOException error() {
            return new IOException("Réponse Internet Archive illisible.");
        }

        private void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
                else break;
            }
        }

        private char peek() throws IOException {
            skipWhitespace();
            if (pos >= text.length()) throw error();
            return text.charAt(pos);
        }

        private Object value(int depth) throws IOException {
            if (depth > 64) throw error();
            char c = peek();
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (c == 't') return literal("true", Boolean.TRUE);
            if (c == 'f') return literal("false", Boolean.FALSE);
            if (c == 'n') return literal("null", null);
            return number();
        }

        private Object literal(String word, Object value) throws IOException {
            if (!text.startsWith(word, pos)) throw error();
            pos += word.length();
            return value;
        }

        private Map<String, Object> object(int depth) throws IOException {
            Map<String, Object> out = new LinkedHashMap<>();
            pos++; // {
            if (peek() == '}') {
                pos++;
                return out;
            }
            while (true) {
                if (peek() != '"') throw error();
                String key = string();
                if (peek() != ':') throw error();
                pos++;
                out.put(key, value(depth + 1));
                char next = peek();
                if (next == '}') {
                    pos++;
                    return out;
                }
                if (next != ',') throw error();
                pos++;
            }
        }

        private List<Object> array(int depth) throws IOException {
            List<Object> out = new ArrayList<>();
            pos++; // [
            if (peek() == ']') {
                pos++;
                return out;
            }
            while (true) {
                out.add(value(depth + 1));
                char next = peek();
                if (next == ']') {
                    pos++;
                    return out;
                }
                if (next != ',') throw error();
                pos++;
            }
        }

        private String string() throws IOException {
            pos++; // guillemet ouvrant
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return out.toString();
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (pos >= text.length()) throw error();
                char esc = text.charAt(pos++);
                switch (esc) {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u':
                        if (pos + 4 > text.length()) throw error();
                        try {
                            out.append((char) Integer.parseInt(
                                    text.substring(pos, pos + 4), 16));
                        } catch (NumberFormatException e) {
                            throw error();
                        }
                        pos += 4;
                        break;
                    default:
                        throw error();
                }
            }
            throw error();
        }

        private Number number() throws IOException {
            int start = pos;
            while (pos < text.length()
                    && "-+0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            if (start == pos) throw error();
            try {
                return Double.parseDouble(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw error();
            }
        }
    }
}
