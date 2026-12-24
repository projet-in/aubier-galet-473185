package be.donbonbon.tv;

/**
 * Navigation D-pad de l'écran de chargement source
 * (1.6.45) : logique pure. Constat David : pendant le
 * chargement, seule « Journal de connexion » était
 * atteignable à la télécommande. La navigation reposait
 * sur la recherche de focus Android (nextFocus) depuis un
 * overlay qui reprenait le focus à chaque rafraîchissement
 * de progression : en pratique le focus retombait toujours
 * au même endroit.
 *
 * Ici le déplacement est calculé explicitement sur la
 * grille des boutons (rangées de tailles différentes),
 * sans dépendre de la recherche de focus du système :
 * gauche/droite circulent dans l'ordre de lecture en
 * bouclant (tous les boutons atteignables à la seule
 * touche Droite), haut/bas changent de rangée en gardant
 * la colonne la plus proche. OK valide le bouton au focus.
 */
public final class LoadingNav {

    private LoadingNav() {}

    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    public static final int UP = 2;
    public static final int DOWN = 3;

    /**
     * Index plat du bouton cible. {@code rowSizes} = nombre
     * de boutons par rangée (rangées vides ignorées),
     * {@code current} = index plat courant (-1 = aucun :
     * première flèche = premier bouton, sauf Gauche/Haut =
     * dernier). Retourne -1 si aucun bouton.
     */
    public static int move(int[] rowSizes, int current,
                           int direction) {
        int total = 0;
        if (rowSizes != null) {
            for (int size : rowSizes) {
                if (size > 0) total += size;
            }
        }
        if (total == 0) return -1;
        if (current < 0 || current >= total) {
            return direction == LEFT || direction == UP
                    ? total - 1 : 0;
        }
        if (direction == RIGHT) {
            return (current + 1) % total;
        }
        if (direction == LEFT) {
            return (current - 1 + total) % total;
        }
        // Haut/bas : rangée et colonne courantes.
        int row = 0;
        int col = current;
        int start = 0;
        for (int r = 0; r < rowSizes.length; r++) {
            if (rowSizes[r] <= 0) continue;
            if (current < start + rowSizes[r]) {
                row = r;
                col = current - start;
                break;
            }
            start += rowSizes[r];
        }
        int step = direction == DOWN ? 1 : -1;
        int targetRow = row;
        for (int i = 0; i < rowSizes.length; i++) {
            targetRow = (targetRow + step + rowSizes.length)
                    % rowSizes.length;
            if (rowSizes[targetRow] > 0) break;
        }
        if (targetRow == row) return current;
        int targetStart = 0;
        for (int r = 0; r < targetRow; r++) {
            if (rowSizes[r] > 0) targetStart += rowSizes[r];
        }
        return targetStart
                + Math.min(col, rowSizes[targetRow] - 1);
    }
}
