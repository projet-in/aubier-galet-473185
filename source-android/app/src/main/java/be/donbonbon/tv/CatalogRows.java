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
 * récents du même type. Sortie : rangées bornées — « Récemment
 * ajoutés », « Favoris », « Récents », puis une rangée par
 * catégorie triée par langue (CategoryLanguageSort). En recherche ou catégorie
 * sélectionnée, une seule rangée de résultats.
 */
public final class CatalogRows {

    static final int MAX_SPECIAL = 20;
    static final int MAX_CATEGORY = 30;
    static final int MAX_SINGLE = 60;

    public static final class Row {
        public final String title;
        public final List<Channel> items;

        Row(String title, List<Channel> items) {
            this.title = title;
            this.items = items;
        }
    }

    private CatalogRows() {}

    public static List<Row> build(List<Channel> displayed,
                                  List<Channel> favorites,
                                  List<Channel> recents,
                                  String singleRowTitle) {
        return build(displayed, favorites, recents, singleRowTitle,
                MAX_SPECIAL, MAX_CATEGORY, MAX_SINGLE);
    }

    /** Variante plafonds réduits (mode léger boîtier faible,
     *  voir PosterPolicy) : mêmes rangées, moins de cartes. */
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
        // Récemment ajoutés : seulement si la source donne des dates
        // et si la rangée apporte quelque chose (au moins 2 titres).
        List<Channel> dated = new ArrayList<>();
        for (Channel c : displayed) {
            if (c.addedAtMs > 0) dated.add(c);
        }
        if (dated.size() >= 2) {
            dated.sort(Comparator.comparingLong(
                    (Channel c) -> c.addedAtMs).reversed());
            rows.add(new Row("Récemment ajoutés",
                    capped(dated, maxSpecial)));
        }
        addIntersection(rows, "Favoris", favorites, displayed, maxSpecial);
        addIntersection(rows, "Récents", recents, displayed, maxSpecial);
        // Rangées par catégorie (tri par langue ci-dessous).
        Map<String, List<Channel>> byCategory = new LinkedHashMap<>();
        for (Channel c : displayed) {
            String group = c.group == null ? "" : c.group.trim();
            if (group.isEmpty()) group = "Autres";
            List<Channel> bucket = byCategory.get(group);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byCategory.put(group, bucket);
            }
            if (bucket.size() < maxCategory) bucket.add(c);
        }
        // Rangées catégories triées par langue comme le
        // sélecteur (1.6.24) : français d'abord, italien,
        // arabe, autres langues regroupées, alphabétique
        // dans chaque groupe. Contenu des rangées inchangé.
        List<Map.Entry<String, List<Channel>>> categories =
                new ArrayList<>(byCategory.entrySet());
        categories.sort((a, b) -> CategoryLanguageSort
                .comparator().compare(a.getKey(), b.getKey()));
        for (Map.Entry<String, List<Channel>> e : categories) {
            rows.add(new Row(e.getKey(), e.getValue()));
        }
        return rows;
    }

    /** Favoris/récents restreints aux éléments affichés (même clé),
     *  dans leur ordre d'origine, sans doublon. */
    private static void addIntersection(List<Row> rows, String title,
                                        List<Channel> candidates,
                                        List<Channel> displayed,
                                        int maxSpecial) {
        if (candidates == null || candidates.isEmpty()) return;
        Set<String> displayedKeys = new HashSet<>();
        for (Channel c : displayed) displayedKeys.add(c.key());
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
