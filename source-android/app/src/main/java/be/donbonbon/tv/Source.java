package be.donbonbon.tv;

import org.json.JSONObject;

import java.util.UUID;

/** Une source configurée par l'utilisateur (M3U ou Xtream Codes).
 *  Sérialisée uniquement dans le stockage local chiffré. */
public class Source {
    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String type = "m3u"; // "m3u", "xtream", "stalker" ou "gratuit"
    // M3U
    public String m3uUrl = "";
    public String m3uContent = ""; // contenu collé ou fichier local, si présent
    // Xtream
    public String server = "";
    public String username = "";
    public String password = "";
    // Case « Utiliser des identifiants » du formulaire. Décochée :
    // username/password sont vides et l'URL est utilisée telle quelle.
    public boolean useCredentials = false;
    // Stalker/Ministra : server = adresse du portail,
    // mac = adresse MAC activée (sans identifiants).
    public String mac = "";
    // Commun
    public String epgUrl = "";          // XMLTV optionnel (M3U)
    public boolean xtreamEpg = true;    // EPG du fournisseur Xtream

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("name", name);
            o.put("type", type);
            o.put("m3uUrl", m3uUrl);
            o.put("m3uContent", m3uContent);
            o.put("server", server);
            // Case décochée : aucun identifiant résiduel enregistré.
            o.put("username", SourceCredentials.effectiveUsername(
                    useCredentials, username));
            o.put("password", SourceCredentials.effectivePassword(
                    useCredentials, password));
            o.put("useCredentials", useCredentials);
            o.put("mac", mac);
            o.put("epgUrl", epgUrl);
            o.put("xtreamEpg", xtreamEpg);
        } catch (Exception ignored) {}
        return o;
    }

    public static Source fromJson(JSONObject o) {
        Source s = new Source();
        s.id = o.optString("id", s.id);
        s.name = o.optString("name", "");
        s.type = o.optString("type", "m3u");
        s.m3uUrl = o.optString("m3uUrl", "");
        s.m3uContent = o.optString("m3uContent", "");
        s.server = o.optString("server", "");
        s.username = o.optString("username", "");
        s.password = o.optString("password", "");
        // Compatibilité ascendante : les anciennes sources n'ont pas
        // le champ useCredentials ; avec identifiants enregistrés,
        // la case reste cochée et la source fonctionnelle.
        s.useCredentials = SourceCredentials.resolveUseCredentials(
                o.has("useCredentials")
                        ? o.optBoolean("useCredentials", false) : null,
                s.username, s.password);
        if (!s.useCredentials) {
            s.username = "";
            s.password = "";
        }
        s.mac = o.optString("mac", "");
        s.epgUrl = o.optString("epgUrl", "");
        s.xtreamEpg = o.optBoolean("xtreamEpg", true);
        return s;
    }

    /** Libellé affichable sans identifiants. */
    public String displayLabel() {
        String n = name == null || name.trim().isEmpty() ? "Source" : name.trim();
        if ("xtream".equals(type)) return n + "  (Xtream Codes)";
        if (StalkerProtocol.TYPE.equals(type)) {
            return n + "  (Stalker MAC)";
        }
        if (FreeSource.isFreeType(type)) return n + "  (gratuit)";
        return n + "  (M3U)";
    }

    public boolean isCleartext() {
        if ("xtream".equals(type)
                || StalkerProtocol.TYPE.equals(type)) {
            return XtreamUrls.isCleartext(server);
        }
        if (FreeSource.isFreeType(type)) return false; // playlists publiques https
        return m3uUrl != null && m3uUrl.trim().toLowerCase().startsWith("http://");
    }
}
