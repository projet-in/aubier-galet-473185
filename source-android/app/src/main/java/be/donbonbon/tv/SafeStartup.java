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
 * Règle 1.6.18 : au moindre doute (smartphone, boîtier/TV
 * leanback ou mode TV ou sans tactile, écran TV compact, mode
 * léger affiches = RAM faible), démarrage sûr = écran bloquant,
 * aucune reprise cache affichée, catalogue strictement
 * séquentiel (1 requête à la fois), aucun aperçu/lecteur/natif
 * avant la fin du catalogue.
 *
 * Révision 1.6.27 (bug Formuler : retour app = reconnexion +
 * catalogue bloquants malgré le cache, Retour pendant = tout
 * vide) : le cache est de nouveau lu et affiché d'abord, mais
 * séquentiel borné (un fil, avant le réseau), actualisation
 * différée puis séquentielle, aperçu en pause pendant
 * l'actualisation — le pic 1.6.18 (cache + parallèle + lecteur)
 * n'est pas réintroduit. Voir CatalogRestorePolicy.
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

    /** Reprise cache affichée avant connexion : oui partout
     *  depuis 1.6.27, mais lecture séquentielle bornée et
     *  actualisation séquentielle différée en mode sûr. */
    public static boolean cacheShownBeforeConnection(
            boolean safeStartup) {
        return true;
    }

    /** Écran bloquant au tout départ : seulement le temps de
     *  lire le cache quand aucun catalogue n'est en mémoire ;
     *  catalogue en mémoire = actualisation arrière-plan. */
    public static boolean blockingFromStart(boolean safeStartup,
                                            boolean hadCatalog) {
        return !hadCatalog;
    }
}
