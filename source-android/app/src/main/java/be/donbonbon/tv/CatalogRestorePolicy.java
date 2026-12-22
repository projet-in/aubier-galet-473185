package be.donbonbon.tv;

/**
 * Restauration catalogue au (re)démarrage (1.6.27 / 1.7.24),
 * logique pure testable hors Android.
 *
 * Bug terrain Formuler : quitter/retour relançait reconnexion +
 * catalogue derrière l'écran bloquant malgré un cache local
 * complet (le démarrage sûr 1.6.18 ne lisait jamais le cache),
 * et Retour pendant ce rechargement annulait vers un catalogue
 * vide (chaînes/films/séries perdus à l'écran).
 *
 * Règle 1.6.27, sans réintroduire le pic mémoire 1.6.18
 * (cache affiché + 3 requêtes parallèles + aperçu/lecteur) :
 * 1. cache local lu d'abord, séquentiel borné, un seul fil,
 *    avant toute requête réseau ;
 * 2. cache utilisable (complet ou partiel intègre) affiché et
 *    utilisable immédiatement, quel que soit son âge, avec sa
 *    date dans le statut ;
 * 3. reconnexion + actualisation ensuite, en arrière-plan non
 *    destructif, différée brièvement après l'affichage sur
 *    boîtier faible, requêtes catalogue strictement
 *    séquentielles tant qu'un ancien catalogue est en mémoire,
 *    aperçu en pause pendant l'actualisation ;
 * 4. Retour pendant l'actualisation annule l'actualisation et
 *    conserve l'ancien catalogue affiché ; échec ou réponse
 *    vide conserve aussi l'ancien (jamais d'écran vide si un
 *    cache/ancien catalogue existe) ;
 * 5. écran bloquant seulement s'il n'y a ni catalogue en
 *    mémoire ni cache utilisable (premier chargement), ou si
 *    l'utilisateur a désactivé la reprise (fraîcheur 0) — dans
 *    ce dernier cas le cache reste le repli de Retour/échec.
 */
public final class CatalogRestorePolicy {

    public enum Mode {
        /** Cache affiché, actualisation arrière-plan. */
        SHOW_CACHE_REFRESH_BACKGROUND,
        /** Cache affiché, actualisation différée + séquentielle
         *  (boîtier faible / démarrage sûr). */
        SHOW_CACHE_REFRESH_DEFERRED_SEQUENTIAL,
        /** Catalogue déjà en mémoire : actualisation arrière-plan
         *  non destructive (bouton Actualiser). */
        KEEP_MEMORY_REFRESH_BACKGROUND,
        /** Reprise désactivée par l'utilisateur : bloquant, mais
         *  cache appliqué en repli (Retour/échec le révèle). */
        BLOCKING_CACHE_FALLBACK_ONLY,
        /** Ni mémoire ni cache : premier chargement bloquant. */
        BLOCKING_NO_CACHE
    }

    private CatalogRestorePolicy() {}

    public static Mode decide(boolean hadCatalogInMemory,
                              boolean usableCache,
                              boolean restoreEnabled,
                              boolean safeStartup) {
        if (hadCatalogInMemory) {
            return Mode.KEEP_MEMORY_REFRESH_BACKGROUND;
        }
        if (!usableCache) return Mode.BLOCKING_NO_CACHE;
        if (!restoreEnabled) {
            return Mode.BLOCKING_CACHE_FALLBACK_ONLY;
        }
        return safeStartup
                ? Mode.SHOW_CACHE_REFRESH_DEFERRED_SEQUENTIAL
                : Mode.SHOW_CACHE_REFRESH_BACKGROUND;
    }

    /** L'ancien catalogue doit-il être affiché/utilisable
     *  pendant l'actualisation ? */
    public static boolean showOldCatalog(Mode mode) {
        return mode == Mode.SHOW_CACHE_REFRESH_BACKGROUND
                || mode == Mode.SHOW_CACHE_REFRESH_DEFERRED_SEQUENTIAL
                || mode == Mode.KEEP_MEMORY_REFRESH_BACKGROUND;
    }

    /** Délai avant de lancer le réseau après affichage du cache
     *  (laisser l'interface se poser / le GC respirer sur
     *  boîtier faible) ; 0 sinon. Annulable pendant l'attente. */
    public static long refreshDelayMs(Mode mode,
                                      boolean safeStartup) {
        if (mode == Mode.SHOW_CACHE_REFRESH_DEFERRED_SEQUENTIAL) {
            return 700L;
        }
        if (mode == Mode.KEEP_MEMORY_REFRESH_BACKGROUND
                && safeStartup) {
            return 300L;
        }
        return 0L;
    }

    /** Requêtes catalogue simultanées : 1 dès qu'un ancien
     *  catalogue est en mémoire (pic = ancien + nouveau) ou en
     *  démarrage sûr ; parallèle seulement sans repli sur
     *  appareil non faible. */
    public static int refreshParallelism(boolean safeStartup,
                                         boolean oldCatalogInMemory,
                                         int parallelRequests) {
        return (safeStartup || oldCatalogInMemory)
                ? 1 : Math.max(1, parallelRequests);
    }

    /**
     * Parallélisme adaptatif connexion/catalogue (1.6.29) :
     * sections indépendantes en parallèle borné selon la
     * mémoire réelle, sans réintroduire le pic Formuler 2 Go
     * (ancien catalogue + nouveau + requêtes).
     * <ul>
     *   <li>appareil faible / démarrage sûr : 1 toujours
     *       (1.6.30 : le 2 au premier chargement de la 1.6.29
     *       ouvrait deux gros flux simultanés sur Formuler
     *       2 Go vers un panneau à 1 connexion, qui les
     *       mettait en attente jusqu'aux réessais) ;</li>
     *   <li>appareil normal : 2 en actualisation (ancien
     *       catalogue conservé), 3 au premier chargement,
     *       4 si grosse mémoire (classe >= 256 Mio ou
     *       RAM >= 6 Gio).</li>
     * </ul>
     */
    public static int adaptiveParallelism(boolean safeStartup,
                                          boolean oldCatalogInMemory,
                                          long totalRamBytes,
                                          int memoryClassMb) {
        boolean weak = safeStartup
                || (totalRamBytes > 0
                        && totalRamBytes <= 2_600_000_000L)
                || (memoryClassMb > 0 && memoryClassMb <= 128);
        if (weak) return 1;
        if (oldCatalogInMemory) return 2;
        return (memoryClassMb >= 256
                || totalRamBytes >= 6_000_000_000L) ? 4 : 3;
    }

    /** Une section fraîchement reçue vide ne remplace jamais
     *  une section ancienne non vide (réponse vide/partielle du
     *  fournisseur ≠ catalogue réellement vidé à l'écran). */
    public static boolean keepOldSection(int newSize, int oldSize) {
        return newSize <= 0 && oldSize > 0;
    }
}
