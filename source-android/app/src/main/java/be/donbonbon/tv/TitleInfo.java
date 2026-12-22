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
        for (String part : raw.split("[,;/|•\n\r]+")) {
            String name = part.trim();
            int paren = name.indexOf('(');
            if (paren > 0) name = name.substring(0, paren).trim();
            name = name.replaceAll("^[-–—*]+\\s*", "").trim();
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
        String n = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return n.replaceAll("[^a-z0-9]+", " ").trim()
                .replaceAll(" +", " ");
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
        String wanted = normalizeName(person);
        if (wanted.isEmpty()) return false;
        List<String> names = parseCast(castRaw);
        if (director != null && !director.trim().isEmpty()) {
            names.addAll(parseCast(director));
        }
        for (String name : names) {
            String candidate = normalizeName(name);
            if (candidate.equals(wanted)) return true;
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
            if (all && wanted.contains(" ")) return true;
        }
        return false;
    }

    /**
     * Titres du catalogue (films + séries fournis) où la
     * personne figure dans les métadonnées disponibles.
     * castOf/directorOf donnent le casting effectif de chaque
     * titre (champ catalogue ou fiche déjà en cache).
     * Dédoublonné par clé, ordre d'entrée conservé.
     */
    public static List<Channel> searchPerson(
            String person, List<Channel> candidates,
            Function<Channel, String> castOf,
            Function<Channel, String> directorOf) {
        List<Channel> out = new ArrayList<>();
        if (person == null || candidates == null) return out;
        Set<String> seen = new LinkedHashSet<>();
        for (Channel c : candidates) {
            if (c == null || !seen.add(c.key())) continue;
            String cast = castOf == null ? c.cast : castOf.apply(c);
            String director = directorOf == null
                    ? c.director : directorOf.apply(c);
            if (personMatches(cast, director, person)) {
                out.add(c);
            }
        }
        return out;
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
