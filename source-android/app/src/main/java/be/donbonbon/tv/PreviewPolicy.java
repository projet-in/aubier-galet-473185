package be.donbonbon.tv;

/**
 * Aperçu Direct (1.6.6) : activé par défaut sur écran large
 * (boîtier TV, tablette, paysage), désactivé par défaut sur
 * smartphone (petit écran tactile : l'aperçu gênait le changement
 * de chaînes, retour David 2026-12-21). Réglage utilisateur
 * prioritaire dans les deux sens.
 */
public final class PreviewPolicy {

    private PreviewPolicy() {}

    public static boolean enabled(Boolean userSetting, int screenWidthDp) {
        if (userSetting != null) return userSetting;
        return screenWidthDp >= 600;
    }
}
