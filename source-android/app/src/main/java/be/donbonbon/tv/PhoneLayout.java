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

    /** Connexion MAC Stalker : boîtier Android uniquement
     *  (décision David 2026-12-24), jamais smartphone.
     *  Boîtier/TV (leanback, UiMode TV, notouch) : jamais
     *  classé smartphone, donc jamais bloqué. */
    public static boolean stalkerMacAllowed(boolean phone) {
        return !phone;
    }

    public static final String STALKER_PHONE_MESSAGE =
            "Connexion MAC (Stalker) : boîtier Android "
                    + "uniquement (Formuler, Android TV). "
                    + "Sur smartphone, utilise une source "
                    + "Xtream Codes ou M3U.";

    /** Grande affiche fixe Films/Séries : jamais sur smartphone. */
    public static boolean showFixedHero(boolean phone) {
        return !phone;
    }

    /**
     * Onglets du haut (1.6.42) : jamais sur smartphone —
     * la barre basse seule y sert de navigation (doublon
     * haut/bas constaté : updateContentLayout réaffichait
     * les onglets haut sur téléphone portrait pendant que
     * la barre basse restait visible). Boîtier/TV large :
     * menu latéral télécommande, pas d'onglets haut non
     * plus. Tablette portrait étroite : onglets haut seuls
     * (pas de barre basse), inchangé.
     */
    public static boolean showTopTabs(boolean phone, boolean wide) {
        return !phone && !wide;
    }

    /** Barre basse : smartphone uniquement. */
    public static boolean showBottomNav(boolean phone) {
        return phone;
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

    /** Zone tactile minimale des boutons de la barre basse
     *  smartphone (recommandation Android : 48 dp). */
    public static final int BOTTOM_NAV_MIN_TOUCH_TARGET_DP = 48;
    /** Hauteur des boutons de la barre basse smartphone. */
    public static final int BOTTOM_NAV_BUTTON_HEIGHT_DP = 56;

    /**
     * Insets des barres système (1.6.15 personnel / 1.7.12
     * store) : avec targetSdk 35/36, Android dessine l'app
     * bord à bord (edge-to-edge imposé dès Android 15) et la
     * barre basse smartphone passait sous les boutons tactiles
     * système (navigation 3 boutons) ou la barre gestuelle,
     * difficiles à toucher. On ajoute donc les insets des
     * barres système en padding du contenu sur les écrans
     * tactiles (smartphone/tablette) : navigation basse
     * entièrement au-dessus de la zone système, en-tête sous
     * la barre de statut, rien de masqué, en navigation
     * gestuelle comme en 3 boutons. Boîtier/TV (leanback, mode
     * TV, sans tactile) : aucun inset, inchangés.
     */
    public static boolean applySystemBarInsets(boolean leanback,
                                               boolean televisionUiMode,
                                               boolean touchscreenNotouch) {
        return !leanback && !televisionUiMode && !touchscreenNotouch;
    }

    /** Padding contenu = base + inset système (jamais négatif),
     *  seulement si les insets s'appliquent à cet appareil. */
    public static int contentPaddingPx(boolean applyInsets,
                                       int basePx, int insetPx) {
        return basePx + (applyInsets ? Math.max(0, insetPx) : 0);
    }

    /**
     * Largeurs filtres catalogue (1.6.42, tri restauré
     * visible) : [recherche, favoris, catégorie, tri, année]
     * en dp. Boîtier/TV une ligne : total <= écran - 16 dp,
     * tri et année toujours dans l'écran (avant : recherche
     * 30 % + catégorie 25 % + tri 22 % + année 15 % + favoris
     * fixe dépassaient l'écran, tri/année hors champ à
     * droite dans le défilement horizontal = « disparu »).
     * Smartphone catalogue : empilé, catégorie pleine
     * largeur, tri/année côte à côte pleine largeur.
     */
    public static int[] catalogFilterWidthsDp(int screenWidthDp,
                                              boolean phone,
                                              boolean tvCatalogLine) {
        int w = Math.max(320, screenWidthDp);
        if (phone) {
            int half = Math.max(120, (w - 24) / 2);
            return new int[]{w - 16, 118, w - 16, half, half};
        }
        if (!tvCatalogLine) {
            return new int[]{w - 24, 128, w - 24,
                    (w - 24) / 2, (w - 24) / 2};
        }
        // 1.6.43 : tri élargi (libellé complet lisible,
        // « Tri : Sortie récente » sans troncature).
        int[] pct = {20, 10, 20, 26, 16};
        int[] out = new int[pct.length];
        int total = 0;
        for (int i = 0; i < pct.length; i++) {
            out[i] = Math.max(64, w * pct[i] / 100);
            total += out[i];
        }
        // Marges/padding : rogner la recherche si besoin.
        int excess = total - (w - 16);
        if (excess > 0) out[0] = Math.max(96, out[0] - excess);
        return out;
    }

    /** Largeur d'un bouton de la barre basse : padding de la
     *  barre 4 dp de chaque côté, marges 2 dp de chaque côté de
     *  chaque bouton, poids égaux. À 320 dp avec Replay
     *  (5 boutons) : 58 dp, au-dessus des 48 dp minimaux. */
    public static int bottomNavButtonWidthDp(int screenWidthDp,
                                             int itemCount) {
        if (screenWidthDp <= 0 || itemCount <= 0) return 0;
        return (screenWidthDp - 8 - 4 * itemCount) / itemCount;
    }
}
