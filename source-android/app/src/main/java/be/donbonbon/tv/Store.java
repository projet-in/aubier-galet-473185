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
            String sort = plain.getString("catalog_sort_" + tab,
                    CatalogFilter.SORT_DEFAULT);
            return CatalogFilter.isKnownSort(sort)
                    ? sort : CatalogFilter.SORT_DEFAULT;
        } catch (ClassCastException e) {
            return CatalogFilter.SORT_DEFAULT;
        }
    }

    public void setCatalogSort(String tab, String sort) {
        plain.edit().putString("catalog_sort_" + tab,
                CatalogFilter.isKnownSort(sort)
                        ? sort : CatalogFilter.SORT_DEFAULT).apply();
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

    // ---- Filtre « Favoris seulement » par section (1.6.20) ----

    public boolean favoritesOnly(String tab) {
        try {
            return plain.getBoolean("favorites_only_" + tab, false);
        } catch (ClassCastException e) {
            return false;
        }
    }

    public void setFavoritesOnly(String tab, boolean only) {
        plain.edit().putBoolean("favorites_only_" + tab, only).apply();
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

    // ---- Session fournisseur (1.6.33 / 1.7.30, non sensible) ----
    // Refroidissement après échec + dernier succès, persistés
    // par source (clé = empreinte de l'id, commit synchrone) :
    // sortir/rentrer ne remet plus le compteur à zéro et ne
    // relance plus de connexion vers un panneau qui vient de
    // refuser (401/403/429) ou de ne pas répondre. Aucun
    // identifiant, aucune adresse : codes HTTP et dates seuls.

    private String sessionKey(String sourceId, String field) {
        String id = sourceId == null ? "" : sourceId;
        try {
            byte[] hash = java.security.MessageDigest
                    .getInstance("SHA-256").digest(id.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8 && i < hash.length; i++) {
                sb.append(String.format(java.util.Locale.ROOT,
                        "%02x", hash[i]));
            }
            return "session_" + field + "_" + sb;
        } catch (Exception e) {
            return "session_" + field + "_" + id.hashCode();
        }
    }

    /** Fin du refroidissement (epoch ms, 0 = aucun). */
    public long sessionCooldownUntilMs(String sourceId) {
        try {
            return plain.getLong(
                    sessionKey(sourceId, "cooldown_until"), 0L);
        } catch (ClassCastException e) {
            return 0L;
        }
    }

    /** Dernier code HTTP d'échec fournisseur (-1 = aucun). */
    public int sessionLastHttpCode(String sourceId) {
        try {
            return plain.getInt(
                    sessionKey(sourceId, "last_http"), -1);
        } catch (ClassCastException e) {
            return -1;
        }
    }

    /** Dernière connexion fournisseur réussie (epoch ms). */
    public long sessionLastSuccessMs(String sourceId) {
        try {
            return plain.getLong(
                    sessionKey(sourceId, "last_success"), 0L);
        } catch (ClassCastException e) {
            return 0L;
        }
    }

    /** Échec fournisseur : refroidissement persisté tout de
     *  suite (commit), même si l'app est fermée dans la seconde. */
    public void recordSessionFailure(String sourceId, int httpCode,
                                     long cooldownUntilMs) {
        plain.edit()
                .putLong(sessionKey(sourceId, "cooldown_until"),
                        Math.max(0L, cooldownUntilMs))
                .putInt(sessionKey(sourceId, "last_http"), httpCode)
                .commit();
    }

    /** Succès fournisseur : refroidissement effacé, date gardée. */
    public void recordSessionSuccess(String sourceId, long nowMs) {
        plain.edit()
                .putLong(sessionKey(sourceId, "cooldown_until"), 0L)
                .putInt(sessionKey(sourceId, "last_http"), -1)
                .putLong(sessionKey(sourceId, "last_success"), nowMs)
                .commit();
    }

    /** Source modifiée/supprimée : état de session oublié. */
    public void clearSessionState(String sourceId) {
        plain.edit()
                .remove(sessionKey(sourceId, "cooldown_until"))
                .remove(sessionKey(sourceId, "last_http"))
                .remove(sessionKey(sourceId, "last_success"))
                .commit();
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

    // ---- Favoris / récents / reprise (1.6.20 / 1.7.17) :
    //      métadonnées d'affichage + clé hashée + identifiants
    //      fournisseur non secrets (streamId/seriesId/archiveId),
    //      jamais d'URL en clair (elle peut contenir les
    //      identifiants Xtream). Persistance par source : chaque
    //      entrée porte son sourceId et la clé inclut la source ;
    //      dédoublonnage par clé à la lecture comme à l'écriture.

    public static class Entry {
        public String key = "";
        public String name = "";
        public String logo = "";
        public String group = "";
        public String sourceId = "";
        public boolean vod = false;
        public long when = 0;
        // 1.6.20 : type + identité reconstructible sans URL.
        public String kind = Library.KIND_DIRECT;
        public String streamId = "";
        public String seriesId = "";
        public String archiveId = "";
        public String groupKey = "";
        public String ext = "";
        public int season = -1;
        public int episode = -1;
        /** Clé du conteneur série parent (épisode favori/récent :
         *  rattache l'épisode à sa série dans la section Séries). */
        public String parentKey = "";
        // Stalker (1.6.29) : reconstruction favori/récent.
        public String stalkerCmd = "";
        public String stalkerType = "";
        public String stalkerEpisodes = "";
        // Reprise film/épisode : position et durée connues (ms).
        public long positionMs = 0;
        public long durationMs = 0;
    }

    /**
     * Entrées persistées, ou null si présentes mais
     * illisibles (déchiffrement/JSON en échec : mémoire,
     * Keystore, stockage lent/corrompu sur boîtier ancien).
     * Absent = map vide. Ne jamais confondre les deux :
     * traiter un illisible comme vide puis réécrire
     * écrasait tous les favoris (post-1.6.43).
     */
    private Map<String, Entry> readEntries(String prefKey) {
        String json = crypto.getEncryptedChecked(prefKey);
        if (json == null) return null;
        if (json.isEmpty()) return new LinkedHashMap<>();
        return parseEntriesJson(json);
    }

    /** Parse un JSON d'entrées ; null si corrompu. */
    private Map<String, Entry> parseEntriesJson(String json) {
        Map<String, Entry> map = new LinkedHashMap<>();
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
                e.kind = o.optString("kind",
                        e.vod ? Library.KIND_FILM : Library.KIND_DIRECT);
                e.streamId = o.optString("streamId");
                e.seriesId = o.optString("seriesId");
                e.archiveId = o.optString("archiveId");
                e.groupKey = o.optString("groupKey");
                e.ext = o.optString("ext");
                e.season = o.optInt("season", -1);
                e.episode = o.optInt("episode", -1);
                e.parentKey = o.optString("parentKey");
                e.stalkerCmd = o.optString("stalkerCmd");
                e.stalkerType = o.optString("stalkerType");
                e.stalkerEpisodes = o.optString("stalkerEpisodes");
                e.positionMs = Math.max(0, o.optLong("positionMs"));
                e.durationMs = Math.max(0, o.optLong("durationMs"));
                if (!e.key.isEmpty()) {
                    // Doublon hérité : la dernière occurrence gagne
                    // et prend la place la plus récente.
                    map.remove(e.key);
                    map.put(e.key, e);
                }
            }
        } catch (Exception e) {
            return null;
        }
        return map;
    }

    /**
     * Sérialise les entrées en omettant les champs vides/
     * par défaut (relus avec les mêmes défauts, anciennes
     * versions comprises) : avec les groupes HD auto, le
     * JSON favoris peut compter des milliers d'entrées ;
     * l'alléger réduit mémoire, chiffrement et écriture
     * sur stockage lent (Z8 Pro / Z+ Neo / Z10 SE, 2 Go).
     */
    private String entriesJson(Map<String, Entry> map) {
        JSONArray arr = new JSONArray();
        for (Entry e : map.values()) {
            JSONObject o = new JSONObject();
            try {
                o.put("key", e.key);
                putIfNotEmpty(o, "name", e.name);
                putIfNotEmpty(o, "logo", e.logo);
                putIfNotEmpty(o, "group", e.group);
                putIfNotEmpty(o, "sourceId", e.sourceId);
                if (e.vod) o.put("vod", true);
                if (e.when != 0) o.put("when", e.when);
                putIfNotEmpty(o, "kind", e.kind);
                putIfNotEmpty(o, "streamId", e.streamId);
                putIfNotEmpty(o, "seriesId", e.seriesId);
                putIfNotEmpty(o, "archiveId", e.archiveId);
                putIfNotEmpty(o, "groupKey", e.groupKey);
                putIfNotEmpty(o, "ext", e.ext);
                if (e.season != -1) o.put("season", e.season);
                if (e.episode != -1) o.put("episode", e.episode);
                putIfNotEmpty(o, "parentKey", e.parentKey);
                putIfNotEmpty(o, "stalkerCmd", e.stalkerCmd);
                putIfNotEmpty(o, "stalkerType", e.stalkerType);
                putIfNotEmpty(o, "stalkerEpisodes",
                        e.stalkerEpisodes);
                if (e.positionMs != 0) {
                    o.put("positionMs", e.positionMs);
                }
                if (e.durationMs != 0) {
                    o.put("durationMs", e.durationMs);
                }
            } catch (Exception ignored) {}
            arr.put(o);
        }
        return arr.toString();
    }

    private static void putIfNotEmpty(JSONObject o, String field,
                                      String value)
            throws Exception {
        if (value != null && !value.isEmpty()) o.put(field, value);
    }

    /** Écriture asynchrone (récents fréquents) ; succès dit. */
    private boolean writeEntries(String prefKey,
                                 Map<String, Entry> map) {
        return crypto.putEncrypted(prefKey, entriesJson(map));
    }

    /** Écriture synchrone confirmée (favoris) ; succès dit. */
    private boolean writeEntriesSync(String prefKey,
                                     Map<String, Entry> map) {
        return crypto.putEncryptedSync(prefKey, entriesJson(map));
    }

    private static Entry entryOf(Channel c, Channel parent) {
        Entry e = new Entry();
        e.key = c.key();
        e.name = c.name;
        e.logo = c.logo;
        e.group = c.group;
        e.sourceId = c.sourceId == null ? "" : c.sourceId;
        e.vod = c.vod;
        e.when = System.currentTimeMillis();
        e.kind = Library.kindOf(c);
        e.streamId = c.streamId == null ? "" : c.streamId;
        e.seriesId = c.seriesId == null ? "" : c.seriesId;
        e.archiveId = c.archiveId == null ? "" : c.archiveId;
        e.groupKey = c.groupKey == null ? "" : c.groupKey;
        e.stalkerCmd = c.stalkerCmd == null ? "" : c.stalkerCmd;
        e.stalkerType = c.stalkerType == null ? "" : c.stalkerType;
        e.stalkerEpisodes = c.stalkerEpisodes == null
                ? "" : c.stalkerEpisodes;
        e.ext = Library.extensionOf(c.url);
        e.season = c.seasonNumber;
        e.episode = c.episodeNumber;
        e.parentKey = parent != null ? parent.key() : "";
        if (e.parentKey.isEmpty()
                && Library.KIND_EPISODE.equals(e.kind)
                && !e.archiveId.isEmpty() && !e.streamId.isEmpty()) {
            // Parent Internet Archive : conteneur = item seul.
            Channel probe = new Channel();
            probe.series = true;
            probe.archiveId = e.archiveId;
            probe.sourceId = e.sourceId;
            e.parentKey = probe.key();
        }
        if (e.parentKey.isEmpty()
                && Library.KIND_EPISODE.equals(e.kind)
                && !e.seriesId.isEmpty()) {
            // Parent Xtream déductible sans le conteneur sous la
            // main : même identité que la clé du conteneur.
            Channel probe = new Channel();
            probe.series = true;
            probe.seriesId = e.seriesId;
            probe.sourceId = e.sourceId;
            e.parentKey = probe.key();
        }
        return e;
    }

    // Caches mémoire (une ligne affichée ne déchiffre pas tout le
    // JSON). reloadFavoritesRecents() après un passage par le lecteur,
    // qui écrit via sa propre instance de Store.
    //
    // Correctif favoris post-1.6.43 (Z8 Pro / Z+ Neo / Z10 SE) :
    // - favoritesBaseKeys = clés au dernier état confirmé
    //   commun avec le disque (chargement/écriture réussie),
    //   base de la fusion à trois voies avant écriture ;
    // - favoritesDirty = écriture non confirmée (échec,
    //   stockage plein/lent, persisté illisible jamais lu) :
    //   le cache mémoire fait foi, il n'est jamais jeté à la
    //   relecture et l'écriture est retentée à la prochaine
    //   occasion ;
    // - favoritesLoadedOk = un état persisté valide a déjà
    //   été lu dans cette session (copie de secours si le
    //   disque devient illisible).
    private Map<String, Entry> favoritesCache;
    private Map<String, Entry> recentsCache;
    private java.util.Set<String> favoritesBaseKeys;
    private boolean favoritesDirty;
    private boolean favoritesLoadedOk;
    private boolean recentsUnreadable;
    // Brut chiffré au dernier état confirmé : inchangé =
    // aucune autre instance n'a écrit, on évite de
    // redéchiffrer/reparser tout le JSON favoris à chaque
    // bascule/reprise (boîtier lent, milliers d'entrées).
    private String favoritesPersistedRaw;

    /** Écriture favoris non encore confirmée sur disque. */
    public boolean favoritesDirty() {
        return favoritesDirty;
    }

    public void reloadFavoritesRecents() {
        // Favoris : relire sans jamais jeter un cache non
        // confirmé ni remplacer par un persisté illisible
        // (c'est ce qui faisait disparaître tous les favoris
        // d'un coup au retour premier plan). Persisté
        // lisible et rien en attente = il fait foi (le
        // lecteur a pu écrire via sa propre instance).
        String rawNow = crypto.rawEncrypted(KEY_FAVS);
        boolean unchanged = favoritesCache != null
                && !favoritesDirty && rawNow != null
                && rawNow.equals(favoritesPersistedRaw);
        Map<String, Entry> persisted = unchanged
                ? null : readEntries(KEY_FAVS);
        if (persisted != null) {
            favoritesLoadedOk = true;
            favoritesPersistedRaw = rawNow;
            if (favoritesCache == null || !favoritesDirty) {
                favoritesCache = persisted;
                favoritesBaseKeys =
                        new java.util.LinkedHashSet<>(
                                persisted.keySet());
            } else {
                favoritesCache = mergeEntries(
                        FavoritePersistence.mergeThreeWay(
                                favoritesBaseKeys,
                                persisted.keySet(),
                                favoritesCache.keySet()),
                        persisted, favoritesCache);
                // Retenter l'écriture en attente maintenant
                // que le disque répond.
                persistFavorites();
            }
        }
        Map<String, Entry> persistedRecents =
                readEntries(KEY_RECENTS);
        if (persistedRecents != null) {
            recentsCache = persistedRecents;
            recentsUnreadable = false;
        }
        // Persisté illisible : caches mémoire conservés tels
        // quels, aucune disparition à l'écran.
    }

    private Map<String, Entry> favoritesMap() {
        if (favoritesCache == null) {
            Map<String, Entry> persisted = readEntries(KEY_FAVS);
            if (persisted != null) {
                favoritesCache = persisted;
                favoritesLoadedOk = true;
                favoritesPersistedRaw =
                        crypto.rawEncrypted(KEY_FAVS);
                favoritesBaseKeys =
                        new java.util.LinkedHashSet<>(
                                persisted.keySet());
            } else {
                // Présent mais illisible : affichage vide pour
                // l'instant, mais écritures bloquées tant
                // qu'aucun état valide n'a été lu (ne pas
                // écraser des favoris récupérables).
                favoritesCache = new LinkedHashMap<>();
            }
        }
        return favoritesCache;
    }

    private Map<String, Entry> recentsMap() {
        if (recentsCache == null) {
            Map<String, Entry> persisted =
                    readEntries(KEY_RECENTS);
            if (persisted != null) {
                recentsCache = persisted;
            } else {
                recentsCache = new LinkedHashMap<>();
                recentsUnreadable = true;
            }
        }
        return recentsCache;
    }

    /** Entrées dans l'ordre des clés ; mémoire gagne à clé
     *  égale (métadonnées les plus fraîches de cette
     *  instance), sinon entrée persistée. */
    private static Map<String, Entry> mergeEntries(
            java.util.Set<String> keys,
            Map<String, Entry> persisted,
            Map<String, Entry> memory) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (String key : keys) {
            Entry e = memory != null ? memory.get(key) : null;
            if (e == null && persisted != null) {
                e = persisted.get(key);
            }
            if (e != null) out.put(key, e);
        }
        return out;
    }

    /**
     * Persiste les favoris sans jamais en écraser d'autres :
     * relecture du disque, fusion à trois voies (base
     * confirmée / persisté / mémoire — un ajout d'une autre
     * instance survit, un retrait explicite est respecté,
     * les auto-groupes/rechargements ne retirent rien),
     * écriture synchrone confirmée (commit). Échec =
     * favoritesDirty, cache conservé, nouvel essai plus
     * tard ; retourne le succès disque.
     */
    private boolean persistFavorites() {
        Map<String, Entry> memory = favoritesMap();
        String rawNow = crypto.rawEncrypted(KEY_FAVS);
        if (favoritesLoadedOk && rawNow != null
                && rawNow.equals(favoritesPersistedRaw)) {
            // Aucune autre instance n'a écrit depuis la base
            // confirmée : la mémoire est déjà la fusion,
            // écriture directe sans redéchiffrer tout le JSON.
            boolean ok = writeEntriesSync(KEY_FAVS, memory);
            favoritesDirty = !ok;
            if (ok) {
                favoritesBaseKeys =
                        new java.util.LinkedHashSet<>(
                                memory.keySet());
                favoritesPersistedRaw =
                        crypto.rawEncrypted(KEY_FAVS);
            }
            return ok;
        }
        Map<String, Entry> persisted = readEntries(KEY_FAVS);
        boolean readable = persisted != null;
        if (!FavoritePersistence.canOverwrite(
                favoritesLoadedOk, readable)) {
            favoritesDirty = true;
            return false;
        }
        Map<String, Entry> merged;
        if (readable) {
            favoritesLoadedOk = true;
            merged = mergeEntries(
                    FavoritePersistence.mergeThreeWay(
                            favoritesBaseKeys,
                            persisted.keySet(),
                            memory.keySet()),
                    persisted, memory);
        } else {
            // Disque illisible mais état valide déjà lu : le
            // cache mémoire est la copie de secours à écrire.
            merged = new LinkedHashMap<>(memory);
        }
        favoritesCache = merged;
        boolean ok = writeEntriesSync(KEY_FAVS, merged);
        favoritesDirty = !ok;
        if (ok) {
            favoritesLoadedOk = true;
            favoritesBaseKeys = new java.util.LinkedHashSet<>(
                    merged.keySet());
            favoritesPersistedRaw =
                    crypto.rawEncrypted(KEY_FAVS);
        }
        return ok;
    }

    /**
     * Récents : écriture asynchrone inchangée (fréquente
     * pendant la lecture), sauf si le persisté était
     * illisible au chargement — alors on retente la
     * lecture et on fusionne en union avant d'écrire,
     * jamais d'écrasement d'un illisible par un cache
     * vide/partiel.
     */
    private void writeRecents(Map<String, Entry> map) {
        if (recentsUnreadable) {
            Map<String, Entry> persisted =
                    readEntries(KEY_RECENTS);
            if (persisted == null) return;
            recentsUnreadable = false;
            Map<String, Entry> merged = mergeEntries(
                    FavoritePersistence.mergeUnion(
                            persisted.keySet(), map.keySet(),
                            null),
                    persisted, map);
            trimRecents(merged);
            recentsCache = merged;
            writeEntries(KEY_RECENTS, merged);
            return;
        }
        writeEntries(KEY_RECENTS, map);
    }

    public boolean isFavorite(Channel c) {
        return c != null && favoritesMap().containsKey(c.key());
    }

    /** Bascule le favori ; retourne le nouvel état (true = favori). */
    public boolean toggleFavorite(Channel c) {
        return toggleFavorite(c, null);
    }

    public boolean toggleFavorite(Channel c, Channel parent) {
        Map<String, Entry> map = favoritesMap();
        boolean now;
        if (map.containsKey(c.key())) {
            map.remove(c.key());
            now = false;
        } else {
            map.put(c.key(), entryOf(c, parent));
            now = true;
        }
        // Fusion + écriture confirmée ; échec = cache gardé
        // (favoritesDirty), favori visible et retenté, jamais
        // perdu en silence à la relecture.
        persistFavorites();
        return now;
    }

    /**
     * Ajout en masse aux favoris (groupes HD 1.6.42/auto
     * 1.6.43) : une seule écriture fusionnée et confirmée,
     * dédoublonné, ne retire jamais rien — les favoris
     * manuels existants (y compris ajoutés par une autre
     * instance entre-temps) sont intacts. Groupes déjà
     * activés = 0 ajouté, aucun doublon. Retourne le
     * nombre réellement ajouté ; vérifier
     * {@link #favoritesDirty()} pour le succès disque
     * avant de poser un drapeau « déjà fait ».
     */
    public int addFavoritesBulk(java.util.List<Channel> channels) {
        Map<String, Entry> map = favoritesMap();
        int added = 0;
        if (channels != null) {
            for (Channel c : channels) {
                if (c == null || !c.isFavoriteable()) continue;
                if (!map.containsKey(c.key())) {
                    map.put(c.key(), entryOf(c, null));
                    added++;
                }
            }
        }
        // Écrire aussi si une écriture précédente est en
        // attente : l'appel auto/manuel sert de nouvel essai
        // même quand tout est déjà favori (idempotent).
        if (added > 0 || favoritesDirty) persistFavorites();
        return added;
    }

    /** Favoris de la source active uniquement (ordre d'ajout). */
    public List<Entry> favoritesForSource(String sourceId) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : favoritesMap().values()) {
            if (sameSource(e, sourceId)) out.add(e);
        }
        return out;
    }

    public List<Entry> favorites() {
        return new ArrayList<>(favoritesMap().values());
    }

    /** Clés favorites de la source, pour le filtre par section. */
    public java.util.Set<String> favoriteKeysForSource(String sourceId) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Entry e : favoritesMap().values()) {
            if (sameSource(e, sourceId)) out.add(e.key);
        }
        return out;
    }

    private static boolean sameSource(Entry e, String sourceId) {
        String id = sourceId == null ? "" : sourceId;
        return id.equals(e.sourceId == null ? "" : e.sourceId);
    }

    public void addRecent(Channel c) {
        addRecent(c, null);
    }

    public void addRecent(Channel c, Channel parent) {
        if (c == null || c.transientPlayback) return;
        Map<String, Entry> map = recentsMap();
        Entry previous = map.remove(c.key());
        Entry e = entryOf(c, parent);
        if (previous != null) {
            // Rouvrir ne doit pas effacer la reprise en cours.
            e.positionMs = previous.positionMs;
            e.durationMs = previous.durationMs;
            if (e.parentKey.isEmpty()) e.parentKey = previous.parentKey;
        }
        map.put(c.key(), e);
        trimRecents(map);
        writeRecents(map);
    }

    /** Plafonds : 50 récents par source, 300 au total ; les plus
     *  anciens de la source concernée partent en premier, sans
     *  évincer les récents des autres sources. */
    private static void trimRecents(Map<String, Entry> map) {
        Map<String, Integer> perSource = new java.util.HashMap<>();
        for (Entry e : map.values()) {
            perSource.merge(e.sourceId, 1, Integer::sum);
        }
        java.util.Iterator<Entry> it = map.values().iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            int count = perSource.getOrDefault(e.sourceId, 0);
            if (count > Library.MAX_RECENTS_PER_SOURCE
                    || map.size() > Library.MAX_RECENTS_TOTAL) {
                it.remove();
                perSource.put(e.sourceId, count - 1);
            }
        }
    }

    /** Récents de la source, du plus récent au plus ancien. */
    public List<Entry> recentsForSource(String sourceId) {
        List<Entry> list = new ArrayList<>();
        for (Entry e : recentsMap().values()) {
            if (sameSource(e, sourceId)) list.add(e);
        }
        java.util.Collections.reverse(list);
        return list;
    }

    public List<Entry> recents() {
        List<Entry> list = new ArrayList<>(recentsMap().values());
        java.util.Collections.reverse(list);
        return list;
    }

    public Entry recentEntry(Channel c) {
        return c == null ? null : recentsMap().get(c.key());
    }

    public Entry recentEntryForKey(String key) {
        return key == null ? null : recentsMap().get(key);
    }

    /** Position de reprise à appliquer (0 = début). */
    public long resumePositionMs(Channel c) {
        Entry e = recentEntry(c);
        if (e == null || !Library.isResumable(c)) return 0;
        return Library.resumePositionMs(e.positionMs, e.durationMs);
    }

    /**
     * Enregistre la position film/épisode (lecteur, toutes les
     * quelques secondes et à la sortie). Quasi terminé = reprise
     * effacée mais élément conservé dans les récents. Crée
     * l'entrée récente si besoin (zapping dans le lecteur).
     */
    public void saveProgress(Channel c, long positionMs, long durationMs) {
        saveProgress(c, null, positionMs, durationMs);
    }

    public void saveProgress(Channel c, Channel parent,
                             long positionMs, long durationMs) {
        if (!Library.isResumable(c)) return;
        Map<String, Entry> map = recentsMap();
        Entry e = map.remove(c.key());
        if (e == null) e = entryOf(c, parent);
        else if ((e.parentKey == null || e.parentKey.isEmpty())
                && parent != null) {
            e.parentKey = parent.key();
        }
        e.when = System.currentTimeMillis();
        if (Library.shouldSaveProgress(positionMs, durationMs)) {
            e.positionMs = positionMs;
            if (durationMs > 0) e.durationMs = durationMs;
        } else {
            // Terminé, quasi terminé, ou revenu au début :
            // plus de reprise (le lecteur protège les toutes
            // premières secondes après le lancement).
            e.positionMs = 0;
            if (durationMs > 0) e.durationMs = durationMs;
        }
        map.put(c.key(), e);
        trimRecents(map);
        writeRecents(map);
    }

    /** Efface la reprise (repartir du début, fin de lecture). */
    public void clearProgress(Channel c) {
        if (c == null) return;
        Map<String, Entry> map = recentsMap();
        Entry e = map.get(c.key());
        if (e == null || e.positionMs == 0) return;
        e.positionMs = 0;
        writeRecents(map);
    }

    // ---- Fonctions TV 1.6.41 (non sensibles sauf PIN hashé) ----
    // Groupes épinglés/masqués/verrouillés, chaînes verrouillées,
    // historiques, watchlist : listes de chaînes courtes en
    // préférences locales (clés hashées / noms de groupes,
    // jamais d'URL ni d'identifiant fournisseur).

    public String stringPref(String key, String fallback) {
        try {
            String v = plain.getString("f1641_" + key, fallback);
            return v == null ? fallback : v;
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    public void setStringPref(String key, String value) {
        plain.edit().putString("f1641_" + key,
                value == null ? "" : value).apply();
    }

    public int intPref(String key, int fallback) {
        try {
            return plain.getInt("f1641_" + key, fallback);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    public void setIntPref(String key, int value) {
        plain.edit().putInt("f1641_" + key, value).apply();
    }

    /** Liste persistée (une entrée par ligne, bornée par l'appelant). */
    public java.util.List<String> listPref(String key) {
        java.util.List<String> out = new ArrayList<>();
        String raw = stringPref(key, "");
        if (raw.isEmpty()) return out;
        for (String line : raw.split("\n", -1)) {
            if (!line.trim().isEmpty()) out.add(line.trim());
        }
        return out;
    }

    public void setListPref(String key, java.util.List<String> values) {
        StringBuilder sb = new StringBuilder();
        if (values != null) {
            for (String v : values) {
                if (v == null || v.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(v.trim().replace('\n', ' '));
            }
        }
        setStringPref(key, sb.toString());
    }

    // Sauvegarde chiffrée 1.6.41 : JSON brut local (sources,
    // favoris, récents) lu/écrit tel quel ; le chiffrement par
    // mot de passe utilisateur est fait par TvFeatures avant
    // toute écriture fichier/USB. Jamais de clair sur disque
    // externe.
    public String sourcesJson() {
        return crypto.getEncrypted(KEY_SOURCES, "[]");
    }

    public String favoritesJson() {
        // Cache mémoire = vérité affichée, y compris écriture
        // disque en attente (dirty) : la sauvegarde ne doit
        // pas repartir d'un persisté plus ancien/illisible.
        return entriesJson(favoritesMap());
    }

    public String recentsJson() {
        return entriesJson(recentsMap());
    }

    /**
     * Restauration sauvegarde : sources remplacées comme
     * avant, mais favoris FUSIONNÉS en union (correctif
     * post-1.6.43) — une sauvegarde ancienne/vide ne peut
     * plus effacer les favoris manuels actuels, les
     * entrées restaurées s'ajoutent, à clé égale l'actuel
     * gagne. Écriture favoris synchrone confirmée.
     */
    public void restoreJson(String sources, String favorites,
                            String recents) {
        if (sources != null) crypto.putEncrypted(KEY_SOURCES, sources);
        if (favorites != null) {
            Map<String, Entry> restored =
                    parseEntriesJson(favorites);
            if (restored != null) {
                Map<String, Entry> memory = favoritesMap();
                Map<String, Entry> persisted =
                        readEntries(KEY_FAVS);
                Map<String, Entry> current = persisted != null
                        ? mergeEntries(
                                FavoritePersistence.mergeThreeWay(
                                        favoritesBaseKeys,
                                        persisted.keySet(),
                                        memory.keySet()),
                                persisted, memory)
                        : new LinkedHashMap<>(memory);
                favoritesCache = mergeEntries(
                        FavoritePersistence.mergeUnion(
                                current.keySet(),
                                restored.keySet(), null),
                        restored, current);
                if (persisted != null) {
                    favoritesLoadedOk = true;
                }
                persistFavorites();
            }
            // Sauvegarde favoris corrompue : favoris actuels
            // intacts, rien n'est écrasé.
        }
        if (recents != null) crypto.putEncrypted(KEY_RECENTS, recents);
        reloadFavoritesRecents();
    }
}
