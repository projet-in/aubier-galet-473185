package be.donbonbon.tv;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Position exacte Films/Séries (1.6.37 / 1.7.34), logique
 * pure testable hors Android.
 *
 * Retour fiche / favori / lecture : la reconstruction des
 * rangées (refreshList au retour du lecteur, favori depuis
 * la fiche qui reconstruit la rangée Favoris, onResume)
 * repartait en haut, première rangée, focus perdu — la
 * carte au focus avait été détruite et seul le scroll
 * vertical était parfois préservé, jamais le scroll
 * horizontal de la rangée ni l'index. Ce snapshot garde
 * tout ce qui définit la position : onglet, catégorie,
 * recherche, tri, année, filtre favoris, rangée (titre +
 * index), item (clé + index), scroll vertical et scroll
 * horizontal de chaque rangée visitée.
 *
 * Restauration seulement si les paramètres d'affichage
 * sont inchangés : un changement de recherche/catégorie/
 * tri/onglet repart volontairement en haut (l'appelant
 * efface alors le snapshot). Rangée/item retrouvés par
 * titre/clé d'abord (la rangée Favoris/Récents peut
 * apparaître ou bouger), index bornés en repli.
 */
public final class CatalogPosition {

    public String tab = "";
    public String category = "";
    public String query = "";
    public String sort = "";
    public int year;
    public boolean favoritesOnly;
    public String rowTitle = "";
    public int rowIndex = -1;
    public String itemKey = "";
    public int itemIndex = -1;
    public int scrollY;
    /** Scroll horizontal par titre de rangée. */
    public final Map<String, Integer> rowScrollX =
            new LinkedHashMap<>();

    public CatalogPosition() {}

    public CatalogPosition copy() {
        CatalogPosition c = new CatalogPosition();
        c.tab = tab;
        c.category = category;
        c.query = query;
        c.sort = sort;
        c.year = year;
        c.favoritesOnly = favoritesOnly;
        c.rowTitle = rowTitle;
        c.rowIndex = rowIndex;
        c.itemKey = itemKey;
        c.itemIndex = itemIndex;
        c.scrollY = scrollY;
        c.rowScrollX.putAll(rowScrollX);
        return c;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Même vue (onglet + paramètres) : restauration OK. */
    public boolean matches(String tab, String category,
                           String query, String sort, int year,
                           boolean favoritesOnly) {
        return nz(this.tab).equals(nz(tab))
                && nz(this.category).equals(nz(category))
                && nz(this.query).equals(nz(query))
                && nz(this.sort).equals(nz(sort))
                && this.year == year
                && this.favoritesOnly == favoritesOnly;
    }

    public boolean hasItem() {
        return rowIndex >= 0 || !nz(rowTitle).isEmpty()
                || !nz(itemKey).isEmpty();
    }

    /**
     * Rangée cible dans les rangées reconstruites :
     * 1) rangée portant l'item (clé) — exacte même si les
     *    rangées spéciales ont bougé ;
     * 2) même titre de rangée ;
     * 3) même index borné. -1 si aucune rangée.
     */
    public int resolveRow(List<CatalogRows.Row> rows) {
        if (rows == null || rows.isEmpty()) return -1;
        if (!nz(itemKey).isEmpty()) {
            // Préférer la rangée d'origine si elle porte
            // encore l'item (doublons Favoris/catégorie :
            // revenir dans LA rangée quittée).
            int byTitle = rowByTitle(rows);
            if (byTitle >= 0
                    && itemInRow(rows.get(byTitle), itemKey) >= 0) {
                return byTitle;
            }
            for (int i = 0; i < rows.size(); i++) {
                if (itemInRow(rows.get(i), itemKey) >= 0) return i;
            }
        }
        int byTitle = rowByTitle(rows);
        if (byTitle >= 0) return byTitle;
        if (rowIndex < 0) return 0;
        return Math.min(rowIndex, rows.size() - 1);
    }

    private int rowByTitle(List<CatalogRows.Row> rows) {
        if (nz(rowTitle).isEmpty()) return -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rowTitle.equals(rows.get(i).title)) return i;
        }
        return -1;
    }

    private static int itemInRow(CatalogRows.Row row, String key) {
        if (row == null || row.items == null) return -1;
        for (int i = 0; i < row.items.size(); i++) {
            Channel c = row.items.get(i);
            if (c != null && key.equals(c.key())) return i;
        }
        return -1;
    }

    /** Index item dans la rangée cible : clé d'abord,
     *  index borné en repli. -1 si rangée vide. */
    public int resolveItem(CatalogRows.Row row) {
        if (row == null || row.items == null
                || row.items.isEmpty()) return -1;
        if (!nz(itemKey).isEmpty()) {
            int at = itemInRow(row, itemKey);
            if (at >= 0) return at;
        }
        if (itemIndex < 0) return 0;
        return Math.min(itemIndex, row.items.size() - 1);
    }

    /** Scroll horizontal mémorisé d'une rangée (0 si aucun). */
    public int scrollXFor(String title) {
        Integer v = rowScrollX.get(nz(title));
        return v == null ? 0 : Math.max(0, v);
    }
}
