package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * Mise en page smartphone (1.6.11 personnel / 1.7.8 store),
 * logique pure testable hors Android.
 *
 * Smartphone = plus petite largeur d'écran < 600 dp (portrait
 * comme paysage), écran tactile, et ni leanback ni mode TV :
 * un boîtier 960x540 dp (plus petite largeur 540 dp) reste un
 * boîtier, une tablette (>= 600 dp) reste une tablette. Sur
 * smartphone : barre de navigation basse fixe, en-tête compact,
 * recherche repliable, pas de grande affiche fixe Films/Séries
 * (détail seulement au toucher d'une affiche), filtres sur une
 * ligne défilante. Boîtier/TV/tablette : inchangés.
 */
public final class PhoneLayout {

    public static final int PHONE_MAX_SMALLEST_WIDTH_DP = 600;

    private PhoneLayout() {}

    public static boolean isPhone(int screenWidthDp,
                                  int smallestScreenWidthDp,
                                  boolean leanback,
                                  boolean televisionUiMode,
                                  boolean touchscreenNotouch) {
        if (leanback || televisionUiMode || touchscreenNotouch) {
            return false;
        }
        int smallest = smallestScreenWidthDp > 0
                ? smallestScreenWidthDp : screenWidthDp;
        return smallest > 0
                && smallest < PHONE_MAX_SMALLEST_WIDTH_DP;
    }

    /** Onglets de la barre basse, dans l'ordre. Replay seulement
     *  si la source le propose réellement (comme l'ancien onglet),
     *  Sources ouvre la gestion des sources (pas un onglet). */
    public static List<String> bottomNavItems(boolean replayAvailable) {
        List<String> items = new ArrayList<>();
        items.add("direct");
        items.add("films");
        items.add("series");
        if (replayAvailable) items.add("replay");
        items.add("sources");
        return items;
    }

    /** Grande affiche fixe Films/Séries : jamais sur smartphone. */
    public static boolean showFixedHero(boolean phone) {
        return !phone;
    }

    /** Recherche : toujours visible hors smartphone ; repliée par
     *  défaut sur smartphone, sauf recherche en cours (le champ
     *  reste visible tant qu'un texte filtre la liste). */
    public static boolean searchVisible(boolean phone,
                                        boolean searchOpen,
                                        String query) {
        if (!phone) return true;
        return searchOpen || (query != null && !query.trim().isEmpty());
    }
}
