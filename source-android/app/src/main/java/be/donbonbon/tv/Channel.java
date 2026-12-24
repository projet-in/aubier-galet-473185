package be.donbonbon.tv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Une chaîne live, un film, une série ou un épisode.
 *  L'URL peut contenir des identifiants (Xtream) : ne jamais la
 *  journaliser ni l'afficher. */
public class Channel {
    public String name = "";
    public String url = "";
    public String altUrl = "";      // ex. variante .ts si .m3u8 échoue
    public String logo = "";
    public String group = "";
    public String tvgId = "";
    public boolean vod = false;     // film
    public boolean series = false;  // série (conteneur d'épisodes) ou épisode
    public String sourceId = "";
    // Xtream / replay
    public String streamId = "";        // id Xtream live/film/épisode
    public String seriesId = "";        // id Xtream de la série
    public String categoryId = "";      // catégorie Xtream
    public int archiveDays = 0;         // tv_archive_duration (jours), 0 = pas de replay
    // M3U catchup
    public String catchupType = "";     // ex. "default", "append", "shift"
    public String catchupSource = "";   // gabarit d'URL catchup-source
    public int catchupDays = 0;         // catchup-days / tvg-rec
    // Métadonnées catalogue Films/Séries (1.2.0)
    public long addedAtMs = 0;          // date d'ajout fournisseur, 0 = inconnue
    public int releaseYear = 0;         // année de sortie, 0 = inconnue
    public double rating = -1;          // note normalisée /10, -1 = inconnue
    public int catalogIndex = 0;        // ordre stable dans la source
    // Fiche film/série (1.6.24) : métadonnées quand la source
    // les donne dès le catalogue (Xtream cast/director/genre,
    // attributs M3U) ; vide sinon, complétées à l'ouverture
    // de la fiche par get_vod_info/get_series_info (TitleInfo).
    public String cast = "";
    public String director = "";
    public String genre = "";
    // Épisodes de série (1.4.0) : -1 = inconnu, saison 0 = spéciaux
    public int seasonNumber = -1;
    public int episodeNumber = -1;
    public String episodeTitle = "";    // titre propre, si la source le donne
    public int durationSeconds = 0;     // durée épisode, 0 = inconnue
    // Internet Archive (1.5.0, source gratuite uniquement) :
    // identifiant archive.org de l'item ; l'URL de lecture du
    // catalogue est résolue à l'ouverture (métadonnées), streamId
    // porte alors le nom du fichier pour les épisodes/parties.
    public String archiveId = "";
    // Séries gratuites regroupées (1.6.0) : conteneur d'une série
    // reconstruite depuis ses épisodes/items (M3U domaine public et
    // Internet Archive classic_tv). groupKey = clé normalisée du
    // titre de série (identité favori stable), compteurs connus ou
    // chargés, plage d'années. groupedArchive = compteurs « chargés »
    // (pagination API : le total réel peut dépasser le chargé).
    public String groupKey = "";
    public int groupedEpisodeCount = 0;
    public int groupedSeasonCount = 0;
    public int yearEnd = 0;
    public boolean groupedSeries = false;
    public boolean groupedArchive = false;
    /** Item Internet Archive sans marqueur d'épisode : peut contenir
     *  plusieurs fichiers épisodes, résolus paresseusement à l'ouverture. */
    public boolean archivePack = false;
    /** Lecture ponctuelle (replay/catchup) : URL unique, jamais
     *  en favori, jamais en récents, pas de reprise (1.6.20). */
    public boolean transientPlayback = false;
    // Stalker/Ministra (1.6.29) : commande portail à résoudre
    // par create_link à la lecture (jamais jouable telle
    // quelle), type itv/vod/series, numéros d'épisodes CSV.
    public String stalkerCmd = "";
    public String stalkerType = "";
    public String stalkerEpisodes = "";
    /** Clé favorite d'origine, seulement pour l'entrée
     *  reconstruite depuis les favoris quand la chaîne est
     *  absente du catalogue/index courant (rechargement,
     *  cache partiel, source M3U/Stalker sans URL
     *  reconstructible) : le favori reste visible et
     *  retirable au lieu de disparaître de l'onglet
     *  Favoris. Jamais posée sur une chaîne catalogue,
     *  jamais persistée dans le cache catalogue. */
    public String storedFavoriteKey = "";

    private static final char[] HEX =
            "0123456789abcdef".toCharArray();
    private static final ThreadLocal<MessageDigest> DIGEST =
            ThreadLocal.withInitial(() -> {
                try {
                    return MessageDigest.getInstance("SHA-256");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });

    private volatile String cachedKey;
    private volatile String searchText;
    private volatile String normalizedName;

    public Channel() {}

    public Channel(String name, String url, String logo, String group, String tvgId) {
        this.name = name == null ? "" : name;
        this.url = url == null ? "" : url;
        this.logo = logo == null ? "" : logo;
        this.group = group == null ? "" : group;
        this.tvgId = tvgId == null ? "" : tvgId;
    }

    /** Replay disponible sur cette chaîne (Xtream archive ou M3U catchup) ? */
    public boolean hasReplay() {
        return archiveDays > 0
                || (catchupSource != null && !catchupSource.isEmpty())
                || catchupDays > 0;
    }

    public int replayDays() {
        return Math.max(archiveDays, catchupDays);
    }

    /**
     * Index de recherche normalisé (1.6.25) : construit une
     * fois au chargement du catalogue, en arrière-plan (voir
     * buildChannelIndex / chargements de section), jamais à
     * la première frappe sur le fil principal. Ne contient
     * volontairement ni acteurs ni réalisateur : la recherche
     * par acteur reste réservée à la fiche (clic acteur).
     * Idempotent et sûr entre fils (valeurs volatiles,
     * recalcul concurrent bénin à résultat identique).
     */
    public void prepareSearchIndex() {
        if (normalizedName == null) {
            normalizedName = CatalogFilter.normalize(name);
        }
        if (searchText == null) {
            searchText = CatalogFilter.normalize(name + " " + group
                    + (releaseYear > 0 ? " " + releaseYear : ""));
        }
    }

    /** Index déjà construit ? (tests / diagnostic). */
    public boolean searchIndexReady() {
        return searchText != null && normalizedName != null;
    }

    /** Texte de recherche pré-calculé une fois (listes fluides). */
    public String searchText() {
        String value = searchText;
        if (value == null) {
            prepareSearchIndex();
            value = searchText;
        }
        return value;
    }

    /** Nom normalisé en cache (tri A→Z et égalités sans
     *  re-normaliser à chaque comparaison, 1.6.25). */
    public String normalizedName() {
        String value = normalizedName;
        if (value == null) {
            prepareSearchIndex();
            value = normalizedName;
        }
        return value;
    }

    /** Clé stable et non réversible (hash) pour favoris/récents :
     *  ne contient pas l'URL en clair. Mise en cache (optimisation 1.1.0 :
     *  avant, le hash était recalculé à chaque ligne affichée). */
    /** Favori possible : flux direct/film/épisode, item Internet
     *  Archive dont l'URL sera résolue à l'ouverture, série
     *  regroupée, ou conteneur série Xtream (sans URL propre,
     *  identité = seriesId — 1.6.20 : avant, une série Xtream
     *  ne pouvait pas être mise en favori). */
    public boolean isFavoriteable() {
        if (transientPlayback) return false;
        // Entrée favori reconstruite sans flux : retirable.
        if (!storedFavoriteKey.isEmpty()) return true;
        return !url.isEmpty() || !archiveId.isEmpty() || groupedSeries
                || !stalkerCmd.isEmpty()
                || (series && !seriesId.isEmpty());
    }

    public String key() {
        if (!storedFavoriteKey.isEmpty()) return storedFavoriteKey;
        String cached = cachedKey;
        if (cached != null) return cached;
        // Internet Archive : identité stable avant et après résolution
        // de l'URL (catalogue, copie jouable, favoris, récents).
        String identity = groupedSeries && !groupKey.isEmpty()
                ? "group:" + groupKey
                : !archiveId.isEmpty()
                ? "ia:" + archiveId
                        + (streamId.isEmpty() ? "" : "|" + streamId)
                : !stalkerCmd.isEmpty()
                ? "stalker:" + stalkerType + ":" + streamId
                        + ":" + episodeNumber
                : !url.isEmpty() ? url
                : (!seriesId.isEmpty() ? "series:" + seriesId : name);
        try {
            // 1.6.12 : même clé SHA-256 (favoris inchangés), mais
            // digest réutilisé par fil et hexadécimal sans
            // String.format par octet — l'index de 30 000+ entrées
            // ne paie plus 16 formatages par chaîne.
            MessageDigest md = DIGEST.get();
            md.reset();
            byte[] h = md.digest((sourceId + "|" + identity)
                    .getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[32];
            for (int i = 0; i < 16 && i < h.length; i++) {
                hex[i * 2] = HEX[(h[i] >> 4) & 0xF];
                hex[i * 2 + 1] = HEX[h[i] & 0xF];
            }
            cached = new String(hex);
        } catch (Exception e) {
            cached = Integer.toHexString((sourceId + identity).hashCode());
        }
        cachedKey = cached;
        return cached;
    }
}
