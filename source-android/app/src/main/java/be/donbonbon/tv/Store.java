package be.donbonbon.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Données locales uniquement : sources (chiffrées), favoris et récents.
 * Rien ne quitte l'appareil, aucun compte, aucun backend.
 */
public final class Store {

    private static final String KEY_SOURCES = "sources_json";
    private static final String KEY_ACTIVE = "active_source_id";
    private static final String KEY_FAVS = "favorites_json";
    private static final String KEY_RECENTS = "recents_json";

    private final CryptoStore crypto;
    private final SharedPreferences plain;

    public Store(Context ctx) {
        crypto = new CryptoStore(ctx);
        plain = ctx.getSharedPreferences("donbonbon_plain", Context.MODE_PRIVATE);
    }

    // ---- Sources (chiffrées : peuvent contenir des identifiants) ----

    public List<Source> sources() {
        List<Source> out = new ArrayList<>();
        String json = crypto.getEncrypted(KEY_SOURCES, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) out.add(Source.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) {}
        return out;
    }

    public void saveSources(List<Source> sources) {
        JSONArray arr = new JSONArray();
        for (Source s : sources) arr.put(s.toJson());
        crypto.putEncrypted(KEY_SOURCES, arr.toString());
    }

    public String activeSourceId() {
        try {
            return plain.getString(KEY_ACTIVE, "");
        } catch (ClassCastException e) {
            return "";
        }
    }

    public void setActiveSourceId(String id) {
        plain.edit().putString(KEY_ACTIVE, id == null ? "" : id).apply();
    }

    // ---- Préférences d'affichage Films/Séries (non sensibles) ----

    public String catalogSort(String tab) {
        try {
            return plain.getString("catalog_sort_" + tab,
                    CatalogFilter.SORT_RECENT);
        } catch (ClassCastException e) {
            return CatalogFilter.SORT_RECENT;
        }
    }

    public void setCatalogSort(String tab, String sort) {
        plain.edit().putString("catalog_sort_" + tab,
                sort == null ? CatalogFilter.SORT_RECENT : sort).apply();
    }

    public int catalogYear(String tab) {
        try {
            return plain.getInt("catalog_year_" + tab,
                    CatalogFilter.YEAR_ALL);
        } catch (ClassCastException e) {
            return CatalogFilter.YEAR_ALL;
        }
    }

    public void setCatalogYear(String tab, int year) {
        plain.edit().putInt("catalog_year_" + tab, year).apply();
    }

    // ---- Aperçu Direct (1.6.6, non sensible) ----

    /** null = jamais réglé : défaut selon la taille d'écran. */
    public Boolean previewEnabled() {
        try {
            return plain.contains("preview_enabled")
                    ? plain.getBoolean("preview_enabled", true) : null;
        } catch (ClassCastException e) {
            return null;
        }
    }

    public void setPreviewEnabled(boolean enabled) {
        plain.edit().putBoolean("preview_enabled", enabled).apply();
    }

    // ---- Reprise rapide (1.6.11 / 1.7.8, non sensible) ----

    /** Âge maximal (heures) du cache catalogue pour l'affichage
     *  immédiat à la réouverture ; 0 = toujours bloquant. */
    public int cacheFreshHours() {
        try {
            return Math.max(0, Math.min(168,
                    plain.getInt("cache_fresh_hours", 6)));
        } catch (ClassCastException e) {
            return 6;
        }
    }

    public void setCacheFreshHours(int hours) {
        plain.edit().putInt("cache_fresh_hours",
                Math.max(0, hours)).apply();
    }

    // ---- Vérificateur de mise à jour (1.6.1, non sensible) ----

    /** Dernière vérification automatique (epoch ms, 0 = jamais). */
    public long lastUpdateCheckMs() {
        try {
            return plain.getLong("update_last_check_ms", 0L);
        } catch (ClassCastException e) {
            return 0L;
        }
    }

    public void setLastUpdateCheckMs(long whenMs) {
        plain.edit().putLong("update_last_check_ms", whenMs).apply();
    }

    /** Version refusée via « Plus tard » ("" = aucune). */
    public String dismissedUpdateVersion() {
        try {
            return plain.getString("update_dismissed_version", "");
        } catch (ClassCastException e) {
            return "";
        }
    }

    public void setDismissedUpdateVersion(String version) {
        plain.edit().putString("update_dismissed_version",
                version == null ? "" : version).apply();
    }

    // ---- Favoris / récents : métadonnées d'affichage + clé hashée,
    //      jamais d'URL en clair (elle peut contenir des identifiants). ----

    public static class Entry {
        public String key = "";
        public String name = "";
        public String logo = "";
        public String group = "";
        public String sourceId = "";
        public boolean vod = false;
        public long when = 0;
    }

    private Map<String, Entry> readEntries(String prefKey) {
        Map<String, Entry> map = new LinkedHashMap<>();
        String json = crypto.getEncrypted(prefKey, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.key = o.optString("key");
                e.name = o.optString("name");
                e.logo = o.optString("logo");
                e.group = o.optString("group");
                e.sourceId = o.optString("sourceId");
                e.vod = o.optBoolean("vod");
                e.when = o.optLong("when");
                if (!e.key.isEmpty()) map.put(e.key, e);
            }
        } catch (Exception ignored) {}
        return map;
    }

    private void writeEntries(String prefKey, Map<String, Entry> map) {
        JSONArray arr = new JSONArray();
        for (Entry e : map.values()) {
            JSONObject o = new JSONObject();
            try {
                o.put("key", e.key);
                o.put("name", e.name);
                o.put("logo", e.logo);
                o.put("group", e.group);
                o.put("sourceId", e.sourceId);
                o.put("vod", e.vod);
                o.put("when", e.when);
            } catch (Exception ignored) {}
            arr.put(o);
        }
        crypto.putEncrypted(prefKey, arr.toString());
    }

    private static Entry entryOf(Channel c) {
        Entry e = new Entry();
        e.key = c.key();
        e.name = c.name;
        e.logo = c.logo;
        e.group = c.group;
        e.sourceId = c.sourceId;
        e.vod = c.vod;
        e.when = System.currentTimeMillis();
        return e;
    }

    // Cache mémoire des favoris (optimisation 1.1.0 : avant, chaque ligne
    // affichée déchiffrait et re-parsait tout le JSON des favoris).
    private Map<String, Entry> favoritesCache;

    private Map<String, Entry> favoritesMap() {
        if (favoritesCache == null) favoritesCache = readEntries(KEY_FAVS);
        return favoritesCache;
    }

    public boolean isFavorite(Channel c) {
        return favoritesMap().containsKey(c.key());
    }

    public void toggleFavorite(Channel c) {
        Map<String, Entry> map = favoritesMap();
        if (map.containsKey(c.key())) map.remove(c.key());
        else map.put(c.key(), entryOf(c));
        writeEntries(KEY_FAVS, map);
    }

    public List<Entry> favorites() {
        return new ArrayList<>(favoritesMap().values());
    }

    public void addRecent(Channel c) {
        Map<String, Entry> map = readEntries(KEY_RECENTS);
        map.remove(c.key());
        map.put(c.key(), entryOf(c));
        // Garder les 50 plus récents
        while (map.size() > 50) {
            String first = map.keySet().iterator().next();
            map.remove(first);
        }
        writeEntries(KEY_RECENTS, map);
    }

    public List<Entry> recents() {
        List<Entry> list = new ArrayList<>(readEntries(KEY_RECENTS).values());
        java.util.Collections.reverse(list);
        return list;
    }
}
