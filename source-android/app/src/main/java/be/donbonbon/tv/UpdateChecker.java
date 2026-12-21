package be.donbonbon.tv;

/**
 * Vérificateur de mise à jour (1.6.1) : logique pure, sans Android,
 * testable hors appareil.
 *
 * <p>Au lancement (au plus une fois par jour) ou sur demande, l'app
 * fait un simple GET public sur l'API GitHub des releases du dépôt
 * de distribution, sans compte ni jeton et sans envoyer aucune
 * donnée de l'utilisateur. Si le tag de la dernière release est plus
 * récent que la version installée, l'utilisateur peut télécharger
 * l'APK et l'installer par-dessus (confirmation Android toujours
 * requise : aucune installation silencieuse).
 */
public final class UpdateChecker {

    /** Dernière release du dépôt de distribution (API publique). */
    public static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/projet-in/aubier-galet-473185/releases/latest";

    /** Nom de l'asset APK dans chaque release. */
    public static final String ASSET_NAME = "donbonbon-tv.apk";

    /** Repli si l'asset n'est pas identifiable dans la réponse API. */
    public static final String FALLBACK_DOWNLOAD_URL =
            "https://github.com/projet-in/aubier-galet-473185"
                    + "/releases/latest/download/" + ASSET_NAME;

    /** Vérification automatique au plus une fois par jour. */
    public static final long AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;

    private UpdateChecker() {}

    /** Release lue depuis la réponse API (ou factice en test). */
    public static final class Release {
        public final String tag;          // ex. "v1.6.1"
        public final String version;      // ex. "1.6.1"
        public final String downloadUrl;  // asset APK validé ou repli
        public final long size;           // octets, -1 si inconnu

        public Release(String tag, String version, String downloadUrl, long size) {
            this.tag = tag;
            this.version = version;
            this.downloadUrl = downloadUrl;
            this.size = size;
        }
    }

    /**
     * Parse "v1.6.1", "1.6", "1.6.1-beta" en [1,6,1] / [1,6,0].
     * Rend null si le texte n'est pas une version numérique lisible.
     */
    public static int[] parseVersion(String text) {
        if (text == null) return null;
        String s = text.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int cut = s.length();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-' || c == '+' || c == ' ') { cut = i; break; }
        }
        s = s.substring(0, cut);
        if (s.isEmpty()) return null;
        String[] parts = s.split("\\.");
        if (parts.length == 0 || parts.length > 4) return null;
        int[] out = new int[3];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) return null;
            for (int j = 0; j < p.length(); j++) {
                if (!Character.isDigit(p.charAt(j))) return null;
            }
            try {
                long v = Long.parseLong(p);
                if (v > 100000) return null;
                if (i < 3) out[i] = (int) v;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    /** Version normalisée "1.6.1" depuis un tag, ou null. */
    public static String normalizeVersion(String text) {
        int[] v = parseVersion(text);
        if (v == null) return null;
        return v[0] + "." + v[1] + "." + v[2];
    }

    /** -1 / 0 / 1 ; une version illisible vaut 0.0.0. */
    public static int compareVersions(String a, String b) {
        int[] va = parseVersion(a);
        int[] vb = parseVersion(b);
        if (va == null) va = new int[3];
        if (vb == null) vb = new int[3];
        for (int i = 0; i < 3; i++) {
            if (va[i] != vb[i]) return va[i] < vb[i] ? -1 : 1;
        }
        return 0;
    }

    public static boolean isNewer(String candidate, String installed) {
        return parseVersion(candidate) != null
                && compareVersions(candidate, installed) > 0;
    }

    /** Vrai si la vérification automatique est due (24 h écoulées). */
    public static boolean autoCheckDue(long lastCheckMs, long nowMs) {
        if (lastCheckMs <= 0) return true;
        if (nowMs < lastCheckMs) return false; // horloge reculée : attendre
        return nowMs - lastCheckMs >= AUTO_CHECK_INTERVAL_MS;
    }

    /**
     * Faut-il proposer cette release ? Plus récente que l'installée et
     * pas déjà refusée (« Plus tard » mémorisé par version). Une
     * vérification manuelle ignore le refus, jamais l'ancienneté.
     */
    public static boolean shouldPrompt(String releaseVersion, String installedVersion,
                                       String dismissedVersion, boolean manual) {
        if (!isNewer(releaseVersion, installedVersion)) return false;
        if (manual) return true;
        String dismissed = normalizeVersion(dismissedVersion);
        return dismissed == null
                || compareVersions(releaseVersion, dismissed) != 0;
    }

    /**
     * URL de téléchargement acceptable : uniquement l'asset APK du
     * dépôt de distribution sur github.com en https. Toute autre URL
     * (réponse API inattendue ou altérée) retombe sur le repli connu.
     */
    public static String validatedDownloadUrl(String url) {
        if (url != null) {
            String u = url.trim();
            if (u.startsWith("https://github.com/projet-in/aubier-galet-473185"
                    + "/releases/download/")
                    && u.endsWith("/" + ASSET_NAME)) {
                return u;
            }
        }
        return FALLBACK_DOWNLOAD_URL;
    }

    /**
     * Lit tag_name + asset donbonbon-tv.apk (browser_download_url,
     * size) dans la réponse JSON de l'API GitHub. Parseur minimal
     * volontaire : pas de dépendance, champs cherchés par nom, échec
     * propre (null) si le tag est absent ou illisible.
     */
    public static Release parseReleaseJson(String json) {
        if (json == null || json.isEmpty()) return null;
        String tag = jsonString(json, "tag_name", 0);
        String version = normalizeVersion(tag);
        if (version == null) return null;

        String downloadUrl = null;
        long size = -1;
        int assetPos = json.indexOf("\"" + ASSET_NAME + "\"");
        if (assetPos >= 0) {
            // Bornes de l'objet asset : de son "name" à l'objet suivant
            // approximatif (l'API place size puis browser_download_url
            // après name dans le même objet).
            int windowEnd = Math.min(json.length(), assetPos + 4000);
            String window = json.substring(assetPos, windowEnd);
            downloadUrl = jsonString(window, "browser_download_url", 0);
            size = jsonLong(window, "size");
        }
        return new Release(tag.trim(), version,
                validatedDownloadUrl(downloadUrl), size);
    }

    /** Valeur chaîne de "key": "..." à partir de from, ou null. */
    static String jsonString(String json, String key, int from) {
        int k = json.indexOf("\"" + key + "\"", from);
        if (k < 0) return null;
        int colon = json.indexOf(':', k + key.length() + 2);
        if (colon < 0) return null;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= json.length() || json.charAt(i) != '"') return null;
        StringBuilder sb = new StringBuilder();
        for (i = i + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(++i);
                switch (n) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(
                                        json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                return null;
                            }
                        }
                        break;
                    default: sb.append(n); break; // \/ \" \\ etc.
                }
            } else if (c == '"') {
                return sb.toString();
            } else {
                sb.append(c);
            }
        }
        return null;
    }

    /** Valeur entière de "key": 123, ou -1. */
    static long jsonLong(String json, String key) {
        int k = json.indexOf("\"" + key + "\"");
        if (k < 0) return -1;
        int colon = json.indexOf(':', k + key.length() + 2);
        if (colon < 0) return -1;
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        int start = i;
        if (i < json.length() && json.charAt(i) == '-') i++;
        while (i < json.length() && Character.isDigit(json.charAt(i))) i++;
        if (i == start) return -1;
        try {
            return Long.parseLong(json.substring(start, i));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
