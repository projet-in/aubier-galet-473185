package be.donbonbon.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Fiche film/série (1.6.24) : métadonnées fournies par la
 * source (Xtream get_vod_info / get_series_info, champs
 * cast/director/genre parfois présents dès le catalogue,
 * attributs M3U quand ils existent). Rien n'est inventé :
 * champ absent = vide, l'interface affiche « indisponible ».
 * Logique pure, testable hors Android.
 */
public final class TitleInfo {

    public final List<String> cast = new ArrayList<>();
    /** Séparateurs cast, motif compilé une fois (1.6.25 :
     *  String.split recompilait à chaque titre balayé). */
    private static final java.util.regex.Pattern CAST_SPLIT =
            java.util.regex.Pattern.compile("[,;/|•\n\r]+");

    /** Plafond résultats recherche acteur (dialogue borné). */
    public static final int ACTOR_MAX_RESULTS = 200;

    public String director = "";
    public String plot = "";
    public String genre = "";
    public String country = "";
    public String releaseDate = "";
    public double rating = -1;
    public int durationSeconds = 0;

    public boolean hasCast() {
        return !cast.isEmpty();
    }

    public boolean isEmpty() {
        return cast.isEmpty() && director.isEmpty()
                && plot.isEmpty() && genre.isEmpty()
                && rating < 0 && durationSeconds <= 0;
    }

    /** Infos déjà présentes sur l'élément du catalogue. */
    public static TitleInfo fromChannel(Channel c) {
        TitleInfo info = new TitleInfo();
        if (c == null) return info;
        info.cast.addAll(parseCast(c.cast));
        info.director = clean(c.director);
        info.genre = clean(c.genre);
        info.rating = c.rating;
        info.durationSeconds = c.durationSeconds;
        if (c.releaseYear > 0) {
            info.releaseDate = String.valueOf(c.releaseYear);
        }
        return info;
    }

    /**
     * Depuis les champs bruts d'une réponse fournisseur
     * (clés normalisées en minuscules par l'appelant) :
     * cast/actors, director, plot/description, genre,
     * rating/rating_5based, duration/duration_secs,
     * releasedate/release_date, country.
     */
    public static TitleInfo fromMap(Map<String, String> fields) {
        TitleInfo info = new TitleInfo();
        if (fields == null) return info;
        info.cast.addAll(parseCast(first(fields,
                "cast", "actors", "actor")));
        info.director = clean(first(fields, "director",
                "directors", "realisateur"));
        info.plot = clean(first(fields, "plot", "description",
                "synopsis", "overview"));
        if (info.plot.length() > 4000) {
            info.plot = info.plot.substring(0, 4000);
        }
        info.genre = clean(first(fields, "genre", "genres"));
        info.country = clean(first(fields, "country"));
        info.releaseDate = clean(first(fields, "releasedate",
                "release_date", "releaseDate", "year"));
        info.rating = CatalogFilter.parseRating(
                fields.get("rating"), fields.get("rating_5based"));
        info.durationSeconds = SeriesSeasons.parseDurationSeconds(
                first(fields, "duration_secs", "duration"));
        return info;
    }

    private static String first(Map<String, String> fields,
                                String... keys) {
        for (String key : keys) {
            String v = fields.get(key);
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return "";
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * Découpe un champ acteurs fournisseur : séparateurs
     * virgule/point-virgule/slash/barre/puce/retour ligne,
     * rôle entre parenthèses retiré, doublons (casse/accents)
     * supprimés, plafond 30 noms.
     */
    public static List<String> parseCast(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (String part : CAST_SPLIT.split(raw)) {
            String name = part.trim();
            int paren = name.indexOf('(');
            if (paren > 0) name = name.substring(0, paren).trim();
            int dash = 0;
            while (dash < name.length()
                    && "-–—*".indexOf(name.charAt(dash)) >= 0) {
                dash++;
            }
            if (dash > 0) name = name.substring(dash).trim();
            if (name.isEmpty() || name.length() > 120) continue;
            if (seen.add(normalizeName(name))) {
                out.add(name);
                if (out.size() >= 30) break;
            }
        }
        return out;
    }

    /** Nom normalisé pour comparaison : minuscules, sans
     *  accents, espaces/punctuations réduits. */
    public static String normalizeName(String name) {
        if (name == null) return "";
        // Sans regex : ce chemin est appelé par titre lors
        // d'une recherche acteur sur gros catalogue.
        String decomposed = Normalizer.normalize(
                name, Normalizer.Form.NFD);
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
            if ((ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')) {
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
     * La personne figure-t-elle dans ce casting (ou comme
     * réalisateur) ? Égalité du nom complet normalisé, ou
     * tous les mots du nom cherché présents dans un nom du
     * casting (ordre indifférent, ex. « Cruise, Tom »).
     * Pas de correspondance partielle sur un seul mot d'un
     * nom composé d'un autre acteur.
     */
    public static boolean personMatches(String castRaw,
                                        String director,
                                        String person) {
        return personMatchesNormalized(castRaw, director,
                normalizeName(person));
    }

    /** Variante nom cherché déjà normalisé (une fois par
     *  recherche, pas une fois par titre — 1.6.25). */
    static boolean personMatchesNormalized(String castRaw,
                                           String director,
                                           String wanted) {
        if (wanted == null || wanted.isEmpty()) return false;
        boolean hasCast = castRaw != null
                && !castRaw.trim().isEmpty();
        boolean hasDirector = director != null
                && !director.trim().isEmpty();
        if (!hasCast && !hasDirector) return false;
        // Rejet rapide sûr : un mot du nom absent (même en
        // sous-chaîne) du texte normalisé = pas de match.
        // Évite parseCast/normalisations nom par nom sur la
        // quasi-totalité d'un gros catalogue.
        String rawNormalized = normalizeName(
                (hasCast ? castRaw : "")
                        + " " + (hasDirector ? director : ""));
        for (String token : wanted.split(" ")) {
            if (!rawNormalized.contains(token)) return false;
        }
        List<String> names = hasCast
                ? parseCast(castRaw) : new ArrayList<>();
        if (hasDirector) names.addAll(parseCast(director));
        for (String name : names) {
            String candidate = normalizeName(name);
            if (candidate.equals(wanted)) return true;
            if (!wanted.contains(" ")) continue;
            Set<String> candidateWords = new LinkedHashSet<>();
            for (String w : candidate.split(" ")) {
                candidateWords.add(w);
            }
            boolean all = true;
            for (String w : wanted.split(" ")) {
                if (!candidateWords.contains(w)) {
                    all = false;
                    break;
                }
            }
            if (all) return true;
        }
        return false;
    }

    /** Résultat borné d'une recherche acteur. */
    public static final class PersonSearchResult {
        public final List<Channel> results = new ArrayList<>();
        public int scanned = 0;
        /** Balayage terminé (ni annulé, ni délai, ni plafond). */
        public boolean complete = false;
        public boolean timedOut = false;
        public boolean capped = false;
    }

    /**
     * Titres du catalogue (films + séries fournis) où la
     * personne figure dans les métadonnées disponibles.
     * castOf/directorOf donnent le casting effectif de chaque
     * titre (champ catalogue ou fiche déjà en cache — jamais
     * d'appel réseau par titre). Dédoublonné par clé, ordre
     * d'entrée conservé.
     */
    public static List<Channel> searchPerson(
            String person, List<Channel> candidates,
            Function<Channel, String> castOf,
            Function<Channel, String> directorOf) {
        return searchPersonBounded(person, candidates, castOf,
                directorOf, null, 0, Integer.MAX_VALUE, null)
                .results;
    }

    /**
     * Recherche acteur bornée et annulable (1.6.25, ANR clic
     * acteur) : à appeler HORS fil principal. Arrêt dès
     * annulation, date limite ou plafond de résultats ;
     * {@code progress} reçoit des instantanés partiels
     * (copies) au fil de l'eau pour un affichage progressif.
     * Les titres sans métadonnées acteurs sont sautés sans
     * calcul de clé ni parsing.
     */
    public static PersonSearchResult searchPersonBounded(
            String person, List<Channel> candidates,
            Function<Channel, String> castOf,
            Function<Channel, String> directorOf,
            java.util.function.BooleanSupplier cancelled,
            long deadlineMs, int maxResults,
            java.util.function.Consumer<List<Channel>> progress) {
        PersonSearchResult result = new PersonSearchResult();
        String wanted = normalizeName(person);
        if (wanted.isEmpty() || candidates == null) {
            result.complete = true;
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        int sinceProgress = 0;
        long lastProgressMs = System.currentTimeMillis();
        for (Channel c : candidates) {
            result.scanned++;
            if ((result.scanned & 511) == 0) {
                if (cancelled != null && cancelled.getAsBoolean()) {
                    return result;
                }
                if (deadlineMs > 0
                        && System.currentTimeMillis() > deadlineMs) {
                    result.timedOut = true;
                    return result;
                }
                long now = System.currentTimeMillis();
                if (progress != null && sinceProgress > 0
                        && now - lastProgressMs >= 250) {
                    progress.accept(new ArrayList<>(result.results));
                    sinceProgress = 0;
                    lastProgressMs = now;
                }
            }
            if (c == null) continue;
            String cast = castOf == null ? c.cast : castOf.apply(c);
            String director = directorOf == null
                    ? c.director : directorOf.apply(c);
            if (!personMatchesNormalized(cast, director, wanted)) {
                continue;
            }
            if (!seen.add(c.key())) continue;
            result.results.add(c);
            sinceProgress++;
            if (result.results.size() >= maxResults) {
                result.capped = true;
                if (progress != null) {
                    progress.accept(new ArrayList<>(result.results));
                }
                return result;
            }
            if (progress != null && sinceProgress >= 20) {
                progress.accept(new ArrayList<>(result.results));
                sinceProgress = 0;
                lastProgressMs = System.currentTimeMillis();
            }
        }
        result.complete = true;
        if (progress != null && sinceProgress > 0) {
            progress.accept(new ArrayList<>(result.results));
        }
        return result;
    }

    /** Longueur au-delà de laquelle le résumé est replié
     *  (bouton « Lire tout le résumé ») pour ne pas repousser
     *  acteurs/infos hors d'atteinte (1.6.26). */
    public static final int PLOT_PREVIEW_CHARS = 420;

    public static boolean plotNeedsToggle(String plot) {
        return plot != null && plot.trim().length()
                > PLOT_PREVIEW_CHARS;
    }

    /**
     * Année affichable depuis une date fournisseur quelconque
     * (1.6.26, bug « 20 A ») : « 2024-04-20 », « 20/04/2024 »,
     * « 20 April 2024 », « April 20, 2024 », « 2024 » donnent
     * « 2024 ». Jamais les 4 premiers caractères bruts.
     * Aucune année plausible (1800-2099, 4 chiffres isolés) :
     * repli sur fallbackYear s'il est plausible, sinon ""
     * (année omise proprement, jamais tronquée/inventée).
     */
    public static String yearLabel(String releaseDate,
                                   int fallbackYear) {
        if (releaseDate != null) {
            String s = releaseDate.trim();
            int i = 0;
            while (i < s.length()) {
                if (!Character.isDigit(s.charAt(i))) {
                    i++;
                    continue;
                }
                int j = i;
                while (j < s.length()
                        && Character.isDigit(s.charAt(j))) j++;
                if (j - i == 4) {
                    int y = Integer.parseInt(s.substring(i, j));
                    if (y >= 1800 && y <= 2099) {
                        return String.valueOf(y);
                    }
                }
                i = j;
            }
        }
        return fallbackYear >= 1800 && fallbackYear <= 2099
                ? String.valueOf(fallbackYear) : "";
    }

    /** Durée lisible « 1 h 47 » / « 52 min », ou "". */
    public static String durationLabel(int seconds) {
        if (seconds <= 0) return "";
        int minutes = Math.max(1, Math.round(seconds / 60f));
        if (minutes < 60) return minutes + " min";
        return (minutes / 60) + " h "
                + String.format(Locale.ROOT, "%02d", minutes % 60);
    }
}
