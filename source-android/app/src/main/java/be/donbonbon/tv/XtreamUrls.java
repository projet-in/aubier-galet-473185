package be.donbonbon.tv;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Construction des URL Xtream Codes. Classe pure, testable hors Android.
 *  Les URL produites peuvent contenir les identifiants de l'utilisateur :
 *  elles ne doivent jamais être journalisées ni affichées.
 *
 *  <p>Case « Utiliser des identifiants » décochée (2026-12-21) :
 *  username/password vides. L'URL saisie est alors utilisée telle
 *  quelle — adresse complète déjà fournie par le fournisseur
 *  (player_api.php?username=…&password=…) respectée sans rien
 *  ajouter d'autre que l'action demandée, ou serveur sans login si
 *  le panneau l'accepte (aucun paramètre username/password ajouté,
 *  segments /live/{id} sans identifiants). */
public final class XtreamUrls {

    private XtreamUrls() {}

    /** Normalise l'adresse serveur saisie : ajoute http:// si absent,
     *  retire le slash final, un éventuel suffixe /player_api.php,
     *  /get.php ou /xmltv.php (avec sa query), et toute query/fragment
     *  restant, pour ne garder que la base du serveur. */
    public static String normalizeServer(String server) {
        if (server == null) return "";
        String s = withScheme(server.trim());
        if (s.isEmpty()) return "";
        for (String suffix : new String[]{"/player_api.php", "/get.php",
                "/xmltv.php"}) {
            int i = s.indexOf(suffix);
            if (i >= 0) {
                s = s.substring(0, i);
                break;
            }
        }
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int f = s.indexOf('#');
        if (f >= 0) s = s.substring(0, f);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String withScheme(String s) {
        if (s == null || s.isEmpty()) return "";
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            return "http://" + s;
        }
        return s;
    }

    public static boolean isCleartext(String server) {
        return normalizeServer(server).startsWith("http://");
    }

    /** Paramètre de query présent dans l'URL saisie (décodé), ou "". */
    public static String queryParam(String url, String name) {
        if (url == null || name == null) return "";
        int q = url.indexOf('?');
        if (q < 0) return "";
        String query = url.substring(q + 1);
        int f = query.indexOf('#');
        if (f >= 0) query = query.substring(0, f);
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            if (name.equals(pair.substring(0, eq))) {
                try {
                    return URLDecoder.decode(pair.substring(eq + 1),
                            StandardCharsets.UTF_8.name());
                } catch (Exception e) {
                    return pair.substring(eq + 1);
                }
            }
        }
        return "";
    }

    /** L'URL saisie porte déjà username+password en paramètres. */
    public static boolean hasEmbeddedCredentials(String server) {
        return !queryParam(server, "username").isEmpty()
                && !queryParam(server, "password").isEmpty();
    }

    /** Identifiant effectif : champ saisi, sinon celui de l'URL complète. */
    private static String effectiveUser(String server, String user) {
        if (user != null && !user.trim().isEmpty()) return user.trim();
        return queryParam(server, "username");
    }

    private static String effectivePass(String server, String pass) {
        if (pass != null && !pass.isEmpty()) return pass;
        return queryParam(server, "password");
    }

    private static String enc(String v) {
        if (v == null || v.isEmpty()) return "";
        // Chemin rapide 1.6.12 : identifiants numériques Xtream
        // (cas dominant, dizaines de milliers d'URL par catalogue)
        // inchangés par URLEncoder, qui laisse [A-Za-z0-9.-*_].
        boolean plain = true;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '-'
                    || c == '*' || c == '_')) {
                plain = false;
                break;
            }
        }
        if (plain) return v;
        try {
            return URLEncoder.encode(v, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return v;
        }
    }

    /**
     * Préfixe d'URL de flux calculé une fois par catalogue
     * (1.6.12) : avant, normalizeServer + segment identifiants
     * étaient recalculés pour chaque chaîne/film. Le résultat est
     * identique à liveStreamUrl/vodStreamUrl moins « id.ext ».
     */
    public static String streamPrefix(String server, String user,
                                      String pass, boolean vod) {
        return normalizeServer(server) + (vod ? "/movie" : "/live")
                + credentialSegment(server, user, pass) + "/";
    }

    /** Comme {@link #enc(String)}, pour un identifiant de flux. */
    public static String encId(String id) {
        return enc(id);
    }

    /** Extension nettoyée, comme dans vodStreamUrl. */
    public static String cleanExt(String extension) {
        return cleanExtension(extension);
    }

    /** Ajoute un paramètre à une URL, sans doublon de même nom. */
    private static String appendParam(String url, String name, String value) {
        if (value == null || value.isEmpty()) return url;
        if (!queryParam(url, name).isEmpty()
                || url.contains("?" + name + "=")
                || url.contains("&" + name + "=")) {
            return url;
        }
        String sep = url.contains("?") ? "&" : "?";
        if (url.endsWith("?") || url.endsWith("&")) sep = "";
        return url + sep + enc(name) + "=" + enc(value);
    }

    public static String apiUrl(String server, String user, String pass, String action) {
        String raw = withScheme(server == null ? "" : server.trim());
        boolean explicit = (user != null && !user.trim().isEmpty())
                || (pass != null && !pass.isEmpty());
        if (!explicit && !raw.isEmpty()) {
            // Sans identifiants saisis : URL telle quelle si elle est
            // déjà complète, on n'ajoute que l'action demandée.
            if (raw.contains("/player_api.php")) {
                return appendParam(stripParam(raw, "action"), "action", action);
            }
            if (raw.contains("/get.php") || raw.contains("/xmltv.php")) {
                // Adresse complète d'un autre endpoint Xtream :
                // même serveur et mêmes paramètres, endpoint API.
                String api = raw.replace("/get.php", "/player_api.php")
                        .replace("/xmltv.php", "/player_api.php");
                api = stripParam(api, "type");
                api = stripParam(api, "output");
                return appendParam(stripParam(api, "action"), "action", action);
            }
            if (raw.contains("?") || raw.toLowerCase(java.util.Locale.ROOT)
                    .endsWith(".php")) {
                return appendParam(stripParam(raw, "action"), "action", action);
            }
        }
        String eu = effectiveUser(server, user);
        String ep = effectivePass(server, pass);
        String base = normalizeServer(server) + "/player_api.php";
        if (eu.isEmpty() && ep.isEmpty()) {
            // Xtream sans login : aucun username/password ajouté.
            return appendParam(base, "action", action);
        }
        base += "?username=" + enc(eu) + "&password=" + enc(ep);
        if (action != null && !action.isEmpty()) base += "&action=" + enc(action);
        return base;
    }

    private static String stripParam(String url, String name) {
        int q = url.indexOf('?');
        if (q < 0) return url;
        String head = url.substring(0, q);
        StringBuilder query = new StringBuilder();
        for (String pair : url.substring(q + 1).split("&")) {
            int eq = pair.indexOf('=');
            String key = eq > 0 ? pair.substring(0, eq) : pair;
            if (name.equals(key) || pair.isEmpty()) continue;
            if (query.length() > 0) query.append('&');
            query.append(pair);
        }
        return query.length() == 0 ? head : head + "?" + query;
    }

    /** URL API avec un paramètre supplémentaire (category_id, series_id…). */
    public static String apiUrl(String server, String user, String pass,
                                String action, String paramName, String paramValue) {
        String base = apiUrl(server, user, pass, action);
        if (paramName != null && !paramName.isEmpty()
                && paramValue != null && !paramValue.isEmpty()) {
            base = appendParam(base, paramName, paramValue);
        }
        return base;
    }

    public static String epgUrl(String server, String user, String pass) {
        String raw = withScheme(server == null ? "" : server.trim());
        boolean explicit = (user != null && !user.trim().isEmpty())
                || (pass != null && !pass.isEmpty());
        if (!explicit && raw.contains("/xmltv.php")) return raw;
        String eu = effectiveUser(server, user);
        String ep = effectivePass(server, pass);
        String base = normalizeServer(server) + "/xmltv.php";
        if (eu.isEmpty() && ep.isEmpty()) return base;
        return base + "?username=" + enc(eu) + "&password=" + enc(ep);
    }

    /** Segment /user/pass, ou vide en mode sans identifiants. */
    private static String credentialSegment(String server, String user,
                                            String pass) {
        String eu = effectiveUser(server, user);
        String ep = effectivePass(server, pass);
        if (eu.isEmpty() && ep.isEmpty()) return "";
        return "/" + enc(eu) + "/" + enc(ep);
    }

    public static String liveStreamUrl(String server, String user, String pass, String streamId) {
        return normalizeServer(server) + "/live"
                + credentialSegment(server, user, pass)
                + "/" + enc(streamId) + ".m3u8";
    }

    public static String liveStreamAltUrl(String server, String user, String pass, String streamId) {
        return normalizeServer(server) + "/live"
                + credentialSegment(server, user, pass)
                + "/" + enc(streamId) + ".ts";
    }

    public static String vodStreamUrl(String server, String user, String pass,
                                      String streamId, String extension) {
        String ext = cleanExtension(extension);
        return normalizeServer(server) + "/movie"
                + credentialSegment(server, user, pass)
                + "/" + enc(streamId) + "." + ext;
    }

    /** URL d'un épisode de série Xtream. Secret : ne jamais afficher. */
    public static String seriesEpisodeUrl(String server, String user, String pass,
                                          String episodeId, String extension) {
        String ext = cleanExtension(extension);
        return normalizeServer(server) + "/series"
                + credentialSegment(server, user, pass)
                + "/" + enc(episodeId) + "." + ext;
    }

    /**
     * URL de replay/timeshift Xtream, format documenté du protocole :
     * /timeshift/{user}/{pass}/{durée_minutes}/{AAAA-MM-JJ:HH-mm}/{stream_id}.ts
     * Sans identifiants, les segments user/pass sont omis.
     * L'heure de début est formatée dans le fuseau de l'appareil (les
     * panneaux Xtream interprètent en général l'heure locale du client).
     * Secret : ne jamais afficher ni journaliser.
     */
    public static String timeshiftUrl(String server, String user, String pass,
                                      int durationMinutes, long startMs,
                                      String streamId) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getDefault());
        String start = f.format(new java.util.Date(startMs));
        return normalizeServer(server) + "/timeshift"
                + credentialSegment(server, user, pass)
                + "/" + Math.max(1, durationMinutes) + "/" + start
                + "/" + enc(streamId) + ".ts";
    }

    private static String cleanExtension(String extension) {
        String ext = (extension == null || extension.trim().isEmpty())
                ? "mp4" : extension.trim();
        if (ext.startsWith(".")) ext = ext.substring(1);
        // Ne garder que des caractères d'extension plausibles.
        ext = ext.replaceAll("[^A-Za-z0-9]", "");
        return ext.isEmpty() ? "mp4" : ext;
    }
}
