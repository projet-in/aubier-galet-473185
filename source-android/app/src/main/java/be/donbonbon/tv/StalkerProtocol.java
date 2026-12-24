package be.donbonbon.tv;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Protocole Stalker / Ministra (portail MAG, activation par
 * adresse MAC, sans identifiant ni mot de passe), logique
 * pure testable hors Android avec réponses simulées (mocks).
 *
 * <p>Protocole standard {@code stalker_portal} :
 * {@code server/load.php?type=stb&action=handshake} (cookie
 * {@code mac=…}, en-têtes MAG) rend un jeton, puis
 * {@code get_profile} vérifie que la MAC est activée,
 * {@code type=itv} genres/chaînes, {@code type=vod|series}
 * catégories + {@code get_ordered_list} paginé, lecture par
 * {@code create_link} (le {@code cmd} du catalogue n'est pas
 * directement jouable), EPG par {@code get_epg_info}.
 *
 * <p>Erreurs distinguées : portail non standard (réponse sans
 * objet {@code js}, adresse qui n'est pas un portail
 * Stalker/Ministra) contre MAC refusée/non activée (portail
 * reconnu, profil absent ou désactivé).
 */
public final class StalkerProtocol {

    public static final String TYPE = "stalker";
    public static final String USER_AGENT =
            "Mozilla/5.0 (QtEmbedded; U; Linux; C) "
                    + "AppleWebKit/533.3 (KHTML, like Gecko) "
                    + "MAG250 stbapp ver: 2 rev: 250 Safari/533.3";
    public static final String X_USER_AGENT =
            "Model: MAG250; Link: Ethernet";

    public enum ErrorKind { NON_STANDARD, MAC_REFUSED,
        LOGIN_REQUIRED, LINK_REFUSED }

    public static class ProtocolException extends Exception {
        public final ErrorKind kind;
        public ProtocolException(ErrorKind kind, String message) {
            super(message);
            this.kind = kind;
        }
    }

    private StalkerProtocol() {}

    // ---------------------------------------------------------- MAC

    /** Normalise une MAC saisie (AA-BB-…, aabbccddeeff,
     *  AA:BB:…) en AA:BB:CC:DD:EE:FF, ou "" si invalide. */
    public static String normalizeMac(String raw) {
        if (raw == null) return "";
        String hex = raw.trim().replaceAll("[^0-9A-Fa-f]", "");
        if (hex.length() != 12) return "";
        hex = hex.toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(17);
        for (int i = 0; i < 12; i += 2) {
            if (i > 0) sb.append(':');
            sb.append(hex, i, i + 2);
        }
        String mac = sb.toString();
        return isUsableMac(mac) ? mac : "";
    }

    /** MAC utilisable : ni nulle, ni diffusion, ni le
     *  placeholder Android 02:00:00:00:00:00 (Wi-Fi depuis
     *  Android 6 : la vraie MAC n'est pas lisible). */
    public static boolean isUsableMac(String mac) {
        if (mac == null) return false;
        String m = mac.trim().toUpperCase(Locale.ROOT);
        return m.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")
                && !"00:00:00:00:00:00".equals(m)
                && !"FF:FF:FF:FF:FF:FF".equals(m)
                && !"02:00:00:00:00:00".equals(m);
    }

    public static String formatMacBytes(byte[] bytes) {
        if (bytes == null || bytes.length != 6) return "";
        StringBuilder sb = new StringBuilder(17);
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format(Locale.ROOT, "%02X",
                    bytes[i] & 0xFF));
        }
        String mac = sb.toString();
        return isUsableMac(mac) ? mac : "";
    }

    // ------------------------------------------------- Adresse portail

    /**
     * Adresses {@code load.php} candidates depuis l'adresse
     * de portail saisie, de la plus probable à la moins :
     * {@code …/stalker_portal/c/} → {@code …/stalker_portal/
     * server/load.php} ; {@code http://hôte:port/c/} →
     * {@code /server/load.php} puis
     * {@code /stalker_portal/server/load.php} ; adresse déjà
     * en {@code load.php} = telle quelle ; hôte nu =
     * {@code /stalker_portal/server/load.php} puis
     * {@code /server/load.php}. Le client essaie le handshake
     * sur chaque candidate : seule une réponse Stalker
     * valide (jeton) retient l'adresse.
     */
    public static List<String> loadPhpCandidates(String portalUrl) {
        List<String> out = new ArrayList<>();
        if (portalUrl == null) return out;
        String u = portalUrl.trim();
        if (u.isEmpty()) return out;
        if (!u.contains("://")) u = "http://" + u;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int hash = u.indexOf('#');
        if (hash >= 0) u = u.substring(0, hash);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        String lower = u.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".php")) {
            // load.php canonique ou portal.php (alias très
            // répandu des panneaux revendeurs) : tel quel.
            out.add(u);
            return out;
        }
        int sp = lower.indexOf("/stalker_portal");
        if (sp >= 0) {
            String base = u.substring(0, sp);
            out.add(base + "/stalker_portal/server/load.php");
            out.add(base + "/stalker_portal/portal.php");
            out.add(base + "/server/load.php");
            out.add(base + "/portal.php");
            return dedupe(out);
        }
        if (lower.endsWith("/c")) {
            String parent = u.substring(0, u.length() - 2);
            out.add(parent + "/server/load.php");
            out.add(parent + "/portal.php");
            out.add(parent + "/stalker_portal/server/load.php");
            out.add(parent + "/stalker_portal/portal.php");
            return dedupe(out);
        }
        // Hôte nu ou chemin quelconque : installations
        // standard (sous-dossier stalker_portal, racine,
        // alias portal.php des panneaux revendeurs).
        out.add(u + "/stalker_portal/server/load.php");
        out.add(u + "/server/load.php");
        out.add(u + "/portal.php");
        out.add(u + "/stalker_portal/portal.php");
        return dedupe(out);
    }

    /** Origine (schéma + hôte) d'une adresse, pour absolutiser
     *  les logos relatifs du portail. */
    public static String originOf(String url) {
        if (url == null) return "";
        String u = url.trim();
        int scheme = u.indexOf("://");
        if (scheme < 0) return "";
        int slash = u.indexOf('/', scheme + 3);
        return slash < 0 ? u : u.substring(0, slash);
    }

    public static String absolutize(String origin, String value) {
        if (value == null) return "";
        String v = value.trim();
        if (v.isEmpty() || v.startsWith("http://")
                || v.startsWith("https://")) return v;
        if (v.startsWith("//")) {
            String scheme = origin.contains("://")
                    ? origin.substring(0, origin.indexOf("://"))
                    : "http";
            return scheme + ":" + v;
        }
        if (v.startsWith("/")) return origin + v;
        return origin + "/" + v;
    }

    // ------------------------------------------------------- Requêtes

    private static List<String> dedupe(List<String> in) {
        List<String> out = new ArrayList<>();
        for (String s : in) if (!out.contains(s)) out.add(s);
        return out;
    }

    /** Préfixe MAC virtuelle portail (MyTVOnline/MAG) :
     *  00:1A:79 (Infomir, MyTVOnline 2) ou 00:1E:B8
     *  (Formuler récent). Toute autre MAC est souvent
     *  rejetée d'office par la validation du portail. */
    public static boolean isPortalMacPrefix(String mac) {
        String m = normalizeMac(mac);
        return m.startsWith("00:1A:79:") || m.startsWith("00:1E:B8:");
    }

    /** Numéro de série déterministe dérivé de la MAC
     *  (convention émulateurs MAG : md5(MAC)[0..13) maj.).
     *  device_id/device_id2 restent VIDES volontairement :
     *  le portail épingle la première valeur non vide à la
     *  MAC pour toujours ; en inventer une verrouillerait
     *  MyTVOnline (conflit d'appareil permanent). */
    public static String derivedSn(String mac) {
        return hashHex("MD5", normalizeMac(mac)).substring(0, 13);
    }

    public static String sha1Hex(String value) {
        return hashHex("SHA-1", value == null ? "" : value)
                .toLowerCase(Locale.ROOT);
    }

    private static String hashHex(String algo, String value) {
        try {
            byte[] digest = java.security.MessageDigest
                    .getInstance(algo).digest(
                            value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02X",
                        b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return "00000000000000000000000000000000";
        }
    }

    /** Jeton client (variante handshake de certains
     *  panneaux : token aléatoire 32 hex majuscules +
     *  prehash = sha1(token)). */
    public static String clientToken() {
        byte[] raw = new byte[16];
        new java.security.SecureRandom().nextBytes(raw);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : raw) {
            sb.append(String.format(Locale.ROOT, "%02X", b & 0xFF));
        }
        return sb.toString();
    }

    public static Map<String, String> headers(String mac,
                                              String token) {
        return headers(mac, token, "");
    }

    public static Map<String, String> headers(String mac,
                                              String token,
                                              String loadPhp) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("User-Agent", USER_AGENT);
        h.put("X-User-Agent", X_USER_AGENT);
        // 1.6.46 : cookie mac URL-encodé en majuscules,
        // comme un vrai MAG/MyTVOnline
        // (mac=00%3A1A%3A79%3A…). En clair avec « : »,
        // beaucoup de portails/pare-feu ne reconnaissent
        // pas la MAC et refusent tout.
        h.put("Cookie", "mac=" + enc(normalizeMac(mac))
                + "; stb_lang=fr; timezone=Europe/Brussels");
        h.put("Accept", "*/*");
        h.put("Accept-Language", "fr");
        String origin = originOf(loadPhp);
        if (!origin.isEmpty()) {
            h.put("Referer", origin + "/c/");
        }
        if (token != null && !token.isEmpty()) {
            h.put("Authorization", "Bearer " + token);
        }
        return h;
    }

    private static String url(String loadPhp,
                              LinkedHashMap<String, String> params) {
        StringBuilder sb = new StringBuilder(loadPhp).append('?');
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (!first) sb.append('&');
            first = false;
            sb.append(enc(e.getKey())).append('=')
                    .append(enc(e.getValue()));
        }
        sb.append("&JsHttpRequest=1-xml");
        return sb.toString();
    }

    private static LinkedHashMap<String, String> params(
            String... kv) {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            p.put(kv[i], kv[i + 1]);
        }
        return p;
    }

    public static String handshakeUrl(String loadPhp) {
        return handshakeUrl(loadPhp, "", "");
    }

    public static String handshakeUrl(String loadPhp,
                                      String token,
                                      String prehash) {
        return url(loadPhp, params(
                "type", "stb", "action", "handshake",
                "token", token == null ? "" : token,
                "prehash", prehash == null ? "" : prehash));
    }

    public static String profileUrl(String loadPhp) {
        return profileUrl(loadPhp, "");
    }

    public static String profileUrl(String loadPhp, String mac) {
        String normalized = normalizeMac(mac);
        String sn = normalized.isEmpty()
                ? "0000000000000" : derivedSn(normalized);
        // metrics : objet JSON attendu par Ministra récent
        // (mac/sn/model/type) ; uid vide, jamais inventé.
        String metrics = "{\"mac\":\"" + normalized
                + "\",\"sn\":\"" + sn
                + "\",\"model\":\"MAG250\",\"type\":\"STB\""
                + ",\"uid\":\"\",\"random\":\"\"}";
        return url(loadPhp, params(
                "type", "stb", "action", "get_profile",
                "hd", "1",
                "ver", "ImageDescription: 0.2.18-250; "
                        + "ImageDate: Wed Aug 29 10:49:53 EEST 2018; "
                        + "PORTAL version: 5.6.1; "
                        + "API Version: JS API version: 328; "
                        + "STB API version: 134; "
                        + "Player Engine version: 0x566",
                "num_banks", "2",
                "sn", sn,
                "stb_type", "MAG250",
                "image_version", "218",
                "video_out", "hdmi",
                "device_id", "",
                "device_id2", "",
                "signature", "",
                "auth_second_step", "0",
                "hw_version", "1.7-BD-00",
                "not_valid_token", "0",
                "metrics", metrics));
    }

    public static String genresUrl(String loadPhp) {
        return url(loadPhp, params(
                "type", "itv", "action", "get_genres"));
    }

    public static String allChannelsUrl(String loadPhp) {
        return url(loadPhp, params(
                "type", "itv", "action", "get_all_channels"));
    }

    public static String categoriesUrl(String loadPhp, String type) {
        return url(loadPhp, params(
                "type", type, "action", "get_categories"));
    }

    /** Page de catalogue Films/Séries (pagination portail,
     *  {@code max_page_items} dans la réponse). */
    public static String orderedListUrl(String loadPhp, String type,
                                        String category, int page) {
        return url(loadPhp, params(
                "type", type, "action", "get_ordered_list",
                "category", category == null || category.isEmpty()
                        ? "*" : category,
                "fav", "0", "sortby", "added",
                "hd", "0", "not_ended", "0",
                "p", String.valueOf(Math.max(1, page))));
    }

    public static String createLinkUrl(String loadPhp, String type,
                                       String cmd, int series) {
        return url(loadPhp, params(
                "type", type, "action", "create_link",
                "cmd", cmd == null ? "" : cmd,
                "series", series > 0 ? String.valueOf(series) : "",
                "forced_storage", "undefined",
                "disable_ad", "0", "download", "0",
                "force_ch_link_check", "0"));
    }

    public static String epgUrl(String loadPhp, int periodHours) {
        return url(loadPhp, params(
                "type", "itv", "action", "get_epg_info",
                "period", String.valueOf(Math.max(1, periodHours))));
    }

    private static String enc(String v) {
        try {
            return URLEncoder.encode(v == null ? "" : v,
                    StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return v == null ? "" : v;
        }
    }

    // -------------------------------------------------------- Réponses

    /** Corps texte d'échec d'authentification Stalker
     *  (HTTP 200, text/html) : « Authorization failed. »,
     *  « Access denied. », « Unauthorized request. ».
     *  Avant 1.6.46, classés « portail non reconnu ». */
    public static boolean isAuthFailureBody(String body) {
        if (body == null) return false;
        String b = body.trim().toLowerCase(Locale.ROOT);
        return b.equals("authorization failed.")
                || b.equals("authorization failed")
                || b.equals("access denied.")
                || b.equals("access denied")
                || b.equals("unauthorized request.")
                || b.equals("unauthorized request");
    }

    /** Message portail affichable : sans HTML, sans MAC,
     *  sans URL, borné (msg/block_msg du fournisseur). */
    public static String cleanPortalMsg(String raw) {
        if (raw == null) return "";
        String m = raw.replaceAll("<[^>]*>", " ")
                .replaceAll("(?i)\\b[0-9a-f]{2}([:-][0-9a-f]{2}){5}\\b",
                        "[MAC]")
                .replaceAll("(?i)\\b[a-z][a-z0-9+.-]*://\\S+",
                        "[adresse]")
                .replaceAll("\\s+", " ").trim();
        return m.length() > 160 ? m.substring(0, 160) + "…" : m;
    }

    /** Objet {@code js} de la réponse, ou erreur classée. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> jsObject(String json)
            throws ProtocolException {
        if (isAuthFailureBody(json)) throw macRefused();
        Object root;
        try {
            root = new Json(json).parse();
        } catch (Exception e) {
            throw nonStandard();
        }
        if (!(root instanceof Map)) throw nonStandard();
        Map<String, Object> rootMap = (Map<String, Object>) root;
        Object js = rootMap.get("js");
        if (js instanceof Map) {
            Map<String, Object> jsMap = (Map<String, Object>) js;
            // js={error|msg} sans données : refus portail
            // (panneaux revendeurs), pas un catalogue vide.
            String err = cleanPortalMsg(firstNonEmpty(
                    str(jsMap.get("error")), ""));
            if (!err.isEmpty() && !jsMap.containsKey("data")
                    && !jsMap.containsKey("token")
                    && !jsMap.containsKey("id")) {
                throw new ProtocolException(
                        ErrorKind.MAC_REFUSED,
                        "Le portail a refusé l'accès : " + err
                                + " Vérifie la MAC activée "
                                + "(celle de MyTVOnline) et "
                                + "l'adresse du portail.");
            }
            return jsMap;
        }
        if (!rootMap.containsKey("js")) {
            // {status:1,msg:…} nu : refus (MAC mal formée,
            // conflit d'appareil, compte désactivé).
            String status = str(rootMap.get("status"));
            if ("1".equals(status) || "2".equals(status)) {
                throw statusRefusal(status, cleanPortalMsg(
                        firstNonEmpty(str(rootMap.get("msg")),
                                str(rootMap.get("block_msg")))));
            }
            throw nonStandard();
        }
        // js présent mais vide/false : portail reconnu,
        // accès refusé pour cette MAC.
        throw macRefused();
    }

    static ProtocolException statusRefusal(String status,
                                           String portalMsg) {
        if ("2".equals(status)) {
            return new ProtocolException(ErrorKind.LOGIN_REQUIRED,
                    "Ce portail demande en plus un identifiant "
                            + "et un mot de passe (connexion en "
                            + "deux étapes), pas seulement la "
                            + "MAC. Demande à ton fournisseur "
                            + "une activation MAC seule, ou ses "
                            + "identifiants Xtream Codes.");
        }
        String detail = portalMsg == null || portalMsg.isEmpty()
                ? "" : " Message du portail : " + portalMsg;
        boolean conflict = portalMsg != null
                && portalMsg.toLowerCase(Locale.ROOT)
                        .contains("device conflict");
        return new ProtocolException(ErrorKind.MAC_REFUSED,
                (conflict
                        ? "Conflit d'appareil : cette MAC est "
                                + "déjà liée à un autre boîtier "
                                + "chez le fournisseur. Demande "
                                + "une réinitialisation MAC/"
                                + "appareil, puis réessaie."
                        : "Adresse MAC refusée par le portail "
                                + "(non activée, désactivée ou "
                                + "format rejeté). Vérifie la "
                                + "MAC de MyTVOnline "
                                + "(00:1A:79:…), pas la MAC "
                                + "physique du boîtier.")
                        + detail);
    }

    public static ProtocolException nonStandard() {
        return new ProtocolException(ErrorKind.NON_STANDARD,
                "Portail non reconnu : l'adresse ne répond pas "
                        + "comme un portail Stalker/Ministra "
                        + "standard (stalker_portal). Vérifie "
                        + "l'adresse du portail fournie par ton "
                        + "fournisseur (souvent en /c/), ou choisis "
                        + "le type Xtream/M3U si ce n'est pas un "
                        + "portail MAC.");
    }

    public static ProtocolException macRefused() {
        return new ProtocolException(ErrorKind.MAC_REFUSED,
                "Adresse MAC refusée par le portail : elle n'est "
                        + "pas activée (ou plus) chez ce "
                        + "fournisseur. Sur Formuler, la MAC "
                        + "activée est l'ID affiché dans "
                        + "MyTVOnline (Menu > Connexions > "
                        + "Ajouter un portail, souvent "
                        + "00:1A:79:…), pas la MAC physique "
                        + "Ethernet/Wi-Fi du boîtier. Ferme "
                        + "aussi MyTVOnline avant d'essayer "
                        + "(1 seule connexion).");
    }

    public static String handshakeToken(String json)
            throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        String token = str(js.get("token"));
        if (token.isEmpty()) throw macRefused();
        return token;
    }

    public static class Profile {
        public String name = "";
        public long expiresAtMs = 0;
    }

    /** Profil MAG : présent et actif, sinon MAC refusée. */
    public static Profile parseProfile(String json)
            throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        String id = str(js.get("id"));
        String name = firstNonEmpty(str(js.get("fname")),
                str(js.get("name")), str(js.get("login")));
        String status = str(js.get("status"));
        String block = str(js.get("block"));
        // Sémantique Ministra réelle (1.6.46, inversée
        // avant : un profil actif était refusé) :
        // status 0 ou absent + profil = OK ; 1 = refusé/
        // bloqué (msg/block_msg) ; 2 = identifiants en
        // plus de la MAC (do_auth).
        if ("1".equals(status) || "2".equals(status)) {
            throw statusRefusal(status, cleanPortalMsg(
                    firstNonEmpty(str(js.get("msg")),
                            str(js.get("block_msg")))));
        }
        if ("1".equals(block)
                || "1".equals(str(js.get("blocked")))) {
            String msg = cleanPortalMsg(firstNonEmpty(
                    str(js.get("block_msg")),
                    str(js.get("msg"))));
            throw new ProtocolException(ErrorKind.MAC_REFUSED,
                    "Accès MAC bloqué ou expiré chez ce "
                            + "fournisseur."
                            + (msg.isEmpty() ? ""
                                    : " Message du portail : "
                                            + msg)
                            + " Vérifie ton abonnement et la "
                            + "MAC activée, puis réessaie.");
        }
        if (id.isEmpty() && name.isEmpty()) throw macRefused();
        Profile p = new Profile();
        p.name = name;
        p.expiresAtMs = parseDateMs(firstNonEmpty(
                str(js.get("end_date")),
                str(js.get("expire_date")),
                str(js.get("expiration_date")),
                str(js.get("expire_billing_date"))));
        return p;
    }

    /** Catégories/genres : id -> titre, ordre du portail. */
    public static LinkedHashMap<String, String> parseCategories(
            String json) throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        Object data = js.get("data");
        List<Object> list = data instanceof List
                ? castList(data) : null;
        if (list == null) {
            // get_genres rend parfois js = liste directement,
            // déjà convertie en objet par jsObject : rien.
            return out;
        }
        for (Object item : list) {
            if (!(item instanceof Map)) continue;
            Map<String, Object> m = castMap(item);
            String id = str(m.get("id"));
            String title = firstNonEmpty(str(m.get("title")),
                    str(m.get("name")));
            if (!id.isEmpty() && !title.isEmpty()
                    && !"0".equals(id) && !"*".equals(id)) {
                out.put(id, title);
            }
        }
        return out;
    }

    /** Genres ITV : {@code js} est une liste, pas un objet. */
    public static LinkedHashMap<String, String> parseGenres(
            String json) throws ProtocolException {
        Object root;
        try {
            root = new Json(json).parse();
        } catch (Exception e) {
            throw nonStandard();
        }
        if (!(root instanceof Map)) throw nonStandard();
        Object js = castMap(root).get("js");
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        List<Object> list = null;
        if (js instanceof List) list = castList(js);
        else if (js instanceof Map
                && castMap(js).get("data") instanceof List) {
            list = castList(castMap(js).get("data"));
        }
        if (list == null) return out;
        for (Object item : list) {
            if (!(item instanceof Map)) continue;
            Map<String, Object> m = castMap(item);
            String id = str(m.get("id"));
            String title = firstNonEmpty(str(m.get("title")),
                    str(m.get("name")));
            if (!id.isEmpty() && !title.isEmpty()
                    && !"0".equals(id) && !"*".equals(id)) {
                out.put(id, title);
            }
        }
        return out;
    }

    /** Chaînes live (get_all_channels), parsing en flux
     *  objet par objet (1.6.29) : pas d'arbre JSON complet
     *  en mémoire sur boîtier 2 Go pour 20 000 chaînes.
     *  Le {@code cmd} est conservé tel quel : lecture via
     *  create_link. */
    public static List<Channel> parseChannels(
            String json, Map<String, String> genres,
            String sourceId, String origin)
            throws ProtocolException {
        if (isAuthFailureBody(json)) throw macRefused();
        if (json == null || !json.contains("\"js\"")) {
            // {status:1,…} nu = refus, pas non-standard.
            jsObject(json);
            throw nonStandard();
        }
        if (json.contains("\"js\":false")
                || json.contains("\"js\": false")
                || json.contains("\"js\":null")) {
            throw macRefused();
        }
        int dataAt = json.indexOf("\"data\"");
        int arrayAt = dataAt < 0 ? -1 : json.indexOf('[', dataAt);
        if (arrayAt < 0) return new ArrayList<>();
        List<Channel> out = new ArrayList<>();
        int pos = arrayAt + 1;
        int index = 0;
        while (pos < json.length()) {
            while (pos < json.length()
                    && (Character.isWhitespace(json.charAt(pos))
                            || json.charAt(pos) == ',')) {
                pos++;
            }
            if (pos >= json.length() || json.charAt(pos) == ']') {
                break;
            }
            Json parser = new Json(json, pos);
            Object item;
            try {
                item = parser.parseOne();
            } catch (Exception e) {
                break;
            }
            pos = parser.position();
            if (!(item instanceof Map)) continue;
            Channel c = channelFromMap(castMap(item), genres,
                    sourceId, origin);
            if (c != null) {
                c.catalogIndex = index++;
                out.add(c);
            }
        }
        return out;
    }

    private static Channel channelFromMap(
            Map<String, Object> m, Map<String, String> genres,
            String sourceId, String origin) {
        String name = str(m.get("name")).trim();
        String cmd = str(m.get("cmd")).trim();
        if (name.isEmpty() || cmd.isEmpty()) return null;
        Channel c = new Channel();
        c.name = name;
        c.stalkerCmd = cmd;
        c.stalkerType = "itv";
        c.streamId = str(m.get("id"));
        c.tvgId = c.streamId;
        c.categoryId = str(m.get("tv_genre_id"));
        String genre = genres == null ? null
                : genres.get(c.categoryId);
        c.group = genre == null || genre.isEmpty()
                ? "Autres" : genre;
        c.logo = absolutize(origin, str(m.get("logo")));
        c.sourceId = sourceId;
        return c;
    }

    public static class VodPage {
        public List<Channel> items = new ArrayList<>();
        public int totalItems = -1;
        public int maxPageItems = 0;
    }

    /** Page Films ou Séries (get_ordered_list). Un item avec
     *  liste {@code series} non vide = conteneur série,
     *  épisodes = numéros fournis par le portail. */
    public static VodPage parseVodPage(
            String json, Map<String, String> categories,
            String sourceId, String origin, String type)
            throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        VodPage page = new VodPage();
        page.totalItems = parseInt(str(js.get("total_items")), -1);
        page.maxPageItems = parseInt(str(js.get("max_page_items")), 0);
        Object data = js.get("data");
        if (!(data instanceof List)) return page;
        for (Object item : castList(data)) {
            if (!(item instanceof Map)) continue;
            Map<String, Object> m = castMap(item);
            String name = firstNonEmpty(str(m.get("name")),
                    str(m.get("o_name"))).trim();
            if (name.isEmpty()) continue;
            String cmd = firstNonEmpty(str(m.get("cmd")),
                    str(m.get("path"))).trim();
            Channel c = new Channel();
            c.name = name;
            c.stalkerCmd = cmd;
            c.stalkerType = type;
            c.streamId = str(m.get("id"));
            c.categoryId = firstNonEmpty(
                    str(m.get("category_id")),
                    str(m.get("tv_genre_id")),
                    str(m.get("genre_id")));
            String cat = categories == null ? null
                    : categories.get(c.categoryId);
            c.group = firstNonEmpty(cat == null ? "" : cat,
                    str(m.get("genres_str")), "Autres");
            c.logo = absolutize(origin, firstNonEmpty(
                    str(m.get("screenshot_uri")),
                    str(m.get("logo"))));
            c.sourceId = sourceId;
            c.releaseYear = parseInt(str(m.get("year")), 0);
            c.rating = parseRating(firstNonEmpty(
                    str(m.get("rating_imdb")),
                    str(m.get("rating_kinopoisk")),
                    str(m.get("rating"))));
            c.director = str(m.get("director"));
            c.cast = str(m.get("actors"));
            c.genre = str(m.get("genres_str"));
            long added = parseLong(str(m.get("added")), 0);
            if (added > 0) {
                c.addedAtMs = added < 10_000_000_000L
                        ? added * 1000L : added;
            }
            int minutes = parseInt(str(m.get("time")), 0);
            if (minutes > 0) c.durationSeconds = minutes * 60;
            List<Integer> episodes = episodeNumbers(m.get("series"));
            if ("itv".equals(type)) {
                // Repli chaînes via get_ordered_list.
                c.tvgId = c.streamId;
            } else if (!episodes.isEmpty()
                    || "series".equals(type)) {
                c.series = true;
                c.seriesId = c.streamId;
                c.groupedEpisodeCount = episodes.size();
                StringBuilder csv = new StringBuilder();
                for (int ep : episodes) {
                    if (csv.length() > 0) csv.append(',');
                    csv.append(ep);
                }
                c.stalkerEpisodes = csv.toString();
            } else {
                c.vod = true;
            }
            page.items.add(c);
        }
        return page;
    }

    private static List<Integer> episodeNumbers(Object value) {
        List<Integer> out = new ArrayList<>();
        if (value instanceof List) {
            for (Object v : castList(value)) {
                int n = parseInt(str(v), 0);
                if (n > 0 && out.size() < 2000) out.add(n);
            }
        }
        return out;
    }

    /** Épisodes d'un conteneur série Stalker (numéros du
     *  portail, ou 1..N si seul le compte est connu). */
    public static List<Channel> episodesOf(Channel seriesChannel) {
        List<Channel> out = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        if (seriesChannel.stalkerEpisodes != null
                && !seriesChannel.stalkerEpisodes.isEmpty()) {
            for (String part
                    : seriesChannel.stalkerEpisodes.split(",")) {
                int n = parseInt(part.trim(), 0);
                if (n > 0) numbers.add(n);
            }
        }
        if (numbers.isEmpty()) {
            int count = Math.max(0,
                    seriesChannel.groupedEpisodeCount);
            for (int i = 1; i <= count && i <= 2000; i++) {
                numbers.add(i);
            }
        }
        for (int n : numbers) {
            Channel ep = new Channel();
            ep.name = seriesChannel.name + " — Épisode " + n;
            ep.series = true;
            ep.seriesId = seriesChannel.seriesId;
            ep.streamId = seriesChannel.streamId;
            ep.stalkerCmd = seriesChannel.stalkerCmd;
            ep.stalkerType = seriesChannel.stalkerType;
            ep.episodeNumber = n;
            ep.seasonNumber = 1;
            ep.logo = seriesChannel.logo;
            ep.group = seriesChannel.group;
            ep.sourceId = seriesChannel.sourceId;
            out.add(ep);
        }
        return out;
    }

    /** Lien de lecture final (create_link) : préfixes
     *  {@code ffmpeg}/{@code ffrt} du portail retirés. */
    public static String parseCreateLink(String json)
            throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        String cmd = str(js.get("cmd")).trim();
        String link = stripCmdPrefix(cmd);
        if (!link.startsWith("http://")
                && !link.startsWith("https://")
                && !link.startsWith("rtsp://")) {
            throw new ProtocolException(ErrorKind.LINK_REFUSED,
                    "Le portail a refusé de fournir le lien de "
                            + "lecture (create_link). La MAC est "
                            + "peut-être activée pour un autre "
                            + "boîtier, ou ce contenu n'est pas "
                            + "inclus dans l'abonnement.");
        }
        return link;
    }

    public static String stripCmdPrefix(String cmd) {
        if (cmd == null) return "";
        String c = cmd.trim();
        String lower = c.toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"ffmpeg ", "ffrt ",
                "auto ", "ffmpeg://", "ffrt://"}) {
            if (lower.startsWith(prefix)) {
                c = c.substring(prefix.length()).trim();
                lower = c.toLowerCase(Locale.ROOT);
                break;
            }
        }
        return c;
    }

    /** EPG portail (get_epg_info) : id chaîne -> programmes. */
    public static Map<String, List<Epg.Programme>> parseEpg(
            String json) throws ProtocolException {
        Map<String, Object> js = jsObject(json);
        Map<String, List<Epg.Programme>> out = new LinkedHashMap<>();
        Object data = js.get("data");
        if (!(data instanceof Map)) return out;
        for (Map.Entry<String, Object> e : castMap(data).entrySet()) {
            if (!(e.getValue() instanceof List)) continue;
            List<Epg.Programme> programmes = new ArrayList<>();
            for (Object item : castList(e.getValue())) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> m = castMap(item);
                Epg.Programme p = new Epg.Programme();
                p.title = firstNonEmpty(str(m.get("name")),
                        str(m.get("title")));
                p.start = firstDateMs(
                        str(m.get("start_timestamp")),
                        str(m.get("time")));
                p.stop = firstDateMs(
                        str(m.get("stop_timestamp")),
                        str(m.get("time_to")));
                if (p.stop <= p.start) {
                    int duration = parseInt(
                            str(m.get("duration")), 0);
                    if (duration > 0 && p.start > 0) {
                        p.stop = p.start + duration * 1000L;
                    }
                }
                if (p.start > 0 && !p.title.isEmpty()
                        && programmes.size() < 500) {
                    programmes.add(p);
                }
            }
            if (!programmes.isEmpty()) {
                out.put(e.getKey().trim(), programmes);
            }
        }
        return out;
    }

    // ---------------------------------------------------------- Outils

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> castList(Object o) {
        return (List<Object>) o;
    }

    static String str(Object value) {
        if (value == null) return "";
        if (value instanceof Double) {
            double d = (Double) value;
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        return String.valueOf(value).trim();
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            try {
                return (int) Double.parseDouble(value.trim());
            } catch (Exception e2) {
                return fallback;
            }
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static double parseRating(String value) {
        try {
            double r = Double.parseDouble(
                    value.trim().replace(',', '.'));
            return r > 0 && r <= 10 ? r : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static long firstDateMs(String... values) {
        for (String v : values) {
            long ms = parseDateMs(v);
            if (ms > 0) return ms;
        }
        return 0;
    }

    /** Epoch (s ou ms) ou « yyyy-MM-dd HH:mm:ss » (fuseau
     *  annoncé au portail : Europe/Brussels). */
    static long parseDateMs(String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        String v = value.trim();
        try {
            long n = Long.parseLong(v);
            if (n > 0) return n < 10_000_000_000L ? n * 1000L : n;
        } catch (Exception ignored) {}
        for (String pattern : new String[]{
                "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm",
                "dd.MM.yyyy", "yyyy-MM-dd"}) {
            try {
                SimpleDateFormat f =
                        new SimpleDateFormat(pattern, Locale.ROOT);
                f.setTimeZone(TimeZone.getTimeZone(
                        "Europe/Brussels"));
                f.setLenient(false);
                return f.parse(v).getTime();
            } catch (Exception ignored) {}
        }
        return 0;
    }

    /** Petit parseur JSON borné (profondeur), sans dépendance
     *  Android : réponses portail et tests mocks. */
    static final class Json {
        private final String s;
        private int pos;

        Json(String s) {
            this.s = s == null ? "" : s;
        }

        Json(String s, int pos) {
            this.s = s == null ? "" : s;
            this.pos = pos;
        }

        Object parseOne() {
            return value(0);
        }

        int position() {
            return pos;
        }

        Object parse() {
            Object v = value(0);
            skip();
            if (pos != s.length()) throw new IllegalArgumentException();
            return v;
        }

        private void skip() {
            while (pos < s.length()
                    && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        private Object value(int depth) {
            if (depth > 64) throw new IllegalArgumentException();
            skip();
            if (pos >= s.length()) throw new IllegalArgumentException();
            char c = s.charAt(pos);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (s.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            return number();
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skip();
            if (pos < s.length() && s.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skip();
                String key = string();
                skip();
                expect(':');
                map.put(key, value(depth + 1));
                skip();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                    continue;
                }
                expect('}');
                return map;
            }
        }

        private List<Object> array(int depth) {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skip();
            if (pos < s.length() && s.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(value(depth + 1));
                skip();
                if (pos < s.length() && s.charAt(pos) == ',') {
                    pos++;
                    continue;
                }
                expect(']');
                return list;
            }
        }

        private String string() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\' && pos < s.length()) {
                    char e = s.charAt(pos++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (pos + 4 <= s.length()) {
                                sb.append((char) Integer.parseInt(
                                        s.substring(pos, pos + 4),
                                        16));
                                pos += 4;
                            }
                            break;
                        default: sb.append(e); break;
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException();
        }

        private Double number() {
            int start = pos;
            while (pos < s.length()
                    && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
            if (start == pos) throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(start, pos));
        }

        private void expect(char c) {
            skip();
            if (pos >= s.length() || s.charAt(pos) != c) {
                throw new IllegalArgumentException();
            }
            pos++;
        }
    }
}
