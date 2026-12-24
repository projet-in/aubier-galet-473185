package be.donbonbon.tv;

import java.util.Locale;

/**
 * Choix de la piste de sous-titres intégrée (Films/Séries),
 * logique pure testable hors Android (1.6.39 / store 1.7.36).
 *
 * <p>Préférence persistée : {@code auto} (français d'abord, sinon
 * piste par défaut du flux, sinon aucun), {@code off} (aucun), un
 * code langue primaire ({@code fr}, {@code en}…) ou
 * {@code label:<libellé normalisé>} quand la piste choisie n'a pas
 * de langue déclarée. Une préférence de langue précise ne retombe
 * jamais sur une autre langue : absente du flux = aucun sous-titre.
 *
 * <p>Valeurs de flags Media3 (C) recopiées pour rester pur :
 * ROLE_COMMENTARY=8, ROLE_CAPTION=64, ROLE_SUBTITLE=128 ;
 * SELECTION_DEFAULT=1, SELECTION_FORCED=2, SELECTION_AUTOSELECT=4.
 */
public final class SubtitleTrackChoice {

    public static final String PREF_AUTO = "auto";
    public static final String PREF_OFF = "off";

    static final int ROLE_COMMENTARY = 8;
    static final int SELECTION_DEFAULT = 1;
    static final int SELECTION_FORCED = 2;
    static final int SELECTION_AUTOSELECT = 4;

    private SubtitleTrackChoice() {}

    /** Code langue primaire normalisé : fr-FR / fra / fre -> fr. */
    public static String primaryLanguage(String language) {
        if (language == null) return "";
        String lang = language.trim().toLowerCase(Locale.ROOT)
                .replace('_', '-');
        int dash = lang.indexOf('-');
        if (dash > 0) lang = lang.substring(0, dash);
        if (lang.equals("fra") || lang.equals("fre")) return "fr";
        if (lang.equals("und") || lang.equals("zxx")
                || lang.equals("mul")) return "";
        return lang;
    }

    /** Nom de langue en français pour l'affichage (fr -> Français). */
    public static String languageDisplayName(String language) {
        String primary = primaryLanguage(language);
        if (primary.isEmpty()) return "";
        String name = new Locale(primary)
                .getDisplayLanguage(Locale.FRENCH);
        if (name == null || name.isEmpty()
                || name.equalsIgnoreCase(primary)) {
            return primary.toUpperCase(Locale.ROOT);
        }
        return Character.toUpperCase(name.charAt(0))
                + name.substring(1);
    }

    /** Préférence à persister quand l'utilisateur choisit une piste. */
    public static String preferenceFor(String language, String label) {
        String primary = primaryLanguage(language);
        if (!primary.isEmpty()) return primary;
        String clean = label == null ? ""
                : label.trim().toLowerCase(Locale.ROOT);
        return clean.isEmpty() ? PREF_AUTO : "label:" + clean;
    }

    public static boolean isOff(String preference) {
        return PREF_OFF.equals(preference);
    }

    public static boolean isAuto(String preference) {
        return preference == null || preference.isEmpty()
                || PREF_AUTO.equals(preference);
    }

    private static boolean isForced(String label, int selectionFlags) {
        if ((selectionFlags & SELECTION_FORCED) != 0) return true;
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return l.contains("forced") || l.contains("forcé")
                || l.contains("force ");
    }

    private static boolean isHearingImpaired(String label) {
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return l.contains("sdh") || l.contains("malentendant")
                || l.contains("hearing") || l.contains("closed caption")
                || l.endsWith(" cc") || l.contains("[cc]");
    }

    /**
     * Score d'une piste pour la préférence donnée ; plus haut =
     * préférable. {@code Integer.MIN_VALUE/2} = inéligible
     * (autre langue que la préférence précise, ou aucun).
     */
    public static int score(String language, String label,
                            int roleFlags, int selectionFlags,
                            boolean supported, String preference) {
        if (isOff(preference)) return Integer.MIN_VALUE / 2;
        int score = 0;
        if (isAuto(preference)) {
            if (AudioTrackChoice.isFrench(language, label)) {
                score += 100;
            }
        } else if (preference.startsWith("label:")) {
            String wanted = preference.substring("label:".length());
            String clean = label == null ? ""
                    : label.trim().toLowerCase(Locale.ROOT);
            if (!clean.equals(wanted)) return Integer.MIN_VALUE / 2;
            score += 100;
        } else {
            if (!primaryLanguage(language).equals(
                    primaryLanguage(preference))
                    && !(primaryLanguage(preference).equals("fr")
                            && AudioTrackChoice.isFrench(
                                    language, label))) {
                return Integer.MIN_VALUE / 2;
            }
            score += 100;
        }
        if ((selectionFlags & SELECTION_DEFAULT) != 0) score += 20;
        if ((selectionFlags & SELECTION_AUTOSELECT) != 0) score += 10;
        // Sous-titres complets avant forcés (panneaux seulement),
        // texte simple avant SDH/malentendants, jamais commentaire.
        if (isForced(label, selectionFlags)) score -= 30;
        if (isHearingImpaired(label)) score -= 10;
        if ((roleFlags & ROLE_COMMENTARY) != 0) score -= 50;
        if (!supported) score -= 500;
        return score;
    }

    /**
     * Index de la piste à activer, ou -1 (aucun sous-titre).
     * En auto sans français ni piste par défaut : -1 plutôt
     * qu'une langue au hasard.
     */
    public static int bestIndex(String[] languages, String[] labels,
                                int[] roleFlags, int[] selectionFlags,
                                boolean[] supported,
                                String preference) {
        if (languages == null || isOff(preference)) return -1;
        int best = -1;
        int bestScore = 0;
        for (int i = 0; i < languages.length; i++) {
            int s = score(languages[i],
                    labels == null ? "" : labels[i],
                    roleFlags == null ? 0 : roleFlags[i],
                    selectionFlags == null ? 0 : selectionFlags[i],
                    supported == null || supported[i],
                    preference);
            if (s > bestScore) {
                bestScore = s;
                best = i;
            }
        }
        return best;
    }

    /** Libellé présentable : « Français — VFF, par défaut ● ». */
    public static String displayLabel(String language, String label,
                                      int roleFlags, int selectionFlags,
                                      boolean supported,
                                      boolean selected,
                                      String sampleMimeType) {
        StringBuilder sb = new StringBuilder();
        String name = languageDisplayName(language);
        String cleanLabel = label == null ? "" : label.trim();
        if (!name.isEmpty()) {
            sb.append(name);
            if (!cleanLabel.isEmpty()
                    && !cleanLabel.equalsIgnoreCase(name)
                    && !cleanLabel.equalsIgnoreCase(
                            primaryLanguage(language))) {
                sb.append(" — ").append(cleanLabel);
            }
        } else if (!cleanLabel.isEmpty()) {
            sb.append(cleanLabel);
        } else {
            sb.append("Langue inconnue");
        }
        String codec = codecLabel(sampleMimeType);
        if (!codec.isEmpty()) sb.append(" (").append(codec).append(")");
        if (isForced(label, selectionFlags)) sb.append(", forcés");
        if (isHearingImpaired(label)) sb.append(", SDH");
        if ((roleFlags & ROLE_COMMENTARY) != 0) {
            sb.append(", commentaire");
        } else if ((selectionFlags & SELECTION_DEFAULT) != 0) {
            sb.append(", par défaut");
        }
        if (!supported) sb.append(" — NON SUPPORTÉE ici");
        if (selected) sb.append(" ●");
        return sb.toString();
    }

    private static String codecLabel(String sampleMimeType) {
        String mime = sampleMimeType == null ? ""
                : sampleMimeType.toLowerCase(Locale.ROOT);
        if (mime.contains("subrip") || mime.contains("srt")) return "SRT";
        if (mime.contains("vtt")) return "VTT";
        if (mime.contains("ass") || mime.contains("ssa")) return "ASS";
        if (mime.contains("pgs")) return "PGS";
        if (mime.contains("dvbsub")) return "DVB";
        if (mime.contains("ttml")) return "TTML";
        if (mime.contains("cea-608") || mime.contains("cea608")) {
            return "CEA-608";
        }
        if (mime.contains("cea-708") || mime.contains("cea708")) {
            return "CEA-708";
        }
        return "";
    }
}
