package be.donbonbon.tv;

import java.util.Locale;

/**
 * Choix de la piste audio, logique pure testable hors Android
 * (bug David 2026-12-21 : séries sans son).
 *
 * <p>Ordre de préférence : piste française d'abord, puis piste
 * principale / par défaut du flux ; jamais une piste commentaire
 * ou audiodescription quand une autre piste supportée existe.
 * Une piste dont le codec n'est pas décodable par l'appareil
 * ({@code supported == false}) n'est jamais choisie s'il existe
 * une alternative supportée.
 *
 * <p>Valeurs de flags Media3 (C) recopiées pour rester pur :
 * ROLE_MAIN=1, ROLE_ALTERNATE=2, ROLE_SUPPLEMENTARY=4,
 * ROLE_COMMENTARY=8, ROLE_DUB=16, ROLE_DESCRIBES_VIDEO=512 ;
 * SELECTION_DEFAULT=1, SELECTION_AUTOSELECT=4.
 */
public final class AudioTrackChoice {

    static final int ROLE_MAIN = 1;
    static final int ROLE_ALTERNATE = 2;
    static final int ROLE_SUPPLEMENTARY = 4;
    static final int ROLE_COMMENTARY = 8;
    static final int ROLE_DUB = 16;
    static final int ROLE_DESCRIBES_VIDEO = 512;
    static final int SELECTION_DEFAULT = 1;
    static final int SELECTION_AUTOSELECT = 4;

    private AudioTrackChoice() {}

    public static boolean isFrench(String language, String label) {
        String lang = language == null ? ""
                : language.trim().toLowerCase(Locale.ROOT);
        if (lang.equals("fr") || lang.equals("fra") || lang.equals("fre")
                || lang.startsWith("fr-") || lang.startsWith("fr_")) {
            return true;
        }
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return l.contains("français") || l.contains("francais")
                || l.contains("french") || l.contains("version française")
                || l.contains("version francaise")
                || l.contains(" vf") || l.startsWith("vf")
                || l.contains("vfq") || l.contains("vff");
    }

    public static boolean isCommentary(String label, int roleFlags) {
        if ((roleFlags & ROLE_COMMENTARY) != 0) return true;
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return l.contains("commentary") || l.contains("commentaire")
                || l.contains("director") || l.contains("réalisateur")
                || l.contains("realisateur");
    }

    public static boolean isDescriptive(String label, int roleFlags) {
        if ((roleFlags & ROLE_DESCRIBES_VIDEO) != 0) return true;
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        return l.contains("audiodescription")
                || l.contains("audio description")
                || l.contains("descriptive")
                || l.contains("malvoyant");
    }

    public static int score(String language, String label, int roleFlags,
                            int selectionFlags, boolean supported,
                            int channelCount, String sampleMimeType) {
        return score(language, label, roleFlags, selectionFlags, supported,
                channelCount, sampleMimeType, true);
    }

    /**
     * Score d'une piste ; plus haut = préférable.
     * {@code preferCompatibleCodec} (mode décodage/stéréo, défaut
     * boîtier) : une piste AAC/MP3 présente passe avant AC3/EAC3/DTS,
     * souvent non décodés ou en passthrough HDMI silencieux sur
     * boîtier Android, même en français ; sinon FR puis défaut.
     * Commentaire/audiodescription restent écartés dans tous les cas.
     */
    public static int score(String language, String label, int roleFlags,
                            int selectionFlags, boolean supported,
                            int channelCount, String sampleMimeType,
                            boolean preferCompatibleCodec) {
        if (!supported) return Integer.MIN_VALUE / 2;
        int score = 0;
        if (isFrench(language, label)) score += 100;
        if ((roleFlags & ROLE_MAIN) != 0) score += 40;
        if ((roleFlags & ROLE_DUB) != 0) score += 20;
        // Par défaut avant principal seul (FR reste devant).
        if ((selectionFlags & SELECTION_DEFAULT) != 0) score += 50;
        if ((selectionFlags & SELECTION_AUTOSELECT) != 0) score += 5;
        if ((roleFlags & ROLE_ALTERNATE) != 0) score -= 20;
        if ((roleFlags & ROLE_SUPPLEMENTARY) != 0) score -= 20;
        if (isCommentary(label, roleFlags)) score -= 1000;
        if (isDescriptive(label, roleFlags)) score -= 800;
        String mime = sampleMimeType == null ? ""
                : sampleMimeType.toLowerCase(Locale.ROOT);
        if (preferCompatibleCodec) {
            // Boîtier : AAC/MP3 d'abord (décodés partout), puis
            // opus/vorbis/flac, AC3/EAC3 ensuite, DTS en dernier.
            if (mime.contains("mp4a") || mime.contains("aac")) score += 300;
            else if (mime.contains("mpeg") || mime.contains("mp3")) score += 290;
            else if (mime.contains("opus")) score += 120;
            else if (mime.contains("vorbis") || mime.contains("flac")) score += 110;
            else if (mime.contains("ac3") || mime.contains("eac3")
                    || mime.contains("ec-3")) score += 0;
            else if (mime.contains("dts")) score -= 60;
            // Stéréo préférée au multicanal en décodage boîtier.
            if (channelCount == 2) score += 10;
            else if (channelCount > 2) score -= 10;
        } else {
            // Passthrough HDMI : petit départage seulement, FR/défaut
            // et multicanal gardent la priorité.
            if (mime.contains("mp4a") || mime.contains("aac")) score += 6;
            else if (mime.contains("mpeg") || mime.contains("mp3")) score += 5;
            else if (mime.contains("opus")) score += 4;
            else if (mime.contains("vorbis") || mime.contains("flac")) score += 3;
            else if (mime.contains("ac3") || mime.contains("eac3")
                    || mime.contains("ec-3")) score += 2;
        }
        if (channelCount > 0) score += Math.min(channelCount, 6);
        return score;
    }

    /**
     * Index de la meilleure piste supportée, ou -1 si aucune piste
     * n'est supportée (codec non décodable sur cet appareil).
     * À score égal, la première piste gagne (ordre du flux).
     */
    public static int bestIndex(String[] languages, String[] labels,
                                int[] roleFlags, int[] selectionFlags,
                                boolean[] supported, int[] channelCounts,
                                String[] sampleMimeTypes) {
        return bestIndex(languages, labels, roleFlags, selectionFlags,
                supported, channelCounts, sampleMimeTypes, true);
    }

    public static int bestIndex(String[] languages, String[] labels,
                                int[] roleFlags, int[] selectionFlags,
                                boolean[] supported, int[] channelCounts,
                                String[] sampleMimeTypes,
                                boolean preferCompatibleCodec) {
        int best = -1;
        int bestScore = Integer.MIN_VALUE;
        int n = languages == null ? 0 : languages.length;
        for (int i = 0; i < n; i++) {
            if (!supported[i]) continue;
            int s = score(languages[i], labels[i], roleFlags[i],
                    selectionFlags[i], true, channelCounts[i],
                    sampleMimeTypes[i], preferCompatibleCodec);
            if (s > bestScore) {
                bestScore = s;
                best = i;
            }
        }
        return best;
    }

    /**
     * Faut-il forcer la meilleure piste au lieu de celle choisie
     * par défaut par ExoPlayer ? Oui si aucune piste n'est
     * sélectionnée, si la sélection est un commentaire /
     * audiodescription, ou si une piste française supportée existe
     * alors que la sélection ne l'est pas.
     */
    public static boolean shouldOverride(int selectedIndex, int bestIndex,
                                         String[] languages, String[] labels,
                                         int[] roleFlags) {
        return shouldOverride(selectedIndex, bestIndex, languages, labels,
                roleFlags, null, true);
    }

    public static boolean shouldOverride(int selectedIndex, int bestIndex,
                                         String[] languages, String[] labels,
                                         int[] roleFlags,
                                         String[] sampleMimeTypes,
                                         boolean preferCompatibleCodec) {
        if (bestIndex < 0 || bestIndex == selectedIndex) return false;
        if (selectedIndex < 0) return true;
        if (preferCompatibleCodec && sampleMimeTypes != null
                && isCompatibleCodec(sampleMimeTypes[bestIndex])
                && !isCompatibleCodec(sampleMimeTypes[selectedIndex])) {
            return true;
        }
        if (isCommentary(labels[selectedIndex], roleFlags[selectedIndex])
                || isDescriptive(labels[selectedIndex],
                        roleFlags[selectedIndex])) {
            return true;
        }
        return isFrench(languages[bestIndex], labels[bestIndex])
                && !isFrench(languages[selectedIndex],
                        labels[selectedIndex]);
    }

    /**
     * Boîtier Android / Android TV (cible du bug séries sans son),
     * par opposition au smartphone où le son est déjà OK et qu'il
     * ne faut pas dégrader : mode TV, leanback/télévision déclarés,
     * ou ni écran tactile ni téléphonie (boîtier générique).
     * Un smartphone/tablette a un écran tactile : jamais classé
     * boîtier par l'heuristique.
     */
    public static boolean isTvBox(boolean uiModeTelevision,
                                  boolean leanbackOrTelevisionFeature,
                                  boolean touchscreenFeature,
                                  boolean telephonyFeature) {
        if (uiModeTelevision || leanbackOrTelevisionFeature) return true;
        return !touchscreenFeature && !telephonyFeature;
    }

    /** AAC/MP3 : décodés sur pratiquement tous les boîtiers. */
    public static boolean isCompatibleCodec(String sampleMimeType) {
        String mime = sampleMimeType == null ? ""
                : sampleMimeType.toLowerCase(Locale.ROOT);
        return mime.contains("mp4a") || mime.contains("aac")
                || mime.contains("mpeg") || mime.contains("mp3");
    }

    /** AC3/EAC3/DTS : souvent passthrough HDMI ou non décodés boîtier. */
    public static boolean isSurroundCodec(String sampleMimeType) {
        String mime = sampleMimeType == null ? ""
                : sampleMimeType.toLowerCase(Locale.ROOT);
        return mime.contains("ac3") || mime.contains("eac3")
                || mime.contains("ec-3") || mime.contains("dts");
    }

    /** Résumé sanitisé d'une piste pour le journal : langue, codec,
     *  canaux, rôles, support, sélection. Jamais d'URL, jamais le
     *  libellé brut (seules les catégories commentaire/descriptive
     *  sont signalées). */
    public static String describe(int index, String language, String label,
                                  int roleFlags, int selectionFlags,
                                  boolean supported, boolean selected,
                                  int channelCount, String sampleMimeType,
                                  String codecs) {
        StringBuilder sb = new StringBuilder();
        sb.append('#').append(index).append(' ');
        sb.append(sanitize(language, "?"));
        sb.append('/').append(sanitize(
                sampleMimeType != null && !sampleMimeType.isEmpty()
                        ? sampleMimeType : codecs, "?"));
        if (channelCount > 0) sb.append('/').append(channelCount).append("ch");
        if ((roleFlags & ROLE_MAIN) != 0) sb.append("/main");
        if ((roleFlags & ROLE_DUB) != 0) sb.append("/dub");
        if (isCommentary(label, roleFlags)) sb.append("/commentary");
        if (isDescriptive(label, roleFlags)) sb.append("/descriptive");
        if ((selectionFlags & SELECTION_DEFAULT) != 0) sb.append("/default");
        sb.append(supported ? "/supported" : "/UNSUPPORTED");
        if (selected) sb.append("/SELECTED");
        return sb.toString();
    }

    private static String sanitize(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) return fallback;
        String v = value.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._/+\\-]", "");
        if (v.length() > 40) v = v.substring(0, 40);
        return v.isEmpty() ? fallback : v;
    }
}
