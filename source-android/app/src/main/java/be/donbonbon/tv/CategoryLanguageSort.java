package be.donbonbon.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tri des catégories Films/Séries par langue (1.6.24) :
 * « Toutes les catégories » reste en tête (géré par
 * l'appelant), puis les catégories françaises « Tous »
 * (ex. « [FR] Tous »), les autres catégories françaises,
 * puis l'italien regroupé, l'arabe regroupé, et les autres
 * catégories (sans langue détectée, puis autres langues
 * regroupées par langue, jamais mélangées).
 * Ordre demandé 1.6.31 : FR > IT > AR > autres.
 * Dans chaque groupe : ordre alphabétique stable
 * (insensible aux accents/casse).
 *
 * Détection robuste des préfixes fournisseur :
 * [FR], |FR|, (FR), FR|, FR -, FR:, FR/, FR_, FR (mot),
 * Français/French/VF/VOSTFR, Italien/Italiano/IT,
 * Arabe/Arabic/AR, suffixes « Action [FR] », etc.
 * Un code de 2-3 lettres n'est retenu que délimité
 * (crochets, séparateur, espace, fin) : « Frissons »,
 * « Arts » ou « Italie » ne sont pas confondus avec FR/AR.
 */
public final class CategoryLanguageSort {

    public static final int TIER_FRENCH_ALL = 0;
    public static final int TIER_FRENCH = 1;
    public static final int TIER_ITALIAN = 2;
    public static final int TIER_ARABIC = 3;
    /** Sans langue détectée : dans « autres » (1.6.31,
     *  ordre FR > IT > AR > autres), avant les langues
     *  explicitement autres. */
    public static final int TIER_UNKNOWN = 4;
    public static final int TIER_OTHER = 5;

    /** Code/nom normalisé -> langue canonique (libellé FR). */
    private static final Map<String, String> LANGUAGES =
            new HashMap<>();
    static {
        put("francais", "fr", "fra", "fre", "french", "vf",
                "vostfr", "version francaise", "france");
        put("italien", "it", "ita", "italien", "italiano",
                "italian", "italia", "italie");
        put("arabe", "ar", "ara", "arabe", "arab", "arabic",
                "maghreb");
        put("anglais", "en", "eng", "english", "anglais");
        put("espagnol", "es", "esp", "espanol", "spanish",
                "espagnol", "castellano");
        put("allemand", "de", "deu", "ger", "german",
                "allemand", "deutsch");
        put("neerlandais", "nl", "nld", "dut", "dutch",
                "neerlandais", "nederlands");
        put("portugais", "pt", "por", "portuguese",
                "portugais", "portugues");
        put("turc", "tr", "tur", "turkish", "turc", "turkce");
        put("russe", "ru", "rus", "russian", "russe");
        put("polonais", "pl", "pol", "polish", "polonais",
                "polski");
        put("roumain", "ro", "ron", "rum", "romanian",
                "roumain", "romana");
        put("bulgare", "bg", "bul", "bulgarian", "bulgare");
        put("grec", "el", "gr", "ell", "gre", "greek", "grec");
        put("hindi", "hi", "hin", "hindi");
        put("ourdou", "ur", "urd", "urdu", "ourdou");
        put("persan", "fa", "per", "fas", "persian", "farsi",
                "persan");
        put("hebreu", "he", "heb", "hebrew", "hebreu");
        put("chinois", "zh", "chi", "zho", "chinese", "chinois");
        put("japonais", "ja", "jpn", "japanese", "japonais");
        put("coreen", "ko", "kor", "korean", "coreen");
        put("suedois", "sv", "swe", "swedish", "suedois");
        put("danois", "da", "dan", "danish", "danois");
        put("norvegien", "no", "nor", "norwegian", "norvegien");
        put("finnois", "fi", "fin", "finnish", "finnois");
        put("tcheque", "cs", "ces", "cze", "czech", "tcheque");
        put("slovaque", "sk", "slk", "slo", "slovak",
                "slovaque");
        put("hongrois", "hu", "hun", "hungarian", "hongrois");
        put("croate", "hr", "hrv", "croatian", "croate");
        put("serbe", "sr", "srp", "serbian", "serbe");
        put("bosnien", "bs", "bos", "bosnian", "bosnien");
        put("albanais", "sq", "alb", "sqi", "albanian",
                "albanais");
        put("ukrainien", "uk", "ukr", "ukrainian", "ukrainien");
        put("multi", "multi", "multilangue", "multi langues",
                "multilingual");
    }

    /** Code délimité, compilé une fois (avant : Pattern.compile
     *  à CHAQUE comparaison du tri des catégories, 1.6.25). */
    private static final java.util.regex.Pattern DELIMITED =
            java.util.regex.Pattern.compile(
                    "[\\[\\(\\|\\{]\\s*([a-z]{2,12})\\s*[\\]\\)\\|\\}]");

    /**
     * Clé de tri pré-calculée par catégorie (groupe, langue,
     * clé alphabétique), mise en cache : le tri ne recalcule
     * plus normalize/regex/langue à chaque comparaison.
     * Cache borné (les catégories se comptent en centaines).
     */
    private static final class Key {
        final int tier;
        final String language;
        final String sortKey;
        Key(String category) {
            this.language = languageOf(category);
            this.tier = "francais".equals(language)
                    ? (isFrenchAll(category)
                            ? TIER_FRENCH_ALL : TIER_FRENCH)
                    : language.isEmpty() ? TIER_UNKNOWN
                    : "italien".equals(language) ? TIER_ITALIAN
                    : "arabe".equals(language) ? TIER_ARABIC
                    : TIER_OTHER;
            this.sortKey = sortKey(category);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<
            String, Key> KEY_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Key keyOf(String category) {
        String name = category == null ? "" : category;
        Key key = KEY_CACHE.get(name);
        if (key == null) {
            if (KEY_CACHE.size() > 4096) KEY_CACHE.clear();
            key = new Key(name);
            KEY_CACHE.putIfAbsent(name, key);
            key = KEY_CACHE.get(name);
        }
        return key;
    }

    private static void put(String language, String... keys) {
        LANGUAGES.put(language, language);
        for (String key : keys) LANGUAGES.put(key, language);
    }

    /**
     * Clé alphabétique dans le groupe : libellé sans le
     * préfixe de langue ([FR], |IT|, Français…), pour trier
     * « |FR| Action » avant « FR| Drame ».
     */
    public static String sortKey(String category) {
        String n = normalize(category);
        List<String> words = words(n);
        if (!words.isEmpty()
                && LANGUAGES.containsKey(words.get(0))) {
            words.remove(0);
        }
        return String.join(" ", words);
    }

    private CategoryLanguageSort() {}

    /** Minuscules sans accents, espaces normalisés. */
    public static String normalize(String s) {
        if (s == null) return "";
        // Sans regex (replaceAll recompilait par appel).
        String decomposed = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char ch = decomposed.charAt(i);
            int type = Character.getType(ch);
            if (type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                continue;
            }
            out.append(Character.toLowerCase(ch));
        }
        return out.toString().trim();
    }

    /**
     * Langue canonique détectée (« francais », « italien »,
     * « arabe », « anglais »…), ou "" si aucune. Cherche
     * d'abord un code entre crochets/parenthèses/barres
     * n'importe où, puis le premier mot, puis le dernier mot.
     */
    public static String languageOf(String category) {
        if (category == null) return "";
        // Écriture arabe dans le libellé = catégorie arabe.
        for (int i = 0; i < category.length(); i++) {
            char c = category.charAt(i);
            if (c >= '\u0600' && c <= '\u06FF') return "arabe";
        }
        String n = normalize(category);
        // Codes délimités : [fr], (it), |ar|, {en}…
        java.util.regex.Matcher m = DELIMITED.matcher(n);
        while (m.find()) {
            String lang = LANGUAGES.get(m.group(1));
            if (lang != null) return lang;
        }
        List<String> words = words(n);
        if (words.isEmpty()) return "";
        // Expression en tête : « version francaise », « multi
        // langues ».
        if (words.size() >= 2) {
            String two = words.get(0) + " " + words.get(1);
            String lang = LANGUAGES.get(two);
            if (lang != null) return lang;
        }
        String first = LANGUAGES.get(words.get(0));
        if (first != null) return first;
        // Suffixe : « action francais », « films it ».
        if (words.size() >= 2) {
            String last = LANGUAGES.get(words.get(words.size() - 1));
            if (last != null) return last;
        }
        return "";
    }

    /** Mots alphanumériques du libellé normalisé. */
    private static List<String> words(String normalized) {
        List<String> out = new ArrayList<>();
        for (String w : normalized.split("[^a-z0-9]+")) {
            if (!w.isEmpty()) out.add(w);
        }
        return out;
    }

    /** Catégorie française « Tous » (tous les films/séries). */
    public static boolean isFrenchAll(String category) {
        if (!"francais".equals(languageOf(category))) return false;
        for (String w : words(normalize(category))) {
            if (w.equals("tous") || w.equals("tout")
                    || w.equals("toutes") || w.equals("all")) {
                return true;
            }
        }
        return false;
    }

    public static int tierOf(String category) {
        String lang = languageOf(category);
        if ("francais".equals(lang)) {
            return isFrenchAll(category)
                    ? TIER_FRENCH_ALL : TIER_FRENCH;
        }
        if (lang.isEmpty()) return TIER_UNKNOWN;
        if ("italien".equals(lang)) return TIER_ITALIAN;
        if ("arabe".equals(lang)) return TIER_ARABIC;
        return TIER_OTHER;
    }

    /**
     * Comparateur catégories : groupe de langue, puis langue
     * (autres langues regroupées), puis alphabétique stable.
     */
    public static Comparator<String> comparator() {
        // Clés en cache : chaque comparaison ne fait plus que
        // comparer des chaînes déjà calculées.
        return (a, b) -> {
            Key ka = keyOf(a);
            Key kb = keyOf(b);
            int tier = Integer.compare(ka.tier, kb.tier);
            if (tier != 0) return tier;
            int lang = ka.language.compareTo(kb.language);
            if (lang != 0) return lang;
            int alpha = ka.sortKey.compareTo(kb.sortKey);
            if (alpha != 0) return alpha;
            return String.valueOf(a).compareTo(String.valueOf(b));
        };
    }

    /**
     * Copie triée, entrée inchangée. Décoration explicite :
     * la clé de chaque catégorie est calculée (ou relue du
     * cache) une seule fois avant le tri, jamais par
     * comparaison.
     */
    public static List<String> sorted(List<String> categories) {
        if (categories == null || categories.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>(categories);
        java.util.Map<String, Key> keys = new HashMap<>();
        for (String category : out) {
            keys.put(category, keyOf(category));
        }
        out.sort((a, b) -> {
            Key ka = keys.get(a);
            Key kb = keys.get(b);
            int tier = Integer.compare(ka.tier, kb.tier);
            if (tier != 0) return tier;
            int lang = ka.language.compareTo(kb.language);
            if (lang != 0) return lang;
            int alpha = ka.sortKey.compareTo(kb.sortKey);
            if (alpha != 0) return alpha;
            return String.valueOf(a).compareTo(String.valueOf(b));
        });
        return out;
    }
}
