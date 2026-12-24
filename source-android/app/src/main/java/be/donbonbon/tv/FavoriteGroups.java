package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Groupes favoris préprogrammés (1.6.42) : France HD,
 * Belgique HD, Sport HD, générés depuis le catalogue Direct
 * de la source active. Logique pure, aucun réseau.
 *
 * Qualité STRICTE HD/FHD (demande David) : le marqueur de
 * qualité doit être dans le NOM de la chaîne (HD, FHD,
 * Full HD, 1080/1080p/1080i) — une catégorie fournisseur
 * « HD » ne suffit pas. Toute mention SD, 4K, UHD ou 2160
 * dans le nom exclut la chaîne, même si HD y figure aussi.
 * France/Belgique/Sport : catégorie ou nom (FR/France/
 * Français, BE/Belgique/Belge, Sport/Foot/…). Groupes
 * persistés par source (clés hashées, jamais d'URL) ;
 * régénération sans doublons, favoris manuels jamais
 * écrasés (l'ajout en masse ne fait qu'ajouter).
 *
 * 1.6.43 / store 1.7.40 : au premier catalogue Direct
 * complet d'une source, les trois groupes sont générés
 * ET ajoutés automatiquement aux favoris, une seule fois
 * par source (drapeau persisté {@link #autoPrefKey}).
 * Ensuite aucun ré-ajout automatique : un favori retiré
 * manuellement reste retiré, « Effacer les groupes »
 * pose aussi le drapeau. Catalogue complet sans aucun
 * match HD : drapeau posé quand même (pas de rescan à
 * chaque chargement sur boîtier faible ; régénération
 * manuelle toujours possible depuis le dialogue).
 */
public final class FavoriteGroups {

    private FavoriteGroups() {}

    public static final String FRANCE_HD = "france_hd";
    public static final String BELGIQUE_HD = "belgique_hd";
    public static final String SPORT_HD = "sport_hd";

    public static final String[] GROUP_IDS = {
            FRANCE_HD, BELGIQUE_HD, SPORT_HD};
    public static final String[] GROUP_LABELS = {
            "France HD", "Belgique HD", "Sport HD"};

    /** Borne par groupe : mémoire boîtier 2 Go protégée. */
    public static final int MAX_PER_GROUP = 1000;

    public static String labelOf(String groupId) {
        for (int i = 0; i < GROUP_IDS.length; i++) {
            if (GROUP_IDS[i].equals(groupId)) return GROUP_LABELS[i];
        }
        return groupId == null ? "" : groupId;
    }

    /**
     * Qualité HD/FHD stricte d'après le nom seul.
     * Accepté : jeton hd/fhd, « full hd », 1080/1080p/1080i,
     * ou nom collé type « tf1hd »/« france2hd ».
     * Exclu : jeton sd (ou collé « …2sd »), 4k, uhd, 2160.
     */
    public static boolean isStrictHdName(String name) {
        String norm = CatalogFilter.normalize(name);
        if (norm.isEmpty()) return false;
        String[] tokens = norm.split(" ");
        boolean hd = false;
        for (String token : tokens) {
            if (token.equals("sd") || token.equals("4k")
                    || token.equals("uhd") || token.equals("2160")
                    || token.equals("2160p") || token.equals("2160i")) {
                return false;
            }
            // Nom collé SD/4K : « tf1sd », « canal4k ».
            if (token.length() > 3 && token.endsWith("sd")
                    && Character.isDigit(token.charAt(
                            token.length() - 3))) {
                return false;
            }
            if (token.length() > 3 && token.endsWith("4k")
                    && Character.isDigit(token.charAt(
                            token.length() - 3))) {
                return false;
            }
            if (token.equals("hd") || token.equals("fhd")
                    || token.equals("1080") || token.equals("1080p")
                    || token.equals("1080i")) {
                hd = true;
            }
            // Nom collé HD : « tf1hd », « france2fhd ».
            if (token.length() > 3 && (token.endsWith("fhd")
                    || token.endsWith("hd"))
                    && Character.isDigit(token.charAt(
                            token.length() - (token.endsWith("fhd")
                                    ? 4 : 3)))) {
                hd = true;
            }
        }
        if (norm.contains("full hd")) hd = true;
        return hd;
    }

    private static boolean hasToken(String norm, String... wanted) {
        if (norm == null || norm.isEmpty()) return false;
        for (String token : norm.split(" ")) {
            for (String w : wanted) {
                if (token.equals(w)) return true;
            }
        }
        return false;
    }

    private static boolean containsWord(String norm, String... words) {
        if (norm == null || norm.isEmpty()) return false;
        String padded = " " + norm + " ";
        for (String w : words) {
            if (padded.contains(" " + w + " ")) return true;
        }
        return false;
    }

    /** France : catégorie ou nom FR/France/Français/French. */
    public static boolean isFrance(Channel c) {
        if (c == null) return false;
        String name = CatalogFilter.normalize(c.name);
        String group = CatalogFilter.normalize(c.group);
        return hasToken(name, "fr", "france", "francais",
                        "francaise", "french")
                || hasToken(group, "fr", "france", "francais",
                        "francaise", "french");
    }

    /** Belgique : catégorie ou nom BE/Belgique/Belge/België. */
    public static boolean isBelgique(Channel c) {
        if (c == null) return false;
        String name = CatalogFilter.normalize(c.name);
        String group = CatalogFilter.normalize(c.group);
        return hasToken(name, "be", "belgique", "belge",
                        "belgium", "belgie", "vlaanderen",
                        "vlaams", "wallonie", "wallon")
                || hasToken(group, "be", "belgique", "belge",
                        "belgium", "belgie", "vlaanderen",
                        "vlaams", "wallonie", "wallon");
    }

    /** Sport : catégorie ou nom sport/foot/tennis/… */
    public static boolean isSport(Channel c) {
        if (c == null) return false;
        String name = CatalogFilter.normalize(c.name);
        String group = CatalogFilter.normalize(c.group);
        String[] words = {"sport", "sports", "football", "foot",
                "tennis", "golf", "rugby", "basket", "basketball",
                "cyclisme", "cycling", "olympique", "olympics",
                "eurosport", "rmcsport", "ligue", "f1",
                "motogp", "moto", "boxe", "mma", "ufc", "nba",
                "nfl", "nhl", "athletisme", "natation"};
        if (containsWord(name, words) || containsWord(group, words)) {
            return true;
        }
        // Collés fréquents : « beinsports », « canalplus sport »
        // déjà couvert ; « eurosport1 »/« rmcsport1 » en un jeton.
        for (String token : name.split(" ")) {
            if (token.startsWith("eurosport")
                    || token.startsWith("rmcsport")
                    || token.equals("beinsports")
                    || token.startsWith("beinsport")) {
                return true;
            }
        }
        return false;
    }

    /** Groupes auxquels une chaîne Direct appartient (0..3). */
    public static List<String> groupsOf(Channel c) {
        List<String> out = new ArrayList<>();
        if (c == null || c.vod || c.series
                || c.transientPlayback || !c.isFavoriteable()
                || AdultChannels.isAdult(c)) {
            // Jamais d'ajout automatique d'une chaîne adulte
            // aux favoris (onglet verrouillé 1.6.45).
            return out;
        }
        if (!isStrictHdName(c.name)) return out;
        if (isFrance(c)) out.add(FRANCE_HD);
        if (isBelgique(c)) out.add(BELGIQUE_HD);
        if (isSport(c)) out.add(SPORT_HD);
        return out;
    }

    /**
     * Génère les trois groupes depuis le catalogue Direct :
     * ordre du catalogue, dédoublonnés par clé, bornés.
     * Une chaîne peut être dans plusieurs groupes
     * (ex. « [FR] beIN Sports 1 HD » : France + Sport).
     */
    public static Map<String, List<Channel>> generate(
            List<Channel> live) {
        Map<String, List<Channel>> out = new LinkedHashMap<>();
        Map<String, Set<String>> seen = new LinkedHashMap<>();
        for (String id : GROUP_IDS) {
            out.put(id, new ArrayList<>());
            seen.put(id, new LinkedHashSet<>());
        }
        if (live == null) return out;
        for (Channel c : live) {
            for (String groupId : groupsOf(c)) {
                List<Channel> list = out.get(groupId);
                if (list.size() >= MAX_PER_GROUP) continue;
                if (seen.get(groupId).add(c.key())) list.add(c);
            }
        }
        return out;
    }

    /** Clés hashées d'une liste de chaînes (persistance). */
    public static List<String> keysOf(List<Channel> channels) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (channels != null) {
            for (Channel c : channels) {
                if (c != null && seen.add(c.key())) out.add(c.key());
                if (out.size() >= MAX_PER_GROUP) break;
            }
        }
        return out;
    }

    /**
     * Clé de préférence par source + groupe. L'id de source
     * est hashé (jamais d'identifiant fournisseur en clair
     * dans les préférences) et borné.
     */
    public static String prefKey(String sourceId, String groupId) {
        String id = sourceId == null ? "" : sourceId;
        return "favgroup_" + Integer.toHexString(id.hashCode())
                + "_" + (groupId == null ? "" : groupId);
    }

    /**
     * Drapeau « ajout automatique déjà fait » par source,
     * hashé comme {@link #prefKey} (jamais d'URL ni
     * d'identifiant fournisseur en clair).
     */
    public static String autoPrefKey(String sourceId) {
        return prefKey(sourceId, "auto_v1");
    }

    /**
     * Faut-il lancer l'ajout automatique maintenant ?
     * Seulement si jamais fait pour cette source, catalogue
     * Direct complet et non vide. Un catalogue vide ou
     * incomplet (section en échec, réponse vide repliée
     * sur l'ancien) ne marque rien : le prochain catalogue
     * complet décidera. Une fois le drapeau posé, plus
     * jamais d'ajout automatique, même si l'utilisateur
     * retire des favoris ou efface les groupes.
     */
    public static boolean shouldAutoAdd(boolean alreadyDone,
                                        int liveCount,
                                        boolean directComplete) {
        return !alreadyDone && directComplete && liveCount > 0;
    }

    /**
     * Toutes les chaînes des trois groupes, dédoublonnées
     * par clé (une chaîne France+Sport n'est ajoutée qu'une
     * fois), ordre des groupes puis du catalogue, borné à
     * {@code MAX_PER_GROUP * 3}.
     */
    public static List<Channel> uniqueChannels(
            Map<String, List<Channel>> groups) {
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (groups == null) return out;
        for (String groupId : GROUP_IDS) {
            List<Channel> channels = groups.get(groupId);
            if (channels == null) continue;
            for (Channel c : channels) {
                if (c == null) continue;
                if (seen.add(c.key())) out.add(c);
                if (out.size() >= MAX_PER_GROUP * GROUP_IDS.length) {
                    return out;
                }
            }
        }
        return out;
    }
}
