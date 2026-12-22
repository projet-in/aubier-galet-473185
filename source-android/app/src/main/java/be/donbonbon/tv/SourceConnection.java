package be.donbonbon.tv;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Étape 1 du chargement : connexion à la source, vérifiée avant
 * tout catalogue (1.6.10 / 1.7.7), logique pure testable hors
 * Android.
 *
 * <p>Séquence stricte demandée après le blocage smartphone
 * 1.6.9 : l'écran montre d'abord « Connexion à la source… » ;
 * les requêtes catalogue (Direct/Films/Séries) ne partent que si
 * cette étape réussit. Avant, l'authentification Xtream existait
 * déjà en premier, mais noyée comme une étape « Direct » sous un
 * titre « Chargement du catalogue » : un serveur lent ou un refus
 * ressemblait à un catalogue figé, sans message distinct, et
 * Films/Séries relancés depuis un onglet repartaient sans
 * revérifier l'accès.
 *
 * <p>Par type de source :
 * <ul>
 *   <li>Xtream : GET player_api.php sans action, validation
 *       {@code user_info.auth=1}, statut et {@code exp_date}
 *       quand le panneau les fournit ;</li>
 *   <li>M3U distante : ouverture de la playlist (en-têtes HTTP +
 *       premiers octets), puis le <b>même flux</b> est parsé —
 *       aucun second téléchargement du gros fichier, aucun HEAD
 *       (souvent refusé ou mensonger chez les fournisseurs) ;</li>
 *   <li>M3U locale : contenu présent et reconnaissable ;</li>
 *   <li>source gratuite : première playlist publique accessible
 *       (son contenu est réutilisé, pas retéléchargé).</li>
 * </ul>
 *
 * <p>Échec de connexion = {@link Failure} distincte (serveur
 * injoignable / identifiants refusés / abonnement expiré ou
 * désactivé / réponse invalide), jamais réessayée par l'étage
 * catalogue, et aucune requête catalogue n'est lancée après.
 * Journal sanitisé : type, catégorie, durée, code HTTP — jamais
 * d'URL, d'adresse ni d'identifiant.
 */
public final class SourceConnection {

    private SourceConnection() {}

    /** Catégorie d'échec de connexion, pour message et journal. */
    public enum Category {
        UNREACHABLE("injoignable"),
        REFUSED("refuse"),
        EXPIRED("expire"),
        DISABLED("desactive"),
        INVALID("invalide");

        public final String logName;

        Category(String logName) {
            this.logName = logName;
        }
    }

    /**
     * Échec définitif de l'étape connexion. Sous-classe de
     * {@link CatalogFetch.NonRetryableException} : un étage
     * supérieur ne doit ni le réessayer ni lancer le catalogue.
     * Le message est rédigé pour l'utilisateur, sans URL.
     */
    public static class Failure
            extends CatalogFetch.NonRetryableException {
        public final Category category;
        public final int httpCode; // -1 si sans objet
        public final long durationMs;
        public final int attempts;

        public Failure(Category category, String message,
                       int httpCode, long durationMs, int attempts) {
            super(message);
            this.category = category;
            this.httpCode = httpCode;
            this.durationMs = Math.max(0, durationMs);
            this.attempts = Math.max(1, attempts);
        }
    }

    /** Connexion vérifiée : détail affichable sanitisé. */
    public static final class Info {
        /** Ex. « compte actif, expiration le 12/03/2027 », ou "". */
        public final String detail;
        public final long expiresAtMs; // 0 si inconnu/illimité

        public Info(String detail, long expiresAtMs) {
            this.detail = detail == null ? "" : detail;
            this.expiresAtMs = expiresAtMs;
        }
    }


    // --------------------------------- Barre de progression étape 1

    /**
     * Sous-étape affichée pendant la connexion (barre animée
     * indéterminée, jamais de faux pourcentage) : l'étape réelle
     * publiée par la requête en cours si elle existe, sinon le
     * libellé honnête du type de source.
     */
    public static String subStepLabel(String type, String stage) {
        if (stage != null && !stage.trim().isEmpty()) {
            String s = stage.trim();
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
        if ("xtream".equals(type)) {
            return "Authentification auprès du serveur";
        }
        if ("stalker".equals(type)) {
            return "Connexion au portail (adresse MAC)";
        }
        if ("gratuit".equals(type)) {
            return "Première playlist publique accessible";
        }
        if ("m3u".equals(type)) {
            return "Ouverture de la playlist";
        }
        return "Vérification de l'accès à la source";
    }

    /**
     * Détail honnête de l'étape 1 : sous-étape, essai en cours et
     * temps écoulé. Aucun pourcentage : la durée d'une connexion
     * n'est pas mesurable à l'avance.
     */
    public static String progressDetail(String type, String stage,
                                        int attempt, int maxAttempts,
                                        long elapsedMs) {
        StringBuilder sb = new StringBuilder(subStepLabel(type, stage));
        if (maxAttempts > 1 && attempt > 0) {
            sb.append(" · essai ").append(attempt)
                    .append("/").append(maxAttempts);
        }
        if (elapsedMs >= 0) {
            sb.append(" · ").append(
                    CatalogLoadProgress.formatElapsed(elapsedMs));
        }
        return sb.toString();
    }

    // ----------------------------------------------------- Séquence

    /** Une étape de la séquence (connexion ou catalogue). */
    public interface Step<T> {
        T run() throws Exception;
    }

    /**
     * Séquence stricte : {@code connect} d'abord ; si elle lève,
     * {@code loadCatalog} n'est jamais appelée. {@code onConnected}
     * (bascule d'écran vers l'étape 2) ne tourne qu'après le
     * succès de la connexion, avant la première requête catalogue.
     */
    public static <C, T> T connectThenLoad(
            Step<C> connect,
            java.util.function.Consumer<C> onConnected,
            Step<T> loadCatalog) throws Exception {
        C connected = connect.run();
        if (onConnected != null) onConnected.accept(connected);
        return loadCatalog.run();
    }

    // -------------------------------------------------------- Xtream

    /**
     * Valide la réponse d'authentification Xtream déjà parsée.
     * Les panneaux mélangent les types : {@code auth} vaut 1,
     * "1" ou true selon les fournisseurs ; {@code exp_date} est
     * un epoch en secondes, parfois en millisecondes, parfois
     * null/absent (illimité ou non fourni).
     *
     * @throws Failure refusé / expiré / désactivé / invalide
     */
    public static Info validateXtream(boolean userInfoPresent,
                                      String auth, String status,
                                      String expDate, long nowMs,
                                      boolean hasCredentials)
            throws Failure {
        if (!userInfoPresent) {
            throw new Failure(Category.INVALID,
                    "Connexion à la source impossible : le serveur "
                            + "a répondu, mais pas comme un serveur "
                            + "Xtream (réponse d'accès illisible). "
                            + "Vérifie l'adresse de la source.",
                    -1, 0, 1);
        }
        String authValue = auth == null ? "" : auth.trim();
        boolean authOk = "1".equals(authValue)
                || "true".equalsIgnoreCase(authValue);
        if (!authOk) {
            throw new Failure(Category.REFUSED,
                    hasCredentials
                            ? "Connexion à la source impossible : "
                                    + "identifiants refusés par le "
                                    + "serveur Xtream. Vérifie le nom "
                                    + "d'utilisateur et le mot de "
                                    + "passe de la source."
                            : "Connexion à la source impossible : "
                                    + "accès Xtream sans identifiants "
                                    + "refusé par le serveur. Modifie "
                                    + "la source et coche « Utiliser "
                                    + "des identifiants » si ton "
                                    + "fournisseur en exige.",
                    -1, 0, 1);
        }
        String cleanStatus = status == null ? "" : status.trim();
        String lower = cleanStatus.toLowerCase(Locale.ROOT);
        long expiresAtMs = parseExpDateMs(expDate);
        if (lower.contains("expir")) {
            throw new Failure(Category.EXPIRED,
                    "Connexion à la source impossible : abonnement "
                            + "expiré d'après le serveur"
                            + expirySuffix(expiresAtMs) + ".",
                    -1, 0, 1);
        }
        if (lower.contains("disabled") || lower.contains("banned")
                || lower.contains("inactive")
                || lower.contains("suspended")) {
            throw new Failure(Category.DISABLED,
                    "Connexion à la source impossible : compte "
                            + "désactivé par le fournisseur (statut : "
                            + safeStatus(cleanStatus) + ").",
                    -1, 0, 1);
        }
        if (!cleanStatus.isEmpty()
                && !"active".equals(lower)) {
            throw new Failure(Category.DISABLED,
                    "Connexion à la source impossible : compte non "
                            + "actif d'après le serveur (statut : "
                            + safeStatus(cleanStatus) + ").",
                    -1, 0, 1);
        }
        if (expiresAtMs > 0 && expiresAtMs <= nowMs) {
            throw new Failure(Category.EXPIRED,
                    "Connexion à la source impossible : abonnement "
                            + "expiré" + expirySuffix(expiresAtMs)
                            + ". Renouvelle-le chez ton fournisseur, "
                            + "puis réessaie.",
                    -1, 0, 1);
        }
        String detail = "compte actif";
        if (expiresAtMs > 0) {
            detail += ", expiration le " + formatDate(expiresAtMs);
        }
        return new Info(detail, expiresAtMs);
    }

    /** Epoch secondes ou millisecondes ; 0 si absent/illisible. */
    static long parseExpDateMs(String expDate) {
        if (expDate == null) return 0;
        String value = expDate.trim();
        if (value.isEmpty() || "null".equalsIgnoreCase(value)) return 0;
        try {
            long n = Long.parseLong(value);
            if (n <= 0) return 0;
            return n > 10_000_000_000L ? n : n * 1000;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String expirySuffix(long expiresAtMs) {
        return expiresAtMs > 0
                ? " (expiration le " + formatDate(expiresAtMs) + ")"
                : "";
    }

    private static String formatDate(long ms) {
        SimpleDateFormat format = new SimpleDateFormat(
                "dd/MM/yyyy", Locale.FRANCE);
        format.setTimeZone(TimeZone.getTimeZone("Europe/Brussels"));
        return format.format(new Date(ms));
    }

    /** Statut serveur borné et nettoyé avant affichage/journal. */
    private static String safeStatus(String status) {
        String cleaned = status.replaceAll(
                "[^\\p{L}\\p{N} _'\\-]", " ").trim()
                .replaceAll("\\s+", " ");
        if (cleaned.length() > 40) cleaned = cleaned.substring(0, 40);
        return cleaned.isEmpty() ? "inconnu" : cleaned;
    }

    // ----------------------------------------------------------- M3U

    /**
     * Premiers octets d'une playlist : reconnaissable si, après
     * BOM/espaces, elle commence par #EXTM3U, #EXTINF, un autre
     * marqueur #EXT… ou directement une URL de flux. Une page
     * HTML (erreur, portail, identifiants refusés déguisés) est
     * rejetée dès l'étape connexion, sans parser tout le fichier.
     */
    public static boolean looksLikePlaylist(byte[] head, int length) {
        if (head == null || length <= 0) return false;
        String text = new String(head, 0,
                Math.min(length, head.length), StandardCharsets.UTF_8);
        return looksLikePlaylist(text);
    }

    public static boolean looksLikePlaylist(String head) {
        if (head == null) return false;
        String text = head;
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        text = text.trim();
        if (text.isEmpty()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith("<!doctype") || lower.startsWith("<html")
                || lower.startsWith("<?xml") || lower.startsWith("{")
                || lower.startsWith("[")) {
            return false;
        }
        return text.startsWith("#EXTM3U") || text.startsWith("#EXTINF")
                || text.startsWith("#EXT")
                || lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("rtmp://")
                || lower.startsWith("rtsp://");
    }

    /** Échec « réponse pas une playlist », distinct et immédiat. */
    public static Failure invalidPlaylist(long durationMs,
                                          int attempts) {
        return new Failure(Category.INVALID,
                "Connexion à la source impossible : le serveur a "
                        + "répondu, mais pas avec une playlist M3U "
                        + "(page d'erreur ou accès refusé déguisé). "
                        + "Vérifie l'adresse de la playlist et, si "
                        + "besoin, les identifiants de la source.",
                -1, durationMs, attempts);
    }

    // ------------------------------------------- Classification HTTP

    /**
     * Convertit un échec réseau/HTTP de l'étape connexion en
     * {@link Failure} distincte. Ne recopie jamais le message de
     * l'exception d'origine (il peut contenir l'hôte ou l'URL).
     *
     * @param typeLabel « Xtream », « playlist M3U »… (constante
     *                  interne, jamais une adresse)
     */
    public static Failure fromThrowable(String typeLabel,
                                        Throwable error,
                                        long durationMs, int attempts) {
        if (error instanceof Failure) return (Failure) error;
        int code = CatalogFetch.httpCodeOf(error);
        String label = typeLabel == null || typeLabel.isEmpty()
                ? "la source" : typeLabel;
        if (code == 401 || code == 403) {
            return new Failure(Category.REFUSED,
                    "Connexion à la source impossible : accès refusé "
                            + "par le serveur (HTTP " + code + ") pour "
                            + label + ". Vérifie les identifiants de "
                            + "la source.",
                    code, durationMs, attempts);
        }
        if (code == 404 || code == 410) {
            return new Failure(Category.UNREACHABLE,
                    "Connexion à la source impossible : adresse "
                            + "introuvable sur le serveur (HTTP "
                            + code + ") pour " + label + ". Vérifie "
                            + "l'adresse de la source.",
                    code, durationMs, attempts);
        }
        String cause = CatalogFetch.causeLabel(error);
        return new Failure(Category.UNREACHABLE,
                "Connexion à la source impossible : " + cause
                        + " pour " + label
                        + attemptsSuffix(attempts, durationMs)
                        + ". Aucun catalogue n'a été demandé. "
                        + "Vérifie ta connexion et l'adresse de la "
                        + "source, puis réessaie.",
                code, durationMs, attempts);
    }

    private static String attemptsSuffix(int attempts,
                                         long durationMs) {
        StringBuilder sb = new StringBuilder();
        if (attempts > 1) {
            sb.append(", après ").append(attempts).append(" essais");
        }
        if (durationMs >= 1_000) {
            sb.append(" (").append(Math.round(durationMs / 1000.0))
                    .append(" s)");
        }
        return sb.toString();
    }

    // -------------------------------------------------------- Journal

    /**
     * Ligne de journal sanitisée de l'étape connexion : résultat,
     * type de source, catégorie, durée, code HTTP. Jamais d'URL,
     * d'adresse de serveur ni d'identifiant.
     */
    public static String logLine(boolean ok, String type,
                                 long durationMs, int httpCode,
                                 Category category) {
        return "connexion " + (ok ? "ok" : "echec")
                + " type=" + clean(type)
                + " categorie=" + (ok || category == null
                        ? "-" : category.logName)
                + " duree_ms=" + Math.max(0, durationMs)
                + " http=" + (httpCode > 0
                        ? String.valueOf(httpCode) : "-");
    }

    private static String clean(String value) {
        if (value == null || value.isEmpty()) return "-";
        String cleaned = value.replaceAll("[^\\p{L}\\p{N}_\\-]", "_");
        if (cleaned.length() > 30) cleaned = cleaned.substring(0, 30);
        return cleaned.isEmpty() ? "-" : cleaned;
    }
}
