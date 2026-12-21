package be.donbonbon.tv;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Regroupement et libellés des saisons/épisodes (1.4.0). Classe pure,
 * testable hors Android : aucun accès réseau, aucun identifiant, les
 * URL des épisodes ne sont jamais lues ni affichées ici.
 *
 * Ordre d'affichage des onglets : Saison 1, Saison 2, … puis
 * « Spéciaux » (saison 0) puis « Sans saison » (saison inconnue).
 * Saison par défaut : celle du dernier épisode regardé quand elle est
 * connue, sinon Saison 1, sinon la première saison régulière, sinon
 * le premier groupe disponible.
 */
public final class SeriesSeasons {

    /** Saison ou épisode inconnu. La saison 0 = spéciaux. */
    public static final int UNKNOWN = -1;
    /** Au-delà de ce nombre de saisons, un sélecteur direct s'ajoute. */
    public static final int SELECTOR_THRESHOLD = 8;

    private SeriesSeasons() {}

    /** Une saison (ou Spéciaux / Sans saison) et ses épisodes triés. */
    public static final class Season {
        public final int number;
        public final List<Channel> episodes;

        Season(int number, List<Channel> episodes) {
            this.number = number;
            this.episodes = episodes;
        }

        public String label() {
            return seasonLabel(number);
        }

        public String labelWithCount() {
            return label() + " (" + episodes.size() + " épisode"
                    + (episodes.size() > 1 ? "s" : "") + ")";
        }
    }

    public static String seasonLabel(int number) {
        if (number > 0) return "Saison " + number;
        if (number == 0) return "Spéciaux";
        return "Sans saison";
    }

    /** Saison d'un épisode : champ explicite, sinon déduite du nom. */
    public static int seasonOf(Channel episode) {
        if (episode == null) return UNKNOWN;
        if (episode.seasonNumber >= 0) return episode.seasonNumber;
        return Catchup.seasonEpisode(episode.name)[0];
    }

    /** Numéro d'épisode : champ explicite, sinon déduit du nom. */
    public static int episodeOf(Channel episode) {
        if (episode == null) return UNKNOWN;
        if (episode.episodeNumber > 0) return episode.episodeNumber;
        return Catchup.seasonEpisode(episode.name)[1];
    }

    /**
     * Regroupe les épisodes par saison, onglets triés (régulières
     * croissantes, puis Spéciaux, puis Sans saison) et épisodes triés
     * par numéro croissant (numéros inconnus en dernier, ordre
     * d'origine stable). Liste vide ou nulle -> aucun groupe.
     */
    public static List<Season> group(List<Channel> episodes) {
        Map<Integer, List<Channel>> bySeason = new LinkedHashMap<>();
        if (episodes != null) {
            for (Channel ep : episodes) {
                if (ep == null) continue;
                int season = seasonOf(ep);
                List<Channel> bucket = bySeason.get(season);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    bySeason.put(season, bucket);
                }
                bucket.add(ep);
            }
        }
        List<Integer> numbers = new ArrayList<>(bySeason.keySet());
        numbers.sort(Comparator.comparingInt(SeriesSeasons::tabOrder));
        List<Season> out = new ArrayList<>();
        for (int number : numbers) {
            List<Channel> bucket = bySeason.get(number);
            bucket.sort(SeriesSeasons::compareEpisodes);
            out.add(new Season(number, bucket));
        }
        return out;
    }

    /** Régulières d'abord, puis Spéciaux (0), puis Sans saison (-1). */
    private static int tabOrder(int season) {
        if (season > 0) return season;
        if (season == 0) return Integer.MAX_VALUE - 1;
        return Integer.MAX_VALUE;
    }

    private static int compareEpisodes(Channel a, Channel b) {
        int ea = episodeOf(a);
        int eb = episodeOf(b);
        if (ea > 0 && eb > 0 && ea != eb) return Integer.compare(ea, eb);
        if (ea > 0 && eb <= 0) return -1;
        if (ea <= 0 && eb > 0) return 1;
        if (a.catalogIndex != b.catalogIndex) {
            return Integer.compare(a.catalogIndex, b.catalogIndex);
        }
        return String.valueOf(a.name).compareToIgnoreCase(
                String.valueOf(b.name));
    }

    /** Sélecteur « Choisir une saison » utile seulement si beaucoup. */
    public static boolean needsSelector(List<Season> seasons) {
        return seasons != null && seasons.size() > SELECTOR_THRESHOLD;
    }

    /**
     * Index de la saison à ouvrir : saison préférée (dernier épisode
     * regardé) si présente, sinon Saison 1, sinon première régulière,
     * sinon premier groupe. -1 si aucune saison.
     */
    public static int defaultSeasonIndex(List<Season> seasons,
                                         int preferredSeason) {
        if (seasons == null || seasons.isEmpty()) return -1;
        if (preferredSeason != UNKNOWN) {
            for (int i = 0; i < seasons.size(); i++) {
                if (seasons.get(i).number == preferredSeason) return i;
            }
        }
        for (int i = 0; i < seasons.size(); i++) {
            if (seasons.get(i).number == 1) return i;
        }
        for (int i = 0; i < seasons.size(); i++) {
            if (seasons.get(i).number > 0) return i;
        }
        return 0;
    }

    /**
     * Saison du dernier épisode regardé de cette série, d'après les
     * clés hashées des récents (du plus récent au plus ancien).
     * UNKNOWN si aucun épisode de la série n'est dans les récents.
     */
    public static int lastWatchedSeason(List<Channel> episodes,
                                        List<String> recentKeys) {
        Channel ep = lastWatchedEpisode(episodes, recentKeys);
        return ep == null ? UNKNOWN : seasonOf(ep);
    }

    /** Dernier épisode regardé présent dans la liste, ou null. */
    public static Channel lastWatchedEpisode(List<Channel> episodes,
                                             List<String> recentKeys) {
        if (episodes == null || recentKeys == null) return null;
        Map<String, Channel> byKey = new LinkedHashMap<>();
        for (Channel ep : episodes) {
            if (ep != null) byKey.put(ep.key(), ep);
        }
        for (String key : recentKeys) {
            Channel ep = byKey.get(key);
            if (ep != null) return ep;
        }
        return null;
    }

    /** Libellé principal d'un épisode : « E02 — Titre », sinon le nom. */
    public static String episodeLabel(Channel episode, String seriesName) {
        if (episode == null) return "";
        int number = episodeOf(episode);
        String title = cleanTitle(episode, seriesName);
        if (number > 0) {
            String code = String.format(Locale.ROOT, "E%02d", number);
            return title.isEmpty() ? code : code + " — " + title;
        }
        if (!title.isEmpty()) return title;
        String name = episode.name == null ? "" : episode.name.trim();
        return name.isEmpty() ? "Épisode sans titre" : name;
    }

    /**
     * Titre d'épisode nettoyé : champ titre fournisseur s'il existe,
     * sinon suffixe du nom après « S01E02 » / « 1x02 », sans répéter
     * le titre de la série ni le code saison/épisode.
     */
    public static String cleanTitle(Channel episode, String seriesName) {
        if (episode == null) return "";
        String title = episode.episodeTitle == null
                ? "" : episode.episodeTitle.trim();
        if (title.isEmpty()) {
            title = Catchup.episodeTitleSuffix(episode.name);
        }
        if (title.isEmpty() && episode.name != null) {
            String name = episode.name.trim();
            String series = seriesName == null ? "" : seriesName.trim();
            if (!series.isEmpty() && name.length() > series.length()
                    && name.regionMatches(true, 0, series, 0,
                            series.length())) {
                title = stripSeparators(
                        name.substring(series.length()).trim());
            }
        }
        title = stripSeparators(title);
        String series = seriesName == null ? "" : seriesName.trim();
        if (title.equalsIgnoreCase(series)) return "";
        if (Catchup.episodeLabel(title).equalsIgnoreCase(title)) return "";
        // « Titre de la série S01E02 Vrai titre » dans le champ titre.
        String suffix = Catchup.episodeTitleSuffix(title);
        if (!suffix.isEmpty()) title = stripSeparators(suffix);
        if (title.equalsIgnoreCase(series)) return "";
        return title;
    }

    private static String stripSeparators(String s) {
        if (s == null) return "";
        String out = s.trim();
        while (!out.isEmpty() && "—–-·:|".indexOf(out.charAt(0)) >= 0) {
            out = out.substring(1).trim();
        }
        return out;
    }

    /**
     * Ligne secondaire : saison, durée et date quand la source les
     * fournit. Rien n'est inventé si les champs sont absents.
     */
    public static String episodeMeta(Channel episode) {
        if (episode == null) return "";
        StringBuilder sb = new StringBuilder();
        int season = seasonOf(episode);
        if (season > 0) sb.append("Saison ").append(season);
        else if (season == 0) sb.append("Spécial");
        if (episode.durationSeconds > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(formatDuration(episode.durationSeconds));
        }
        if (episode.addedAtMs > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(new SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
                    .format(new Date(episode.addedAtMs)));
        } else if (episode.releaseYear > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(episode.releaseYear);
        }
        return sb.toString();
    }

    /** « 42 min », « 1 h 05 », « 2 h ». */
    public static String formatDuration(int seconds) {
        if (seconds <= 0) return "";
        int minutes = Math.max(1, Math.round(seconds / 60f));
        if (minutes < 60) return minutes + " min";
        int hours = minutes / 60;
        int rest = minutes % 60;
        return rest == 0 ? hours + " h"
                : String.format(Locale.ROOT, "%d h %02d", hours, rest);
    }

    /** Durée fournisseur : secondes, « HH:MM:SS », « MM:SS » ou minutes. */
    public static int parseDurationSeconds(String value) {
        if (value == null) return 0;
        String v = value.trim();
        if (v.isEmpty()) return 0;
        try {
            if (v.contains(":")) {
                String[] parts = v.split(":");
                long total = 0;
                for (String part : parts) {
                    total = total * 60 + Long.parseLong(part.trim());
                }
                return total > 0 && total <= 24L * 3600 ? (int) total : 0;
            }
            double n = Double.parseDouble(v.replace(',', '.'));
            if (n <= 0) return 0;
            // Valeur faible sans unité : minutes (ex. 42) ; sinon secondes.
            double seconds = n < 300 ? n * 60 : n;
            return seconds <= 24 * 3600 ? (int) Math.round(seconds) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Total d'épisodes de toutes les saisons. */
    public static int totalEpisodes(List<Season> seasons) {
        int total = 0;
        if (seasons != null) {
            for (Season s : seasons) total += s.episodes.size();
        }
        return total;
    }

    /** Clés d'épisodes, pour tests et résolution des récents. */
    public static Set<String> keysOf(List<Channel> episodes) {
        Set<String> out = new java.util.LinkedHashSet<>();
        if (episodes != null) {
            for (Channel ep : episodes) if (ep != null) out.add(ep.key());
        }
        return out;
    }
}
