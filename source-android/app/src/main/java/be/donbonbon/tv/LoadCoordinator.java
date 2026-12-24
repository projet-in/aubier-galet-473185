package be.donbonbon.tv;

/**
 * Propriétaire unique du chargement connexion/catalogue
 * (1.6.35 / 1.7.32), logique pure testable hors Android.
 *
 * Régression Formuler 1.6.34 : le watchdog annulait l'écran
 * (phase cache 90 s, cache=non) mais le fil de chargement
 * restait propriétaire du compteur « en cours » jusqu'à sa
 * fin réelle. Toute demande suivante (Réessayer, secours,
 * sortie/rentrée) était mise en attente de la fin de ce fil
 * zombie (« chargement en attente fin du fil courant »),
 * parfois indéfiniment.
 *
 * Règles 1.6.35 :
 * <ul>
 *   <li>un seul chargement propriétaire à la fois
 *       (single-flight), identifié par un handle à
 *       génération croissante ;</li>
 *   <li>annulation, watchdog, secours ou sortie abandonnent
 *       le handle immédiatement : le propriétaire est libéré
 *       tout de suite, une nouvelle demande démarre sans
 *       attendre la fin réelle de l'ancien fil ;</li>
 *   <li>l'ancien fil, quand il termine enfin, ne libère
 *       rien et ne peut pas effacer le nouveau propriétaire
 *       (finish/abandon idempotents, comptabilité unique) ;</li>
 *   <li>les résultats tardifs sont rejetés par génération
 *       (CatalogLoadGate) et par isCurrent(handle).</li>
 * </ul>
 * Aucune donnée sensible : génération, phase interne et
 * raison d'abandon seulement dans le journal.
 */
public final class LoadCoordinator {

    /** Handle d'un chargement propriétaire. */
    public static final class Handle {
        public final long id;
        public final String phase;
        public final long startedMs;
        /** Propriétaire (activité) : identité opaque. */
        public final Object owner;
        private volatile Thread thread;
        private volatile boolean abandoned;
        private volatile boolean finished;
        private volatile boolean accounted;

        private Handle(long id, String phase, long startedMs,
                       Object owner) {
            this.id = id;
            this.phase = phase == null ? "-" : phase;
            this.startedMs = startedMs;
            this.owner = owner;
        }

        public void setThread(Thread thread) {
            this.thread = thread;
        }

        public Thread thread() {
            return thread;
        }

        public boolean isAbandoned() {
            return abandoned;
        }

        public boolean isFinished() {
            return finished;
        }

        /** Interrompt le fil s'il existe et n'est pas le nôtre. */
        public boolean interrupt() {
            Thread t = thread;
            if (t != null && t != Thread.currentThread()
                    && t.isAlive()) {
                t.interrupt();
                return true;
            }
            return false;
        }
    }

    private Handle current;
    private long nextId;

    /**
     * Devient propriétaire si aucun chargement actif.
     * Rend null si un chargement non abandonné est en cours
     * (l'appelant décide : ignorer si même demande, ou
     * abandonner de force puis réessayer immédiatement).
     */
    public synchronized Handle tryAcquire(String phase,
                                          long nowMs,
                                          Object owner) {
        if (current != null && !current.abandoned
                && !current.finished) {
            return null;
        }
        current = new Handle(++nextId, phase, nowMs, owner);
        return current;
    }

    public synchronized Handle current() {
        return current;
    }

    public synchronized boolean isBusy() {
        return current != null && !current.abandoned
                && !current.finished;
    }

    public synchronized boolean isCurrent(Handle handle) {
        return handle != null && current == handle
                && !handle.abandoned && !handle.finished;
    }

    /**
     * Abandon forcé du propriétaire courant (watchdog,
     * annulation, secours, sortie) : libération immédiate,
     * sans attendre la fin du fil. Rend le handle abandonné
     * (à interrompre / sockets à fermer par l'appelant), ou
     * null si rien à abandonner. La comptabilité « en cours »
     * n'est rendue qu'une fois : voir {@link #accountOnce}.
     */
    public synchronized Handle abandonCurrent() {
        Handle handle = current;
        if (handle == null || handle.abandoned
                || handle.finished) {
            if (handle != null && handle.finished) {
                current = null;
            }
            return null;
        }
        handle.abandoned = true;
        current = null;
        return handle;
    }

    /** Abandon d'un handle précis s'il est encore courant. */
    public synchronized Handle abandon(Handle handle) {
        if (handle == null || current != handle
                || handle.abandoned || handle.finished) {
            return null;
        }
        handle.abandoned = true;
        current = null;
        return handle;
    }

    /**
     * Fin réelle du fil : ne libère le propriétaire que si
     * c'est toujours lui. Un zombie abandonné qui termine
     * après la reprise ne touche pas au nouveau chargement.
     * Rend true si cette fin est la première comptabilité
     * du handle (compteur « en cours » à décrémenter).
     */
    public synchronized boolean finish(Handle handle) {
        if (handle == null) return false;
        handle.finished = true;
        if (current == handle) {
            current = null;
        }
        return accountOnce(handle);
    }

    /**
     * Comptabilité unique par handle : abandon puis fin
     * réelle (ou l'inverse) ne décrémentent qu'une fois le
     * compteur de chargements en cours de l'appelant.
     */
    public synchronized boolean accountOnce(Handle handle) {
        if (handle == null || handle.accounted) return false;
        handle.accounted = true;
        return true;
    }

    /** Ligne de journal sanitisée d'un abandon de fil. */
    public static String abandonLogLine(Handle handle,
                                        String reason,
                                        long nowMs,
                                        boolean interrupted,
                                        int socketsClosed) {
        String cleanReason = reason == null ? "-"
                : reason.replaceAll("[^A-Za-z0-9_\\-]", "_");
        if (cleanReason.length() > 32) {
            cleanReason = cleanReason.substring(0, 32);
        }
        long age = handle == null ? 0L
                : Math.max(0L, nowMs - handle.startedMs);
        return "chargement abandon fil generation="
                + (handle == null ? "-" : handle.id)
                + " phase=" + (handle == null ? "-"
                        : handle.phase)
                + " age_ms=" + age
                + " raison=" + cleanReason
                + " interruption=" + (interrupted ? "oui" : "non")
                + " sockets_fermes=" + Math.max(0, socketsClosed)
                + " reprise=immediate";
    }
}
