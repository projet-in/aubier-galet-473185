package be.donbonbon.tv;

/**
 * Marqueur de session persisté (1.6.34 / 1.7.31), logique
 * pure testable hors Android.
 *
 * Retour Formuler : « connecté, puis bug sortie app,
 * rentrée temps écoulé rien chargé ». Sans trace de la
 * fermeture précédente, impossible de distinguer sortie
 * propre, crash, OOM/processus tué par Android, ou écriture
 * cache interrompue. Ce marqueur minuscule (une ligne,
 * écrit atomiquement aux changements de phase seulement)
 * garde : démarrage, dernière phase, fermeture propre ou
 * non, comptes du catalogue, section cache en cours
 * d'écriture, classe de crash éventuelle.
 *
 * Sanitisé par construction : phases et sections en liste
 * blanche, nombres, classe d'erreur simple — jamais d'URL,
 * d'identifiant, de nom de source ni de message d'exception.
 */
public final class SessionMarker {

    public static final String PHASE_DEMARRAGE = "demarrage";
    public static final String PHASE_CACHE = "cache";
    public static final String PHASE_CONNEXION = "connexion";
    public static final String PHASE_CATALOGUE = "catalogue";
    public static final String PHASE_CACHE_ECRITURE =
            "cache-ecriture";
    public static final String PHASE_PRET = "pret";
    public static final String PHASE_SORTIE = "sortie";
    public static final String PHASE_CRASH = "crash";

    private static final String[] PHASES = {
            PHASE_DEMARRAGE, PHASE_CACHE, PHASE_CONNEXION,
            PHASE_CATALOGUE, PHASE_CACHE_ECRITURE, PHASE_PRET,
            PHASE_SORTIE, PHASE_CRASH, "inconnu"};
    private static final String[] CACHE_SECTIONS = {
            "-", "direct", "films", "series", "episodes"};

    public long startedMs;
    public long updatedMs;
    public boolean cleanExit;
    public String phase = PHASE_DEMARRAGE;
    public int direct;
    public int films;
    public int series;
    public String cacheSection = "-";
    public String crashClass = "-";

    public SessionMarker() {}

    public SessionMarker(long startedMs) {
        this.startedMs = startedMs;
        this.updatedMs = startedMs;
    }

    static String cleanPhase(String value) {
        if (value != null) {
            for (String phase : PHASES) {
                if (phase.equals(value)) return phase;
            }
        }
        return "inconnu";
    }

    static String cleanCacheSection(String value) {
        if (value != null) {
            for (String section : CACHE_SECTIONS) {
                if (section.equals(value)) return section;
            }
        }
        return "-";
    }

    static String cleanCrashClass(String value) {
        if (value == null || value.isEmpty()) return "-";
        String simple = value;
        int dot = simple.lastIndexOf('.');
        if (dot >= 0) simple = simple.substring(dot + 1);
        return simple.matches("[A-Za-z0-9_.$]+") ? simple : "-";
    }

    /** Une ligne TSV bornée, champs sanitisés. */
    public String encode() {
        return "DONBONBON-SESSION-1\t" + startedMs
                + "\t" + updatedMs
                + "\t" + (cleanExit ? '1' : '0')
                + "\t" + cleanPhase(phase)
                + "\t" + Math.max(0, direct)
                + "\t" + Math.max(0, films)
                + "\t" + Math.max(0, series)
                + "\t" + cleanCacheSection(cacheSection)
                + "\t" + cleanCrashClass(crashClass)
                + "\n";
    }

    /** Marqueur décodé, ou null si absent/illisible/démesuré. */
    public static SessionMarker decode(String text) {
        try {
            if (text == null || text.length() > 512) return null;
            String line = text.trim();
            String[] f = line.split("\t", -1);
            if (f.length < 10
                    || !"DONBONBON-SESSION-1".equals(f[0])) {
                return null;
            }
            SessionMarker marker = new SessionMarker();
            marker.startedMs = Long.parseLong(f[1]);
            marker.updatedMs = Long.parseLong(f[2]);
            marker.cleanExit = "1".equals(f[3]);
            marker.phase = cleanPhase(f[4]);
            marker.direct = Math.max(0, Integer.parseInt(f[5]));
            marker.films = Math.max(0, Integer.parseInt(f[6]));
            marker.series = Math.max(0, Integer.parseInt(f[7]));
            marker.cacheSection = cleanCacheSection(f[8]);
            marker.crashClass = cleanCrashClass(f[9]);
            return marker;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Ligne de journal de la fermeture précédente, sanitisée :
     * propre ou brutale (crash/OOM/tué), dernière phase,
     * comptes, écriture cache en cours, âge. Aucune donnée
     * de source.
     */
    public static String previousLogLine(SessionMarker previous,
                                         long nowMs) {
        if (previous == null) {
            return "fermeture precedente inconnue"
                    + " (premiere ouverture ou marqueur illisible)";
        }
        long ageSeconds = previous.updatedMs > 0
                ? Math.max(0L,
                        (nowMs - previous.updatedMs) / 1000L)
                : -1L;
        return "fermeture precedente propre="
                + (previous.cleanExit ? "oui" : "non")
                + " phase=" + cleanPhase(previous.phase)
                + " direct=" + Math.max(0, previous.direct)
                + " films=" + Math.max(0, previous.films)
                + " series=" + Math.max(0, previous.series)
                + " ecriture_cache="
                + cleanCacheSection(previous.cacheSection)
                + " crash=" + cleanCrashClass(previous.crashClass)
                + " age_s=" + ageSeconds;
    }
}
