package be.donbonbon.tv;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;

/**
 * Parseur de playlist M3U/M3U8 étendu (#EXTINF), en flux ligne par ligne.
 *
 * <p>Correctif 1.0.1 : la playlist n'est plus jamais chargée entièrement
 * en mémoire (ni chaîne complète, ni tableau de toutes les lignes).
 * Bornes explicites : nombre de chaînes conservées, longueur d'une ligne
 * (le surplus est jeté au fil de l'eau), longueur des champs. Au-delà du
 * plafond de chaînes, le parsing s'arrête proprement avec
 * {@link Result#truncated} à vrai au lieu de planter.
 *
 * <p>Classe pure, testable hors Android.
 */
public final class M3uParser {

    /** Plafond de chaînes conservées (les grosses playlists réelles
     *  dépassent rarement quelques dizaines de milliers d'entrées). */
    public static final int MAX_CHANNELS = 50_000;
    /** Longueur maximale d'une ligne lue ; au-delà, jetée caractère par caractère. */
    public static final int MAX_LINE_CHARS = 8192;
    private static final int MAX_NAME_CHARS = 300;
    private static final int MAX_URL_CHARS = 4096;
    private static final int MAX_LOGO_CHARS = 2048;
    private static final int MAX_GROUP_CHARS = 200;
    private static final int MAX_TVG_ID_CHARS = 200;

    // Attributs M3U : espaces autour du « = » et guillemets
    // simples acceptés (variantes réelles de playlists) ;
    // groupe 2 = valeur double guillemet, groupe 3 = simple.
    private static final Pattern ATTR = Pattern.compile(
            "([A-Za-z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");

    private M3uParser() {}

    public static class Result {
        public final List<Channel> channels = new ArrayList<>();
        /** Vrai si le plafond de chaînes a été atteint (reste ignoré). */
        public boolean truncated = false;
        /** Lignes lues pendant le parsing (diagnostic/tests). */
        public long linesRead = 0;
        /** Guide XMLTV déclaré dans l'en-tête (#EXTM3U x-tvg-url), ou "". */
        public String epgUrl = "";
    }

    /** Parse un flux réseau/fichier sans le charger entièrement en mémoire. */
    public static Result parse(InputStream in) throws IOException {
        return parse(in, null);
    }

    /** Comme {@link #parse(InputStream)}, avec progression réelle :
     *  {@code onItems} reçoit le nombre d'entrées déjà lues, tous
     *  les 250 ajouts et à la fin (écran de chargement, 1.6.9). */
    public static Result parse(InputStream in, IntConsumer onItems)
            throws IOException {
        Reader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8), 32768);
        return parse(reader, onItems);
    }

    /** Parse ligne par ligne depuis un Reader, avec bornes. */
    public static Result parse(Reader reader) throws IOException {
        return parse(reader, null);
    }

    /** Comme {@link #parse(Reader)}, avec progression en entrées. */
    public static Result parse(Reader reader, IntConsumer onItems)
            throws IOException {
        Result result = new Result();
        BoundedLineReader lines = new BoundedLineReader(reader);
        String pendingName = null;
        String pendingLogo = "";
        String pendingGroup = "";
        String pendingCast = "";
        String pendingDirector = "";
        String pendingGenre = "";
        String pendingTvgId = "";
        String pendingCatchupType = "";
        String pendingCatchupSource = "";
        int pendingCatchupDays = 0;
        String extGrp = "";

        String raw;
        while ((raw = lines.readLine()) != null) {
            result.linesRead++;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTM3U")) {
                // En-tête : guide EPG éventuel (x-tvg-url / url-tvg).
                // En cas de liste d'URL séparées par des virgules, on ne
                // retient que la première, bornée : un guide démesuré ou
                // illisible reste non fatal côté appelant.
                Matcher m = ATTR.matcher(line);
                while (m.find()) {
                    String k = m.group(1).toLowerCase(Locale.ROOT);
                    if ((k.equals("x-tvg-url") || k.equals("url-tvg")
                            || k.equals("tvg-url")) && result.epgUrl.isEmpty()) {
                        String v = attrValue(m).trim();
                        int comma = v.indexOf(',');
                        if (comma >= 0) v = v.substring(0, comma).trim();
                        result.epgUrl = cap(v, MAX_URL_CHARS);
                    }
                }
            } else if (line.startsWith("#EXTINF")) {
                pendingLogo = "";
                pendingGroup = "";
                pendingCast = "";
                pendingDirector = "";
                pendingGenre = "";
                pendingTvgId = "";
                pendingCatchupType = "";
                pendingCatchupSource = "";
                pendingCatchupDays = 0;
                String tvgName = null;
                Matcher m = ATTR.matcher(line);
                while (m.find()) {
                    String k = m.group(1).toLowerCase(Locale.ROOT);
                    String v = attrValue(m);
                    if (k.equals("tvg-logo") || k.equals("logo")) {
                        pendingLogo = cap(v, MAX_LOGO_CHARS);
                    } else if (k.equals("group-title")) {
                        pendingGroup = cap(v, MAX_GROUP_CHARS);
                    } else if (k.equals("tvg-id")) {
                        // Espaces parasites fréquents : le guide
                        // XMLTV compare après trim des deux côtés.
                        pendingTvgId = cap(v.trim(),
                                MAX_TVG_ID_CHARS);
                    } else if (k.equals("tvg-name")) {
                        tvgName = cap(v, MAX_NAME_CHARS);
                    } else if (k.equals("catchup")) {
                        pendingCatchupType = cap(v, 32);
                    } else if (k.equals("catchup-source")) {
                        pendingCatchupSource = cap(v, MAX_URL_CHARS);
                    } else if (k.equals("catchup-days") || k.equals("tvg-rec")) {
                        pendingCatchupDays = parseDays(v);
                    } else if (k.equals("cast") || k.equals("actors")
                            || k.equals("tvg-cast")) {
                        // Fiche film/série : attributs présents
                        // dans certaines playlists, jamais inventés.
                        pendingCast = cap(v, 1000);
                    } else if (k.equals("director")
                            || k.equals("tvg-director")) {
                        pendingDirector = cap(v, 300);
                    } else if (k.equals("genre")
                            || k.equals("tvg-genre")) {
                        pendingGenre = cap(v, 300);
                    }
                }
                int comma = lastCommaOutsideQuotes(line);
                String name = comma >= 0 ? line.substring(comma + 1).trim() : "";
                pendingName = cap(name.isEmpty() && tvgName != null ? tvgName : name,
                        MAX_NAME_CHARS);
                if (pendingGroup.isEmpty() && !extGrp.isEmpty()) {
                    pendingGroup = extGrp;
                }
            } else if (line.startsWith("#EXTGRP:")) {
                extGrp = cap(line.substring("#EXTGRP:".length()).trim(),
                        MAX_GROUP_CHARS);
            } else if (line.startsWith("#")) {
                // autres directives ignorées
            } else {
                // URL de flux
                if (result.channels.size() >= MAX_CHANNELS) {
                    result.truncated = true;
                    break;
                }
                String url = cap(line, MAX_URL_CHARS);
                String name = (pendingName == null || pendingName.isEmpty())
                        ? cap(url, MAX_NAME_CHARS) : pendingName;
                Channel channel = new Channel(name, url,
                        pendingLogo, pendingGroup, pendingTvgId);
                channel.cast = pendingCast;
                channel.director = pendingDirector;
                channel.genre = pendingGenre;
                channel.catchupType = pendingCatchupType;
                channel.catchupSource = pendingCatchupSource;
                channel.catchupDays = pendingCatchupDays;
                channel.catalogIndex = result.channels.size();
                channel.releaseYear = CatalogFilter.extractYear(name);
                // Classification films/séries quand la playlist distingue :
                // groupe explicite, nom d'épisode S01E02, ou fichier vidéo.
                if (Catchup.looksLikeEpisode(name)
                        || Catchup.looksLikeSeriesGroup(pendingGroup)) {
                    channel.series = true;
                } else if (Catchup.looksLikeVodGroup(pendingGroup)
                        || Catchup.looksLikeVideoFile(url)) {
                    channel.vod = true;
                }
                result.channels.add(channel);
                if (onItems != null
                        && result.channels.size() % 250 == 0) {
                    onItems.accept(result.channels.size());
                }
                pendingName = null;
                pendingLogo = "";
                pendingGroup = "";
                pendingCast = "";
                pendingDirector = "";
                pendingGenre = "";
                pendingCast = "";
                pendingDirector = "";
                pendingGenre = "";
                pendingTvgId = "";
                pendingCatchupType = "";
                pendingCatchupSource = "";
                pendingCatchupDays = 0;
            }
        }
        if (onItems != null) onItems.accept(result.channels.size());
        return result;
    }

    /**
     * Compatibilité : contenu déjà en mémoire (collé par l'utilisateur,
     * borné à la saisie). Le parsing reste ligne par ligne et plafonné.
     */
    public static List<Channel> parse(String content) {
        if (content == null || content.isEmpty()) return new ArrayList<>();
        try {
            return parse(new StringReader(content)).channels;
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    private static int parseDays(String v) {
        try {
            int days = Integer.parseInt(v.trim());
            return Math.max(0, Math.min(days, 365));
        } catch (Exception e) {
            return 0;
        }
    }

    /** Valeur d'attribut, guillemets doubles ou simples. */
    private static String attrValue(Matcher m) {
        String v = m.group(2);
        if (v == null) v = m.group(3);
        return v == null ? "" : v;
    }

    private static String cap(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static int lastCommaOutsideQuotes(String s) {
        boolean inQuotes = false;
        int last = -1;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') inQuotes = !inQuotes;
            else if (ch == ',' && !inQuotes) last = i;
        }
        return last;
    }

    /**
     * Lecteur de lignes borné : une ligne monstrueuse (fichier corrompu,
     * réponse HTML d'erreur…) ne peut pas allouer sans limite, le surplus
     * est consommé et jeté jusqu'au saut de ligne suivant.
     */
    private static class BoundedLineReader {
        private final Reader reader;
        private int pushed = -2;

        BoundedLineReader(Reader reader) {
            this.reader = reader;
        }

        private int read() throws IOException {
            if (pushed != -2) {
                int c = pushed;
                pushed = -2;
                return c;
            }
            return reader.read();
        }

        String readLine() throws IOException {
            StringBuilder sb = new StringBuilder(256);
            boolean any = false;
            int c;
            while ((c = read()) != -1) {
                any = true;
                if (c == '\n') break;
                if (c == '\r') {
                    int next = read();
                    if (next != '\n' && next != -1) pushed = next;
                    break;
                }
                if (sb.length() < MAX_LINE_CHARS) sb.append((char) c);
            }
            if (!any && sb.length() == 0) return null;
            return sb.toString();
        }
    }
}
