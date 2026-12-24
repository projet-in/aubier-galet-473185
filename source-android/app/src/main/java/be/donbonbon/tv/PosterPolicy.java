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
            // 1.6.37 : 384 Kio rejetait les affiches
            // originales > 384 Kio (fréquentes hors TMDB
            // redimensionné, voir imageUrlFor) : échec
            // définitif en session, initiales. 1 Mio borné,
            // cache disque en JPEG réduit (MainActivity).
            posterMaxBytes = 1024 * 1024;
            logoMaxBytes = 256 * 1024;
            // 1.6.37 : 4 téléchargements bornés. À 2 fils,
            // un hôte lent (délais 4+6 s) occupait la moitié
            // de la capacité et les affiches visibles
            // attendaient derrière la marge : initiales
            // partout, quelques affiches seulement (photos
            // boîtier 2026-12-23). Décodage 120x180 RGB_565
            // bon marché, concurrence réseau bornée.
            threads = 4;
            queueCapacity = 48;
            memoryCacheBytes = 3 * 1024 * 1024;
            diskCacheBytes = 32 * 1024 * 1024;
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
            connectTimeoutMs = 4000;
            readTimeoutMs = 6000;
        } else {
            posterWidth = 260;
            posterHeight = 390;
            logoWidth = 168;
            logoHeight = 120;
            posterMaxBytes = 2 * 1024 * 1024;
            logoMaxBytes = 1024 * 1024;
            // 1.6.37 : 4 fils bornés aussi hors mode léger.
            threads = 4;
            queueCapacity = 64;
            memoryCacheBytes = 8 * 1024 * 1024;
            diskCacheBytes = 64 * 1024 * 1024;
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

    /** Priorités de file affiches (1.6.36) : focus/fiche
     *  d'abord, visibles ensuite, marge en dernier. */
    public static final int PRIORITY_FOCUS = 0;
    public static final int PRIORITY_VISIBLE = 1;
    public static final int PRIORITY_MARGIN = 2;

    /** Initiales du placeholder immédiat (avant affiche) :
     *  1 à 2 lettres du titre, jamais vide. */
    public static String initials(String name) {
        if (name == null) return "?";
        StringBuilder out = new StringBuilder();
        for (String word : name.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            char ch = word.charAt(0);
            if (!Character.isLetterOrDigit(ch)) continue;
            out.append(Character.toUpperCase(ch));
            if (out.length() >= 2) break;
        }
        return out.length() == 0 ? "?" : out.toString();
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

    // ---- URLs affiches (1.6.37 / 1.7.34) ----
    // Causes d'initiales constatées/possibles sur boîtier :
    // URL TMDB "original" énorme (> plafond), http redirigé
    // https non suivi par HttpURLConnection entre protocoles
    // (Net suit désormais), URL sans schéma ("//hôte/…" ou
    // "image.tmdb.org/…"), espaces, échec transitoire
    // mémorisé sans réessai. Normalisation pure ci-dessous.

    /** URL chargeable après normalisation ("" = aucune). */
    public static String imageUrlFor(String raw, int maxWidth) {
        if (raw == null) return "";
        String u = raw.trim();
        if (u.length() >= 2
                && ((u.startsWith("\"") && u.endsWith("\""))
                        || (u.startsWith("'") && u.endsWith("'")))) {
            u = u.substring(1, u.length() - 1).trim();
        }
        if (u.isEmpty()) return "";
        u = u.replace(" ", "%20");
        String lower = u.toLowerCase(java.util.Locale.ROOT);
        if (u.startsWith("//")) {
            u = "https:" + u;
        } else if (!lower.startsWith("http://")
                && !lower.startsWith("https://")) {
            // Hôte sans schéma ("image.tmdb.org/t/p/…",
            // "www.exemple.fr/a.jpg") : https par défaut.
            // Chemin relatif seul ("/a.jpg") : non résoluble
            // ici, l'appelant peut le résoudre sur la source.
            int slash = u.indexOf('/');
            String host = slash < 0 ? u : u.substring(0, slash);
            if (host.contains(".") && !host.contains("..")
                    && slash > 0) {
                u = "https://" + u;
            } else {
                return "";
            }
        }
        // TMDB : servir la taille utile, pas "original"
        // (souvent > 1 Mio pour une carte 120 px) ni w500.
        String lu = u.toLowerCase(java.util.Locale.ROOT);
        int tmdb = lu.indexOf("image.tmdb.org/t/p/");
        if (tmdb >= 0) {
            int sizeStart = tmdb + "image.tmdb.org/t/p/".length();
            int sizeEnd = u.indexOf('/', sizeStart);
            if (sizeEnd > sizeStart) {
                String size = maxWidth <= 100 ? "w92"
                        : maxWidth <= 220 ? "w185"
                        : maxWidth <= 342 ? "w342" : "w500";
                u = "https://image.tmdb.org/t/p/" + size
                        + u.substring(sizeEnd);
            }
        }
        return u;
    }

    public static boolean isLoadableImageUrl(String raw) {
        return !imageUrlFor(raw, 185).isEmpty();
    }

    /** Variantes fallback (1.6.38), ordre borné : URL
     *  normalisée, autre schéma, TMDB plus petit. */
    public static java.util.List<String> imageVariants(
            String raw, int maxWidth) {
        java.util.LinkedHashSet<String> out =
                new java.util.LinkedHashSet<>();
        String base = imageUrlFor(raw, maxWidth);
        if (base.isEmpty()) return new java.util.ArrayList<>(out);
        out.add(base);
        if (base.startsWith("https://")) {
            out.add("http://" + base.substring(8));
        } else if (base.startsWith("http://")) {
            out.add("https://" + base.substring(7));
        }
        if (base.contains("image.tmdb.org/t/p/")) {
            out.add(imageUrlFor(base.replaceFirst(
                    "/t/p/[^/]+/", "/t/p/w92/"), 92));
            out.add(imageUrlFor(base.replaceFirst(
                    "/t/p/[^/]+/", "/t/p/w185/"), 185));
        }
        out.remove("");
        return new java.util.ArrayList<>(out);
    }

    /** Raisons d'échec affiche, journal sanitisé (aucune
     *  URL/hôte) : compteurs par raison seulement. */
    public static String failureReason(Throwable error,
                                       int httpCode,
                                       boolean tooLarge,
                                       boolean decodeFailed) {
        if (tooLarge) return "trop-grande";
        if (decodeFailed) return "decodage";
        if (httpCode == 404 || httpCode == 410) return "http-404";
        if (httpCode == 429) return "http-429";
        if (httpCode >= 500) return "http-5xx";
        if (httpCode >= 300 && httpCode < 400) return "redirection";
        if (httpCode >= 400) return "http-4xx";
        if (error instanceof java.net.SocketTimeoutException) {
            return "delai";
        }
        if (error instanceof java.net.UnknownHostException) {
            return "dns";
        }
        if (error instanceof javax.net.ssl.SSLException) {
            return "ssl";
        }
        if (error instanceof java.net.ConnectException) {
            return "connexion";
        }
        return "reseau";
    }

    /**
     * Délai avant réessai d'une affiche en échec : jamais
     * définitif en session. Transitoire : 2 s, 8 s, 30 s
     * puis 2 min ; 404/décodage/trop-grande : plus long
     * (30 s, 2 min, 10 min) mais réessayé (le serveur ou
     * l'URL peuvent se corriger, nouvelle session = neuf).
     * 429 : Retry-After serveur borné.
     */
    public static long retryDelayMs(String reason, int attempt,
                                    long retryAfterMs) {
        int a = Math.max(1, attempt);
        if ("http-429".equals(reason) && retryAfterMs > 0) {
            return Math.min(Math.max(retryAfterMs, 2_000L),
                    120_000L);
        }
        boolean slow = "http-404".equals(reason)
                || "decodage".equals(reason)
                || "trop-grande".equals(reason);
        if (slow) {
            return a == 1 ? 30_000L : a == 2 ? 120_000L
                    : 600_000L;
        }
        return a == 1 ? 1_000L : a == 2 ? 4_000L
                : a == 3 ? 30_000L : 120_000L;
    }

    /** Ligne journal affiches sanitisée : compteurs et
     *  raisons seulement, jamais d'URL ni d'hôte. */
    public static String statsLogLine(long requested,
            long memoryHits, long diskHits, long networkOk,
            long deferred, long retries,
            java.util.Map<String, Long> failuresByReason,
            int queueSize, int inFlight) {
        StringBuilder sb = new StringBuilder("affiches");
        sb.append(" demandees=").append(requested)
          .append(" cache_memoire=").append(memoryHits)
          .append(" cache_disque=").append(diskHits)
          .append(" reseau_ok=").append(networkOk)
          .append(" differees=").append(deferred)
          .append(" reessais=").append(retries)
          .append(" file=").append(queueSize)
          .append(" en_cours=").append(inFlight);
        if (failuresByReason != null) {
            java.util.List<String> reasons =
                    new java.util.ArrayList<>(
                            failuresByReason.keySet());
            java.util.Collections.sort(reasons);
            for (String reason : reasons) {
                sb.append(" echec_").append(reason).append('=')
                  .append(failuresByReason.get(reason));
            }
        }
        return sb.toString();
    }
}
