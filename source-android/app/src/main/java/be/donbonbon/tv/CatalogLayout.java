package be.donbonbon.tv;

/**
 * Dimensions Films/Séries (rangées d'affiches) calculées depuis la
 * taille d'écran en dp, logique pure testable hors Android.
 *
 * Correctif 1.6.6 : sur boîtier TV (Formuler Z10 SE, 720p/1080p à
 * densité 2.0), l'écran ne fait que 640x360 dp ou 960x540 dp.
 * L'en-tête complet + les filtres + la grande affiche de 180 dp
 * écrasaient les rangées : une seule proposition visible. En mode
 * compact (paysage, hauteur <= 620 dp), l'interface réduit l'en-tête
 * et borne la grande affiche, et la largeur des cartes vise environ
 * 6 affiches visibles par rangée quelle que soit la densité.
 *
 * 1.6.11 / 1.7.8 (retour boîtier) : affiches encore réduites
 * (~7,5 par rangée) et grande affiche réduite, pour que le titre
 * de catégorie/rangée et au moins une rangée complète restent
 * visibles sous l'en-tête Films/Séries sur une seule ligne
 * (recherche + catégorie + tri + année).
 */
public final class CatalogLayout {

    public final boolean compact;
    public final int cardWidthDp;
    public final int posterHeightDp;
    public final int heroPosterWidthDp;
    public final int heroPosterHeightDp;
    /** Affiches entièrement visibles par rangée (estimation). */
    public final double visibleCards;

    private CatalogLayout(boolean compact, int cardWidthDp,
                          int posterHeightDp, int heroW, int heroH,
                          double visibleCards) {
        this.compact = compact;
        this.cardWidthDp = cardWidthDp;
        this.posterHeightDp = posterHeightDp;
        this.heroPosterWidthDp = heroW;
        this.heroPosterHeightDp = heroH;
        this.visibleCards = visibleCards;
    }

    public static CatalogLayout forScreen(int widthDp, int heightDp) {
        int w = Math.max(280, widthDp);
        int h = Math.max(280, heightDp);
        boolean wide = w >= 600;
        boolean compact = wide && h <= 620;

        int card;
        if (wide) {
            // ~7,5 affiches par rangée, borné aussi par la hauteur
            // pour qu'une rangée complète + le titre de la suivante
            // tiennent sous l'en-tête une ligne et le hero réduit.
            card = (int) Math.round((w - 40) / 7.5);
            card = Math.min(card, (int) Math.round(h * 0.26));
            card = clamp(card, 80, 150);
        } else {
            // Téléphone portrait : ~3 affiches par rangée.
            card = clamp((int) Math.round((w - 32) / 3.2), 88, 120);
        }
        int posterH = (int) Math.round((card - 12) * 1.42);

        int heroW;
        int heroH;
        if (compact) {
            heroH = clamp((int) Math.round(h * 0.17), 64, 88);
            heroW = (int) Math.round(heroH * 2.0 / 3.0);
        } else if (wide) {
            heroW = 100;
            heroH = 150;
        } else {
            heroW = 84;
            heroH = 126;
        }
        double visible = (w - 24) / (double) (card + 6);
        return new CatalogLayout(compact, card, posterH, heroW, heroH,
                visible);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
