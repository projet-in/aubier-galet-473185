package be.donbonbon.tv;

/**
 * Audit affichage mobile 2026-12-30 (1.6.48 / AAB 1.7.45),
 * logique pure testable hors Android.
 *
 * Corrige, sans toucher connexion/fluidité/D-pad/favoris/MAC :
 * marque DONBONBON coupée en portrait étroit, boutons de
 * chargement hors écran, barre lecteur paysage non défilante
 * (le compact ne visait que la largeur < 600 dp, jamais le
 * paysage smartphone), menu lecteur et dialogue acteur non
 * bornés en hauteur, actions de fiche tronquées à 360 dp,
 * catalogue paysage smartphone écrasé en hauteur, grandes
 * polices système sur hauteurs fixes.
 */
public final class MobileLayoutPolicy {

    private MobileLayoutPolicy() {}

    private static float fs(float fontScale) {
        return fontScale > 0f ? fontScale : 1f;
    }

    // ---- Marque (chargement / accueil / écran vide / menu) ----

    /** Badge : réduit dès que la plus petite largeur ou la
     *  police système ne laisse plus la place au titre. */
    public static int brandBadgeDp(boolean centered,
                                   int smallestWidthDp,
                                   float fontScale) {
        if (!centered) return smallestWidthDp < 380 ? 42 : 52;
        if (fs(fontScale) > 1.15f) return 40;
        if (smallestWidthDp < 380) return 48;
        return smallestWidthDp < 520 ? 56 : 72;
    }

    public static float brandTitleSp(boolean centered,
                                     int smallestWidthDp,
                                     float fontScale) {
        if (!centered) return smallestWidthDp < 380 ? 20f : 24f;
        // Grande police : le sp est multiplié par fontScale,
        // la base baisse d'autant pour tenir en portrait.
        if (fs(fontScale) > 1.3f) return 17f;
        if (fs(fontScale) > 1.15f) return 19f;
        if (smallestWidthDp < 380) return 24f;
        return smallestWidthDp < 520 ? 28f : 34f;
    }

    public static float brandSubtitleSp(boolean centered,
                                        int smallestWidthDp,
                                        float fontScale) {
        if (!centered) return 11f;
        if (smallestWidthDp < 380 || fs(fontScale) > 1.15f) {
            return 10f;
        }
        return smallestWidthDp < 520 ? 11f : 13f;
    }

    public static float brandSubtitleSpacing(
            boolean centered, int smallestWidthDp,
            float fontScale) {
        if (!centered) return 0.16f;
        if (smallestWidthDp < 380 || fs(fontScale) > 1.15f) {
            return 0.10f;
        }
        return smallestWidthDp < 520 ? 0.16f : 0.22f;
    }

    /** Largeur estimée marque centrée (badge + marge + titre
     *  « DONBONBON TV » 12 caractères gras ~0,62 em/caractère
     *  + letterSpacing 0,05) : doit tenir dans la boîte de
     *  chargement à 320/360 dp, police normale ou agrandie
     *  (le sp suit la police système, d'où fontScale). */
    public static int brandWidthDp(int smallestWidthDp,
                                   float fontScale) {
        float title = brandTitleSp(true, smallestWidthDp,
                fontScale) * fs(fontScale);
        return brandBadgeDp(true, smallestWidthDp, fontScale)
                + 14 + (int) Math.ceil(title * 12 * 0.67f);
    }

    // ---- Écran de chargement ----

    public static int loadingMarginDp(int smallestWidthDp) {
        return smallestWidthDp < 520 ? 12 : 24;
    }

    public static int loadingPaddingDp(int smallestWidthDp) {
        return smallestWidthDp < 520 ? 16 : 32;
    }

    public static int loadingPaddingVDp(int heightDp) {
        return heightDp > 0 && heightDp <= 450 ? 14 : 28;
    }

    /** Boutons chargement empilés pleine largeur sur
     *  smartphone (portrait comme paysage), écran étroit ou
     *  grande police ; rangées côte à côte sur boîtier/TV. */
    public static boolean loadingStackButtons(boolean phone,
                                              int widthDp,
                                              float fontScale) {
        return phone || widthDp < 600 || fs(fontScale) > 1.15f;
    }

    // ---- Paysage smartphone / catalogue ----

    /** Paysage court : hauteur type smartphone paysage
     *  (~360 dp), là où en-tête + filtres empilés + barre
     *  basse écrasaient le catalogue. */
    public static boolean shortLandscape(int widthDp,
                                         int heightDp) {
        return widthDp > heightDp && heightDp > 0
                && heightDp <= 450;
    }

    public static boolean phoneLandscapeCatalog(
            boolean phone, int widthDp, int heightDp,
            boolean catalogTab) {
        return phone && catalogTab
                && shortLandscape(widthDp, heightDp);
    }

    /** Filtres catalogue sur une ligne défilante aussi en
     *  paysage smartphone (avant : 2 rangées empilées). */
    public static boolean catalogFiltersOneLine(
            boolean phone, int widthDp, int heightDp,
            boolean catalogTab) {
        return phoneLandscapeCatalog(phone, widthDp, heightDp,
                catalogTab);
    }

    /** Hauteur aperçu Direct : bornée en paysage smartphone
     *  (avant 240 dp fixes sur ~360 dp d'écran). */
    public static int previewHeightDp(boolean phone, int widthDp,
                                      int heightDp, boolean wide) {
        if (phone && shortLandscape(widthDp, heightDp)) {
            return Math.max(110, Math.min(170,
                    heightDp * 42 / 100));
        }
        return wide ? 240 : 180;
    }

    // ---- Grandes polices système ----

    /** Hauteur filtres/recherche : grandit avec la police
     *  système au lieu de couper le texte à 42 dp fixes. */
    public static int filterHeightDp(float fontScale) {
        if (fs(fontScale) > 1.3f) return 56;
        return fs(fontScale) > 1.15f ? 50 : 42;
    }

    public static int bottomNavHeightDp(float fontScale) {
        if (fs(fontScale) > 1.3f) return 68;
        return fs(fontScale) > 1.15f ? 62 : 56;
    }

    public static float bottomNavTextSp(float fontScale) {
        return fs(fontScale) > 1.3f ? 11f : 12f;
    }

    // ---- Lecteur ----

    /** Compact lecteur : paysage smartphone (hauteur courte)
     *  OU largeur étroite. Avant : largeur < 600 seulement,
     *  donc jamais en paysage smartphone (~800 dp de large)
     *  et les boutons de droite sortaient de l'écran. */
    public static boolean playerCompact(int widthDp,
                                        int heightDp) {
        return widthDp < 600 || shortLandscape(widthDp, heightDp);
    }

    public static int playerButtonPaddingDp(boolean compact) {
        return compact ? 10 : 18;
    }

    public static float playerButtonTextSp(boolean compact,
                                           float fontScale) {
        if (compact && fs(fontScale) > 1.15f) return 13f;
        return compact ? 14f : 15f;
    }

    /** Menu lecteur : jamais plus large que 85 % de l'écran
     *  (avant 300 dp fixes, presque tout un portrait 320). */
    public static int playerMenuWidthDp(int widthDp) {
        if (widthDp <= 0) return 300;
        return Math.max(220, Math.min(300, widthDp * 85 / 100));
    }

    public static int playerMenuButtonHeightDp(boolean compact) {
        return compact ? 48 : 52;
    }

    // ---- Dialogues / fiche ----

    /** Liste résultats acteur bornée à la hauteur écran
     *  (avant 360 dp fixes + titre + Fermer : bas coupé en
     *  paysage smartphone). */
    public static int actorListHeightDp(int heightDp) {
        if (heightDp <= 0) return 360;
        return Math.max(110, Math.min(360, heightDp - 200));
    }

    /** Texte barre d'actions fiche : réduit sur écran étroit
     *  ou grande police (libellés longs tronqués à 360 dp). */
    public static float ficheBarTextSp(int widthDp,
                                       float fontScale) {
        if (widthDp < 420 || fs(fontScale) > 1.15f) return 13f;
        return 15f;
    }
}
