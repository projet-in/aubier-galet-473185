package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Source gratuite Donbonbon (1.3.0) : fusion, à chaque chargement, de
 * playlists publiques maintenues par leurs projets (iptv-org, Free-TV,
 * domaine public). Aucun contenu n'est hébergé ni fourni par
 * l'application : elle relit ces adresses publiques, donc les listes
 * se mettent à jour toutes seules quand les projets amont évoluent.
 *
 * <p>Classe pure, testable hors Android, sans accès réseau : le
 * téléchargement (en flux borné) reste dans MainActivity/Net, la
 * fusion/déduplication/classification est ici.
 */
public final class FreeSource {

    private FreeSource() {}

    /** Type de source stocké localement. */
    public static final String TYPE = "gratuit";
    /** Id stable : réactiver plutôt que dupliquer, favoris conservés
     *  même après suppression puis ré-ajout de la source gratuite. */
    public static final String SOURCE_ID = "gratuit-donbonbon";
    public static final String SOURCE_NAME = "Gratuit Donbonbon";
    public static final String BUTTON_LABEL = "Source gratuite Donbonbon";
    public static final String HONESTY_TEXT =
            "Chaînes et contenus gratuits publics (iptv-org, Free-TV, "
                    + "domaine public) et Internet Archive — films et "
                    + "séries classiques / domaine public. Certaines "
                    + "chaînes peuvent être géo-bloquées ou "
                    + "indisponibles. Aucun contenu payant.";

    public enum Kind { LIVE, FILMS, SERIES }

    /** Une playlist publique amont. */
    public static final class Spec {
        public final String label;       // libellé/préfixe de catégorie
        public final String url;
        public final Kind kind;
        /** EPG d'en-tête à privilégier (guide unique raisonnable). */
        public final boolean epgPreferred;

        Spec(String label, String url, Kind kind, boolean epgPreferred) {
            this.label = label;
            this.url = url;
            this.kind = kind;
            this.epgPreferred = epgPreferred;
        }
    }

    /**
     * Playlists publiques vérifiées le 2026-12-19 (HTTP 200).
     * Ordre = priorité de déduplication : Belgique et France d'abord,
     * animation ensuite, monde après (les doublons gardent le préfixe
     * le plus pertinent), chaînes thématiques Films/Séries (direct,
     * pas de la VOD, 1.5.0), films et séries du domaine public en
     * dernier. Le catalogue Internet Archive (1.5.0) n'est pas une
     * playlist : il est chargé à part, par pages, dans les onglets
     * Films/Séries de cette même source gratuite.
     */
    public static final Spec[] SPECS = {
            new Spec("Belgique",
                    "https://iptv-org.github.io/iptv/countries/be.m3u",
                    Kind.LIVE, false),
            new Spec("France",
                    "https://iptv-org.github.io/iptv/countries/fr.m3u",
                    Kind.LIVE, true),
            new Spec("Animation",
                    "https://iptv-org.github.io/iptv/categories/animation.m3u",
                    Kind.LIVE, true),
            new Spec("Monde",
                    "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
                    Kind.LIVE, false),
            // Chaînes thématiques en direct (778 et 474 entrées
            // relevées le 2026-12-19) : libellés « Chaînes … » pour
            // ne pas les confondre avec les onglets Films/Séries VOD.
            new Spec("Chaînes Films",
                    "https://iptv-org.github.io/iptv/categories/movies.m3u",
                    Kind.LIVE, false),
            new Spec("Chaînes Séries",
                    "https://iptv-org.github.io/iptv/categories/series.m3u",
                    Kind.LIVE, false),
            new Spec("Films gratuits",
                    "https://raw.githubusercontent.com/onlinem3u/publicdomainm3u/main/movies.m3u",
                    Kind.FILMS, false),
            new Spec("Séries gratuites",
                    "https://raw.githubusercontent.com/onlinem3u/publicdomainm3u/main/series.m3u",
                    Kind.SERIES, false),
    };

    /** Résultat du chargement d'une playlist amont (ou de son échec). */
    public static final class Part {
        public final Spec spec;
        public final List<Channel> channels; // vide si échec
        public final String epgUrl;          // x-tvg-url d'en-tête, ou ""
        public final boolean truncated;
        public final boolean failed;

        public Part(Spec spec, List<Channel> channels, String epgUrl,
                    boolean truncated, boolean failed) {
            this.spec = spec;
            this.channels = channels == null ? new ArrayList<>() : channels;
            this.epgUrl = epgUrl == null ? "" : epgUrl;
            this.truncated = truncated;
            this.failed = failed;
        }

        public static Part failure(Spec spec) {
            return new Part(spec, new ArrayList<>(), "", false, true);
        }
    }

    public static final class MergeResult {
        public final List<Channel> channels = new ArrayList<>();
        public final List<String> failedLabels = new ArrayList<>();
        public String epgUrl = "";
        public int duplicatesRemoved = 0;
        public boolean truncated = false;
    }

    public static boolean isFreeType(String type) {
        return TYPE.equals(type);
    }

    /**
     * Fusionne les parties chargées : déduplication par URL de flux
     * (première occurrence conservée, donc préfixe prioritaire),
     * catégories préfixées (« Belgique • … », « Animation • … »,
     * « Films gratuits • … ») en gardant le groupe d'origine, et
     * classement forcé selon la partie (direct / films / séries) pour
     * que les onglets Films et Séries soient justes même si un groupe
     * amont est ambigu. Un échec de partie est simplement listé dans
     * {@link MergeResult#failedLabels} : jamais fatal pour les autres.
     */
    public static MergeResult merge(List<Part> parts) {
        MergeResult out = new MergeResult();
        Set<String> seenUrls = new LinkedHashSet<>();
        String fallbackEpg = "";
        if (parts == null) return out;
        for (Part part : parts) {
            if (part == null || part.spec == null) continue;
            if (part.failed) {
                out.failedLabels.add(part.spec.label);
                continue;
            }
            if (part.truncated) out.truncated = true;
            String epg = validHttpUrl(part.epgUrl);
            if (!epg.isEmpty()) {
                if (part.spec.epgPreferred && out.epgUrl.isEmpty()) {
                    out.epgUrl = epg;
                } else if (fallbackEpg.isEmpty()) {
                    fallbackEpg = epg;
                }
            }
            for (Channel c : part.channels) {
                if (c == null) continue;
                String url = c.url == null ? "" : c.url.trim();
                if (url.isEmpty()) continue;
                if (!seenUrls.add(url)) {
                    out.duplicatesRemoved++;
                    continue;
                }
                c.url = url;
                c.group = prefixedGroup(part.spec.label, c.group);
                // Classement selon la partie, pas selon le groupe amont :
                // une chaîne « Movies » belge reste du direct, un film du
                // domaine public va dans Films, etc.
                c.vod = part.spec.kind == Kind.FILMS;
                c.series = part.spec.kind == Kind.SERIES;
                c.catalogIndex = out.channels.size();
                out.channels.add(c);
            }
        }
        if (out.epgUrl.isEmpty()) out.epgUrl = fallbackEpg;
        return out;
    }

    /** « Préfixe • Groupe d'origine », sans doublon si déjà préfixé. */
    static String prefixedGroup(String prefix, String group) {
        String g = group == null ? "" : group.trim();
        if (g.isEmpty() || g.equals(prefix)) return prefix;
        if (g.startsWith(prefix + " •")) return g;
        return prefix + " • " + g;
    }

    /** URL http(s) raisonnable, sinon "". */
    static String validHttpUrl(String url) {
        if (url == null) return "";
        String u = url.trim();
        if (u.length() > 2048) return "";
        String lower = u.toLowerCase(java.util.Locale.ROOT);
        return (lower.startsWith("https://") || lower.startsWith("http://"))
                ? u : "";
    }

    /** Message français d'échec partiel, ou "" si tout a chargé. */
    public static String partialFailureWarning(MergeResult merged) {
        if (merged == null || merged.failedLabels.isEmpty()) return "";
        return "Partie(s) indisponible(s) : "
                + String.join(", ", merged.failedLabels)
                + " — le reste de la source gratuite est affiché.";
    }
}
