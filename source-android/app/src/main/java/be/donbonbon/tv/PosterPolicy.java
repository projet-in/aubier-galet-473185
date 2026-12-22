package be.donbonbon.tv;

/**
 * Politique affiches Films/Séries (1.6.7 personnel / 1.7.4 store),
 * logique pure testable hors Android.
 *
 * Constat boîtier faible (Formuler Z10 SE, 2 Go) : construire 180
 * cartes et lancer le téléchargement de CHAQUE affiche dès
 * l'ouverture (décodage 200x300 ARGB, jusqu'à 1 Mio téléchargé par
 * affiche, 2 téléchargements simultanés, file de 48) saturait le
 * boîtier avant même le premier défilement.
 *
 * Mode léger automatique : boîtier TV (écran compact ou leanback)
 * avec peu de RAM, ou appareil déclaré low-RAM par Android. Un
 * smartphone/tablette récent garde les réglages normaux ; seul le
 * chargement paresseux (affiches visibles + petite marge) et la
 * déduplication des téléchargements s'appliquent partout, car ils
 * ne changent rien visuellement.
 */
public final class PosterPolicy {

    /** Seuil RAM totale « boîtier faible » : 2 Go annoncés donnent
     *  en pratique ~1,7 à 2,1 Gio visibles par Android. */
    static final long LOW_RAM_TOTAL_BYTES = 2_600_000_000L;

    public final boolean light;
    /** Décodage maximal d'une affiche de carte (px). */
    public final int posterWidth;
    public final int posterHeight;
    /** Décodage maximal d'un logo Direct (px). */
    public final int logoWidth;
    public final int logoHeight;
    /** Plafonds de téléchargement par image (octets). */
    public final int posterMaxBytes;
    public final int logoMaxBytes;
    /** Téléchargements simultanés et file d'attente bornée. */
    public final int threads;
    public final int queueCapacity;
    /** Caches mémoire (bitmap) et disque (fichiers) bornés. */
    public final int memoryCacheBytes;
    public final int diskCacheBytes;
    /** Fenêtre de cartes construites simultanément (recyclage
     *  1.6.27 : plus aucun plafond dur d'accès, tout le catalogue
     *  est atteignable au défilement ; seules les vues sont
     *  fenêtrées/recyclées). maxCards = taille de fenêtre. */
    public final int maxCards;
    public final int initialRows;
    public final int rowsPerAppend;
    /** Cartes construites par tranche horizontale (défilement
     *  tactile ou focus D-pad approchant le bord). */
    public final int cardsPerChunk;
    /** Cartes construites max par rangée avant recyclage des
     *  cartes éloignées (espaceur à gauche, reconstruction au
     *  retour). */
    public final int maxBuiltCardsPerRow;
    /** Rangées construites max simultanément (recyclage
     *  vertical par espaceurs de même hauteur). */
    public final int maxBuiltRows;
    /** Plafonds par rangée (voir CatalogRows). */
    public final int maxSpecial;
    public final int maxCategory;
    public final int maxSingle;
    /** Marge de préchargement autour de la zone visible. */
    public final int horizontalMarginCards;
    public final int verticalMarginDp;
    /** RGB_565 (2 octets/px, sans alpha) au lieu d'ARGB_8888. */
    public final boolean rgb565;
    /** Grande affiche : réutiliser le bitmap de carte/cache,
     *  ne jamais lancer un second téléchargement pour elle. */
    public final boolean heroReuseOnly;
    /** Délais réseau courts pour les images : un hôte mort ne doit
     *  pas bloquer l'unique fil de téléchargement du boîtier. */
    public final int connectTimeoutMs;
    public final int readTimeoutMs;

    private PosterPolicy(boolean light) {
        this.light = light;
        if (light) {
            posterWidth = 120;
            posterHeight = 180;
            logoWidth = 112;
            logoHeight = 80;
            posterMaxBytes = 384 * 1024;
            logoMaxBytes = 256 * 1024;
            threads = 1;
            queueCapacity = 16;
            memoryCacheBytes = 2 * 1024 * 1024;
            diskCacheBytes = 8 * 1024 * 1024;
            maxCards = 168;
            initialRows = 2;
            rowsPerAppend = 2;
            cardsPerChunk = 12;
            maxBuiltCardsPerRow = 36;
            maxBuiltRows = 7;
            maxSpecial = 14;
            // Aucun plafond d'accès (1.6.27) : rangées = tout le
            // catalogue filtré, vues fenêtrées/recyclées.
            maxCategory = Integer.MAX_VALUE;
            maxSingle = Integer.MAX_VALUE;
            horizontalMarginCards = 1;
            verticalMarginDp = 80;
            rgb565 = true;
            heroReuseOnly = true;
            connectTimeoutMs = 5000;
            readTimeoutMs = 8000;
        } else {
            posterWidth = 260;
            posterHeight = 390;
            logoWidth = 168;
            logoHeight = 120;
            posterMaxBytes = 1024 * 1024;
            logoMaxBytes = 1024 * 1024;
            // 1.6.33 : 1 seul téléchargement d'image à la fois,
            // smartphone compris (affiches souvent hébergées par
            // le fournisseur : ne pas concurrencer sa session).
            threads = 1;
            queueCapacity = 32;
            memoryCacheBytes = 6 * 1024 * 1024;
            diskCacheBytes = 16 * 1024 * 1024;
            maxCards = 288;
            cardsPerChunk = 20;
            maxBuiltCardsPerRow = 60;
            maxBuiltRows = 10;
            // Rendu incrémental aussi hors mode léger
            // (1.6.25) : 4 rangées d'abord, suite au
            // défilement/focus — la recherche ne construit
            // plus ~180 cartes d'un coup sur smartphone.
            initialRows = 4;
            rowsPerAppend = 4;
            maxSpecial = CatalogRows.MAX_SPECIAL;
            maxCategory = CatalogRows.MAX_CATEGORY;
            maxSingle = CatalogRows.MAX_SINGLE;
            horizontalMarginCards = 2;
            verticalMarginDp = 160;
            rgb565 = false;
            heroReuseOnly = false;
            connectTimeoutMs = 5000;
            readTimeoutMs = 8000;
        }
    }

    /**
     * @param totalRamBytes RAM totale vue par Android (0 = inconnue)
     * @param memoryClassMb classe mémoire de l'app (ActivityManager)
     * @param lowRamDevice  ActivityManager.isLowRamDevice()
     * @param compactTv     écran TV compact (CatalogLayout.compact)
     * @param leanback      fonction Android TV déclarée
     */
    public static PosterPolicy forDevice(long totalRamBytes,
                                         int memoryClassMb,
                                         boolean lowRamDevice,
                                         boolean compactTv,
                                         boolean leanback) {
        boolean tvLike = compactTv || leanback;
        boolean weakRam = totalRamBytes > 0
                ? totalRamBytes <= LOW_RAM_TOTAL_BYTES
                : memoryClassMb > 0 && memoryClassMb <= 192;
        boolean verySmallHeap = memoryClassMb > 0
                && memoryClassMb <= 128;
        boolean light = lowRamDevice
                || (tvLike && (weakRam || verySmallHeap));
        return new PosterPolicy(light);
    }

    /** Politique normale (smartphone/tablette), pour les tests. */
    public static PosterPolicy normal() {
        return new PosterPolicy(false);
    }

    /** Politique légère (boîtier faible), pour les tests. */
    public static PosterPolicy light() {
        return new PosterPolicy(true);
    }

    /**
     * Échantillonnage BitmapFactory (puissance de 2) : le plus
     * grand facteur qui laisse l'image décodée à au moins 3/4 de la
     * cible sur les deux axes, quand la source le permet. L'ancien
     * calcul exigeait la cible pleine après division, donc décodait
     * souvent bien au-delà de la taille utile (ex. source 600x900,
     * cible 200x300 : échantillon 2 = 300x450 au lieu de 150x225,
     * soit 4x les octets en ARGB).
     * L'appelant réduit ensuite exactement à la cible si besoin.
     */
    public static int sampleSize(int srcWidth, int srcHeight,
                                 int maxWidth, int maxHeight) {
        if (srcWidth <= 0 || srcHeight <= 0
                || maxWidth <= 0 || maxHeight <= 0) return 1;
        int sample = 1;
        while (srcWidth / (sample * 2) >= maxWidth * 3 / 4
                && srcHeight / (sample * 2) >= maxHeight * 3 / 4) {
            sample *= 2;
        }
        return sample;
    }

    /** Octets d'un bitmap décodé à la taille cible. */
    public int decodedPosterBytes() {
        return posterWidth * posterHeight * (rgb565 ? 2 : 4);
    }

    /**
     * Une carte doit-elle charger son affiche ? Vrai si elle
     * intersecte la zone visible élargie des marges. Coordonnées :
     * carte dans sa rangée horizontale (left/right) et rangée dans
     * le défilement vertical (top/bottom), en pixels.
     */
    public static boolean shouldLoad(int cardLeft, int cardRight,
                                     int rowTop, int rowBottom,
                                     int scrollX, int viewportWidth,
                                     int scrollY, int viewportHeight,
                                     int marginX, int marginY) {
        if (viewportWidth <= 0 || viewportHeight <= 0) return false;
        boolean horizontal = cardRight >= scrollX - marginX
                && cardLeft <= scrollX + viewportWidth + marginX;
        boolean vertical = rowBottom >= scrollY - marginY
                && rowTop <= scrollY + viewportHeight + marginY;
        return horizontal && vertical;
    }
}
