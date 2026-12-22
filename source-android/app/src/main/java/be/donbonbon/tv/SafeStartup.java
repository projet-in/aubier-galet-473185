package be.donbonbon.tv;

/**
 * Démarrage sûr connexion/catalogue (1.6.18 personnel /
 * 1.7.15 store), logique pure testable hors Android.
 *
 * Retour David 2026-12-22 : le Formuler Z10 SE (2 Go) plante
 * à la connexion serveur en 1.6.17, alors que le smartphone
 * est parfait depuis le repli 1.6.13/1.6.14. Différence
 * restante entre les deux chemins : le smartphone chargeait
 * en séquentiel strict derrière l'écran bloquant, sans
 * reprise cache affichée ; le boîtier gardait la reprise
 * rapide (cache complet affiché + reconnexion/actualisation
 * en arrière-plan) et le catalogue Xtream en parallèle
 * (3 requêtes), soit deux catalogues complets en mémoire en
 * même temps sur l'appareil le plus faible. La 1.6.17 a en
 * plus rendu la bibliothèque native FFmpeg réellement
 * chargeable (lib/<abi>/), ce qui alourdit encore tout
 * démarrage de lecteur concurrent.
 *
 * Règle : au moindre doute (smartphone, boîtier/TV leanback
 * ou mode TV ou sans tactile, écran TV compact, mode léger
 * affiches = RAM faible), démarrage sûr = écran bloquant,
 * aucune reprise cache lue ni affichée avant la connexion,
 * catalogue strictement séquentiel (1 requête à la fois),
 * aucun aperçu, aucun lecteur, aucune bibliothèque native
 * avant la fin du catalogue. Seule une tablette tactile
 * non légère garde la reprise rapide et le parallélisme.
 * Si la détection elle-même échoue, l'appelant doit traiter
 * l'appareil comme sûr (doute = sûr).
 */
public final class SafeStartup {

    private SafeStartup() {}

    public static boolean safeStartup(boolean phone,
                                      boolean leanback,
                                      boolean televisionUiMode,
                                      boolean touchscreenNotouch,
                                      boolean compactTv,
                                      boolean lightPosterPolicy) {
        return phone || leanback || televisionUiMode
                || touchscreenNotouch || compactTv
                || lightPosterPolicy;
    }

    /** Requêtes catalogue simultanées : 1 en mode sûr. */
    public static int catalogParallelism(boolean safeStartup,
                                         int parallelRequests) {
        return safeStartup ? 1
                : Math.max(1, parallelRequests);
    }

    /** Reprise cache affichée avant connexion : jamais en sûr. */
    public static boolean cacheShownBeforeConnection(
            boolean safeStartup) {
        return !safeStartup;
    }

    /** Écran bloquant dès le départ en mode sûr (ou si un
     *  catalogue est déjà en mémoire : actualisation). */
    public static boolean blockingFromStart(boolean safeStartup,
                                            boolean hadCatalog) {
        return safeStartup || hadCatalog;
    }
}
