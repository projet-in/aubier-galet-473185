package be.donbonbon.tv;

import java.util.Locale;

/**
 * Progression honnête du chargement catalogue, logique pure
 * testable hors Android.
 *
 * Trois sections — Direct, Films, Séries — chargées en
 * arrière-plan (données seulement, jamais les affiches : celles-ci
 * restent paresseuses, voir PosterPolicy). Depuis 1.6.8 / 1.7.5,
 * l'écran de chargement est bloquant (CatalogLoadGate).
 *
 * Depuis 1.6.9 / 1.7.6, la progression est aussi <b>intra-section</b>
 * et réelle : étape en cours (« réception des chaînes »…), essai
 * (réessais automatiques, voir CatalogFetch), octets reçus,
 * entrées déjà lues et temps écoulé, relus chaque seconde. Le
 * pourcentage combine les sections terminées et, quand le serveur
 * annonce la taille de la réponse, la fraction déjà reçue de la
 * section en cours ; sans taille annoncée, aucun faux pourcentage
 * n'est inventé, mais le détail (octets/entrées/temps) bouge —
 * jamais plus un « 0 % » muet pendant une minute. Le pourcentage
 * affiché ne recule jamais pendant un même chargement (un réessai
 * repart de zéro en octets, pas à l'écran).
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
    private final String[] stages = new String[SECTIONS];
    private final int[] attempts = new int[SECTIONS];
    private final int[] maxAttempts = new int[SECTIONS];
    private final long[] bytes = new long[SECTIONS];
    private final long[] totalBytes = new long[SECTIONS];
    private final int[] items = new int[SECTIONS];
    private final long[] startedMs = new long[SECTIONS];
    private boolean active;
    private int shownPercent;

    // ---- Progression globale connexion + catalogue (1.6.35)
    // Demande David : pourcentage évolutif sur la barre de
    // connexion serveur, basé sur les étapes réelles
    // (décision/lecture cache, connexion réussie, sections
    // Direct/Films/Séries), jamais un faux pourcentage figé.
    // Poids par étape, somme 100 ; fraction intra-étape par
    // octets reçus (taille annoncée), sinon par éléments
    // réellement lus (asymptote bornée), sinon par sous-étape
    // réelle. 100 seulement quand tout est terminé. Le
    // pourcentage affiché ne recule jamais pendant un run ;
    // si le serveur est muet, il reste honnêtement en place
    // et le libellé explique l'attente (temps, arrêt auto).
    static final int WEIGHT_CACHE = 5;
    static final int WEIGHT_CONNECTION = 15;
    static final int[] WEIGHT_SECTIONS = {25, 30, 25};
    private int cacheState = PENDING;
    private int connectionState = PENDING;
    private String connectionStage = "";
    private long connectionBytes;
    private long connectionTotalBytes = -1;
    private int connectionItems;
    private long connectionStartedMs;
    private int shownOverallPercent;
    private boolean overallComplete;

    public synchronized void reset() {
        for (int i = 0; i < SECTIONS; i++) {
            states[i] = PENDING;
            counts[i] = 0;
            stages[i] = "";
            attempts[i] = 0;
            maxAttempts[i] = 0;
            bytes[i] = 0;
            totalBytes[i] = -1;
            items[i] = 0;
            startedMs[i] = 0;
        }
        active = true;
        shownPercent = 0;
        cacheState = PENDING;
        connectionState = PENDING;
        connectionStage = "";
        connectionBytes = 0;
        connectionTotalBytes = -1;
        connectionItems = 0;
        connectionStartedMs = 0;
        shownOverallPercent = 0;
        overallComplete = false;
    }

    /** Nouveau run (section relancée) : sections conservées,
     *  progression globale repartie de l'état réel courant. */
    public synchronized void restartOverall() {
        cacheState = DONE;
        connectionState = PENDING;
        connectionStage = "";
        connectionBytes = 0;
        connectionTotalBytes = -1;
        connectionItems = 0;
        connectionStartedMs = 0;
        shownOverallPercent = 0;
        overallComplete = false;
        active = true;
    }

    public synchronized void beginCache() {
        if (cacheState == PENDING) cacheState = LOADING;
    }

    /** Décision cache prise (absent/illisible/vide/présent lu). */
    public synchronized void cacheDone() {
        cacheState = DONE;
    }

    public synchronized void beginConnection() {
        if (connectionState == DONE) return;
        connectionState = LOADING;
        if (connectionStartedMs <= 0) {
            connectionStartedMs = System.currentTimeMillis();
        }
    }

    public synchronized void updateConnection(String stage,
                                              long receivedBytes,
                                              long total,
                                              int parsedItems) {
        if (connectionState != LOADING) return;
        connectionStage = stage == null ? "" : stage;
        connectionBytes = Math.max(connectionBytes,
                Math.max(0, receivedBytes));
        connectionTotalBytes = total;
        connectionItems = Math.max(connectionItems,
                Math.max(0, parsedItems));
    }

    /** Connexion serveur réussie : étape réelle franchie. */
    public synchronized void connectionDone() {
        cacheState = DONE;
        connectionState = DONE;
    }

    public synchronized void connectionError() {
        connectionState = ERROR;
    }

    /** Fin réelle du chargement (cache seul compris) : 100. */
    public synchronized void completeOverall() {
        overallComplete = true;
        shownOverallPercent = 100;
    }

    private static double stageFloor(String stage) {
        String value = stage == null ? ""
                : stage.toLowerCase(Locale.FRANCE);
        if (value.contains("organisation")
                || value.contains("regroupement")) {
            return 0.85;
        }
        if (value.contains("catégor")
                || value.contains("categor")) {
            return 0.20;
        }
        if (value.contains("réception")
                || value.contains("reception")
                || value.contains("chaînes")
                || value.contains("films")
                || value.contains("séries")
                || value.contains("playlist")
                || value.contains("portail")) {
            return 0.35;
        }
        return value.isEmpty() ? 0.0 : 0.15;
    }

    /** Fraction réelle d'une étape en cours, bornée < 1 :
     *  octets si taille annoncée, éléments lus sinon. */
    static double stepFraction(long bytes, long totalBytes,
                               int items, String stage) {
        double fraction = stageFloor(stage);
        if (totalBytes > 0 && bytes > 0) {
            fraction = Math.max(fraction,
                    Math.min(0.95, (double) bytes / totalBytes));
        } else if (bytes > 0) {
            // Réponse commencée, taille inconnue : plancher
            // réel, la suite vient des éléments lus.
            fraction = Math.max(fraction, 0.50);
        }
        if (items > 0) {
            // Asymptote bornée : évolue à chaque élément lu,
            // n'atteint jamais la fin d'étape sans elle.
            fraction = Math.max(fraction,
                    0.90 * items / (items + 3000.0));
        }
        return Math.min(0.95, fraction);
    }

    private double sectionFraction(int section) {
        switch (states[section]) {
            case DONE:
            case ERROR:
            case SKIPPED:
                return 1.0;
            case LOADING:
                return stepFraction(bytes[section],
                        totalBytes[section], items[section],
                        stages[section]);
            default:
                return 0.0;
        }
    }

    /**
     * Pourcentage global évolutif (cache + connexion +
     * sections), monotone, 100 seulement à la fin réelle.
     */
    public synchronized int overallPercent() {
        if (overallComplete) return 100;
        double done = 0;
        done += WEIGHT_CACHE * (cacheState == DONE ? 1.0
                : cacheState == LOADING ? 0.4 : 0.0);
        if (connectionState == DONE
                || connectionState == ERROR
                || connectionState == SKIPPED) {
            done += WEIGHT_CONNECTION;
        } else if (connectionState == LOADING) {
            double fraction = stepFraction(connectionBytes,
                    connectionTotalBytes, connectionItems,
                    connectionStage);
            // Requête de connexion réellement partie.
            fraction = Math.max(fraction, 0.25);
            done += WEIGHT_CONNECTION
                    * Math.min(0.90, fraction);
        }
        for (int i = 0; i < SECTIONS; i++) {
            done += WEIGHT_SECTIONS[i] * sectionFraction(i);
        }
        int percent = (int) Math.floor(done);
        if (isComplete() && connectionState == DONE) {
            percent = 100;
        } else {
            percent = Math.min(99, percent);
        }
        if (percent > shownOverallPercent) {
            shownOverallPercent = percent;
        }
        return shownOverallPercent;
    }

    /** Libellé de l'étape réelle en cours, avec octets,
     *  éléments et temps ; attente expliquée si muet. */
    public synchronized String overallStepLabel(long nowMs) {
        if (overallComplete) return "Terminé ✓";
        if (cacheState == LOADING) {
            return "Lecture du catalogue local…";
        }
        if (connectionState == LOADING) {
            StringBuilder sb = new StringBuilder(
                    connectionStage.isEmpty()
                            ? "Connexion au serveur…"
                            : capitalize(connectionStage));
            long elapsedMs = connectionStartedMs > 0
                    ? Math.max(0, nowMs - connectionStartedMs)
                    : 0;
            if (connectionBytes > 0) {
                sb.append(" · ")
                        .append(formatBytes(connectionBytes))
                        .append(" reçus");
                if (connectionTotalBytes > 0) {
                    sb.append(" sur ").append(
                            formatBytes(connectionTotalBytes));
                }
            } else if (elapsedMs >= 3_000) {
                sb.append(" · en attente de réponse du serveur");
            }
            if (connectionItems > 0) {
                sb.append(" · ")
                        .append(formatCount(connectionItems))
                        .append(" éléments");
            }
            if (connectionStartedMs > 0) {
                sb.append(" · ").append(formatElapsed(elapsedMs));
            }
            return sb.toString();
        }
        if (connectionState == DONE) {
            String detail = detailLabel(nowMs);
            if (!detail.isEmpty()) {
                return "Connexion réussie ✓\n" + detail;
            }
            return isComplete()
                    ? "Connexion réussie ✓ — catalogue terminé"
                    : "Connexion réussie ✓ — catalogue en cours…";
        }
        return "Préparation…";
    }

    private static String capitalize(String value) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return trimmed;
        return Character.toUpperCase(trimmed.charAt(0))
                + trimmed.substring(1);
    }

    public void begin(int section) {
        begin(section, System.currentTimeMillis());
    }

    public synchronized void begin(int section, long nowMs) {
        states[section] = LOADING;
        stages[section] = "";
        attempts[section] = 0;
        maxAttempts[section] = 0;
        bytes[section] = 0;
        totalBytes[section] = -1;
        items[section] = 0;
        startedMs[section] = nowMs;
        active = true;
    }

    /**
     * Détail réel de la section en cours, poussé par le fil de
     * chargement ou relu depuis {@link CatalogFetch.LiveProgress}
     * par le minuteur d'écran (chaque seconde).
     */
    public synchronized void update(int section, String stage,
                                    int attempt, int maxAttemptCount,
                                    long receivedBytes, long total,
                                    int parsedItems) {
        if (states[section] != LOADING) return;
        stages[section] = stage == null ? "" : stage;
        attempts[section] = Math.max(0, attempt);
        maxAttempts[section] = Math.max(0, maxAttemptCount);
        bytes[section] = Math.max(0, receivedBytes);
        totalBytes[section] = total;
        items[section] = Math.max(0, parsedItems);
    }

    /** Étape seule (lecture du cache, organisation…), sans réseau. */
    public synchronized void stage(int section, String stage) {
        if (states[section] != LOADING) return;
        stages[section] = stage == null ? "" : stage;
    }

    public synchronized void done(int section, int count) {
        states[section] = DONE;
        counts[section] = Math.max(0, count);
    }

    public synchronized void error(int section) {
        states[section] = ERROR;
    }

    public synchronized void skipped(int section) {
        states[section] = SKIPPED;
    }

    public synchronized int state(int section) {
        return states[section];
    }

    public synchronized boolean isActive() {
        return active;
    }

    /** Toutes les sections sont dans un état terminal. */
    public synchronized boolean isComplete() {
        for (int state : states) {
            if (state == PENDING || state == LOADING) return false;
        }
        return true;
    }

    public synchronized boolean hasError() {
        for (int state : states) if (state == ERROR) return true;
        return false;
    }

    /** Sections terminées (réussies, en erreur ou sans objet). */
    public synchronized int finishedSections() {
        int finished = 0;
        for (int state : states) {
            if (state == DONE || state == ERROR || state == SKIPPED) {
                finished++;
            }
        }
        return finished;
    }

    /** Section en cours de chargement, ou -1. */
    public synchronized int loadingSection() {
        for (int i = 0; i < SECTIONS; i++) {
            if (states[i] == LOADING) return i;
        }
        return -1;
    }

    /**
     * Pourcentage honnête : sections terminées, plus la fraction
     * réellement reçue de la section en cours quand le serveur a
     * annoncé la taille totale. Ne recule jamais pendant un même
     * chargement (réessai = octets remis à zéro, pas l'écran).
     */
    public synchronized int percent() {
        double done = finishedSections();
        // 1.6.12 : sections en parallèle, fractions additionnées.
        for (int i = 0; i < SECTIONS; i++) {
            if (states[i] == LOADING && totalBytes[i] > 0) {
                done += Math.min(0.99,
                        (double) bytes[i] / totalBytes[i]);
            }
        }
        int percent = (int) Math.floor(done * 100 / SECTIONS);
        if (isComplete()) percent = 100;
        if (percent > shownPercent) shownPercent = percent;
        return shownPercent;
    }

    /** Libellé français des trois sections, sans détail. */
    public String label() {
        return label(System.currentTimeMillis(), false);
    }

    /** Libellé avec détail intra-section (étape, essai, octets,
     *  entrées, temps écoulé) pour la section en cours. */
    public String label(long nowMs) {
        return label(nowMs, true);
    }

    private synchronized String label(long nowMs, boolean detail) {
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
        if (detail) {
            String detailText = detailLabel(nowMs);
            if (!detailText.isEmpty()) {
                sb.append("\n").append(detailText);
            }
        }
        return sb.toString();
    }

    /**
     * Ligne de détail de la section en cours, ex. « Direct —
     * réception des chaînes · essai 2/3 · 2,4 Mio reçus ·
     * 5 120 entrées · 23 s ». Même serveur muet : l'étape, l'essai
     * et le temps écoulé bougent chaque seconde. Chaîne vide si
     * aucune section n'est en cours.
     */
    public synchronized String detailLabel(long nowMs) {
        // 1.6.12 : une ligne par section en cours (parallèle).
        StringBuilder all = new StringBuilder();
        for (int section = 0; section < SECTIONS; section++) {
            if (states[section] != LOADING) continue;
            if (all.length() > 0) all.append("\n");
            all.append(detailLine(section, nowMs));
        }
        return all.toString();
    }

    private String detailLine(int section, long nowMs) {
        StringBuilder sb = new StringBuilder();
        sb.append(NAMES[section]);
        if (!stages[section].isEmpty()) {
            sb.append(" — ").append(stages[section]);
        }
        if (maxAttempts[section] > 1 && attempts[section] > 0) {
            sb.append(" · essai ").append(attempts[section])
                    .append("/").append(maxAttempts[section]);
        }
        long elapsedMs = startedMs[section] > 0
                ? Math.max(0, nowMs - startedMs[section]) : 0;
        if (bytes[section] > 0) {
            sb.append(" · ").append(formatBytes(bytes[section]))
                    .append(" reçus");
            if (totalBytes[section] > 0) {
                sb.append(" sur ")
                        .append(formatBytes(totalBytes[section]));
            }
        } else if (elapsedMs >= 3_000 && attempts[section] > 0) {
            sb.append(" · en attente de réponse du serveur");
        }
        if (items[section] > 0) {
            sb.append(" · ").append(formatCount(items[section]))
                    .append(" entrées");
        }
        if (startedMs[section] > 0) {
            sb.append(" · ").append(formatElapsed(elapsedMs));
        }
        return sb.toString();
    }

    /** « 512 o », « 48 Kio », « 2,4 Mio ». */
    public static String formatBytes(long value) {
        if (value < 1024) return value + " o";
        if (value < 1024L * 1024) {
            return Math.round(value / 1024.0) + " Kio";
        }
        return String.format(Locale.FRANCE, "%.1f Mio",
                value / (1024.0 * 1024.0));
    }

    /** Regroupement des milliers à la française. */
    public static String formatCount(int value) {
        return String.format(Locale.FRANCE, "%,d", value);
    }

    /** « 23 s », « 1 min 05 s ». */
    public static String formatElapsed(long elapsedMs) {
        long seconds = Math.max(0, elapsedMs) / 1000;
        if (seconds < 60) return seconds + " s";
        return String.format(Locale.FRANCE, "%d min %02d s",
                seconds / 60, seconds % 60);
    }
}
