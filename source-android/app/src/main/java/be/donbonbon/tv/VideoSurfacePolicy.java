package be.donbonbon.tv;

/**
 * Politique overlay/surface lecteur (1.6.43, image figée
 * post-1.6.43), logique pure.
 *
 * Bugs boîtier (Formuler Z8 Pro constaté ; parc aussi
 * Z+ Neo config faible/Android ancien et Z10 SE, à ne
 * pas casser) :
 * a) son OK et position qui avance, mais image absente et
 *    overlay d'ouverture persistant ;
 * b) RÉCIDIVE 1.6.43 : première image déjà rendue, puis
 *    image FIGÉE en Direct (après ré-ajout en favori) avec
 *    le son qui continue. La 1.6.43 ne surveillait que
 *    l'absence de première image (firstFrame -> plus aucun
 *    contrôle) et le watchdog classique voyait READY +
 *    position qui avance = sain : le gel était invisible.
 *
 * Détection (b) : compteur cumulé de frames rendues par le
 * décodeur vidéo (DecoderCounters.renderedOutputBufferCount,
 * lu au tick 2 s : aucun listener par frame, coût négligeable
 * sur 2 Go). Position/audio avancent + aucune nouvelle frame
 * rendue pendant FROZEN_FRAME_MS = image figée. Pause,
 * buffering (position immobile), flux audio seul et seek
 * ne déclenchent pas.
 *
 * Récupération bornée, sans rouvrir de 2e connexion et sans
 * redémarrer le boîtier :
 * 1) masquer l'overlay + réattacher la surface une fois
 *    (aucun rechargement du flux) ;
 * 2) relancer le même flux une fois (ancien fermé d'abord
 *    par l'appelant, 1 connexion respectée, aucun
 *    préchargement voisin) ;
 * 3) erreur honnête Réessayer / Retour à la liste.
 * Au plus MAX_FROZEN_INCIDENTS gels par flux sans période
 * stable longue : ensuite erreur, jamais de boucle.
 * Codec vidéo non supporté : erreur directe, pas de
 * relance inutile. Flux sans piste vidéo : overlay masqué,
 * lecture audio conservée.
 * Limite : si le décodeur rend des frames vers une surface
 * que le compositeur système n'affiche plus, le compteur
 * avance et ce gel-là n'est pas détectable depuis l'app.
 */
public final class VideoSurfacePolicy {

    private VideoSurfacePolicy() {}

    /** Grâce avant réattache si audio/position avancent. */
    public static final long REATTACH_AFTER_MS = 2_500L;
    /** Après réattache sans image : relance même flux. */
    public static final long RELAUNCH_AFTER_REATTACH_MS = 5_000L;
    /** Après relance sans image : erreur honnête. */
    public static final long ERROR_AFTER_RELAUNCH_MS = 6_000L;
    /** Audio/position avancent, 0 nouvelle frame : gel. */
    public static final long FROZEN_FRAME_MS = 4_000L;
    /** Après réattache d'un gel sans frame : relance. */
    public static final long FROZEN_RELAUNCH_AFTER_MS = 4_000L;
    /** Après relance d'un gel sans frame : erreur/retour liste.
     *  Plus long que le cas sans image : sur Z8 Pro lent, la
     *  première keyframe après relance peut tarder. */
    public static final long FROZEN_ERROR_AFTER_RELAUNCH_MS = 8_000L;
    /** Frames stables au-delà : compteur de gels remis à 0. */
    public static final long STABLE_RESET_MS = 120_000L;
    /** Gels récupérés max par flux sans stabilité longue. */
    public static final int MAX_FROZEN_INCIDENTS = 2;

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
        // Image figée après première frame (post-1.6.43).
        private long lastRenderedFrames = -1;
        private long lastFrameAdvanceMs;
        private long frozenReattachMs;
        private long frozenRelaunchMs;
        private int frozenIncidents;
        private long stableFrameSinceMs;

        public void resetForNewStream(long nowMs) {
            firstFrame = false;
            streamStartMs = nowMs;
            lastPositionMs = -1;
            lastAdvanceMs = 0;
            reattachMs = 0;
            relaunchMs = 0;
            audioOnlyAnnounced = false;
            errorShown = false;
            lastRenderedFrames = -1;
            lastFrameAdvanceMs = 0;
            frozenReattachMs = 0;
            frozenRelaunchMs = 0;
            frozenIncidents = 0;
            stableFrameSinceMs = 0;
        }

        /** Gels d'image récupérés sur ce flux (diagnostic). */
        public int frozenIncidents() {
            return frozenIncidents;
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
            return observe(nowMs, isPlaying, positionMs,
                    videoState, -1L);
        }

        /**
         * @param renderedFrames compteur cumulé de frames
         *        rendues par le décodeur vidéo, -1 si inconnu
         *        (alors pas de détection de gel, comportement
         *        1.6.43 inchangé).
         */
        public Action observe(long nowMs, boolean isPlaying,
                              long positionMs,
                              VideoState videoState,
                              long renderedFrames) {
            // Seek / saut de position : grâce, pas un gel.
            if (lastPositionMs >= 0
                    && (positionMs > lastPositionMs + 10_000L
                            || positionMs
                                    < lastPositionMs - 1_000L)) {
                lastPositionMs = positionMs;
                lastAdvanceMs = nowMs;
                lastFrameAdvanceMs = nowMs;
            } else if (positionMs > lastPositionMs + 250) {
                lastPositionMs = positionMs;
                lastAdvanceMs = nowMs;
            } else if (lastPositionMs < 0) {
                lastPositionMs = positionMs;
            }
            updateRenderedFrames(nowMs, renderedFrames);
            if (errorShown) return Action.NONE;
            if (firstFrame) {
                return observeFrozen(nowMs, isPlaying,
                        videoState, renderedFrames);
            }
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

        private void updateRenderedFrames(long nowMs,
                                          long renderedFrames) {
            if (renderedFrames < 0) return;
            if (lastRenderedFrames < 0) {
                lastRenderedFrames = renderedFrames;
                if (lastFrameAdvanceMs == 0) {
                    lastFrameAdvanceMs = nowMs;
                }
                return;
            }
            if (renderedFrames > lastRenderedFrames) {
                lastRenderedFrames = renderedFrames;
                lastFrameAdvanceMs = nowMs;
                // Des frames rendues prouvent l'image, même
                // si onRenderedFirstFrame n'a pas été refait
                // après la passation aperçu -> plein écran.
                firstFrame = true;
                // Gel résolu par la réattache / la relance.
                frozenReattachMs = 0;
                frozenRelaunchMs = 0;
                if (stableFrameSinceMs == 0) {
                    stableFrameSinceMs = nowMs;
                } else if (nowMs - stableFrameSinceMs
                        >= STABLE_RESET_MS) {
                    frozenIncidents = 0;
                    stableFrameSinceMs = nowMs;
                }
            } else if (renderedFrames < lastRenderedFrames) {
                // Décodeur recréé (relance) : nouveau point
                // de départ. Ce n'est pas une preuve d'image :
                // seule une hausse ultérieure le sera, donc
                // pas de grâce pendant une récupération.
                lastRenderedFrames = renderedFrames;
                stableFrameSinceMs = 0;
                if (frozenReattachMs == 0
                        && frozenRelaunchMs == 0) {
                    lastFrameAdvanceMs = nowMs;
                }
            } else {
                stableFrameSinceMs = 0;
            }
        }

        /** Première image déjà rendue : gel avec audio. */
        private Action observeFrozen(long nowMs,
                                     boolean isPlaying,
                                     VideoState videoState,
                                     long renderedFrames) {
            if (renderedFrames < 0
                    || videoState == VideoState.ABSENT
                    || videoState
                            == VideoState.PRESENT_UNSUPPORTED) {
                return Action.NONE;
            }
            if (!isPlaying || !advancingRecently(nowMs)) {
                // Pause / buffering / audio aussi figé (domaine
                // du watchdog classique) : grâce repartie à la
                // reprise, jamais de faux gel.
                lastFrameAdvanceMs = nowMs;
                return Action.NONE;
            }
            if (frozenRelaunchMs > 0) {
                if (nowMs - frozenRelaunchMs
                        >= FROZEN_ERROR_AFTER_RELAUNCH_MS) {
                    errorShown = true;
                    return Action.SHOW_VIDEO_ERROR;
                }
                return Action.NONE;
            }
            if (frozenReattachMs > 0) {
                if (nowMs - frozenReattachMs
                        >= FROZEN_RELAUNCH_AFTER_MS) {
                    frozenRelaunchMs = nowMs;
                    return Action.RELAUNCH_SAME;
                }
                return Action.NONE;
            }
            if (lastFrameAdvanceMs > 0
                    && nowMs - lastFrameAdvanceMs
                            >= FROZEN_FRAME_MS) {
                frozenIncidents++;
                if (frozenIncidents > MAX_FROZEN_INCIDENTS) {
                    errorShown = true;
                    return Action.SHOW_VIDEO_ERROR;
                }
                frozenReattachMs = nowMs;
                return Action.HIDE_OVERLAY_REATTACH;
            }
            return Action.NONE;
        }
    }
}
