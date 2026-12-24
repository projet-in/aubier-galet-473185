package be.donbonbon.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tri, filtre année et recherche des catalogues Films/Séries.
 * Classe pure, testable hors Android, sans accès réseau ni identifiant.
 */
public final class CatalogFilter {

    /** Défaut 1.6.42 : dernier sorti d'abord (année/date de
     *  sortie décroissante, repli date d'ajout si absente),
     *  dans chaque catégorie/rangée Films/Séries. */
    public static final String SORT_RELEASE_DESC = "release_desc";
    /** Date de sortie croissante (plus ancien d'abord). */
    public static final String SORT_RELEASE_ASC = "release_asc";
    /** Date d'ajout récente (anciens « Derniers ajouts »). */
    public static final String SORT_RECENT = "recent";
    /** Date d'ajout ancienne. */
    public static final String SORT_OLDEST = "oldest";
    public static final String SORT_YEAR_DESC = "year_desc";
    public static final String SORT_YEAR_ASC = "year_asc";
    public static final String SORT_ALPHA = "alpha";
    public static final String SORT_RATING = "rating";
    public static final String SORT_DEFAULT = SORT_RELEASE_DESC;

    /** Libellés du contrôle tri, ordre = positions spinner. */
    public static final String[] SORT_LABELS = {
            "Tri : Sortie récente",
            "Tri : Sortie ancienne",
            "Tri : Ajout récent",
            "Tri : Ajout ancien",
            "Tri : Année récente",
            "Tri : Année ancienne",
            "Tri : A → Z",
            "Tri : Note"};
    private static final String[] SORT_VALUES = {
            SORT_RELEASE_DESC, SORT_RELEASE_ASC, SORT_RECENT,
            SORT_OLDEST,
            SORT_YEAR_DESC, SORT_YEAR_ASC, SORT_ALPHA,
            SORT_RATING};

    public static String sortValueAt(int position) {
        return position < 0 || position >= SORT_VALUES.length
                ? SORT_DEFAULT : SORT_VALUES[position];
    }

    public static int sortPosition(String sort) {
        for (int i = 0; i < SORT_VALUES.length; i++) {
            if (SORT_VALUES[i].equals(sort)) return i;
        }
        return 0;
    }

    public static boolean isKnownSort(String sort) {
        for (String value : SORT_VALUES) {
            if (value.equals(sort)) return true;
        }
        return false;
    }

    /** Filtre année : toutes. */
    public static final int YEAR_ALL = 0;
    /** Filtre année : sans année connue. */
    public static final int YEAR_NONE = -1;

    private static final Pattern PAREN_YEAR =
            Pattern.compile("\\((?:19|20)\\d{2}\\)");
    private static final Pattern STANDALONE_YEAR =
            Pattern.compile("(?<!\\d)(?:19|20)\\d{2}(?!\\d)");
    private static final Pattern DATE_YMD = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})");
    private static final Pattern DATE_DMY = Pattern.compile(
            "(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4})");

    private CatalogFilter() {}

    /** Minuscules, sans accents, ponctuation réduite à des espaces. */
    public static String normalize(String value) {
        if (value == null) return "";
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(decomposed.length());
        boolean lastSpace = true;
        for (int i = 0; i < decomposed.length(); i++) {
            char ch = decomposed.charAt(i);
            int type = Character.getType(ch);
            if (type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                continue;
            }
            ch = Character.toLowerCase(ch);
            if (Character.isLetterOrDigit(ch)) {
                out.append(ch);
                lastSpace = false;
            } else if (!lastSpace) {
                out.append(' ');
                lastSpace = true;
            }
        }
        return out.toString().trim();
    }

    /**
     * Jetons normalisés d'une recherche, calculés UNE fois
     * par frappe (1.6.25). Avant : normalize(query) + split +
     * concaténation du haystack étaient refaits pour CHAQUE
     * élément du catalogue, sur le fil principal — blocage
     * dès la première lettre sur gros catalogue.
     */
    public static String[] queryTokens(String query) {
        String normalized = normalize(query);
        if (normalized.isEmpty()) return new String[0];
        return normalized.split(" ");
    }

    /** Tous les jetons présents dans l'index pré-calculé. */
    public static boolean matchesTokens(Channel channel,
                                        String[] tokens) {
        if (tokens == null || tokens.length == 0) return true;
        String haystack = channel.searchText();
        for (String token : tokens) {
            if (!token.isEmpty() && !haystack.contains(token)) {
                return false;
            }
        }
        return true;
    }

    /** Tous les mots de la recherche doivent être présents. */
    public static boolean matchesQuery(Channel channel, String query) {
        return matchesTokens(channel, queryTokens(query));
    }

    /**
     * Filtre catégorie + année + recherche, puis trie une copie.
     * {@code recentUsesReverseOrder} sert aux playlists M3U, qui ne
     * fournissent pas de date d'ajout : les dernières entrées de la
     * playlist sont alors présentées en premier, sans inventer de date.
     */
    public static List<Channel> filterAndSort(List<Channel> source,
                                              String category,
                                              String query,
                                              int yearFilter,
                                              String sort,
                                              boolean recentUsesReverseOrder) {
        return filterAndSort(source, category, query, yearFilter,
                sort, recentUsesReverseOrder, null);
    }

    /**
     * Variante annulable (1.6.25, fil d'arrière-plan) :
     * {@code cancelled} est relu régulièrement pendant le
     * balayage ET pendant le tri ; si vrai, rend {@code null}
     * (résultat périmé à jeter, jamais appliqué à l'écran).
     * L'entrée est un instantané immuable de l'appelant :
     * aucune mutation de la source.
     */
    public static List<Channel> filterAndSort(
            List<Channel> source, String category, String query,
            int yearFilter, String sort,
            boolean recentUsesReverseOrder,
            java.util.function.BooleanSupplier cancelled) {
        String[] tokens = queryTokens(query);
        String wantedCategory = category == null ? "" : category;
        List<Channel> out = new ArrayList<>();
        if (source != null) {
            int seen = 0;
            for (Channel c : source) {
                if (cancelled != null && (++seen & 1023) == 0
                        && cancelled.getAsBoolean()) {
                    return null;
                }
                if (!wantedCategory.isEmpty()
                        && !wantedCategory.equals(
                                c.group == null ? "" : c.group.trim())) {
                    continue;
                }
                if (yearFilter == YEAR_NONE && c.releaseYear > 0) continue;
                if (yearFilter > 0 && !yearInRange(c, yearFilter)) continue;
                if (!matchesTokens(c, tokens)) continue;
                out.add(c);
            }
        }
        if (cancelled != null && cancelled.getAsBoolean()) return null;
        try {
            out.sort(cancellable(comparator(sort,
                    recentUsesReverseOrder), cancelled));
        } catch (java.util.concurrent.CancellationException e) {
            return null;
        }
        return out;
    }

    /**
     * Filtre simple Direct/Replay/Favoris/Récents (sans tri),
     * même discipline : jetons une fois, annulable, null si
     * périmé. {@code replayOnly} restreint aux chaînes avec
     * replay (onglet Replay sans copie préalable sur l'UI).
     */
    public static List<Channel> filterPlain(
            List<Channel> source, String category, String query,
            boolean replayOnly,
            java.util.function.BooleanSupplier cancelled) {
        String[] tokens = queryTokens(query);
        String wantedCategory = category == null ? "" : category;
        List<Channel> out = new ArrayList<>();
        if (source == null) return out;
        int seen = 0;
        for (Channel c : source) {
            if (cancelled != null && (++seen & 1023) == 0
                    && cancelled.getAsBoolean()) {
                return null;
            }
            if (replayOnly && !c.hasReplay()) continue;
            if (!wantedCategory.isEmpty()
                    && !wantedCategory.equals(
                            c.group == null ? "" : c.group.trim())) {
                continue;
            }
            if (!matchesTokens(c, tokens)) continue;
            out.add(c);
        }
        return out;
    }

    /** Comparateur qui abandonne le tri si la demande est
     *  périmée (nouvelle frappe) : la liste jetée n'est
     *  jamais affichée, l'exception est interne. */
    private static Comparator<Channel> cancellable(
            Comparator<Channel> base,
            java.util.function.BooleanSupplier cancelled) {
        if (cancelled == null) return base;
        int[] compares = {0};
        return (a, b) -> {
            if ((++compares[0] & 4095) == 0
                    && cancelled.getAsBoolean()) {
                throw new java.util.concurrent.CancellationException();
            }
            return base.compare(a, b);
        };
    }

    /** Année dans la plage connue (séries regroupées : début-fin). */
    public static boolean yearInRange(Channel c, int year) {
        if (c == null || c.releaseYear <= 0) return false;
        int end = Math.max(c.releaseYear, c.yearEnd);
        return year >= c.releaseYear && year <= end;
    }

    public static Comparator<Channel> comparator(String sort,
                                                 boolean recentUsesReverseOrder) {
        String mode = sort == null ? SORT_DEFAULT : sort;
        return (a, b) -> {
            int result;
            switch (mode) {
                case SORT_RELEASE_DESC:
                    result = compareReleaseDesc(a, b);
                    break;
                case SORT_RELEASE_ASC:
                    result = compareReleaseAsc(a, b);
                    break;
                case SORT_OLDEST:
                    result = compareOldest(a, b,
                            recentUsesReverseOrder);
                    break;
                case SORT_YEAR_DESC:
                    result = compareKnownIntDesc(
                            releaseSortYear(a), releaseSortYear(b));
                    if (result == 0) {
                        result = compareAddedDesc(a, b);
                    }
                    break;
                case SORT_YEAR_ASC:
                    result = compareKnownIntAsc(
                            releaseSortYear(a), releaseSortYear(b));
                    if (result == 0) {
                        result = compareAddedAsc(a, b);
                    }
                    break;
                case SORT_ALPHA:
                    // Nom normalisé en cache (index catalogue),
                    // plus de normalize() par comparaison.
                    result = a.normalizedName()
                            .compareTo(b.normalizedName());
                    break;
                case SORT_RATING:
                    result = compareKnownDoubleDesc(a.rating, b.rating);
                    break;
                case SORT_RECENT:
                default:
                    if (!SORT_RECENT.equals(mode)) {
                        // Valeur inconnue (ancienne sauvegarde) :
                        // défaut sortie récente, jamais un tri
                        // silencieux différent du libellé.
                        result = compareReleaseDesc(a, b);
                        break;
                    }
                    result = compareRecent(a, b, recentUsesReverseOrder);
                    break;
            }
            if (result != 0) return result;
            // Ordre stable et déterministe à égalité.
            result = Integer.compare(a.catalogIndex, b.catalogIndex);
            if (result != 0) return result;
            return a.normalizedName().compareTo(b.normalizedName());
        };
    }

    /** Année de sortie effective (série regroupée : fin). */
    public static int releaseSortYear(Channel c) {
        if (c == null) return 0;
        return Math.max(c.releaseYear, c.yearEnd);
    }

    /**
     * Dernier sorti d'abord : année/date de sortie
     * décroissante ; à année égale, ajout le plus récent ;
     * sortie absente : repli date d'ajout décroissante,
     * après les sorties connues. Comparateur O(1) sur champs
     * déjà indexés au catalogue (aucun scan, aucune requête,
     * aucun prétri supplémentaire : le tri borné/annulable
     * existant en arrière-plan suffit, rangées catégories
     * héritent de cet ordre).
     */
    private static int compareReleaseDesc(Channel a, Channel b) {
        int yearA = releaseSortYear(a);
        int yearB = releaseSortYear(b);
        if (yearA > 0 && yearB > 0) {
            int result = Integer.compare(yearB, yearA);
            return result != 0 ? result : compareAddedDesc(a, b);
        }
        if ((yearA > 0) != (yearB > 0)) {
            return yearA > 0 ? -1 : 1;
        }
        return compareAddedDesc(a, b);
    }

    /** Plus ancien sorti d'abord ; sortie inconnue en
     *  dernier (jamais en tête), repli ajout croissant. */
    private static int compareReleaseAsc(Channel a, Channel b) {
        int yearA = releaseSortYear(a);
        int yearB = releaseSortYear(b);
        if (yearA > 0 && yearB > 0) {
            int result = Integer.compare(yearA, yearB);
            return result != 0 ? result : compareAddedAsc(a, b);
        }
        if ((yearA > 0) != (yearB > 0)) {
            return yearA > 0 ? -1 : 1;
        }
        return compareAddedAsc(a, b);
    }

    private static int compareAddedDesc(Channel a, Channel b) {
        boolean aKnown = a.addedAtMs > 0;
        boolean bKnown = b.addedAtMs > 0;
        if (aKnown && bKnown) {
            return Long.compare(b.addedAtMs, a.addedAtMs);
        }
        if (aKnown != bKnown) return aKnown ? -1 : 1;
        return 0;
    }

    private static int compareAddedAsc(Channel a, Channel b) {
        boolean aKnown = a.addedAtMs > 0;
        boolean bKnown = b.addedAtMs > 0;
        if (aKnown && bKnown) {
            return Long.compare(a.addedAtMs, b.addedAtMs);
        }
        if (aKnown != bKnown) return aKnown ? -1 : 1;
        return 0;
    }

    /** Ajout ancien d'abord ; sans date : ordre catalogue. */
    private static int compareOldest(Channel a, Channel b,
                                     boolean reverseOrder) {
        int result = compareAddedAsc(a, b);
        if (result != 0) return result;
        if (a.addedAtMs <= 0 && b.addedAtMs <= 0) {
            return Integer.compare(a.catalogIndex, b.catalogIndex);
        }
        return 0;
    }

    private static int compareRecent(Channel a, Channel b,
                                     boolean reverseOrder) {
        boolean aKnown = a.addedAtMs > 0;
        boolean bKnown = b.addedAtMs > 0;
        if (aKnown && bKnown) return Long.compare(b.addedAtMs, a.addedAtMs);
        if (aKnown != bKnown) return aKnown ? -1 : 1;
        if (reverseOrder) {
            return Integer.compare(b.catalogIndex, a.catalogIndex);
        }
        return Integer.compare(a.catalogIndex, b.catalogIndex);
    }

    private static int compareKnownIntDesc(int a, int b) {
        if (a > 0 && b > 0) return Integer.compare(b, a);
        if ((a > 0) != (b > 0)) return a > 0 ? -1 : 1;
        return 0;
    }

    private static int compareKnownIntAsc(int a, int b) {
        if (a > 0 && b > 0) return Integer.compare(a, b);
        if ((a > 0) != (b > 0)) return a > 0 ? -1 : 1;
        return 0;
    }

    private static int compareKnownDoubleDesc(double a, double b) {
        if (a >= 0 && b >= 0) return Double.compare(b, a);
        if ((a >= 0) != (b >= 0)) return a >= 0 ? -1 : 1;
        return 0;
    }

    /** Années présentes, décroissantes. */
    public static List<Integer> years(List<Channel> source) {
        TreeSet<Integer> values = new TreeSet<>((a, b) -> Integer.compare(b, a));
        if (source != null) {
            for (Channel c : source) {
                if (c.releaseYear >= 1900 && c.releaseYear <= 2099) {
                    int end = Math.max(c.releaseYear, c.yearEnd);
                    // Plage d'une série regroupée : années proposées,
                    // bornées pour ne pas inonder le sélecteur.
                    for (int y = c.releaseYear;
                            y <= Math.min(end, c.releaseYear + 60)
                                    && y <= 2099; y++) {
                        values.add(y);
                    }
                }
            }
        }
        return new ArrayList<>(values);
    }

    public static boolean hasUnknownYear(List<Channel> source) {
        if (source == null) return false;
        for (Channel c : source) if (c.releaseYear <= 0) return true;
        return false;
    }

    /**
     * Année depuis un champ fournisseur ou un titre. Une année entre
     * parenthèses dans le titre est préférée ; sinon la dernière année
     * autonome plausible est retenue.
     */
    public static int extractYear(String... values) {
        if (values == null) return 0;
        for (String value : values) {
            int year = extractYearFromOne(value);
            if (year > 0) return year;
        }
        return 0;
    }

    private static int extractYearFromOne(String value) {
        if (value == null) return 0;
        String text = value.trim();
        if (text.isEmpty()) return 0;
        // Chemin rapide 1.6.12 : pas de regex recompilée par item
        // (String.matches) sur des dizaines de milliers d'entrées.
        if (text.length() == 4 && isYearPrefix(text)) {
            return Integer.parseInt(text);
        }

        int found = 0;
        Matcher paren = PAREN_YEAR.matcher(text);
        while (paren.find()) {
            found = Integer.parseInt(
                    text.substring(paren.start() + 1, paren.end() - 1));
        }
        if (found > 0) return found;

        Matcher matcher = STANDALONE_YEAR.matcher(text);
        while (matcher.find()) {
            int year = Integer.parseInt(matcher.group());
            // Évite de prendre une résolution/qualité collée au titre
            // quand elle est explicitement suivie de p/i (ex. 2024p n'est
            // pas une année plausible de sortie dans ce contexte).
            int after = matcher.end();
            if (after < text.length()) {
                char next = Character.toLowerCase(text.charAt(after));
                if (next == 'p' || next == 'i') continue;
            }
            found = year;
        }
        return found;
    }

    /**
     * Date fournisseur en millisecondes : epoch secondes/millisecondes,
     * ISO « 2026-12-19 10:30:00 », ou date européenne. 0 si inconnue.
     * Les dates sans fuseau sont interprétées en UTC pour le seul tri.
     */
    public static long parseDateMs(String value) {
        if (value == null) return 0;
        String text = value.trim();
        if (text.isEmpty() || "0".equals(text) || "null".equalsIgnoreCase(text)) {
            return 0;
        }
        // Chemin rapide 1.6.12 : epoch = cas dominant Xtream,
        // reconnu sans regex (matches recompilait à chaque item).
        if (text.length() >= 9 && text.length() <= 13
                && allDigits(text)) {
            try {
                long n = Long.parseLong(text);
                long ms = n > 10_000_000_000L ? n : n * 1000L;
                return plausibleDateMs(ms) ? ms : 0;
            } catch (Exception ignored) {
                return 0;
            }
        }
        int dot = text.indexOf('.');
        if (dot > 0 && dot < text.length() - 1
                && allDigits(text.substring(0, dot))
                && allDigits(text.substring(dot + 1))) {
            try {
                double seconds = Double.parseDouble(text);
                long ms = Math.round(seconds * 1000.0);
                return plausibleDateMs(ms) ? ms : 0;
            } catch (Exception ignored) {
                return 0;
            }
        }

        Matcher ymd = DATE_YMD.matcher(text);
        if (ymd.find()) {
            long ms = utcMs(Integer.parseInt(ymd.group(1)),
                    Integer.parseInt(ymd.group(2)),
                    Integer.parseInt(ymd.group(3)), timePart(text, ymd.end()));
            return plausibleDateMs(ms) ? ms : 0;
        }
        Matcher dmy = DATE_DMY.matcher(text);
        if (dmy.find()) {
            long ms = utcMs(Integer.parseInt(dmy.group(3)),
                    Integer.parseInt(dmy.group(2)),
                    Integer.parseInt(dmy.group(1)), timePart(text, dmy.end()));
            return plausibleDateMs(ms) ? ms : 0;
        }
        return 0;
    }

    private static int[] timePart(String text, int from) {
        int[] hms = {0, 0, 0};
        if (from >= text.length()) return hms;
        Matcher m = Pattern.compile("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")
                .matcher(text.substring(from));
        if (m.find()) {
            hms[0] = Math.min(23, Integer.parseInt(m.group(1)));
            hms[1] = Math.min(59, Integer.parseInt(m.group(2)));
            hms[2] = m.group(3) == null ? 0
                    : Math.min(59, Integer.parseInt(m.group(3)));
        }
        return hms;
    }

    private static long utcMs(int year, int month, int day, int[] hms) {
        if (year < 1900 || year > 2099 || month < 1 || month > 12
                || day < 1 || day > 31) return 0;
        java.util.Calendar cal = java.util.Calendar.getInstance(
                java.util.TimeZone.getTimeZone("UTC"), Locale.ROOT);
        cal.setLenient(false);
        cal.clear();
        cal.set(year, month - 1, day, hms[0], hms[1], hms[2]);
        try {
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    private static boolean plausibleDateMs(long ms) {
        // 1990 à 2100 : écarte les valeurs parasites des panneaux.
        return ms >= 631152000000L && ms <= 4102444800000L;
    }

    /**
     * Note normalisée sur 10. {@code rating5} est prioritaire quand le
     * fournisseur le donne ; sinon une note <= 5 est lue comme /5 et
     * une note > 5 comme /10. -1 si inconnue.
     */
    private static boolean allDigits(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return !text.isEmpty();
    }

    /** « 19xx » ou « 20xx » sur 4 caractères. */
    private static boolean isYearPrefix(String text) {
        return text.length() >= 4
                && ((text.charAt(0) == '1' && text.charAt(1) == '9')
                        || (text.charAt(0) == '2'
                                && text.charAt(1) == '0'))
                && Character.isDigit(text.charAt(2))
                && Character.isDigit(text.charAt(3));
    }

    public static double parseRating(String rating, String rating5) {
        double five = parseDouble(rating5);
        if (five >= 0 && five <= 5) return five * 2.0;
        double value = parseDouble(rating);
        if (value < 0) return -1;
        if (value <= 5) return value * 2.0;
        if (value <= 10) return value;
        if (value <= 100) return value / 10.0;
        return -1;
    }

    private static double parseDouble(String value) {
        if (value == null) return -1;
        try {
            return Double.parseDouble(value.trim().replace(',', '.'));
        } catch (Exception e) {
            return -1;
        }
    }
}
