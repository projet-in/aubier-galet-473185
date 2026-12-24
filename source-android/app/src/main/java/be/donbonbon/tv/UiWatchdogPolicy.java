package be.donbonbon.tv;

/**
 * Watchdog fil principal du lecteur (1.6.43), logique pure.
 * Photo David : image + son OK, pastille « Ouverture de … »
 * bloquée, télécommande sans effet : le fil d'entrée/UI
 * était figé pendant que décodeur audio/vidéo continuaient
 * sur leurs fils. Un Handler du fil principal ne peut pas
 * détecter son propre blocage : heartbeat posté sur le fil
 * principal, surveillé depuis un fil séparé borné.
 */
public final class UiWatchdogPolicy {

    private UiWatchdogPolicy() {}

    /** Fil principal muet au-delà en lecture : récupérer. */
    public static final long STALE_MS = 8_000L;

    public static boolean shouldRecover(long nowMs,
                                        long lastHeartbeatMs,
                                        boolean armed,
                                        boolean alreadyRecovered) {
        return armed && !alreadyRecovered
                && lastHeartbeatMs > 0
                && nowMs - lastHeartbeatMs >= STALE_MS;
    }
}
