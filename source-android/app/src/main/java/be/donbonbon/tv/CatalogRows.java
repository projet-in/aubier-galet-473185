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
    /** 1.6.27 : aucun plafond d'accès catégorie/recherche —
     *  tout le catalogue filtré est dans les rangées (références
     *  seulement), les vues cartes sont fenêtrées/recyclées
     *  par l'UI (PosterPolicy). Seules les rangées spéciales
     *  (Récemment/Favoris/Récents, doublons des catégories)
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
        // Clés affichées calculées une fois pour les deux
        // intersections (avant : un balayage par rangée).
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
        // Tri catégories une fois, clés en cache
        // (CategoryLanguageSort.sorted, 1.6.25).
        for (String category : CategoryLanguageSort.sorted(
                new ArrayList<>(byCategory.keySet()))) {
            rows.add(new Row(category, byCategory.get(category)));
        }
        return rows;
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
