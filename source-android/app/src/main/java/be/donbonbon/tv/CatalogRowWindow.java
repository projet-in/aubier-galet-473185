package be.donbonbon.tv;

/**
 * Fenêtre de rangées Films/Séries (1.6.29 personnel /
 * 1.7.26 store), logique pure testable hors Android.
 *
 * Cause corrigée : avant, seules les rangées construites
 * existaient dans le défilement vertical. Les catégories
 * suivantes n'avaient aucun emplacement : hauteur totale =
 * rangées construites seulement, ajout uniquement sur
 * événement de défilement près du bas. Au bas construit,
 * sans nouvel événement (ou focus D-pad sans cible
 * construite dessous), les catégories restantes étaient
 * inatteignables — catalogue perçu incomplet.
 *
 * Désormais chaque catégorie a d'emblée un emplacement
 * (espaceur de hauteur de rangée) dans l'ordre
 * FR > IT > AR > autres (CatalogRows) : hauteur totale =
 * toutes les catégories, défilement et barre de défilement
 * complets. Seules les rangées visibles + préchargement
 * borné (et la rangée au focus ± 1 pour le D-pad) sont
 * construites ; les autres restent des espaceurs, les
 * rangées éloignées construites sont recyclées en
 * espaceurs. Même principe horizontal : espaceurs
 * gauche/droite = largeur totale de la catégorie,
 * cartes construites par tranches (pagination).
 */
public final class CatalogRowWindow {

    private CatalogRowWindow() {}

    /** Titre de rangée avec compteur de titres de la
     *  catégorie (total réel, jamais la tranche construite
     *  qui donnait une impression de troncature). */
    public static String rowTitle(String title, int total) {
        return title + " — " + total
                + (total > 1 ? " titres" : " titre");
    }

    /** Hauteur estimée d'une rangée complète (titre +
     *  cartes), en dp, pour les espaceurs des catégories
     *  non construites. Légère surestimation volontaire :
     *  un espaceur trop court ferait sauter le défilement
     *  à la construction, un peu trop long ne fait qu'un
     *  petit vide temporaire hors écran. */
    public static int estimatedRowHeightDp(boolean compact,
                                           int posterHeightDp) {
        int title = compact ? 34 : 44;
        int card = posterHeightDp + (compact ? 62 : 86);
        return title + card + 6;
    }

    /**
     * Rangées à construire : [premier, dernierExclusif).
     * Rangées intersectant la zone visible élargie de
     * preloadRows rangées de chaque côté, plus la rangée
     * au focus et ses voisines (D-pad haut/bas sans
     * attendre une construction), le tout borné à
     * maxBuilt rangées (centré sur le focus s'il est
     * dans la zone, sinon sur la première visible).
     */
    public static int[] buildRange(int rowCount, int rowHeightPx,
                                   int scrollY, int viewportH,
                                   int preloadRows, int maxBuilt,
                                   int focusedRow) {
        if (rowCount <= 0 || rowHeightPx <= 0) {
            return new int[]{0, 0};
        }
        int first = firstVisible(rowCount, rowHeightPx, scrollY);
        int last = lastVisibleExclusive(rowCount, rowHeightPx,
                scrollY, viewportH);
        int from = Math.max(0, first - Math.max(0, preloadRows));
        int to = Math.min(rowCount, last + Math.max(0, preloadRows));
        if (focusedRow >= 0 && focusedRow < rowCount) {
            from = Math.min(from, Math.max(0, focusedRow - 1));
            to = Math.max(to, Math.min(rowCount, focusedRow + 2));
        }
        int cap = Math.max(3, maxBuilt);
        if (to - from > cap) {
            int center = focusedRow >= from && focusedRow < to
                    ? focusedRow : first;
            from = Math.max(0, Math.min(center - cap / 2,
                    rowCount - cap));
            to = Math.min(rowCount, from + cap);
            // Le focus et ses voisines restent construits.
            if (focusedRow >= 0 && focusedRow < rowCount) {
                if (focusedRow - 1 < from) {
                    from = Math.max(0, focusedRow - 1);
                    to = Math.min(rowCount, from + cap);
                }
                if (focusedRow + 2 > to) {
                    to = Math.min(rowCount, focusedRow + 2);
                    from = Math.max(0, to - cap);
                }
            }
        }
        return new int[]{from, to};
    }

    /**
     * Rangées construites à conserver : zone visible
     * élargie plus large que buildRange (hystérésis, pas
     * de construction/recyclage en va-et-vient au bord),
     * plus focus ± 1. Hors de cette plage : recyclage en
     * espaceur.
     */
    public static int[] keepRange(int rowCount, int rowHeightPx,
                                  int scrollY, int viewportH,
                                  int preloadRows, int focusedRow) {
        if (rowCount <= 0 || rowHeightPx <= 0) {
            return new int[]{0, 0};
        }
        int margin = Math.max(0, preloadRows) + 2;
        int from = Math.max(0,
                firstVisible(rowCount, rowHeightPx, scrollY)
                        - margin);
        int to = Math.min(rowCount,
                lastVisibleExclusive(rowCount, rowHeightPx,
                        scrollY, viewportH) + margin);
        if (focusedRow >= 0 && focusedRow < rowCount) {
            from = Math.min(from, Math.max(0, focusedRow - 1));
            to = Math.max(to, Math.min(rowCount, focusedRow + 2));
        }
        return new int[]{from, to};
    }

    public static int firstVisible(int rowCount, int rowHeightPx,
                                   int scrollY) {
        if (rowCount <= 0 || rowHeightPx <= 0) return 0;
        int first = Math.max(0, scrollY) / rowHeightPx;
        return Math.min(first, rowCount - 1);
    }

    public static int lastVisibleExclusive(int rowCount,
                                           int rowHeightPx,
                                           int scrollY,
                                           int viewportH) {
        if (rowCount <= 0 || rowHeightPx <= 0) return 0;
        int bottom = Math.max(0, scrollY)
                + Math.max(rowHeightPx, viewportH);
        int last = (bottom + rowHeightPx - 1) / rowHeightPx;
        return Math.max(1, Math.min(last, rowCount));
    }

    /**
     * Fenêtre horizontale de cartes [début, finExclusif)
     * contenant targetIndex, bornée (une tranche + marge,
     * jamais plus de maxBuilt) : pagination par rangée,
     * reconstruction bornée quand le D-pad haut/bas vise
     * un index hors de la fenêtre construite.
     */
    public static int[] horizontalWindow(int total, int chunk,
                                         int maxBuilt,
                                         int targetIndex,
                                         int currentStart,
                                         int currentEnd) {
        if (total <= 0) return new int[]{0, 0};
        int target = Math.max(0, Math.min(targetIndex, total - 1));
        if (target >= currentStart && target < currentEnd
                && currentEnd - currentStart <= Math.max(1, maxBuilt)) {
            return new int[]{currentStart, currentEnd};
        }
        int size = Math.min(Math.max(1, maxBuilt),
                Math.max(1, chunk) + 6);
        size = Math.min(size, total);
        int start = Math.max(0, Math.min(target - 2, total - size));
        return new int[]{start, start + size};
    }
}
