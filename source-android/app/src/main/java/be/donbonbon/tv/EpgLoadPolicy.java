package be.donbonbon.tv;

/**
 * Politique de chargement EPG (1.6.43 / store 1.7.40),
 * logique pure testable hors Android.
 *
 * Avant : l'EPG n'était planifié que sur le chemin réseau
 * complet, différé de 15 s, puis ABANDONNÉ définitivement
 * si à cet instant l'aperçu jouait, le réseau était occupé,
 * le refroidissement courait, l'app n'était pas au premier
 * plan ou un chargement tournait — guide vide jusqu'à la
 * prochaine actualisation complète, sans aucun réessai ni
 * bouton. Le chemin cache seul et le catalogue déjà en
 * mémoire ne planifiaient rien du tout.
 *
 * Désormais : états explicites (absent / planifié /
 * chargement / chargé / échec réessayable / non fourni),
 * replanification bornée avec backoff quand les conditions
 * bloquent (jamais de boucle serrée, jamais d'abandon
 * silencieux : après {@link #MAX_AUTO_ATTEMPTS} reports,
 * état échec avec bouton Réessayer dans le guide), et
 * déclenchement à l'ouverture du guide si absent.
 * Le chargement lui-même reste sous le verrou fournisseur
 * (CatalogFetch.runExclusive) et ne part jamais pendant
 * une lecture/aperçu : sur panneau à 1 connexion, l'EPG
 * attend, mais il n'est plus perdu.
 */
public final class EpgLoadPolicy {

    private EpgLoadPolicy() {}

    public static final int ABSENT = 0;
    public static final int SCHEDULED = 1;
    public static final int LOADING = 2;
    public static final int LOADED = 3;
    /** Échec réseau/délai : réessayable (guide, bouton). */
    public static final int FAILED = 4;
    /** La source ne déclare pas de guide exploitable. */
    public static final int UNAVAILABLE = 5;

    /** Délai initial après catalogue : laisser l'aperçu et
     *  l'utilisateur démarrer avant la requête fournisseur. */
    public static final long INITIAL_DELAY_MS = 15_000L;
    /** Délai quand l'utilisateur ouvre le guide : court,
     *  il attend le guide, mais laisse un éventuel aperçu
     *  se couper proprement. */
    public static final long GUIDE_DELAY_MS = 500L;
    /** Reports automatiques maximum avant état échec
     *  (réessai explicite toujours possible). À 60 s de
     *  plafond, environ 35 minutes de reports bornés. */
    public static final int MAX_AUTO_ATTEMPTS = 40;
    /** Réessai à l'ouverture du guide après échec : au plus
     *  une tentative par minute, pas de martelage. */
    public static final long GUIDE_RETRY_MIN_INTERVAL_MS =
            60_000L;

    /**
     * Délai avant le prochain essai après {@code attempts}
     * reports déjà faits : 5 s, 10 s, 20 s, 30 s, 45 s puis
     * plafond 60 s. Jamais de boucle serrée sur le boîtier.
     */
    public static long deferDelayMs(int attempts) {
        if (attempts <= 0) return 5_000L;
        if (attempts == 1) return 10_000L;
        if (attempts == 2) return 20_000L;
        if (attempts == 3) return 30_000L;
        if (attempts == 4) return 45_000L;
        return 60_000L;
    }

    /** Encore un report automatique possible ? */
    public static boolean canAutoRetry(int attempts) {
        return attempts < MAX_AUTO_ATTEMPTS;
    }

    /**
     * Raison de report, ou "" si le chargement peut partir.
     * Codes stables pour le journal sanitisé (aucune URL,
     * aucun identifiant). Priorité : premier plan, catalogue,
     * réseau, lecture, refroidissement fournisseur.
     */
    public static String deferReason(boolean resumed,
                                     boolean catalogBlocking,
                                     boolean catalogBackground,
                                     boolean networkBusy,
                                     boolean previewPlaying,
                                     long cooldownRemainingMs) {
        if (!resumed) return "arriere-plan";
        if (catalogBlocking) return "catalogue-bloquant";
        if (catalogBackground) return "catalogue-arriere-plan";
        if (networkBusy) return "reseau-occupe";
        if (previewPlaying) return "apercu-lecture";
        if (cooldownRemainingMs > 0) return "refroidissement";
        return "";
    }

    /**
     * Peut-on planifier un chargement depuis cet état ?
     * Chargé/en cours/déjà planifié : non (dédoublonnage).
     * Échec : seulement sur demande explicite (ouverture du
     * guide throttlée ou bouton Réessayer). Non fourni :
     * seulement bouton Réessayer explicite (la source a pu
     * changer de déclaration après actualisation).
     */
    public static boolean canSchedule(int state,
                                      boolean explicitRetry) {
        switch (state) {
            case ABSENT:
                return true;
            case FAILED:
            case UNAVAILABLE:
                return explicitRetry;
            default:
                return false;
        }
    }

    /**
     * Ouverture du guide : déclencher si absent, ou réessayer
     * après échec si la dernière tentative date d'au moins
     * {@link #GUIDE_RETRY_MIN_INTERVAL_MS}. Non fourni :
     * pas de martelage à chaque ouverture (bouton dédié).
     */
    public static boolean triggerOnGuideOpen(int state,
                                             long lastAttemptMs,
                                             long nowMs) {
        if (state == ABSENT) return true;
        if (state == FAILED) {
            return lastAttemptMs <= 0
                    || nowMs - lastAttemptMs
                            >= GUIDE_RETRY_MIN_INTERVAL_MS;
        }
        return false;
    }

    /** Libellé d'état honnête pour titres/messages du guide. */
    public static String stateLabel(int state) {
        switch (state) {
            case SCHEDULED:
            case LOADING:
                return "Chargement du guide…";
            case FAILED:
                return "Guide en échec — Réessayer";
            case UNAVAILABLE:
                return "Guide non fourni par la source";
            case LOADED:
                return "";
            default:
                return "Guide non chargé";
        }
    }

    /**
     * Type d'erreur sanitisé pour le journal : code HTTP si
     * connu, sinon nom simple de classe. Jamais de message
     * (peut contenir une URL avec identifiants).
     */
    public static String errorType(Throwable error) {
        if (error == null) return "inconnu";
        if (error instanceof Net.HttpException) {
            return "http-" + ((Net.HttpException) error).code;
        }
        String name = error.getClass().getSimpleName();
        return name == null || name.isEmpty() ? "erreur" : name;
    }
}
