package be.donbonbon.tv;

import java.util.regex.Pattern;

/**
 * Journal de diagnostic sanitisé et exportable (1.6.31 /
 * 1.7.28), logique pure testable hors Android.
 *
 * Le journal de connexion doit pouvoir être montré à
 * l'écran et partagé pour diagnostic sans jamais contenir :
 * identifiant, mot de passe, adresse MAC, URL complète
 * (hôte, port, chemin, paramètres), jeton, en-tête
 * d'autorisation ni adresse IP. Les lignes produites par
 * l'application sont déjà sanitisées par construction
 * (section, étape, essai, durée, type d'erreur, code HTTP) ;
 * ce nettoyage est une seconde barrière, appliquée à
 * l'écriture comme à l'affichage/export, au cas où un
 * message d'exception ou un libellé fournisseur contiendrait
 * une de ces valeurs.
 */
public final class DiagnosticLog {

    /** Taille maximale du texte exporté (fin du journal). */
    public static final int MAX_EXPORT_CHARS = 12_000;

    private static final Pattern URL = Pattern.compile(
            "(?i)\\b[a-z][a-z0-9+.-]{1,15}://\\S+");
    private static final Pattern MAC = Pattern.compile(
            "(?i)\\b(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b"
                    + "|\\b(?:[0-9a-f]{4}\\.){2}[0-9a-f]{4}\\b");
    private static final Pattern IPV4 = Pattern.compile(
            "\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{1,5})?\\b");
    private static final Pattern SECRET_PARAM = Pattern.compile(
            "(?i)\\b(username|user|password|passwd|pass|pwd|mac|"
                    + "token|auth|api[_-]?key|identifiant|"
                    + "mot[_ ]?de[_ ]?passe)\\s*[:=]\\s*\\S+");
    private static final Pattern AUTH_HEADER = Pattern.compile(
            "(?i)\\b(basic|bearer)\\s+[A-Za-z0-9+/=_.-]{4,}");
    private static final Pattern USERINFO = Pattern.compile(
            "\\b[^\\s/@:]+:[^\\s/@]+@");
    private static final Pattern LONG_TOKEN = Pattern.compile(
            "\\b[A-Za-z0-9_-]{40,}\\b");

    private DiagnosticLog() {}

    /** Nettoie une ligne/un texte de journal. */
    public static String sanitize(String text) {
        if (text == null || text.isEmpty()) return "";
        String out = URL.matcher(text).replaceAll("[adresse masquée]");
        out = SECRET_PARAM.matcher(out).replaceAll("$1=[masqué]");
        out = AUTH_HEADER.matcher(out).replaceAll("$1 [masqué]");
        out = USERINFO.matcher(out).replaceAll("[masqué]@");
        out = MAC.matcher(out).replaceAll("[MAC masquée]");
        out = IPV4.matcher(out).replaceAll("[adresse masquée]");
        out = LONG_TOKEN.matcher(out).replaceAll("[jeton masqué]");
        return out;
    }

    /**
     * Texte d'export : en-tête (version, appareil générique,
     * type de source — jamais son nom/adresse), puis la fin
     * du journal sanitisée et bornée.
     */
    public static String exportText(String versionName,
                                    String deviceKind,
                                    String sourceType,
                                    String journal) {
        String clean = sanitize(journal == null ? "" : journal);
        if (clean.length() > MAX_EXPORT_CHARS) {
            clean = "… (début tronqué)\n"
                    + clean.substring(clean.length()
                            - MAX_EXPORT_CHARS);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Donbonbon TV — journal de connexion\n");
        sb.append("Version : ").append(sanitize(versionName))
                .append('\n');
        sb.append("Appareil : ").append(sanitize(deviceKind))
                .append('\n');
        sb.append("Type de source : ")
                .append(sanitize(sourceType)).append('\n');
        sb.append("Sans identifiant, sans adresse de serveur, "
                + "sans MAC.\n\n");
        sb.append(clean.trim().isEmpty()
                ? "(journal vide)" : clean.trim());
        sb.append('\n');
        return sb.toString();
    }
}
