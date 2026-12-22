package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regroupement par série des épisodes gratuits (1.6.0) : séries M3U
 * du domaine public et items Internet Archive {@code classic_tv}.
 *
 * <p>Avant, chaque épisode/item apparaissait comme une entrée séparée
 * dans l'onglet Séries, en vrac. Ici, une seule entrée par série :
 * titre propre, épisodes et saisons connus/chargés, plage d'années,
 * vignette ; le clic ouvre l'écran saisons existant.
 *
 * <p>Classe pure, testable hors Android, sans réseau. Le regroupement
 * est prudent : clé exacte du titre normalisé (accents, casse,
 * ponctuation, article initial ignorés), jamais de fusion floue —
 * « Star Trek » et « Star Trek Voyager », ou deux remakes distingués
 * par l'année dans le titre, restent des séries différentes. Un
 * épisode sans série identifiable devient sa propre entrée propre :
 * rien n'est perdu ni dupliqué (déduplication par URL/identifiant).
 *
 * <p>Internet Archive : on regroupe les items <em>chargés</em>
 * (pagination API) ; « Charger plus » ré-applique le regroupement à
 * l'ensemble chargé, donc les nouveaux épisodes fusionnent dans les
 * séries existantes sans doublon d'entrée. Un item sans marqueur
 * d'épisode peut contenir plusieurs fichiers : il est marqué
 * {@link Channel#archivePack} et résolu paresseusement à l'ouverture,
 * jamais item par item dans la liste.
 */
public final class SeriesGrouping {

    private SeriesGrouping() {}

    /** Une série regroupée : conteneur d'affichage + ses épisodes. */
    public static final class Group {
        public final Channel container;
        public final List<Channel> episodes;

        Group(Channel container, List<Channel> episodes) {
            this.container = container;
            this.episodes = episodes;
        }
    }

    /** Résultat d'analyse d'un titre d'épisode/item. */
    public static final class Parsed {
        public String seriesTitle = "";
        public String episodeTitle = "";
        public int season = -1;
        public int episode = -1;
        /** Marqueur d'épisode explicite trouvé (S01E02, Episode 5…). */
        public boolean explicit = false;
        /** Préfixe « Série - Titre d'épisode » sans numéro. */
        public boolean prefixOnly = false;
    }

    private static final Pattern SEPARATOR = Pattern.compile(
            "\\s+[-–—:]\\s+");
    private static final Pattern LEADING_NUMBER = Pattern.compile(
            "^(\\d{1,3})\\s*[-–—.):]\\s*(.*)$");
    private static final Pattern TRAILING_YEAR_PAREN = Pattern.compile(
            "\\s*\\((?:19|20)\\d{2}\\)\\s*$");
    private static final Pattern TRAILING_TAGS = Pattern.compile(
            "(?i)\\s*[\\[(][^\\])]*[\\])]\\s*$");
    private static final Pattern QUALITY_SUFFIX = Pattern.compile(
            "(?i)[ ._-]+(480p|720p|1080p|2160p|4k|hd|sd|webrip|bluray|"
                    + "x264|x265|h264|h265|complete series|full series|"
                    + "tv series|series complete)\\s*$");
    private static final Pattern IDENTIFIER_EPISODE = Pattern.compile(
            "(?i)^(.+?)[._-]*s(\\d{1,2})[._-]*e(\\d{1,3})(?:[._-].*)?$");
    private static final Set<String> ARTICLES = new LinkedHashSet<>();
    static {
        ARTICLES.add("the"); ARTICLES.add("a"); ARTICLES.add("an");
        ARTICLES.add("le"); ARTICLES.add("la"); ARTICLES.add("les");
        ARTICLES.add("l"); ARTICLES.add("un"); ARTICLES.add("une");
        ARTICLES.add("des"); ARTICLES.add("der"); ARTICLES.add("die");
        ARTICLES.add("das"); ARTICLES.add("il"); ARTICLES.add("el");
    }

    /**
     * Regroupe des épisodes/items en séries. {@code archive} marque
     * les compteurs comme « chargés » (pagination Internet Archive).
     * Les épisodes gardent leur identité (URL ou identifiant archive)
     * pour favoris/récents ; saison/numéro/titre d'épisode déduits
     * sont posés sur l'épisode quand ils manquent.
     */
    public static List<Group> group(List<Channel> items, boolean archive) {
        List<Group> out = new ArrayList<>();
        if (items == null || items.isEmpty()) return out;

        // 1) Analyse de chaque titre ; déduplication par URL/id.
        List<Channel> kept = new ArrayList<>();
        List<Parsed> parsed = new ArrayList<>();
        Set<String> seenIdentity = new LinkedHashSet<>();
        for (Channel c : items) {
            if (c == null) continue;
            String identity = identityOf(c);
            if (!identity.isEmpty() && !seenIdentity.add(identity)) {
                continue;
            }
            kept.add(c);
            parsed.add(parse(c));
        }

        // 2) Séries explicites connues + préfixes répétés : un titre
        // « Série - Titre d'épisode » sans numéro ne fusionne que si
        // le préfixe est déjà une série explicite ou revient au
        // moins deux fois (sinon entrée propre, pas d'invention).
        Set<String> explicitKeys = new LinkedHashSet<>();
        Map<String, Integer> prefixCounts = new HashMap<>();
        for (Parsed p : parsed) {
            String key = normalizeKey(p.seriesTitle);
            if (key.isEmpty()) continue;
            if (p.explicit) explicitKeys.add(key);
            else if (p.prefixOnly) {
                Integer n = prefixCounts.get(key);
                prefixCounts.put(key, n == null ? 1 : n + 1);
            }
        }

        // 3) Affectation à une série (clé normalisée exacte).
        Map<String, List<Channel>> byKey = new LinkedHashMap<>();
        Map<String, Parsed> representative = new LinkedHashMap<>();
        for (int i = 0; i < kept.size(); i++) {
            Channel c = kept.get(i);
            Parsed p = parsed.get(i);
            String key = normalizeKey(p.seriesTitle);
            boolean mergeable = p.explicit
                    || explicitKeys.contains(key)
                    || (p.prefixOnly
                            && prefixCounts.getOrDefault(key, 0) >= 2);
            if (!mergeable || key.isEmpty()) {
                // Entrée propre : titre nettoyé complet, jamais perdue.
                p = ownEntry(c);
                key = "own:" + identityOf(c) + "|" + normalizeKey(p.seriesTitle);
            }
            applyParsed(c, p);
            List<Channel> bucket = byKey.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byKey.put(key, bucket);
                representative.put(key, p);
            }
            bucket.add(c);
        }

        // 4) Conteneurs d'affichage.
        for (Map.Entry<String, List<Channel>> e : byKey.entrySet()) {
            List<Channel> episodes = e.getValue();
            Channel container = buildContainer(
                    representative.get(e.getKey()), episodes, archive);
            container.groupKey = e.getKey();
            out.add(new Group(container, episodes));
        }
        return out;
    }

    private static String identityOf(Channel c) {
        if (c.archiveId != null && !c.archiveId.isEmpty()) {
            return "ia:" + c.archiveId
                    + (c.streamId == null || c.streamId.isEmpty()
                            ? "" : "|" + c.streamId);
        }
        if (c.url != null && !c.url.trim().isEmpty()) {
            return "url:" + c.url.trim();
        }
        return "";
    }

    /** Entrée propre : le titre complet nettoyé devient la série. */
    private static Parsed ownEntry(Channel c) {
        Parsed p = new Parsed();
        p.seriesTitle = cleanSeriesTitle(c.name);
        if (p.seriesTitle.isEmpty()) p.seriesTitle = "Série sans titre";
        int[] se = Catchup.seasonEpisode(c.name);
        p.season = se[0];
        p.episode = se[1];
        p.explicit = se[1] > 0;
        return p;
    }

    private static void applyParsed(Channel c, Parsed p) {
        if (c.seasonNumber < 0 && p.season >= 0) c.seasonNumber = p.season;
        if (c.episodeNumber <= 0 && p.episode > 0) {
            c.episodeNumber = p.episode;
        }
        if ((c.episodeTitle == null || c.episodeTitle.isEmpty())
                && !p.episodeTitle.isEmpty()) {
            c.episodeTitle = p.episodeTitle;
        }
        // Item archive sans marqueur : peut contenir tous les
        // épisodes en fichiers ; résolution paresseuse à l'ouverture.
        if (c.archiveId != null && !c.archiveId.isEmpty()
                && !p.explicit && !p.prefixOnly) {
            c.archivePack = true;
        }
    }

    /** Groupe réel le plus fréquent ; à défaut le premier
     *  groupe non vide, sinon vide. */
    private static String dominantGroup(List<Channel> episodes) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        String firstNonEmpty = "";
        for (Channel ep : episodes) {
            String g = ep.group == null ? "" : ep.group.trim();
            if (g.isEmpty()) continue;
            if (firstNonEmpty.isEmpty()) firstNonEmpty = g;
            if (!CatalogRows.isCatchAllCategory(g)) {
                counts.merge(g, 1, Integer::sum);
            }
        }
        String best = "";
        int bestCount = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        return best.isEmpty() ? firstNonEmpty : best;
    }

    private static Channel buildContainer(Parsed rep,
                                          List<Channel> episodes,
                                          boolean archive) {
        Channel first = episodes.get(0);
        Channel container = new Channel();
        container.name = rep.seriesTitle;
        // 1.6.32 : catégorie du conteneur = groupe réel le
        // plus fréquent des épisodes (avant : groupe du 1er
        // épisode, souvent « Autre »/vide alors que les
        // autres épisodes portent la vraie catégorie, d'où
        // des Séries M3U sans rangées catégories). Genre
        // repris du premier épisode qui en donne un.
        container.group = dominantGroup(episodes);
        for (Channel ep : episodes) {
            if (ep.genre != null && !ep.genre.trim().isEmpty()) {
                container.genre = ep.genre;
                break;
            }
        }
        container.sourceId = first.sourceId;
        container.series = true;
        container.groupedSeries = true;
        container.groupedArchive = archive;
        container.catalogIndex = Integer.MAX_VALUE;
        Set<Integer> seasons = new LinkedHashSet<>();
        int yearMin = 0;
        int yearMax = 0;
        for (Channel ep : episodes) {
            if (container.logo == null || container.logo.isEmpty()) {
                container.logo = ep.logo == null ? "" : ep.logo;
            }
            container.catalogIndex = Math.min(
                    container.catalogIndex, ep.catalogIndex);
            container.addedAtMs = Math.max(container.addedAtMs, ep.addedAtMs);
            if (ep.rating > container.rating) container.rating = ep.rating;
            int season = ep.seasonNumber >= 0
                    ? ep.seasonNumber
                    : Catchup.seasonEpisode(ep.name)[0];
            if (season >= 0) seasons.add(season);
            int year = ep.releaseYear > 0
                    ? ep.releaseYear : CatalogFilter.extractYear(ep.name);
            if (year >= 1800 && year <= 2099) {
                yearMin = yearMin == 0 ? year : Math.min(yearMin, year);
                yearMax = Math.max(yearMax, year);
            }
        }
        if (container.catalogIndex == Integer.MAX_VALUE) {
            container.catalogIndex = 0;
        }
        container.groupedEpisodeCount = episodes.size();
        container.groupedSeasonCount = seasons.size();
        container.releaseYear = yearMin;
        container.yearEnd = yearMax;
        return container;
    }

    /**
     * Analyse un titre d'épisode/item : marqueurs S01E02, 1x02,
     * « Saison 1 Épisode 2 », « Episode 5 » / « Ep. 5 », identifiant
     * archive « serie-s01e02 », sinon préfixe « Série - Épisode ».
     */
    public static Parsed parse(Channel c) {
        Parsed p = new Parsed();
        String name = c == null || c.name == null ? "" : c.name.trim();
        int[] se = Catchup.seasonEpisode(name);
        if (se[1] > 0 || (se[0] >= 0 && Catchup.looksLikeEpisode(name))) {
            p.explicit = true;
            p.season = se[0];
            p.episode = se[1];
            p.seriesTitle = cleanSeriesTitle(Catchup.seriesTitle(name));
            p.episodeTitle = cleanEpisodeTitle(
                    Catchup.episodeTitleSuffix(name));
            if (!p.seriesTitle.isEmpty()) return p;
        }
        // Identifiant archive porteur du marqueur (titre muet).
        if (c != null && c.archiveId != null && !c.archiveId.isEmpty()) {
            Matcher m = IDENTIFIER_EPISODE.matcher(c.archiveId.trim());
            if (m.matches()) {
                p.explicit = true;
                p.season = Integer.parseInt(m.group(2));
                p.episode = Integer.parseInt(m.group(3));
                String fromId = m.group(1).replaceAll("[._-]+", " ").trim();
                // Le titre affiché reste prioritaire s'il est propre.
                String titleSeries = cleanSeriesTitle(name);
                // Titre affiché prioritaire seulement s'il nomme
                // bien la série de l'identifiant ; sinon le slug.
                p.seriesTitle = !titleSeries.isEmpty()
                        && normalizeKey(titleSeries)
                                .contains(normalizeKey(fromId))
                        ? titleSeries : titleCase(fromId);
                return p;
            }
        }
        // Préfixe « Série - Titre d'épisode » / « Série : Titre ».
        Matcher sep = SEPARATOR.matcher(name);
        if (sep.find()) {
            String prefix = cleanSeriesTitle(name.substring(0, sep.start()));
            String suffix = name.substring(sep.end()).trim();
            if (prefix.length() >= 2 && !suffix.isEmpty()) {
                p.prefixOnly = true;
                p.seriesTitle = prefix;
                Matcher leading = LEADING_NUMBER.matcher(suffix);
                if (leading.matches()) {
                    p.episode = Integer.parseInt(leading.group(1));
                    p.episodeTitle = cleanEpisodeTitle(leading.group(2));
                } else {
                    p.episodeTitle = cleanEpisodeTitle(suffix);
                }
                return p;
            }
        }
        p.seriesTitle = cleanSeriesTitle(name);
        return p;
    }

    /**
     * Titre de série propre : séparateurs, année entre parenthèses,
     * étiquettes [..]/(..) et suffixes qualité retirés. L'année
     * autonome dans le titre est conservée (remakes distincts).
     */
    public static String cleanSeriesTitle(String title) {
        if (title == null) return "";
        String out = title.trim();
        out = out.replace('_', ' ');
        boolean changed = true;
        while (changed && !out.isEmpty()) {
            changed = false;
            String next = TRAILING_YEAR_PAREN.matcher(out).replaceAll("");
            next = TRAILING_TAGS.matcher(next).replaceAll("");
            next = QUALITY_SUFFIX.matcher(next).replaceAll("");
            next = stripSeparators(next);
            if (!next.equals(out)) {
                out = next;
                changed = true;
            }
        }
        return out.replaceAll("\\s+", " ").trim();
    }

    public static String cleanEpisodeTitle(String title) {
        if (title == null) return "";
        String out = stripSeparators(title.replace('_', ' ').trim());
        out = TRAILING_TAGS.matcher(out).replaceAll("");
        out = QUALITY_SUFFIX.matcher(out).replaceAll("");
        return stripSeparators(out).replaceAll("\\s+", " ").trim();
    }

    private static String stripSeparators(String s) {
        String out = s == null ? "" : s.trim();
        while (!out.isEmpty()
                && "—–-·:|".indexOf(out.charAt(0)) >= 0) {
            out = out.substring(1).trim();
        }
        while (!out.isEmpty()
                && "—–-·:|".indexOf(out.charAt(out.length() - 1)) >= 0) {
            out = out.substring(0, out.length() - 1).trim();
        }
        return out;
    }

    /**
     * Clé de regroupement : titre normalisé (accents/casse/
     * ponctuation ignorés), article initial retiré (« The X » = « X »,
     * « L'X » = « X »), « X, The » ramené à « X ». Le reste des mots
     * doit être identique : aucune fusion floue.
     */
    public static String normalizeKey(String title) {
        String normalized = CatalogFilter.normalize(
                cleanSeriesTitle(title == null ? "" : title));
        if (normalized.isEmpty()) return "";
        String[] tokens = normalized.split(" ");
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (token.isEmpty()) continue;
            if (i == 0 && ARTICLES.contains(token) && tokens.length > 1) {
                continue;
            }
            if (i == tokens.length - 1 && ARTICLES.contains(token)
                    && tokens.length > 1) {
                continue;
            }
            kept.add(token);
        }
        return String.join(" ", kept);
    }

    private static String titleCase(String value) {
        StringBuilder out = new StringBuilder();
        for (String word : value.toLowerCase(Locale.ROOT).split(" ")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) out.append(word.substring(1));
        }
        return out.toString();
    }

    /**
     * Ligne secondaire d'une série regroupée : « 12 épisodes
     * chargés • 2 saisons connues • 1955-1957 » (Archive, pagination)
     * ou « 12 épisodes • 2 saisons » (M3U, total connu).
     */
    public static String containerMeta(Channel container) {
        if (container == null || !container.groupedSeries) return "";
        StringBuilder sb = new StringBuilder();
        int episodes = container.groupedEpisodeCount;
        if (episodes > 0) {
            sb.append(episodes).append(" épisode")
                    .append(episodes > 1 ? "s" : "");
            if (container.groupedArchive) sb.append(" chargé")
                    .append(episodes > 1 ? "s" : "");
        }
        int seasons = container.groupedSeasonCount;
        if (seasons > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(seasons).append(" saison")
                    .append(seasons > 1 ? "s" : "");
            if (container.groupedArchive) sb.append(" connue")
                    .append(seasons > 1 ? "s" : "");
        }
        if (container.releaseYear > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(container.releaseYear);
            if (container.yearEnd > container.releaseYear) {
                sb.append('-').append(container.yearEnd);
            }
        }
        return sb.toString();
    }
}
