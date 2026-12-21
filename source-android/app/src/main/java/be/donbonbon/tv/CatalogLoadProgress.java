package be.donbonbon.tv;

/**
 * Progression honnête du chargement catalogue (1.6.7 / 1.7.4),
 * logique pure testable hors Android.
 *
 * Trois sections — Direct, Films, Séries — chargées en
 * arrière-plan (données seulement, jamais les affiches : celles-ci
 * restent paresseuses, voir PosterPolicy). Le pourcentage est le
 * nombre de sections terminées sur trois : aucun faux pourcentage
 * pendant une requête dont on ne connaît pas la taille à l'avance.
 * Depuis 1.6.8 / 1.7.5, l'écran de chargement est bloquant
 * (CatalogLoadGate) : l'interface principale et l'aperçu ne
 * deviennent utilisables qu'une fois les trois sections dans un
 * état terminal, échec compris (signalé, réessai à l'ouverture
 * de l'onglet concerné).
 */
public final class CatalogLoadProgress {

    public static final int DIRECT = 0;
    public static final int FILMS = 1;
    public static final int SERIES = 2;
    public static final int SECTIONS = 3;

    public static final int PENDING = 0;
    public static final int LOADING = 1;
    public static final int DONE = 2;
    public static final int ERROR = 3;
    public static final int SKIPPED = 4;

    private static final String[] NAMES = {"Direct", "Films", "Séries"};

    private final int[] states = new int[SECTIONS];
    private final int[] counts = new int[SECTIONS];
    private boolean active;

    public void reset() {
        for (int i = 0; i < SECTIONS; i++) {
            states[i] = PENDING;
            counts[i] = 0;
        }
        active = true;
    }

    public void begin(int section) {
        states[section] = LOADING;
        active = true;
    }

    public void done(int section, int count) {
        states[section] = DONE;
        counts[section] = Math.max(0, count);
    }

    public void error(int section) {
        states[section] = ERROR;
    }

    public void skipped(int section) {
        states[section] = SKIPPED;
    }

    public int state(int section) {
        return states[section];
    }

    public boolean isActive() {
        return active;
    }

    /** Toutes les sections sont dans un état terminal. */
    public boolean isComplete() {
        for (int state : states) {
            if (state == PENDING || state == LOADING) return false;
        }
        return true;
    }

    public boolean hasError() {
        for (int state : states) if (state == ERROR) return true;
        return false;
    }

    /** Sections terminées (réussies, en erreur ou sans objet). */
    public int finishedSections() {
        int finished = 0;
        for (int state : states) {
            if (state == DONE || state == ERROR || state == SKIPPED) {
                finished++;
            }
        }
        return finished;
    }

    /** Pourcentage honnête : sections terminées / 3. */
    public int percent() {
        return finishedSections() * 100 / SECTIONS;
    }

    /** Libellé français, ex. « Direct ✓ 1 234 · Films en cours… ·
     *  Séries en attente ». */
    public String label() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < SECTIONS; i++) {
            if (i > 0) sb.append("  ·  ");
            sb.append(NAMES[i]);
            switch (states[i]) {
                case DONE:
                    sb.append(" ✓ ").append(counts[i]);
                    break;
                case LOADING:
                    sb.append(" en cours…");
                    break;
                case ERROR:
                    sb.append(" ⚠ échec (réessai à l'ouverture)");
                    break;
                case SKIPPED:
                    sb.append(" —");
                    break;
                default:
                    sb.append(" en attente");
                    break;
            }
        }
        return sb.toString();
    }
}
