package be.donbonbon.tv;

/**
 * Avance/recul flèches gauche/droite en film, épisode et
 * replay (1.6.40 / store 1.7.37), logique pure testable.
 * Le Direct n'est jamais concerné : gauche/droite y garde
 * son rôle (zapping / navigation de la barre).
 */
public final class PlayerSeekPolicy {

    private PlayerSeekPolicy() {}

    /** Pas d'un appui flèche : 10 s, avant comme arrière. */
    public static final long SEEK_STEP_MS = 10_000L;

    // KeyEvent Android (valeurs stables de la plateforme).
    public static final int KEY_DPAD_LEFT = 21;
    public static final int KEY_DPAD_RIGHT = 22;
    public static final int KEY_MEDIA_REWIND = 89;
    public static final int KEY_MEDIA_FAST_FORWARD = 90;

    /** Contenu à position : film, épisode ou replay ponctuel. */
    public static boolean isSeekable(boolean vod, boolean series,
                                     boolean transientPlayback) {
        return vod || series || transientPlayback;
    }

    /** Delta signé d'une touche, 0 si ce n'est pas une touche
     *  d'avance/recul. Appui maintenu : chaque répétition vaut
     *  un pas (la répétition système donne déjà la vitesse). */
    public static long deltaForKey(int keyCode) {
        switch (keyCode) {
            case KEY_DPAD_LEFT:
            case KEY_MEDIA_REWIND:
                return -SEEK_STEP_MS;
            case KEY_DPAD_RIGHT:
            case KEY_MEDIA_FAST_FORWARD:
                return SEEK_STEP_MS;
            default:
                return 0L;
        }
    }

    public static boolean isSeekKey(int keyCode) {
        return deltaForKey(keyCode) != 0L;
    }

    /**
     * Position cible bornée : jamais avant 0, jamais au-delà
     * de la fin moins une seconde (évite l'état « terminé »
     * sur un +10 s en fin de film). Durée inconnue (<= 0) :
     * seule la borne basse s'applique.
     */
    public static long targetMs(long currentMs, long durationMs,
                                long deltaMs) {
        long target = Math.max(0L, currentMs) + deltaMs;
        if (target < 0L) target = 0L;
        if (durationMs > 1_000L) {
            target = Math.min(target, durationMs - 1_000L);
        }
        return target;
    }
}
