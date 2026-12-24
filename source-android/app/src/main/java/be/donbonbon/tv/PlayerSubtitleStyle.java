package be.donbonbon.tv;

/**
 * Style des sous-titres de piste (1.6.40 / store 1.7.37) :
 * texte blanc, contour noir autour des lettres, aucun
 * rectangle de fond ni de fenêtre — lisible sur image
 * claire comme sombre, sans masquer la vidéo.
 * Constantes pures testables ; l'application Media3 est
 * dans PlayerSubtitles.applyStyle.
 */
public final class PlayerSubtitleStyle {

    private PlayerSubtitleStyle() {}

    /** Texte blanc opaque. */
    public static final int FOREGROUND_ARGB = 0xFFFFFFFF;
    /** Aucun fond derrière le texte (transparent). */
    public static final int BACKGROUND_ARGB = 0x00000000;
    /** Aucune fenêtre/rectangle autour du bloc. */
    public static final int WINDOW_ARGB = 0x00000000;
    /** Contour noir opaque autour des lettres. */
    public static final int EDGE_ARGB = 0xFF000000;
    /** CaptionStyleCompat.EDGE_TYPE_OUTLINE (valeur Media3). */
    public static final int EDGE_TYPE_OUTLINE = 1;
}
