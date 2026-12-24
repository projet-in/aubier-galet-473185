package be.donbonbon.tv;

/**
 * Barre supérieure du lecteur (1.6.21 personnel / 1.7.18 store) :
 * visible au lancement d'une chaîne, d'un film ou d'une série,
 * elle s'estompe après ~6 s de lecture pour libérer l'image, et
 * réapparaît au toucher, au clic, à toute touche télécommande ou
 * au focus. Elle ne se masque jamais pendant un chargement, une
 * erreur, un dialogue ou une pause. Logique pure testable.
 */
public final class PlayerBarPolicy {

    private PlayerBarPolicy() {}

    /** Délai avant estompage après lancement / dernière interaction. */
    public static final long HIDE_DELAY_MS = 6000;

    /** Durée du fondu de sortie. */
    public static final long FADE_MS = 400;

    /** Masquage autorisé seulement en lecture effective, sans
     *  chargement, erreur ni dialogue en cours. */
    public static boolean shouldHide(boolean playing, boolean loading,
                                     boolean error, boolean dialogOpen) {
        return playing && !loading && !error && !dialogOpen;
    }

    /**
     * Retour lecteur (1.6.40 / store 1.7.37) : si la barre du
     * haut ou les contrôles Media3 sont visibles, le premier
     * Retour ne fait que les masquer (la vidéo continue) ;
     * le Retour suivant, barres déjà masquées, quitte.
     * Écran d'erreur ou dialogue ouvert : Retour garde son
     * rôle immédiat (quitter / fermer le dialogue).
     */
    public static boolean backHidesBarFirst(boolean topBarVisible,
                                            boolean controllerVisible,
                                            boolean errorVisible,
                                            boolean dialogOpen) {
        if (errorVisible || dialogOpen) return false;
        return topBarVisible || controllerVisible;
    }

    /** Barre masquée : ces touches ne font que la réafficher
     *  (navigation/validation), sans zapping ni action surprise.
     *  Les touches média, chaîne +/- et favori agissent normalement. */
    public static boolean isRevealOnlyKey(int keyCode) {
        switch (keyCode) {
            case 19: // KEYCODE_DPAD_UP
            case 20: // KEYCODE_DPAD_DOWN
            case 21: // KEYCODE_DPAD_LEFT
            case 22: // KEYCODE_DPAD_RIGHT
            case 23: // KEYCODE_DPAD_CENTER
            case 66: // KEYCODE_ENTER
            case 160: // KEYCODE_NUMPAD_ENTER
            case 82: // KEYCODE_MENU
            case 61: // KEYCODE_TAB
                return true;
            default:
                return false;
        }
    }
}
