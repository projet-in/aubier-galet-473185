package be.donbonbon.tv;

/**
 * Menu principal en surimpression pendant la lecture
 * (1.6.45, touche Menu télécommande) : logique pure.
 * Direct / Films / Séries / Favoris / Paramètres, plus
 * l'ancien menu lecteur (favori, arrêt, redémarrage) en
 * dernière entrée pour ne rien perdre. Retour ferme le
 * menu et la lecture continue (aucune pause, aucune
 * reconnexion : le flux n'est jamais fermé pour ouvrir
 * ni fermer ce menu). Choisir une section quitte le
 * lecteur proprement et ouvre l'onglet demandé dans
 * l'écran principal (une seule connexion à la fois).
 */
public final class PlayerMainMenu {

    private PlayerMainMenu() {}

    /** Clés d'action, ordre d'affichage. */
    public static final String[] KEYS = {
            "direct", "films", "series", "favoris",
            "settings", "player"};

    public static final String[] LABELS = {
            "Chaînes (Direct)", "Films", "Séries",
            "★ Favoris", "Paramètres",
            "Menu lecteur (favori, arrêt…)"};

    /** Onglet principal à ouvrir, ou "" (paramètres/lecteur). */
    public static String tabFor(String key) {
        if (key == null) return "";
        switch (key) {
            case "direct":
            case "films":
            case "series":
            case "favoris":
                return key;
            default:
                return "";
        }
    }

    public static boolean isSettings(String key) {
        return "settings".equals(key);
    }

    public static boolean isPlayerMenu(String key) {
        return "player".equals(key);
    }

    /** Valeur à transmettre à l'écran principal. */
    public static String pendingFor(String key) {
        String tab = tabFor(key);
        if (!tab.isEmpty()) return tab;
        return isSettings(key) ? "settings" : "";
    }

    /** Valeur transmise valide (onglet ou paramètres) ? */
    public static boolean isValidPending(String pending) {
        return pending != null && !pending.isEmpty()
                && (!tabFor(pending).isEmpty()
                        || isSettings(pending));
    }
}
