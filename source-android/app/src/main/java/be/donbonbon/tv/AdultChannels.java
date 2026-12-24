package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * Onglet « Chaînes adultes » verrouillé (1.6.45) : logique
 * pure, aucun réseau, aucune source ajoutée. Seules les
 * chaînes Direct de la source propre de l'utilisateur dont
 * le nom ou la catégorie porte un marqueur adulte explicite
 * y sont rangées ; elles sont retirées du Direct/Replay
 * libre et leur lecture passe par le PIN (défaut 0000,
 * modifiable dans Paramètres > Contrôle parental).
 *
 * Détection volontairement étroite (marqueurs explicites,
 * jetons entiers après normalisation) pour ne pas ranger
 * une chaîne ordinaire dans l'onglet verrouillé :
 * « adult » seul dans un nom (ex. Adult Swim) ne suffit
 * pas : il faut la catégorie fournisseur ou un marqueur
 * de nom explicite (XXX, 18+, …). Limite connue : une
 * chaîne adulte sans marqueur nom/catégorie reste dans le
 * Direct ; aucun classement par contenu n'est fait.
 */
public final class AdultChannels {

    private AdultChannels() {}

    public static final String TAB = "adultes";
    public static final String DEFAULT_PIN = "0000";

    /** Marqueurs de catégorie (groupe fournisseur). */
    private static final String[] GROUP_MARKERS = {
            "xxx", "18+", "adult", "adults", "adulte", "adultes",
            "porn", "porno", "erotic", "erotique", "érotique",
            "playboy", "penthouse", "hustler", "brazzers",
            "xhamster", "pornhub", "redlight", "vivid",
            "dorcel", "marc dorcel"};

    /** Marqueurs de nom : seulement les plus explicites. */
    private static final String[] NAME_MARKERS = {
            "xxx", "18+", "porn", "porno", "playboy",
            "penthouse", "hustler", "brazzers", "dorcel",
            "erotic", "erotique", "érotique"};

    /** Chaîne Direct adulte d'après nom/catégorie ? */
    public static boolean isAdult(Channel channel) {
        if (channel == null || channel.vod || channel.series) {
            return false;
        }
        return hasMarker(channel.group, GROUP_MARKERS)
                || hasMarker(channel.name, NAME_MARKERS);
    }

    private static boolean hasMarker(String text,
                                     String[] markers) {
        if (text == null || text.trim().isEmpty()) return false;
        String norm = " " + CatalogFilter.normalize(text) + " ";
        // 18+ survit mal à la normalisation : contrôle brut.
        String raw = text.toLowerCase(java.util.Locale.ROOT);
        for (String marker : markers) {
            if ("18+".equals(marker)) {
                if (raw.contains("18+")) return true;
                continue;
            }
            String m = CatalogFilter.normalize(marker);
            if (!m.isEmpty() && norm.contains(" " + m + " ")) {
                return true;
            }
            // Marqueur collé en fin de jeton type « canalxxx ».
            if (m.length() >= 3) {
                for (String token : norm.trim().split(" ")) {
                    if (token.length() > m.length()
                            && token.endsWith(m)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Chaînes adultes de la liste, ordre conservé. */
    public static List<Channel> filterAdult(
            List<Channel> channels) {
        List<Channel> out = new ArrayList<>();
        if (channels != null) {
            for (Channel c : channels) {
                if (isAdult(c)) out.add(c);
            }
        }
        return out;
    }

    /** Liste sans les chaînes adultes (Direct/Replay libre). */
    public static List<Channel> filterNonAdult(
            List<Channel> channels) {
        List<Channel> out = new ArrayList<>();
        if (channels != null) {
            for (Channel c : channels) {
                if (!isAdult(c)) out.add(c);
            }
        }
        return out;
    }

    /**
     * PIN effectif de l'onglet Adultes : PIN parental
     * personnalisé s'il existe (hash salé, jamais en clair),
     * sinon défaut 0000. Un PIN personnalisé remplace donc
     * le défaut ; supprimer le PIN personnalisé ramène au
     * défaut 0000, jamais à un onglet déverrouillé.
     */
    public static boolean pinMatches(String salt,
                                     String storedHash,
                                     String pin) {
        if (storedHash != null && !storedHash.isEmpty()) {
            return TvFeatures.pinMatches(salt, storedHash, pin);
        }
        return DEFAULT_PIN.equals(pin == null ? "" : pin.trim());
    }

    public static boolean usesDefaultPin(String storedHash) {
        return storedHash == null || storedHash.isEmpty();
    }
}
