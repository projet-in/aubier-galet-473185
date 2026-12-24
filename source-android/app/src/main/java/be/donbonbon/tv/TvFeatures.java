package be.donbonbon.tv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Fonctions TV 1.6.41, logique pure testable hors Android :
 * catégories Direct (épinglées/masquées), retour racine,
 * guide/catchup, recherche universelle, historique de
 * zapping/recherche, PIN parental (hash salé), sauvegarde
 * chiffrée par mot de passe utilisateur, thèmes d'accent,
 * rappels/watchlist. Aucun réseau, aucune URL journalisée.
 * Bornes partout : rien ici ne doit alourdir un boîtier 2 Go.
 */
public final class TvFeatures {

    private TvFeatures() {}

    public static final String ALL_CATEGORIES = "Toutes les catégories";
    public static final int MAX_SEARCH_RESULTS_PER_KIND = 30;
    public static final int MAX_ZAP_HISTORY = 20;
    public static final int MAX_SEARCH_HISTORY = 15;
    public static final int MAX_WATCHLIST = 100;
    public static final int GUIDE_CHANNEL_WINDOW = 60;
    public static final int GUIDE_PROGRAMMES_PER_CHANNEL = 24;

    // ------------------------------------------------ Catégories

    /**
     * Items du sélecteur de catégories Direct : « Toutes »,
     * puis groupes épinglés présents, puis les autres dans
     * l'ordre de rencontre (chaînes puis carte fournisseur).
     * Groupes masqués exclus (masqué gagne sur épinglé).
     * Inclure la carte fournisseur corrige le cas où les
     * catégories arrivent après les chaînes (1.6.36) : le
     * sélecteur ne reste plus bloqué sur « Toutes » (Z10).
     */
    public static List<String> categoryItems(
            List<Channel> channels,
            Collection<String> providerCategories,
            List<String> pinned, Set<String> hidden) {
        LinkedHashSet<String> present = new LinkedHashSet<>();
        if (channels != null) {
            for (Channel c : channels) {
                String g = c == null || c.group == null
                        ? "" : c.group.trim();
                if (!g.isEmpty()) present.add(g);
            }
        }
        if (providerCategories != null) {
            for (String g : providerCategories) {
                if (g != null && !g.trim().isEmpty()) {
                    present.add(g.trim());
                }
            }
        }
        List<String> out = new ArrayList<>();
        out.add(ALL_CATEGORIES);
        if (pinned != null) {
            for (String g : pinned) {
                if (g != null && present.contains(g.trim())
                        && !isHidden(g, hidden)
                        && !out.contains(g.trim())) {
                    out.add(g.trim());
                }
            }
        }
        for (String g : present) {
            if (!isHidden(g, hidden) && !out.contains(g)) out.add(g);
        }
        return out;
    }

    public static boolean isHidden(String group, Set<String> hidden) {
        return group != null && hidden != null
                && hidden.contains(group.trim());
    }

    /** Rang d'épinglage (plus petit = plus haut), MAX si non épinglé. */
    public static int pinnedRank(String group, List<String> pinned) {
        if (group == null || pinned == null) return Integer.MAX_VALUE;
        int i = pinned.indexOf(group.trim());
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    /** Tri stable : groupes épinglés d'abord, ordre d'origine sinon. */
    public static void sortPinnedFirst(List<Channel> channels,
                                       List<String> pinned) {
        if (channels == null || pinned == null || pinned.isEmpty()) return;
        channels.sort((a, b) -> Integer.compare(
                pinnedRank(a.group, pinned),
                pinnedRank(b.group, pinned)));
    }

    // ------------------------------------------------ Retour racine

    public enum BackAction {
        CLEAR_FILTERS, GO_DIRECT, CONFIRM_QUIT, CLOSE_MENU, CLOSE_SEARCH
    }

    /**
     * Retour (1.6.41) : menu/recherche ouverts se ferment,
     * filtres actifs s'effacent, autre onglet revient au
     * Direct, racine Direct sans filtre = confirmation
     * « Quitter l'application ? Oui / Non ».
     */
    public static BackAction backAction(String tab, String query,
                                        String category,
                                        boolean sideMenuOpen,
                                        boolean phoneSearchOpen) {
        if (sideMenuOpen) return BackAction.CLOSE_MENU;
        if (phoneSearchOpen) return BackAction.CLOSE_SEARCH;
        boolean filtered = (query != null && !query.trim().isEmpty())
                || (category != null && !category.isEmpty());
        if (filtered) return BackAction.CLEAR_FILTERS;
        if (!"direct".equals(tab)) return BackAction.GO_DIRECT;
        return BackAction.CONFIRM_QUIT;
    }

    // ------------------------------------------------ Guide / catchup

    public enum ProgrammeState { PAST, CURRENT, FUTURE }

    public static ProgrammeState programmeState(long startMs,
                                                long stopMs,
                                                long nowMs) {
        if (startMs > nowMs) return ProgrammeState.FUTURE;
        if (stopMs > 0 && stopMs <= nowMs) return ProgrammeState.PAST;
        return ProgrammeState.CURRENT;
    }

    /** Décalage horaire EPG réglable, borné ±12 h, pas de 30 min. */
    public static int clampEpgOffsetMinutes(int minutes) {
        int clamped = Math.max(-720, Math.min(720, minutes));
        return Math.round(clamped / 30f) * 30;
    }

    public static long shiftedMs(long ms, int offsetMinutes) {
        return ms + clampEpgOffsetMinutes(offsetMinutes) * 60_000L;
    }

    /**
     * Catchup depuis le guide : programme passé (ou en cours
     * pour redémarrage) dans la fenêtre d'archive du
     * fournisseur, chaîne avec replay déclaré. Aucune
     * seconde connexion : même flux unique, autre URL.
     */
    public static boolean canCatchup(boolean channelHasReplay,
                                     int archiveDays,
                                     long startMs, long nowMs) {
        if (!channelHasReplay || startMs <= 0 || startMs > nowMs) {
            return false;
        }
        int days = archiveDays <= 0 ? 7 : Math.min(archiveDays, 30);
        return startMs >= nowMs - days * 86_400_000L;
    }

    /** Redémarrage du programme en cours (cloud timeshift). */
    public static boolean canRestart(boolean channelHasReplay,
                                     long startMs, long stopMs,
                                     long nowMs) {
        return channelHasReplay
                && programmeState(startMs, stopMs, nowMs)
                        == ProgrammeState.CURRENT;
    }

    /** Fenêtre de chaînes du guide : bornée, centrée si possible. */
    public static int[] guideWindow(int total, int focusIndex,
                                    int windowSize) {
        int size = Math.max(1, windowSize);
        if (total <= size) return new int[]{0, Math.max(0, total)};
        int focus = Math.max(0, Math.min(total - 1, focusIndex));
        int start = Math.max(0, Math.min(total - size,
                focus - size / 2));
        return new int[]{start, start + size};
    }

    // ------------------------------------------------ Recherche universelle

    public static final class SearchHit {
        public final String kind; // Chaîne / Film / Série / Programme
        public final Channel channel;
        public final String programmeTitle;
        public final long programmeStartMs;

        SearchHit(String kind, Channel channel,
                  String programmeTitle, long programmeStartMs) {
            this.kind = kind;
            this.channel = channel;
            this.programmeTitle = programmeTitle == null
                    ? "" : programmeTitle;
            this.programmeStartMs = programmeStartMs;
        }

        public String label() {
            if (!programmeTitle.isEmpty()) {
                return kind + " — " + programmeTitle
                        + "  (" + channel.name + ")";
            }
            String group = channel.group == null
                    || channel.group.trim().isEmpty()
                    ? "" : "  •  " + channel.group.trim();
            return kind + " — " + channel.name + group;
        }
    }

    /**
     * Recherche universelle source active seulement (jamais
     * une autre source, jamais de requête réseau) : chaînes,
     * films, séries et programmes EPG déjà chargés. Index
     * normalisé existant (searchText), résultats bornés par
     * type, doublons par clé écartés.
     */
    public static List<SearchHit> universalSearch(
            String query, List<Channel> live, List<Channel> vod,
            List<Channel> series, Epg epg) {
        List<SearchHit> out = new ArrayList<>();
        String[] tokens = CatalogFilter.queryTokens(
                query == null ? "" : query);
        if (tokens.length == 0) return out;
        Set<String> seen = new LinkedHashSet<>();
        addHits(out, seen, "Chaîne", live, tokens);
        addHits(out, seen, "Film", vod, tokens);
        addHits(out, seen, "Série", series, tokens);
        if (epg != null && live != null) {
            int programmeHits = 0;
            for (Channel c : live) {
                if (programmeHits >= MAX_SEARCH_RESULTS_PER_KIND) break;
                if (c == null || c.tvgId == null
                        || c.tvgId.trim().isEmpty()) continue;
                for (Epg.Programme p : epg.programmes(c.tvgId)) {
                    if (programmeHits >= MAX_SEARCH_RESULTS_PER_KIND) {
                        break;
                    }
                    if (p.title == null || p.title.isEmpty()) continue;
                    String haystack = CatalogFilter.normalize(p.title);
                    boolean match = true;
                    for (String token : tokens) {
                        if (!haystack.contains(token)) {
                            match = false;
                            break;
                        }
                    }
                    if (match) {
                        out.add(new SearchHit("Programme", c,
                                p.title, p.start));
                        programmeHits++;
                    }
                }
            }
        }
        return out;
    }

    private static void addHits(List<SearchHit> out, Set<String> seen,
                                String kind, List<Channel> channels,
                                String[] tokens) {
        if (channels == null) return;
        int added = 0;
        for (Channel c : channels) {
            if (added >= MAX_SEARCH_RESULTS_PER_KIND) return;
            if (c == null || !CatalogFilter.matchesTokens(c, tokens)) {
                continue;
            }
            if (!seen.add(c.key())) continue;
            out.add(new SearchHit(kind, c, "", 0));
            added++;
        }
    }

    /** Historique de recherche : récent d'abord, dédoublonné, borné. */
    public static List<String> addSearchHistory(List<String> history,
                                                String query) {
        List<String> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        if (!q.isEmpty()) out.add(q);
        if (history != null) {
            for (String h : history) {
                if (h == null || h.trim().isEmpty()) continue;
                boolean duplicate = false;
                for (String existing : out) {
                    if (existing.equalsIgnoreCase(h.trim())) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) out.add(h.trim());
                if (out.size() >= MAX_SEARCH_HISTORY) break;
            }
        }
        return out.size() > MAX_SEARCH_HISTORY
                ? new ArrayList<>(out.subList(0, MAX_SEARCH_HISTORY))
                : out;
    }

    // ------------------------------------------------ Zapping

    /**
     * Historique de zapping (clés hashées de chaînes) :
     * récent d'abord, pas de doublon consécutif, borné.
     * La chaîne précédente est le premier élément différent
     * de la chaîne courante.
     */
    public static List<String> pushZap(List<String> history, String key) {
        List<String> out = new ArrayList<>();
        if (key != null && !key.isEmpty()) out.add(key);
        if (history != null) {
            for (String k : history) {
                if (k == null || k.isEmpty() || out.contains(k)) continue;
                out.add(k);
                if (out.size() >= MAX_ZAP_HISTORY) break;
            }
        }
        return out;
    }

    public static String previousZapKey(List<String> history,
                                        String currentKey) {
        if (history == null) return "";
        for (String k : history) {
            if (k != null && !k.isEmpty() && !k.equals(currentKey)) {
                return k;
            }
        }
        return "";
    }

    // ------------------------------------------------ PIN parental

    public static boolean validPinFormat(String pin) {
        if (pin == null || pin.length() < 4 || pin.length() > 8) {
            return false;
        }
        for (int i = 0; i < pin.length(); i++) {
            if (!Character.isDigit(pin.charAt(i))) return false;
        }
        return true;
    }

    /** Hash salé SHA-256 (jamais le PIN en clair). */
    public static String pinHash(String salt, String pin) {
        return sha256Hex((salt == null ? "" : salt) + "|"
                + (pin == null ? "" : pin));
    }

    public static boolean pinMatches(String salt, String storedHash,
                                     String pin) {
        if (storedHash == null || storedHash.isEmpty()
                || !validPinFormat(pin)) return false;
        return MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.UTF_8),
                pinHash(salt, pin).getBytes(StandardCharsets.UTF_8));
    }

    public static String newSalt() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return hex(bytes);
    }

    /** Chaîne/catégorie verrouillée par le contrôle parental ? */
    public static boolean isLocked(Channel channel,
                                   Set<String> lockedChannelKeys,
                                   Set<String> lockedGroups) {
        if (channel == null) return false;
        if (lockedChannelKeys != null
                && lockedChannelKeys.contains(channel.key())) {
            return true;
        }
        return channel.group != null && lockedGroups != null
                && lockedGroups.contains(channel.group.trim());
    }

    // ------------------------------------------------ Watchlist / rappels

    /** Rappel dû : programme futur commençant dans la fenêtre. */
    public static boolean reminderDue(long startMs, long nowMs,
                                      long leadMs) {
        return startMs > nowMs && startMs - nowMs <= Math.max(0, leadMs);
    }

    /** Entrée watchlist sérialisée (sans URL ni identifiant). */
    public static String watchlistEntry(String channelKey,
                                        String channelName,
                                        String title, long startMs) {
        return safeField(channelKey) + "\t" + safeField(channelName)
                + "\t" + safeField(title) + "\t" + startMs;
    }

    public static String[] parseWatchlistEntry(String line) {
        if (line == null) return null;
        String[] parts = line.split("\t", -1);
        return parts.length == 4 ? parts : null;
    }

    private static String safeField(String value) {
        return value == null ? ""
                : value.replace('\t', ' ').replace('\n', ' ').trim();
    }

    // ------------------------------------------------ Thèmes d'accent

    public static final String[] THEME_NAMES = {
            "Or cinéma (défaut)", "Ambre", "Rouge cinéma",
            "Bleu nuit", "Vert émeraude", "Violet"};
    private static final int[] THEME_ACCENTS = {
            0xFFE9B949, 0xFFF59E0B, 0xFFE05252,
            0xFF5EA8E8, 0xFF3ECF8E, 0xFFB388FF};
    private static final int[] THEME_AMBERS = {
            0xFFF6D27A, 0xFFFBBF24, 0xFFF1948A,
            0xFFA8D4F5, 0xFF9BE8C3, 0xFFD6BFFF};

    public static int clampTheme(int index) {
        return index < 0 || index >= THEME_NAMES.length ? 0 : index;
    }

    public static int themeAccent(int index) {
        return THEME_ACCENTS[clampTheme(index)];
    }

    public static int themeAmber(int index) {
        return THEME_AMBERS[clampTheme(index)];
    }

    // ------------------------------------------------ Sauvegarde chiffrée

    /**
     * Sauvegarde chiffrée par mot de passe utilisateur :
     * PBKDF2-HMAC-SHA256 (120 000 itérations) + AES-256-GCM.
     * Format texte transportable USB/fichier :
     * DBB1:salt:iv:cipher (base64 maison, compatible API 24).
     * Le contenu (sources/favoris/récents/réglages) n'apparaît
     * jamais en clair dans le fichier.
     */
    private static final int BACKUP_ITERATIONS = 120_000;

    public static String encryptBackup(String plain, String password)
            throws Exception {
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException(
                    "Mot de passe de sauvegarde trop court (6 min).");
        }
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, backupKey(password, salt),
                new GCMParameterSpec(128, iv));
        byte[] encrypted = cipher.doFinal(
                (plain == null ? "" : plain)
                        .getBytes(StandardCharsets.UTF_8));
        return "DBB1:" + base64(salt) + ":" + base64(iv) + ":"
                + base64(encrypted);
    }

    public static String decryptBackup(String encoded, String password)
            throws Exception {
        if (encoded == null) throw new IllegalArgumentException("Vide");
        String[] parts = encoded.trim().split(":", -1);
        if (parts.length != 4 || !"DBB1".equals(parts[0])) {
            throw new IllegalArgumentException(
                    "Fichier de sauvegarde Donbonbon introuvable.");
        }
        byte[] salt = unbase64(parts[1]);
        byte[] iv = unbase64(parts[2]);
        byte[] encrypted = unbase64(parts[3]);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, backupKey(password, salt),
                new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(encrypted),
                StandardCharsets.UTF_8);
    }

    private static SecretKeySpec backupKey(String password, byte[] salt)
            throws Exception {
        PBEKeySpec spec = new PBEKeySpec(
                password.toCharArray(), salt, BACKUP_ITERATIONS, 256);
        byte[] key = SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        return new SecretKeySpec(key, "AES");
    }

    // Base64 standard sans dépendance Android (API 24) ni java.util (26+).
    private static final char[] B64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
                    .toCharArray();

    static String base64(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xFF;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xFF : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xFF : 0;
            out.append(B64[b0 >> 2]);
            out.append(B64[((b0 & 3) << 4) | (b1 >> 4)]);
            out.append(i + 1 < data.length
                    ? B64[((b1 & 15) << 2) | (b2 >> 6)] : '=');
            out.append(i + 2 < data.length ? B64[b2 & 63] : '=');
        }
        return out.toString();
    }

    static byte[] unbase64(String text) {
        String clean = text == null ? "" : text.replaceAll("\\s", "");
        java.io.ByteArrayOutputStream out =
                new java.io.ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == '=') break;
            int value = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                    .indexOf(c);
            if (value < 0) value = "abcdefghijklmnopqrstuvwxyz".indexOf(c);
            if (value >= 0 && c >= 'a' && c <= 'z') value += 26;
            if (value < 0 && c >= '0' && c <= '9') value = 52 + c - '0';
            if (c == '+') value = 62;
            if (c == '/') value = 63;
            if (value < 0) {
                throw new IllegalArgumentException("Base64 invalide");
            }
            buffer = (buffer << 6) | value;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buffer >> bits) & 0xFF);
            }
        }
        return out.toByteArray();
    }

    private static String sha256Hex(String value) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(
                    value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(String.format(Locale.ROOT, "%02x", b));
        }
        return out.toString();
    }
}
