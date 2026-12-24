package be.donbonbon.tv;

/**
 * Anti-blocage catalogue Films/Séries laissé inactif
 * (correctif 1.6.42, logique pure testable).
 *
 * Causes ciblées : reconstruction complète des rangées à
 * chaque onResume (réveil TV/HDMI, retour dialogue système),
 * re-scan d'affiches toutes les 400 ms tant qu'une affiche
 * visible lente est en cours, timers/retries qui continuent
 * écran éteint, requêtes d'image zombies jamais libérées,
 * calcul de liste figé sans abandon. Ici : décisions bornées
 * seulement, aucun travail catalogue.
 */
public final class IdleCatalogPolicy {

    /** Au-delà, une requête d'image commencée est zombie :
     *  délais réseau affiches = 4 s + 6 s par variante. */
    public static final long IMAGE_STALE_MS = 35_000L;
    /** Calcul de liste (filtre/tri/rangées) figé : abandon. */
    public static final long LIST_WATCHDOG_MS = 15_000L;
    /** Rappels watchlist : au plus un contrôle par minute. */
    public static final long REMINDER_THROTTLE_MS = 60_000L;
    /** Inactivité longue avant ouverture chaîne Direct. */
    public static final long LONG_IDLE_MS = 5 * 60_000L;
    /** Pause (veille TV/app) rendant la session périmée. */
    public static final long STALE_PAUSE_MS = 60_000L;
    /** Ouverture chaîne après inactivité : 1 essai borné. */
    public static final long CHANNEL_OPEN_TIMEOUT_MS = 12_000L;

    /** Session possiblement périmée : longue inactivité sans
     *  interaction ou longue pause (veille). L'ouverture
     *  chaîne doit alors repartir proprement, en 1 essai. */
    public static boolean longIdleBeforeOpen(
            long lastInteractionMs, long pausedDurationMs,
            long nowMs) {
        return pausedDurationMs >= STALE_PAUSE_MS
                || (lastInteractionMs > 0
                        && nowMs - lastInteractionMs
                                >= LONG_IDLE_MS);
    }

    private IdleCatalogPolicy() {}

    /**
     * Reprise d'activité : reconstruire Films/Séries
     * seulement si l'écran n'est pas déjà construit à
     * paramètres identiques, si favoris/récents ont changé
     * (lecteur) ou si l'on revient du lecteur. Un simple
     * réveil après inactivité ne reconstruit rien : position,
     * focus, rangées et affiches déjà là restent tels quels,
     * aucun rescan catalogue, aucune reconnexion.
     */
    public static boolean resumeNeedsRefresh(
            boolean catalogTab, boolean catalogBuiltSameParams,
            boolean favoritesRecentsChanged,
            boolean returningFromPlayer) {
        if (!catalogTab) {
            return favoritesRecentsChanged
                    || returningFromPlayer;
        }
        return !catalogBuiltSameParams
                || favoritesRecentsChanged
                || returningFromPlayer;
    }

    /**
     * Re-scan différé pour les affiches de marge en attente
     * derrière des visibles lentes : jamais de boucle à
     * 400 ms. La fin d'une affiche visible relance un scan
     * immédiat (MainActivity.finishImageRequest) ; ce délai
     * n'est qu'un filet de sécurité, croissant avec l'âge de
     * la plus ancienne visible en cours, borné à 5 s.
     */
    public static long marginRetryDelayMs(
            long oldestVisiblePendingAgeMs) {
        if (oldestVisiblePendingAgeMs < 2_000L) return 1_500L;
        if (oldestVisiblePendingAgeMs < 6_000L) return 3_000L;
        return 5_000L;
    }

    /** Requête d'image commencée trop vieille = zombie. */
    public static boolean imageRequestStale(
            boolean started, long startedAtMs, long nowMs) {
        return started && startedAtMs > 0
                && nowMs - startedAtMs > IMAGE_STALE_MS;
    }

    /** Contrôle rappels dû (throttle, jamais en boucle). */
    public static boolean reminderCheckDue(
            long lastCheckMs, long nowMs) {
        return lastCheckMs <= 0
                || nowMs - lastCheckMs >= REMINDER_THROTTLE_MS;
    }

    /**
     * Changement de configuration sans changement réel de
     * géométrie (réveil HDMI/TV qui renotifie la même
     * configuration) : aucun rebuild catalogue.
     */
    public static boolean sameGeometry(
            int oldWidthDp, int oldHeightDp, int oldOrientation,
            int newWidthDp, int newHeightDp,
            int newOrientation) {
        return oldWidthDp > 0
                && oldWidthDp == newWidthDp
                && oldHeightDp == newHeightDp
                && oldOrientation == newOrientation;
    }

    /**
     * Rangées à scanner pour les affiches : zone visible
     * ± 1 rangée, élargie à la rangée au focus ± 1. Hors de
     * cette fenêtre, aucun calcul de géométrie par carte.
     * Retourne {première, dernière incluse} bornées.
     */
    public static int[] posterScanRowRange(
            int rowCount, int rowHeightPx, int scrollY,
            int viewportHeightPx, int focusedRow) {
        if (rowCount <= 0) return new int[] {0, -1};
        int rowH = Math.max(1, rowHeightPx);
        int first = Math.max(0, scrollY / rowH - 1);
        int last = Math.min(rowCount - 1,
                (scrollY + Math.max(0, viewportHeightPx))
                        / rowH + 1);
        if (focusedRow >= 0) {
            first = Math.min(first,
                    Math.max(0, focusedRow - 1));
            last = Math.max(last,
                    Math.min(rowCount - 1, focusedRow + 1));
        }
        if (last < first) last = first;
        return new int[] {first, last};
    }
}
