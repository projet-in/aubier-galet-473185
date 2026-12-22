package be.donbonbon.tv;

/**
 * Navigation D-pad pure du sélecteur d'épisodes (1.6.24).
 *
 * Bug boîtier : série de 12 épisodes, le dialogue affichait
 * E07-E10 et E11/E12 restaient inatteignables à la
 * télécommande. Causes probables cumulées : liste à hauteur
 * fixe 400 dp dans un dialogue plus haut que l'écran du
 * boîtier (bas de liste tronqué, sélection hors zone
 * visible), aucun sélecteur visible sur la liste, et
 * navigation laissée à la recherche géométrique de focus
 * (le bas depuis la dernière ligne visible partait vers
 * « Fermer » au lieu de faire défiler la liste).
 *
 * Ici, la logique est explicite et testable hors Android :
 * bas = épisode suivant, bas sur le dernier = « Fermer »,
 * haut = épisode précédent, haut sur le premier = en-tête
 * (onglets saison / sélecteur / favori série), haut sur
 * « Fermer » = dernier épisode. La hauteur de liste est
 * bornée selon l'écran pour que tout le dialogue, bouton
 * « Fermer » compris, tienne dans la zone visible.
 */
public final class EpisodePickerNav {

    /** Haut depuis le premier épisode : aller à l'en-tête. */
    public static final int HEADER = -1;
    /** Bas depuis le dernier épisode : aller à « Fermer ». */
    public static final int CLOSE = -2;

    private EpisodePickerNav() {}

    /** Position valide dans [0, count-1], 0 si liste vide. */
    public static int clamp(int pos, int count) {
        if (count <= 0) return 0;
        if (pos < 0) return 0;
        return Math.min(pos, count - 1);
    }

    /**
     * Bas D-pad depuis la sélection courante (-1 = aucune) :
     * épisode suivant, ou CLOSE après le dernier. Ne boucle
     * jamais et ne saute jamais un épisode (E10 -> E11 -> E12
     * -> Fermer pour 12 épisodes).
     */
    public static int moveDown(int current, int count) {
        if (count <= 0) return CLOSE;
        if (current < 0) return 0;
        if (current >= count - 1) return CLOSE;
        return current + 1;
    }

    /**
     * Haut D-pad depuis la sélection courante : épisode
     * précédent, ou HEADER depuis le premier (retour aux
     * onglets de saison / favori, sans perdre la liste).
     */
    public static int moveUp(int current, int count) {
        if (count <= 0) return HEADER;
        if (current <= 0) return HEADER;
        return clamp(current, count) - 1;
    }

    /** Haut depuis « Fermer » : dernier épisode de la saison. */
    public static int upFromClose(int count) {
        return count <= 0 ? HEADER : count - 1;
    }

    /** Saut de page (saisons longues), borné aux extrémités. */
    public static int page(int current, int count, int delta) {
        if (count <= 0) return 0;
        return clamp(clamp(current, count) + delta, count);
    }

    /**
     * Hauteur de liste en dp : au plus 400 (smartphone), mais
     * réduite sur écran bas (boîtier 540 dp) pour réserver la
     * place du titre, de l'en-tête et du bouton « Fermer » ;
     * jamais moins de 180 (au moins deux épisodes visibles).
     */
    public static int listHeightDp(int screenHeightDp, int reservedDp) {
        if (screenHeightDp <= 0) return 400;
        int available = screenHeightDp - Math.max(0, reservedDp);
        if (available > 400) return 400;
        return Math.max(180, available);
    }

    /** Indicateur visible, ex. « Épisode 11 / 12 ». */
    public static String positionLabel(int pos, int count) {
        if (count <= 0) return "";
        return "Épisode " + (clamp(pos, count) + 1) + " / " + count;
    }
}
