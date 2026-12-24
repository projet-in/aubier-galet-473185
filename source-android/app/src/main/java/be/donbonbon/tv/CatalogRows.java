package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rangées d'affiches Films/Séries façon Netflix (refonte 1.6.5 /
 * 1.7.2) : logique pure, testable hors Android.
 *
 * Entrée : la liste déjà filtrée/triée à afficher (recherche, tri,
 * année, catégorie appliqués par l'appelant), plus les favoris et
 * récents du même type. Sortie (1.6.31) : « Ajoutés récemment »,
 * puis une rangée par catégorie, toutes, triées par langue
 * FR > IT > AR > autres (CategoryLanguageSort), puis
 * « Favoris » et « Récents ». La rangée fourre-tout du
 * fournisseur (« Autre(s) », « [FR] Tous », sans catégorie…)
 * qui répète tout le catalogue est supprimée dès qu'il
 * existe de vraies catégories : ses titres restent dans
 * leurs catégories, la recherche et « Ajoutés récemment ».
 * En recherche ou catégorie sélectionnée, une seule rangée
 * de résultats.
 */
public final class CatalogRows {

    static final int MAX_SPECIAL = 20;
    /** 1.6.27 : aucun plafond d'accès catégorie/recherche —
     *  tout le catalogue filtré est dans les rangées (références
     *  seulement), les vues cartes sont fenêtrées/recyclées
     *  par l'UI (PosterPolicy). Seules les rangées spéciales
     *  (Ajoutés récemment/Favoris/Récents, doublons)
     *  restent bornées. */
    static final int MAX_CATEGORY = Integer.MAX_VALUE;
    static final int MAX_SINGLE = Integer.MAX_VALUE;

    public static final class Row {
        public final String title;
        public final List<Channel> items;

        Row(String title, List<Channel> items) {
            this.title = title;
            this.items = items;
        }
    }

    /** Jetons de langue/forme retirés par isCatchAllCategory,
     *  construits une fois (1.6.36, avant : par titre). */
    private static final java.util.Set<String> LANGUAGE_TOKENS =
            new HashSet<>(java.util.Arrays.asList(
                    "fr", "fra", "fre", "francais", "french",
                    "vf", "vostfr", "it", "ita", "italien",
                    "italiano", "italian", "ar", "ara",
                    "arabe", "arabic", "en", "eng", "english",
                    "anglais", "es", "espanol", "de", "deutsch",
                    "les", "le", "la", "des", "de", "du",
                    "the", "films", "film", "series", "serie",
                    "movies", "movie", "vod", "tv"));

    private CatalogRows() {}

    public static List<Row> build(List<Channel> displayed,
                                  List<Channel> favorites,
                                  List<Channel> recents,
                                  String singleRowTitle) {
        return build(displayed, favorites, recents, singleRowTitle,
                MAX_SPECIAL, MAX_CATEGORY, MAX_SINGLE);
    }

    /** Variante mode léger boîtier faible (voir PosterPolicy) :
     *  rangée spéciale réduite, accès catégorie/recherche
     *  intégral dans tous les cas (1.6.27). */
    public static List<Row> build(List<Channel> displayed,
                                  List<Channel> favorites,
                                  List<Channel> recents,
                                  String singleRowTitle,
                                  int maxSpecial, int maxCategory,
                                  int maxSingle) {
        List<Row> rows = new ArrayList<>();
        if (displayed == null || displayed.isEmpty()) return rows;
        if (singleRowTitle != null) {
            rows.add(new Row(singleRowTitle,
                    capped(displayed, maxSingle)));
            return rows;
        }
        // Ajoutés récemment : seulement si la source donne des dates
        // et si la rangée apporte quelque chose (au moins 2 titres).
        List<Channel> dated = new ArrayList<>();
        for (Channel c : displayed) {
            if (c.addedAtMs > 0) dated.add(c);
        }
        if (dated.size() >= 2) {
            dated.sort(Comparator.comparingLong(
                    (Channel c) -> c.addedAtMs).reversed());
            rows.add(new Row("Ajoutés récemment",
                    capped(dated, maxSpecial)));
        }
        // Rangées par catégorie (tri par langue ci-dessous).
        // 1.6.32 : catégorie absente/fourre-tout (catégories
        // séries non reçues, « Autre » partout ou pour une
        // partie des titres alors que Films a ses rangées) :
        // regrouper ces titres par premier genre fourni.
        Map<String, List<Channel>> byCategory = new LinkedHashMap<>();
        // 1.6.36 : verdict fourre-tout/genre mis en cache par
        // libellé distinct. Avant, isCatchAllCategory()
        // normalisait (NFD) et reconstruisait son ensemble de
        // jetons pour CHAQUE titre : ~200 ms pour 30 000
        // séries sur poste de bureau, plusieurs secondes sur
        // Formuler — cause principale du Films -> Séries lent.
        Map<String, Boolean> catchAllCache =
                new java.util.HashMap<>();
        Map<String, String> genreCache = new java.util.HashMap<>();
        for (Channel c : displayed) {
            String group = c.group == null ? "" : c.group.trim();
            // Par titre : catégorie fourre-tout/absente mais
            // genre fournisseur présent = rangée du genre,
            // même si d'autres titres ont leur catégorie
            // (séries 1.6.32, plus seulement Récents+Autre).
            Boolean catchAll = group.isEmpty() ? Boolean.TRUE
                    : catchAllCache.get(group);
            if (catchAll == null) {
                catchAll = isCatchAllCategory(group);
                catchAllCache.put(group, catchAll);
            }
            if (catchAll) {
                String rawGenre = c.genre == null ? "" : c.genre;
                String genre = genreCache.get(rawGenre);
                if (genre == null) {
                    genre = firstGenre(rawGenre);
                    genreCache.put(rawGenre, genre);
                }
                if (!genre.isEmpty()) group = genre;
            }
            if (group.isEmpty()) group = "Autres";
            List<Channel> bucket = byCategory.get(group);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byCategory.put(group, bucket);
            }
            if (bucket.size() < maxCategory) bucket.add(c);
        }
        // Fourre-tout fournisseur supprimé (1.6.31) dès qu'une
        // vraie catégorie existe : « Autre(s) », « [FR] Tous »
        // et équivalents répètent tout le catalogue en une
        // rangée géante. S'il ne reste que lui (catégories
        // absentes), il est conservé pour ne pas vider
        // l'écran : c'est alors le seul accès par rangées.
        boolean hasRealCategory = false;
        for (String category : byCategory.keySet()) {
            if (!isCatchAllCategory(category)) {
                hasRealCategory = true;
                break;
            }
        }
        // Rangées catégories triées par langue comme le
        // sélecteur : FR > IT > AR > autres (1.6.31),
        // alphabétique dans chaque groupe. Toutes les
        // catégories sont présentes (fenêtre UI 1.6.29).
        for (String category : CategoryLanguageSort.sorted(
                new ArrayList<>(byCategory.keySet()))) {
            if (hasRealCategory && isCatchAllCategory(category)) {
                continue;
            }
            rows.add(new Row(category, byCategory.get(category)));
        }
        // Favoris/Récents après les catégories (1.6.31 :
        // Ajoutés récemment, catégories, puis ces rangées).
        Set<String> displayedKeys = null;
        if ((favorites != null && !favorites.isEmpty())
                || (recents != null && !recents.isEmpty())) {
            displayedKeys = new HashSet<>();
            for (Channel c : displayed) displayedKeys.add(c.key());
        }
        addIntersection(rows, "Favoris", favorites,
                displayedKeys, maxSpecial);
        addIntersection(rows, "Récents", recents,
                displayedKeys, maxSpecial);
        return rows;
    }

    /**
     * Catégorie fourre-tout (1.6.31) : libellé qui ne désigne
     * aucun genre — « Autre », « Autres », « Divers »,
     * « Sans catégorie », « [FR] Tous », « IT| Tutti »,
     * « All », vide… La détection retire d'abord les jetons
     * de langue connus (« fr », « italien »…) puis compare
     * le reste ; « [FR] Autres films » et « FR| Tous les
     * films » sont donc aussi des fourre-tout, mais pas
     * « [FR] Action » ni « Autres mondes » (genre réel
     * supposé dès qu'un mot de genre suit).
     */
    public static boolean isCatchAllCategory(String category) {
        if (category == null) return true;
        String normalized = CategoryLanguageSort
                .normalize(category);
        java.util.List<String> words = new ArrayList<>();
        for (String w : normalized.split("[^a-z0-9]+")) {
            if (!w.isEmpty()) words.add(w);
        }
        if (words.isEmpty()) return true;
        // Jetons de langue / de forme retirés en tête et queue.
        java.util.Set<String> drop = LANGUAGE_TOKENS;
        while (!words.isEmpty() && drop.contains(words.get(0))) {
            words.remove(0);
        }
        while (!words.isEmpty()
                && drop.contains(words.get(words.size() - 1))) {
            words.remove(words.size() - 1);
        }
        if (words.isEmpty()) return true;
        String joined = String.join("", words);
        if (joined.equals("sanscategorie")
                || joined.equals("nonclasse")
                || joined.equals("sansgenre")) {
            return true;
        }
        if (words.size() != 1) return false;
        String w = words.get(0);
        return w.equals("autre") || w.equals("autres")
                || w.equals("other") || w.equals("others")
                || w.equals("divers") || w.equals("misc")
                || w.equals("miscellaneous")
                || w.equals("tous") || w.equals("tout")
                || w.equals("toutes") || w.equals("all")
                || w.equals("tutti") || w.equals("tutto")
                || w.equals("todos") || w.equals("todo")
                || w.equals("uncategorized")
                || w.equals("uncategorised")
                || w.equals("general") || w.equals("generale");
    }

    /** Premier genre d'une liste fournisseur (« Action,
     *  Drame » -> « Action »), borné, vide si inexploitable
     *  ou lui-même fourre-tout. */
    static String firstGenre(String genre) {
        if (genre == null) return "";
        String first = genre.split("[,;/|]")[0].trim();
        if (first.length() > 60) first = first.substring(0, 60).trim();
        return isCatchAllCategory(first) ? "" : first;
    }

    /** Favoris/récents restreints aux éléments affichés (même clé),
     *  dans leur ordre d'origine, sans doublon. */
    private static void addIntersection(List<Row> rows, String title,
                                        List<Channel> candidates,
                                        Set<String> displayedKeys,
                                        int maxSpecial) {
        if (candidates == null || candidates.isEmpty()
                || displayedKeys == null) return;
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Channel c : candidates) {
            if (displayedKeys.contains(c.key()) && seen.add(c.key())) {
                out.add(c);
                if (out.size() >= maxSpecial) break;
            }
        }
        if (!out.isEmpty()) rows.add(new Row(title, out));
    }

    private static List<Channel> capped(List<Channel> items, int max) {
        return items.size() <= max
                ? new ArrayList<>(items)
                : new ArrayList<>(items.subList(0, max));
    }
}
