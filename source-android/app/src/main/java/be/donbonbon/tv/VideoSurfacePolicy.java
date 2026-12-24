package be.donbonbon.tv;

/**
 * Politique overlay/surface lecteur (1.6.43), logique pure.
 *
 * Bug boîtier : son OK et position qui avance, mais image
 * absente et overlay d'ouverture persistant, télécommande
 * sans effet apparent. Causes couvertes : surface
 * aperçu -> plein écran non réattachée, rebuffering avec
 * audio qui continue (overlay plein écran remis par-dessus
 * l'image), codec vidéo non décodable, flux audio seul.
 *
 * Récupération bornée, sans rouvrir de 2e connexion :
 * 1) masquer l'overlay + réattacher la surface une fois
 *    (aucun rechargement du flux) ;
 * 2) relancer le même flux une fois (ancien fermé d'abord
 *    par l'appelant, 1 connexion respectée) ;
 * 3) erreur honnête Réessayer / Retour à la liste.
 * Codec vidéo non supporté : erreur directe, pas de
 * relance inutile. Flux sans piste vidéo : overlay masqué,
 * lecture audio conservée.
 */
public final class VideoSurfacePolicy {

    private VideoSurfacePolicy() {}

    /** Grâce avant réattache si audio/position avancent. */
    public static final long REATTACH_AFTER_MS = 2_500L;
    /** Après réattache sans image : relance même flux. */
    public static final long RELAUNCH_AFTER_REATTACH_MS = 5_000L;
    /** Après relance sans image : erreur honnête. */
    public static final long ERROR_AFTER_RELAUNCH_MS = 6_000L;

    public enum VideoState {
        UNKNOWN, PRESENT_SUPPORTED, PRESENT_UNSUPPORTED, ABSENT
    }

    public enum Action {
        NONE,
        HIDE_OVERLAY_REATTACH,
        HIDE_OVERLAY_AUDIO_ONLY,
        RELAUNCH_SAME,
        SHOW_VIDEO_ERROR
    }

    /** Suivi d'un flux ; reset à chaque zap/nouvelle chaîne. */
    public static final class Tracker {
        private boolean firstFrame;
        private long streamStartMs = -1;
        private long lastPositionMs = -1;
        private long lastAdvanceMs;
        private long reattachMs;
        private long relaunchMs;
        private boolean audioOnlyAnnounced;
        private boolean errorShown;

        public void resetForNewStream(long nowMs) {
            firstFrame = false;
            streamStartMs = nowMs;
            lastPositionMs = -1;
            lastAdvanceMs = 0;
            reattachMs = 0;
            relaunchMs = 0;
            audioOnlyAnnounced = false;
            errorShown = false;
        }

        public void onFirstFrame() {
            firstFrame = true;
        }

        public boolean hasFirstFrame() {
            return firstFrame;
        }

        /** Relance même flux : garder la phase, pas repartir
         *  à zéro (sinon boucle réattache/relance). */
        public void noteRelaunched(long nowMs) {
            relaunchMs = nowMs;
            streamStartMs = nowMs;
            lastPositionMs = -1;
            lastAdvanceMs = 0;
        }

        /** Position avancée récemment (audio/flux actif). */
        public boolean advancingRecently(long nowMs) {
            return lastAdvanceMs > 0
                    && nowMs - lastAdvanceMs <= 4_000L;
        }

        public Action observe(long nowMs, boolean isPlaying,
                              long positionMs,
                              VideoState videoState) {
            if (positionMs > lastPositionMs + 250) {
                lastPositionMs = positionMs;
                lastAdvanceMs = nowMs;
            } else if (lastPositionMs < 0) {
                lastPositionMs = positionMs;
            }
            if (firstFrame || errorShown) return Action.NONE;
            boolean active = isPlaying
                    || advancingRecently(nowMs);
            if (!active) return Action.NONE;
            long elapsed = streamStartMs < 0 ? 0
                    : nowMs - streamStartMs;
            if (videoState == VideoState.ABSENT) {
                if (!audioOnlyAnnounced && elapsed >= 1_500L) {
                    audioOnlyAnnounced = true;
                    return Action.HIDE_OVERLAY_AUDIO_ONLY;
                }
                return Action.NONE;
            }
            if (videoState == VideoState.PRESENT_UNSUPPORTED) {
                if (elapsed >= REATTACH_AFTER_MS) {
                    errorShown = true;
                    return Action.SHOW_VIDEO_ERROR;
                }
                return Action.NONE;
            }
            if (reattachMs == 0) {
                if (elapsed >= REATTACH_AFTER_MS) {
                    reattachMs = nowMs;
                    return Action.HIDE_OVERLAY_REATTACH;
                }
                return Action.NONE;
            }
            if (relaunchMs == 0) {
                if (nowMs - reattachMs
                        >= RELAUNCH_AFTER_REATTACH_MS) {
                    // noteRelaunched() appelé par l'appelant
                    // après fermeture de l'ancien flux.
                    return Action.RELAUNCH_SAME;
                }
                return Action.NONE;
            }
            if (nowMs - relaunchMs >= ERROR_AFTER_RELAUNCH_MS) {
                errorShown = true;
                return Action.SHOW_VIDEO_ERROR;
            }
            return Action.NONE;
        }
    }
}
