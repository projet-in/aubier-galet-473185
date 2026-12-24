package be.donbonbon.tv;

/**
 * Anti-blocage lecteur / zap Direct (1.6.42), logique pure.
 *
 * Le blocage constaté sur boîtier : après un zap, le flux
 * reste en chargement (spinner) ou figé indéfiniment, sans
 * erreur ExoPlayer, et seul un redémarrage du boîtier
 * débloquait. Ce watchdog observe l'état du lecteur :
 * chargement trop long, image figée (position qui
 * n'avance plus alors que la lecture est demandée) ou
 * lecteur inactif alors qu'un flux est attendu.
 *
 * Récupération bornée, sans redémarrer le boîtier et en
 * respectant la limite 1 connexion (l'ancien flux est
 * fermé avant toute relance, aucun préchargement voisin) :
 * 1) relance du même flux, 2) repli variante (.ts/.m3u8)
 * si elle existe et n'a pas été essayée, 3) écran d'erreur
 * clair avec Réessayer / Chaîne suivante / Retour liste /
 * Redémarrer l'app. Jamais de boucle infinie : au plus
 * {@link #MAX_RECOVERIES} récupérations par chaîne.
 */
public final class PlayerWatchdog {

    private PlayerWatchdog() {}

    /** Chargement sans image au-delà : récupération. */
    public static final long BUFFERING_TIMEOUT_MS = 15_000L;
    /** Position figée en lecture demandée au-delà : idem. */
    public static final long FROZEN_TIMEOUT_MS = 12_000L;
    /** Intervalle d'observation côté lecteur. */
    public static final long TICK_MS = 2_000L;
    /** Récupérations automatiques max par chaîne/zap. */
    public static final int MAX_RECOVERIES = 2;

    public enum State { IDLE, BUFFERING, READY, ENDED }

    public enum Action {
        NONE, RELAUNCH_SAME, TRY_FALLBACK, SHOW_ERROR
    }

    /** Suivi d'une chaîne/zap ; {@link #reset()} à chaque zap. */
    public static final class Tracker {
        private long bufferingSinceMs;
        private long lastPositionMs = -1;
        private long lastProgressMs;
        private int recoveries;

        public void reset() {
            bufferingSinceMs = 0;
            lastPositionMs = -1;
            lastProgressMs = 0;
            recoveries = 0;
        }

        public int recoveries() {
            return recoveries;
        }

        /**
         * Observe le lecteur. {@code expected} = un flux est
         * demandé (pas en pause volontaire, pas terminé).
         * {@code fallbackAvailable} = variante .ts/.m3u8
         * pas encore essayée.
         */
        public Action observe(long nowMs, State state,
                              boolean playWhenReady,
                              boolean isPlaying,
                              long positionMs,
                              boolean expected,
                              boolean fallbackAvailable) {
            if (!expected || !playWhenReady
                    || state == State.ENDED) {
                bufferingSinceMs = 0;
                lastProgressMs = 0;
                lastPositionMs = positionMs;
                return Action.NONE;
            }
            if (state == State.READY && isPlaying) {
                bufferingSinceMs = 0;
                if (lastPositionMs < 0
                        || positionMs > lastPositionMs + 500) {
                    lastPositionMs = positionMs;
                    lastProgressMs = nowMs;
                    // Lecture stable retrouvée : le compteur
                    // de récupérations repart à zéro pour un
                    // éventuel blocage ultérieur de la chaîne.
                    if (positionMs > 0) recoveries = 0;
                    return Action.NONE;
                }
                if (lastProgressMs == 0) {
                    lastProgressMs = nowMs;
                    return Action.NONE;
                }
                if (nowMs - lastProgressMs >= FROZEN_TIMEOUT_MS) {
                    return recover(nowMs, fallbackAvailable);
                }
                return Action.NONE;
            }
            // BUFFERING, IDLE attendu, ou READY sans lecture
            // alors qu'elle est demandée : chargement.
            if (bufferingSinceMs == 0) {
                bufferingSinceMs = nowMs;
                return Action.NONE;
            }
            if (nowMs - bufferingSinceMs >= BUFFERING_TIMEOUT_MS) {
                return recover(nowMs, fallbackAvailable);
            }
            return Action.NONE;
        }

        private Action recover(long nowMs,
                               boolean fallbackAvailable) {
            bufferingSinceMs = nowMs;
            lastProgressMs = nowMs;
            if (recoveries >= MAX_RECOVERIES) {
                return Action.SHOW_ERROR;
            }
            recoveries++;
            if (recoveries == 1) return Action.RELAUNCH_SAME;
            return fallbackAvailable
                    ? Action.TRY_FALLBACK : Action.SHOW_ERROR;
        }
    }
}
