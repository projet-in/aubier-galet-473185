package be.donbonbon.tv;

/**
 * Verrou de chargement catalogue (1.6.8 / 1.7.5), logique pure
 * testable hors Android.
 *
 * Retour terrain (Formuler Z10 SE) : interagir (D-pad, tactile,
 * aperçu vidéo) pendant le chargement Direct/Films/Séries faisait
 * ramer le boîtier, voire quitter l'application. Le catalogue se
 * charge donc derrière un écran bloquant : tant que les trois
 * sections ne sont pas dans un état terminal, aucune interaction
 * avec l'interface principale et aucun aperçu ne sont autorisés.
 * Les touches sont consommées et ignorées (jamais de crash), sauf
 * Retour/Échap qui annule proprement : retour au catalogue déjà
 * utilisable s'il y en a un (actualisation, cache local complet),
 * sinon sortie propre de l'application. Volume/muet restent
 * transmis au système.
 *
 * Chaque chargement a un numéro de génération : annuler ou
 * relancer invalide les réponses tardives du chargement précédent,
 * qui sont alors ignorées au lieu d'écraser l'état courant.
 */
public final class CatalogLoadGate {

    // Codes miroirs de android.view.KeyEvent (logique pure).
    public static final int KEY_BACK = 4;
    public static final int KEY_ESCAPE = 111;
    public static final int KEY_VOLUME_UP = 24;
    public static final int KEY_VOLUME_DOWN = 25;
    public static final int KEY_VOLUME_MUTE = 164;

    public enum KeyAction {
        /** Pas de chargement bloquant : touche normale. */
        PASS,
        /** Touche consommée et ignorée pendant le chargement. */
        IGNORE,
        /** Retour : annuler, revenir au catalogue utilisable. */
        CANCEL_TO_CATALOG,
        /** Retour sans catalogue utilisable : quitter proprement. */
        CANCEL_AND_EXIT
    }

    private boolean blocking;
    private boolean background;
    private boolean hasUsableCatalog;
    private int generation;

    /** Démarre un chargement bloquant, renvoie sa génération. */
    public int begin(boolean hasUsableCatalog) {
        generation++;
        blocking = true;
        background = false;
        this.hasUsableCatalog = hasUsableCatalog;
        return generation;
    }

    /**
     * Démarre une actualisation en arrière-plan (reprise rapide
     * 1.6.11 / 1.7.8) : catalogue local complet et récent déjà
     * affiché et utilisable, reconnexion + actualisation sans
     * écran bloquant (barre discrète). L'aperçu vidéo reste en
     * pause pendant l'actualisation (boîtier faible), la lecture
     * plein écran reste possible.
     */
    public int beginBackground(boolean hasUsableCatalog) {
        generation++;
        blocking = false;
        background = true;
        this.hasUsableCatalog = hasUsableCatalog;
        return generation;
    }

    /** Cache absent/trop vieux/incomplet : l'actualisation
     *  arrière-plan devient bloquante avant toute requête réseau. */
    public boolean escalateToBlocking(int gen) {
        if (gen != generation || !background) return false;
        background = false;
        blocking = true;
        return true;
    }

    public boolean isBackground() {
        return background;
    }

    /** Cache local restauré et affiché : le chargement bloquant
     *  (lecture du cache) devient actualisation arrière-plan
     *  non destructive, catalogue utilisable (1.6.27). */
    public boolean downgradeToBackground(int gen) {
        if (gen != generation || !blocking) return false;
        blocking = false;
        background = true;
        hasUsableCatalog = true;
        return true;
    }

    /** Un catalogue de repli complet devient disponible pendant
     *  le chargement (cache local vérifié) : Retour y reviendra
     *  au lieu de quitter. */
    public void markUsableCatalog(int gen) {
        if (gen == generation && (blocking || background)) {
            hasUsableCatalog = true;
        }
    }

    public boolean isBlocking() {
        return blocking;
    }

    public boolean hasUsableCatalog() {
        return hasUsableCatalog;
    }

    public int generation() {
        return generation;
    }

    /** La réponse d'un chargement est-elle encore d'actualité ? */
    public boolean isCurrent(int gen) {
        return gen == generation;
    }

    /** Interface principale utilisable ? */
    public boolean interactionAllowed() {
        return !blocking;
    }

    /** Aperçu vidéo autorisé ? Jamais pendant un chargement,
     *  bloquant ou arrière-plan (concurrence flux/catalogue). */
    public boolean previewAllowed() {
        return !blocking && !background;
    }

    /** Fin normale du chargement de cette génération. */
    public boolean finish(int gen) {
        if (gen != generation || (!blocking && !background)) {
            return false;
        }
        blocking = false;
        background = false;
        return true;
    }

    /** Annulation : débloque et invalide les réponses tardives. */
    public boolean cancel() {
        if (!blocking && !background) return false;
        blocking = false;
        background = false;
        generation++;
        return true;
    }

    /** Décision pour une touche pendant (ou hors) chargement. */
    public KeyAction onKey(int keyCode) {
        // Actualisation arrière-plan (catalogue ancien affiché) :
        // Retour l'annule et conserve l'ancien catalogue, les
        // autres touches restent normales (1.6.27).
        if (background && hasUsableCatalog
                && (keyCode == KEY_BACK || keyCode == KEY_ESCAPE)) {
            return KeyAction.CANCEL_TO_CATALOG;
        }
        if (!blocking) return KeyAction.PASS;
        if (keyCode == KEY_VOLUME_UP || keyCode == KEY_VOLUME_DOWN
                || keyCode == KEY_VOLUME_MUTE) {
            return KeyAction.PASS;
        }
        if (keyCode == KEY_BACK || keyCode == KEY_ESCAPE) {
            return hasUsableCatalog
                    ? KeyAction.CANCEL_TO_CATALOG
                    : KeyAction.CANCEL_AND_EXIT;
        }
        return KeyAction.IGNORE;
    }

    /** Tactile : tout est ignoré pendant le chargement. */
    public boolean touchAllowed() {
        return !blocking;
    }
}
