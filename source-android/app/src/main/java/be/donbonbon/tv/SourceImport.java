package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Import d'une source depuis un fichier de configuration séparé
 * (clé USB / fichier choisi par l'utilisateur), jamais inclus
 * dans l'APK. Logique pure, testable hors Android.
 *
 * <p>Formats acceptés :
 * <pre>
 * # donbonbon-source.txt (modèle livré, clé=valeur, # = commentaire)
 * nom=Mon serveur
 * type=xtream            (ou m3u ; vide/absent = déduit, voir plus bas)
 * url=http://adresse-du-serveur:port
 * utiliser_identifiants=oui
 * identifiant=…
 * mot_de_passe=…
 * ---                    (séparateur, ou [source], pour une 2e source)
 * nom=Playlist
 * url=https://…/playlist.m3u
 * utiliser_identifiants=non
 *
 * {"sources":[{"name":"Maison","url":"https://…","type":"xtream",
 *   "useCredentials":true,"username":"…","password":"…"}]}
 * {"name":"Maison","url":"https://…/playlist.m3u","type":"m3u",
 *   "useCredentials":false}
 * [ { … }, { … } ]
 * </pre>
 * Alias txt acceptés : {@code name}, {@code server}/{@code adresse},
 * {@code useCredentials}, {@code username}/{@code user},
 * {@code password}, {@code epgUrl}… Booléens txt :
 * {@code oui/non}, {@code true/false}, {@code 1/0}, {@code yes/no}.
 * Déduction du type en txt si {@code type} absent/vide : URL en
 * {@code .m3u}/{@code .m3u8} = m3u, sinon xtream (donc
 * identifiants = oui donne xtream, sauf playlist .m3u).
 * Champs JSON : {@code name} (défaut « Ma source »), {@code url}
 * (ou {@code server}/{@code m3uUrl}) requis, {@code type}
 * {@code m3u}|{@code xtream} (déduit si absent),
 * {@code useCredentials} (déduit des identifiants si absent ;
 * décoché = identifiants du fichier ignorés/effacés, cochée =
 * identifiant et mot de passe requis), {@code username},
 * {@code password}, {@code epgUrl} et {@code xtreamEpg} optionnels.
 *
 * <p>Les messages d'erreur ne recopient jamais les valeurs du
 * fichier (elles peuvent contenir des identifiants).
 */
public final class SourceImport {

    /** Borne de taille du fichier de configuration (octets lus). */
    public static final int MAX_BYTES = 1_000_000;
    /** Nombre maximum de sources importées en une fois. */
    public static final int MAX_SOURCES = 50;

    public static class Imported {
        public String name = "Ma source";
        public String type = "m3u";
        public String url = "";
        public boolean useCredentials = false;
        public String username = "";
        public String password = "";
        public String epgUrl = "";
        public boolean xtreamEpg = true;
        // Stalker/Ministra : MAC activée (sans identifiants).
        public String mac = "";

        /** Clé de dédoublonnage, sans mot de passe. */
        public String dedupeKey() {
            return type + "|" + url.trim().toLowerCase(Locale.ROOT)
                    + "|" + (StalkerProtocol.TYPE.equals(type)
                            ? mac : username)
                            .trim().toLowerCase(Locale.ROOT);
        }
    }

    private SourceImport() {}

    /** Analyse et valide le fichier (txt clé=valeur du modèle
     *  donbonbon-source.txt, ou JSON) ; lève IllegalArgumentException
     *  avec un message français sanitisé si invalide. */
    public static List<Imported> parse(String content) {
        if (content == null) {
            throw new IllegalArgumentException(
                    "Fichier de configuration vide.");
        }
        String text = content.startsWith("\uFEFF")
                ? content.substring(1) : content;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(
                    "Fichier de configuration vide.");
        }
        // JSON inchangé : objet ou tableau. Tout le reste = txt.
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return parseJson(text);
        }
        return parseTxt(text);
    }

    private static List<Imported> parseJson(String json) {
        Object root = new JsonParser(json).parseValue();
        List<Map<String, Object>> entries = new ArrayList<>();
        if (root instanceof Map) {
            Map<String, Object> map = castMap(root);
            Object sources = map.get("sources");
            if (sources instanceof List) {
                for (Object item : (List<?>) sources) {
                    if (!(item instanceof Map)) throw invalid();
                    entries.add(castMap(item));
                }
            } else {
                entries.add(map);
            }
        } else if (root instanceof List) {
            for (Object item : (List<?>) root) {
                if (!(item instanceof Map)) throw invalid();
                entries.add(castMap(item));
            }
        } else {
            throw invalid();
        }
        if (entries.isEmpty()) {
            throw new IllegalArgumentException(
                    "Aucune source dans le fichier de configuration.");
        }
        if (entries.size() > MAX_SOURCES) {
            throw new IllegalArgumentException(
                    "Trop de sources dans le fichier (maximum "
                            + MAX_SOURCES + ").");
        }
        List<Imported> out = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            out.add(convert(entries.get(i), i + 1, false));
        }
        return out;
    }

    /** Txt clé=valeur : commentaires #, sources multiples séparées
     *  par une ligne --- ou [source]. Clés inconnues ignorées
     *  (compatibilité future), ligne sans « = » refusée. */
    private static List<Imported> parseTxt(String text) {
        List<Map<String, Object>> entries = new ArrayList<>();
        Map<String, Object> current = new LinkedHashMap<>();
        String[] lines = text.split("\r\n|\r|\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")
                    || line.startsWith(";")) {
                continue;
            }
            if (line.matches("-{3,}") || line.equalsIgnoreCase("[source]")
                    || line.toLowerCase(Locale.ROOT)
                            .matches("\\[source\\s+\\d+\\]")) {
                if (!current.isEmpty()) {
                    entries.add(current);
                    current = new LinkedHashMap<>();
                }
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException(
                        "Fichier de configuration illisible : ligne "
                                + (i + 1) + " sans « clé=valeur » "
                                + "(voir le modèle donbonbon-source.txt).");
            }
            String key = normalizeKey(line.substring(0, eq));
            String value = unquote(line.substring(eq + 1).trim());
            switch (key) {
                case "nom": case "name": case "titre":
                    current.put("name", value); break;
                case "url": case "adresse": case "serveur":
                case "server": case "m3uurl": case "playlist":
                    current.put("url", value); break;
                case "type":
                    current.put("type", value); break;
                case "utiliseridentifiants":
                case "utiliserlesidentifiants":
                case "usecredentials": case "identifiants":
                case "credentials":
                    if (!value.isEmpty()) {
                        current.put("useCredentials",
                                parseBoolean(value, i + 1));
                    }
                    break;
                case "identifiant": case "username": case "user":
                case "login": case "utilisateur":
                case "nomdutilisateur":
                    current.put("username", value); break;
                case "motdepasse": case "password": case "pass":
                case "pwd": case "mdp":
                    current.put("password", value); break;
                case "epgurl": case "urlepg": case "epg":
                    current.put("epgUrl", value); break;
                case "mac": case "adressemac": case "macaddress":
                    current.put("mac", value); break;
                case "xtreamepg": case "epgxtream":
                case "guidefournisseur":
                    if (!value.isEmpty()) {
                        current.put("xtreamEpg",
                                parseBoolean(value, i + 1));
                    }
                    break;
                default:
                    // Clé inconnue : ignorée, jamais recopiée.
                    break;
            }
        }
        if (!current.isEmpty()) entries.add(current);
        if (entries.isEmpty()) {
            throw new IllegalArgumentException(
                    "Aucune source dans le fichier : vérifie les lignes "
                            + "nom= et url= du modèle "
                            + "donbonbon-source.txt.");
        }
        if (entries.size() > MAX_SOURCES) {
            throw new IllegalArgumentException(
                    "Trop de sources dans le fichier (maximum "
                            + MAX_SOURCES + ").");
        }
        List<Imported> out = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            out.add(convert(entries.get(i), i + 1, true));
        }
        return out;
    }

    /** Clé normalisée : minuscules, sans accents, espaces,
     *  tirets ni soulignés (utiliser_identifiants = useCredentials
     *  après passage par les alias ci-dessus). */
    private static String normalizeKey(String key) {
        String k = key.trim().toLowerCase(Locale.ROOT);
        k = java.text.Normalizer.normalize(k,
                java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return k.replaceAll("[\\s_\\-]+", "");
    }

    private static String unquote(String value) {
        if (value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'")))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static Boolean parseBoolean(String value, int line) {
        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "oui": case "true": case "1": case "yes":
            case "vrai": case "on":
                return Boolean.TRUE;
            case "non": case "false": case "0": case "no":
            case "faux": case "off":
                return Boolean.FALSE;
            default:
                throw new IllegalArgumentException(
                        "Fichier de configuration illisible : ligne "
                                + line + ", valeur oui/non attendue "
                                + "pour les identifiants (voir le modèle "
                                + "donbonbon-source.txt).");
        }
    }

    private static Imported convert(Map<String, Object> map, int position,
                                    boolean txtMode) {
        Imported s = new Imported();
        String name = string(map, "name");
        if (!name.trim().isEmpty()) s.name = name.trim();
        s.url = firstNonEmpty(string(map, "url"), string(map, "server"),
                string(map, "m3uUrl")).trim();
        if (s.url.isEmpty()) {
            throw new IllegalArgumentException(
                    "Source n°" + position
                            + " : adresse (URL) manquante dans le fichier.");
        }
        String type = string(map, "type").trim().toLowerCase(Locale.ROOT);
        if (txtMode && (type.contains("stalker")
                || type.contains("ministra")
                || type.equals("mac"))) {
            type = StalkerProtocol.TYPE;
        } else if (txtMode && type.contains("xtream")) {
            type = "xtream";
        } else if (txtMode && (type.equals("m3u8")
                || type.equals("playlist"))) {
            type = "m3u";
        }
        if (type.isEmpty()) {
            if (txtMode) {
                // Modèle txt : playlist .m3u/.m3u8 = m3u, sinon
                // serveur Xtream (identifiants oui ou non).
                type = isPlaylistUrl(s.url) ? "m3u" : "xtream";
            } else {
                type = (s.url.contains("player_api.php")
                        || s.url.contains("/get.php")) ? "xtream" : "m3u";
            }
        }
        if (!type.equals("m3u") && !type.equals("xtream")
                && !type.equals(StalkerProtocol.TYPE)) {
            throw new IllegalArgumentException(
                    "Source n°" + position
                            + " : type inconnu (attendu m3u, "
                            + "xtream ou stalker).");
        }
        s.type = type;
        if (StalkerProtocol.TYPE.equals(type)) {
            // Portail MAC : aucun identifiant, MAC requise.
            s.mac = StalkerProtocol.normalizeMac(
                    string(map, "mac"));
            if (s.mac.isEmpty()) {
                throw new IllegalArgumentException(
                        "Source n°" + position
                                + " : adresse MAC manquante ou "
                                + "invalide pour le portail "
                                + "Stalker (ligne mac=…).");
            }
            s.useCredentials = false;
            s.username = "";
            s.password = "";
            s.epgUrl = "";
            Boolean epgStalker = booleanOrNull(map, "xtreamEpg");
            s.xtreamEpg = epgStalker == null || epgStalker;
            return s;
        }
        String username = string(map, "username");
        String password = string(map, "password");
        Boolean stored = booleanOrNull(map, "useCredentials");
        s.useCredentials = SourceCredentials.resolveUseCredentials(
                stored, username, password);
        s.username = SourceCredentials.effectiveUsername(
                s.useCredentials, username);
        s.password = SourceCredentials.effectivePassword(
                s.useCredentials, password);
        if (!SourceCredentials.credentialsValid(
                s.useCredentials, s.username, s.password)) {
            throw new IllegalArgumentException(
                    "Source n°" + position
                            + " : identifiants requis mais incomplets "
                            + "dans le fichier.");
        }
        s.epgUrl = string(map, "epgUrl").trim();
        Boolean epg = booleanOrNull(map, "xtreamEpg");
        s.xtreamEpg = epg == null || epg;
        return s;
    }

    /** URL de playlist directe (.m3u/.m3u8, paramètres ignorés). */
    private static boolean isPlaylistUrl(String url) {
        String path = url.trim().toLowerCase(Locale.ROOT);
        int cut = path.length();
        int q = path.indexOf('?');
        if (q >= 0) cut = Math.min(cut, q);
        int h = path.indexOf('#');
        if (h >= 0) cut = Math.min(cut, h);
        path = path.substring(0, cut);
        return path.endsWith(".m3u") || path.endsWith(".m3u8");
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException(
                "Fichier de configuration illisible (modèle "
                        + "donbonbon-source.txt ou JSON "
                        + "donbonbon-source.exemple.json attendu).");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static String string(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof String ? (String) v : "";
    }

    private static Boolean booleanOrNull(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v instanceof Boolean ? (Boolean) v : null;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return "";
    }

    /** Mini-parseur JSON strict (objets, tableaux, chaînes, booléens,
     *  nombres, null), borné, sans dépendance. */
    private static final class JsonParser {
        private final String text;
        private int pos;

        JsonParser(String text) {
            this.text = text;
        }

        Object parseValue() {
            Object value = value(0);
            skipWhitespace();
            if (pos != text.length()) throw invalid();
            return value;
        }

        private Object value(int depth) {
            if (depth > 20) throw invalid();
            skipWhitespace();
            if (pos >= text.length()) throw invalid();
            char c = text.charAt(pos);
            switch (c) {
                case '{': return object(depth);
                case '[': return array(depth);
                case '"': return string();
                case 't': expect("true"); return Boolean.TRUE;
                case 'f': expect("false"); return Boolean.FALSE;
                case 'n': expect("null"); return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) return number();
                    throw invalid();
            }
        }

        private Map<String, Object> object(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (peek('}')) { pos++; return map; }
            while (true) {
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != '"') {
                    throw invalid();
                }
                String key = string();
                skipWhitespace();
                if (!peek(':')) throw invalid();
                pos++;
                map.put(key, value(depth + 1));
                skipWhitespace();
                if (peek(',')) { pos++; continue; }
                if (peek('}')) { pos++; return map; }
                throw invalid();
            }
        }

        private List<Object> array(int depth) {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (peek(']')) { pos++; return list; }
            while (true) {
                list.add(value(depth + 1));
                skipWhitespace();
                if (peek(',')) { pos++; continue; }
                if (peek(']')) { pos++; return list; }
                throw invalid();
            }
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            pos++; // "
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= text.length()) throw invalid();
                    char e = text.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > text.length()) throw invalid();
                            try {
                                sb.append((char) Integer.parseInt(
                                        text.substring(pos, pos + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw invalid();
                            }
                            pos += 4;
                            break;
                        default: throw invalid();
                    }
                } else {
                    sb.append(c);
                }
            }
            throw invalid();
        }

        private Number number() {
            int start = pos;
            while (pos < text.length()
                    && "-+0123456789.eE".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            try {
                return Double.parseDouble(text.substring(start, pos));
            } catch (NumberFormatException e) {
                throw invalid();
            }
        }

        private void expect(String literal) {
            if (!text.startsWith(literal, pos)) throw invalid();
            pos += literal.length();
        }

        private boolean peek(char c) {
            return pos < text.length() && text.charAt(pos) == c;
        }

        private void skipWhitespace() {
            while (pos < text.length()
                    && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }
    }
}
