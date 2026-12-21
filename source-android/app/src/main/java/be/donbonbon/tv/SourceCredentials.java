package be.donbonbon.tv;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Logique pure (testable hors Android) de la case
 * « Utiliser des identifiants » du formulaire de source.
 *
 * <p>Règles (ajout David, 2026-12-21) : nom + URL toujours présents ;
 * case décochée par défaut en création, champs identifiant/mot de
 * passe alors masqués, désactivés et non requis, URL utilisée telle
 * quelle ; case cochée = identifiant et mot de passe requis.
 * En modification, la case reflète l'état enregistré ; décocher
 * efface les identifiants à l'enregistrement. Les anciennes sources
 * (sans le champ {@code useCredentials}) avec identifiants restent
 * cochées et fonctionnelles.
 */
public final class SourceCredentials {

    private SourceCredentials() {}

    /** Au moins un des deux champs est renseigné. */
    public static boolean hasAnyCredentials(String username, String password) {
        return (username != null && !username.trim().isEmpty())
                || (password != null && !password.isEmpty());
    }

    /**
     * État de la case pour une source relue du stockage.
     * {@code stored == null} = ancienne source sans le champ :
     * cochée si des identifiants étaient enregistrés (compatibilité
     * ascendante), décochée sinon.
     */
    public static boolean resolveUseCredentials(Boolean stored,
                                                String username,
                                                String password) {
        if (stored != null) return stored;
        return hasAnyCredentials(username, password);
    }

    /** Cochée = les deux champs sont requis ; décochée = rien requis. */
    public static boolean credentialsValid(boolean useCredentials,
                                           String username, String password) {
        if (!useCredentials) return true;
        return username != null && !username.trim().isEmpty()
                && password != null && !password.isEmpty();
    }

    /** Identifiant à enregistrer : effacé si la case est décochée. */
    public static String effectiveUsername(boolean useCredentials,
                                           String username) {
        if (!useCredentials || username == null) return "";
        return username.trim();
    }

    /** Mot de passe à enregistrer : effacé si la case est décochée. */
    public static String effectivePassword(boolean useCredentials,
                                           String password) {
        if (!useCredentials || password == null) return "";
        return password;
    }

    /**
     * URL de playlist M3U à récupérer. Sans identifiants (ou URL déjà
     * complète avec {@code username=}) : telle quelle. Avec
     * identifiants sur un endpoint Xtream {@code get.php} sans
     * paramètres : username/password ajoutés en paramètres, comme
     * l'attend ce type de serveur. Sinon l'URL reste telle quelle et
     * l'authentification passe par l'en-tête HTTP Basic
     * (voir {@link #basicAuthHeaderFor}).
     */
    public static String m3uFetchUrl(String url, boolean useCredentials,
                                     String username, String password) {
        if (url == null) return "";
        String u = url.trim();
        if (!useCredentials || !credentialsValid(true, username, password)) {
            return u;
        }
        if (u.contains("username=")) return u;
        String path = u;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        if (!path.toLowerCase(java.util.Locale.ROOT).endsWith("/get.php")) {
            return u;
        }
        String sep = u.contains("?") ? "&" : "?";
        return u + sep + "username=" + enc(username.trim())
                + "&password=" + enc(password);
    }

    /**
     * En-tête {@code Authorization: Basic …} pour récupérer une
     * playlist M3U protégée par identifiants, ou {@code null} si la
     * case est décochée, si les champs sont incomplets, ou si l'URL
     * porte déjà ses identifiants (paramètre {@code username=} ou
     * endpoint {@code get.php} géré par {@link #m3uFetchUrl}).
     * L'en-tête ne doit être envoyé qu'à l'adresse saisie par
     * l'utilisateur (voir {@link #sameHost} pour l'EPG).
     */
    public static String basicAuthHeaderFor(String url,
                                            boolean useCredentials,
                                            String username,
                                            String password) {
        if (!useCredentials || !credentialsValid(true, username, password)) {
            return null;
        }
        String u = url == null ? "" : url.trim();
        if (u.contains("username=")) return null;
        String path = u;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        if (path.toLowerCase(java.util.Locale.ROOT).endsWith("/get.php")) {
            return null;
        }
        String raw = username.trim() + ":" + password;
        return "Basic " + base64(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** Même hôte (insensible à la casse) entre deux URL, sinon false. */
    public static boolean sameHost(String a, String b) {
        String ha = hostOf(a);
        String hb = hostOf(b);
        return ha != null && ha.equalsIgnoreCase(hb);
    }

    private static String hostOf(String url) {
        if (url == null) return null;
        try {
            String u = url.trim();
            if (!u.contains("://")) u = "http://" + u;
            return new URI(u).getHost();
        } catch (Exception e) {
            return null;
        }
    }

    private static String enc(String v) {
        try {
            return URLEncoder.encode(v == null ? "" : v,
                    StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return v == null ? "" : v;
        }
    }

    /** Base64 standard, sans dépendance Android (minSdk 24). */
    static String base64(byte[] data) {
        final char[] table = ("ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                + "abcdefghijklmnopqrstuvwxyz0123456789+/").toCharArray();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            out.append(table[b0 >>> 2]);
            out.append(table[((b0 & 0x03) << 4) | (b1 >>> 4)]);
            out.append(i + 1 < data.length
                    ? table[((b1 & 0x0F) << 2) | (b2 >>> 6)] : '=');
            out.append(i + 2 < data.length ? table[b2 & 0x3F] : '=');
        }
        return out.toString();
    }
}
