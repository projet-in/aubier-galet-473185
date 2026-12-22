package be.donbonbon.tv;

/**
 * Cadrage vidéo (1.6.16 personnel / 1.7.13 store) : les
 * sous-titres incrustés font partie de l'image, donc aucun
 * zoom/recadrage ne doit rogner le bas (ni les côtés) du
 * cadre. Le mode FIT de Media3 est imposé explicitement sur
 * le plein écran et l'aperçu (AspectRatioFrameLayout.
 * RESIZE_MODE_FIT dans PlayerActivity/MainActivity) au lieu
 * de reposer sur le défaut implicite de la bibliothèque :
 * image entière visible, bandes noires si les proportions
 * diffèrent. Les sous-titres de piste (non incrustés) sont
 * remontés au-dessus de la zone des contrôles, et les
 * contrôles se masquent vite pour ne pas couvrir durablement
 * le bas de l'image.
 */
public final class VideoLayout {

    private VideoLayout() {}

    /** Marge basse des sous-titres de piste, en fraction de la
     *  hauteur (défaut Media3 : 0,08). 0,12 les garde visibles
     *  au-dessus des contrôles du bas sans les coller au centre. */
    public static final float SUBTITLE_BOTTOM_PADDING_FRACTION = 0.12f;

    /** Délai avant masquage automatique des contrôles plein
     *  écran (défaut Media3 : 5 000 ms). Court pour libérer
     *  vite le bas de l'image (sous-titres incrustés). */
    public static final int CONTROLLER_SHOW_TIMEOUT_MS = 3000;
}
