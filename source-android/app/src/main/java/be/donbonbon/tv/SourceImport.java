package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Import d'une source depuis un fichier de configuration JSON
 * séparé (clé USB / fichier choisi par l'utilisateur), jamais
 * inclus dans l'APK. Logique pure, testable hors Android.
 *
 * <p>Formats acceptés :
 * <pre>
 * {"sources":[{"name":"Maison","url":"https://…","type":"xtream",
 *   "useCredentials":true,"username":"…","password":"…"}]}
 * {"name":"Maison","url":"https://…/playlist.m3u","type":"m3u",
 *   "useCredentials":false}
 * [ { … }, { … } ]
 * </pre>
 * Champs : {@code name} (défaut « Ma source »), {@code url} (ou
 * {@code server}/{@code m3uUrl}) requis, {@code type}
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

        /** Clé de dédoublonnage, sans mot de passe. */
        public String dedupeKey() {
            return type + "|" + url.trim().toLowerCase(Locale.ROOT)
                    + "|" + username.trim().toLowerCase(Locale.ROOT);
        }
    }

    private SourceImport() {}

    /** Analyse et valide le fichier ; lève IllegalArgumentException
     *  avec un message français sanitisé si invalide. */
    public static List<Imported> parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Fichier de configuration vide.");
        }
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
            out.add(convert(entries.get(i), i + 1));
        }
        return out;
    }

    private static Imported convert(Map<String, Object> map, int position) {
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
        if (type.isEmpty()) {
            type = (s.url.contains("player_api.php")
                    || s.url.contains("/get.php")) ? "xtream" : "m3u";
        }
        if (!type.equals("m3u") && !type.equals("xtream")) {
            throw new IllegalArgumentException(
                    "Source n°" + position
                            + " : type inconnu (attendu m3u ou xtream).");
        }
        s.type = type;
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

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException(
                "Fichier de configuration illisible (JSON attendu, "
                        + "voir le modèle donbonbon-source.exemple.json).");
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
