package be.donbonbon.tv;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Guide des programmes XMLTV : programme en cours et suivant par tvg-id.
 *
 * <p>Correctif 1.0.1 (crash mémoire de la 1.0.0) : le XMLTV est parsé
 * <b>en flux</b>, caractère par caractère, sans jamais charger le document
 * entier en mémoire. Seuls le programme en cours et le suivant sont
 * conservés, uniquement pour les tvg-id des chaînes chargées quand ils
 * sont connus. Bornes explicites partout : nombre de programmes balayés,
 * nombre de chaînes conservées, longueur des titres et des balises.
 * Un EPG énorme, tronqué ou illisible ne peut plus fermer l'app :
 * l'appelant traite tout échec comme non fatal.
 *
 * <p>Classe pure (aucune dépendance Android), testable hors Android.
 */
public final class Epg {

    /** Plafonds de sécurité, très au-delà des guides réels utiles ici. */
    public static final int MAX_PROGRAMMES_SCANNED = 2_000_000;
    public static final int MAX_CHANNELS_KEPT = 20_000;
    public static final int MAX_TITLE_CHARS = 300;
    private static final int MAX_TAG_CHARS = 8192;
    /** Fenêtre du « suivant » : on ignore les programmes trop lointains. */
    private static final long NEXT_WINDOW_MS = 48L * 60 * 60 * 1000;
    /** Fenêtre replay conservée : programmes passés des 7 derniers jours. */
    private static final long PAST_WINDOW_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int MAX_PAST_PER_CHANNEL = 400;
    private static final int MAX_PAST_TOTAL = 80_000;
    // Guide 1.6.41 : programmes futurs bornés (48 h déjà
    // filtrées par isRelevant), pour grille/guide 1 chaîne/
    // rappels/recherche programmes. Plafonds durs mémoire
    // boîtier 2 Go : 48/chaîne, 40 000 au total.
    private static final int MAX_FUTURE_PER_CHANNEL = 48;
    private static final int MAX_FUTURE_TOTAL = 40_000;

    public static class Programme {
        public long start;
        public long stop;
        public String title = "";
        /** tvg-id (minuscules), guide/recherche 1.6.41. */
        public String channelId = "";
    }

    /** Au plus deux programmes par chaîne : en cours + suivant. */
    private static class NowNext {
        Programme current;
        Programme next;
        final List<Programme> past = new ArrayList<>();
        final List<Programme> future = new ArrayList<>();
        boolean coverageCounted;
    }

    /** Instantanés partiels pendant le parsing (affichage
     *  progressif, 1.6.25) : copie sûre à lire sur l'UI
     *  pendant que le parsing continue en arrière-plan. */
    public interface ProgressListener {
        void onProgress(Epg snapshot);
    }

    private int pastTotal = 0;
    private int futureTotal = 0;
    private int coveredChannels = 0;

    private final Map<String, NowNext> byChannel = new HashMap<>();

    /** Programmes balayés pendant le parsing (diagnostic/tests). */
    public int scanned = 0;
    /** Vrai si une borne a été atteinte et le balayage arrêté proprement. */
    public boolean truncated = false;
    /** Arrêté par annulation (changement de source) : à jeter. */
    public boolean cancelled = false;
    /** Toutes les chaînes voulues ont en-cours + suivant :
     *  arrêt anticipé, guide utilisable tel quel. */
    public boolean completeCoverage = false;

    private Epg() {}

    /**
     * Parse un flux XMLTV en streaming.
     *
     * @param in        flux (déjà décompressé si gzip, voir {@link Net#open})
     * @param wantedIds tvg-id des chaînes chargées (insensible à la casse) ;
     *                  si vide/null, toutes les chaînes sont acceptées mais
     *                  bornées par {@link #MAX_CHANNELS_KEPT}
     * @param nowMs     instant de référence pour en cours / suivant
     */
    public static Epg parse(InputStream in, Set<String> wantedIds, long nowMs)
            throws IOException {
        Reader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8), 32768);
        return parse(reader, wantedIds, nowMs);
    }

    /** Variante Reader, utilisée par les tests avec de gros flux synthétiques. */
    public static Epg parse(Reader reader, Set<String> wantedIds, long nowMs)
            throws IOException {
        return parse(reader, wantedIds, nowMs, 0, null, true, null);
    }

    /**
     * Parsing borné et progressif (1.6.25) : date limite
     * totale, annulation (changement de source), instantanés
     * partiels toutes ~2 s, arrêt dès que chaque chaîne
     * voulue a son en-cours + suivant (sauf si
     * {@code needPast} : replay, on continue pour les
     * programmes passés). Dépassement de délai = guide
     * partiel utilisable ({@code truncated}), pas un échec.
     * À appeler hors fil principal, sur un fil dédié basse
     * priorité : ne bloque ni chaînes ni recherche.
     */
    public static Epg parse(Reader reader, Set<String> wantedIds,
                            long nowMs, long deadlineMs,
                            java.util.function.BooleanSupplier cancelled,
                            boolean needPast,
                            ProgressListener progress)
            throws IOException {
        Epg epg = new Epg();
        Set<String> wanted = null;
        if (wantedIds != null && !wantedIds.isEmpty()) {
            wanted = new HashSet<>();
            for (String id : wantedIds) {
                if (id != null && !id.trim().isEmpty()) {
                    wanted.add(id.trim().toLowerCase(Locale.ROOT));
                }
            }
            if (wanted.isEmpty()) wanted = null;
        }

        long lastProgressMs = System.currentTimeMillis();
        int lastProgressChannels = 0;
        long charsSeen = 0;
        CharSource src = new CharSource(reader);
        String channel = null;      // tvg-id (minuscules) du programme courant
        long start = 0;
        long stop = 0;
        boolean keep = false;       // programme utile (chaîne voulue + fenêtre)
        boolean inTitle = false;
        StringBuilder title = new StringBuilder();

        int c;
        while ((c = src.read()) != -1) {
            if ((++charsSeen & 0xFFFF) == 0) {
                if (cancelled != null && cancelled.getAsBoolean()) {
                    epg.cancelled = true;
                    break;
                }
                if (deadlineMs > 0
                        && System.currentTimeMillis() > deadlineMs) {
                    epg.truncated = true;
                    break;
                }
            }
            if (c != '<') {
                if (inTitle && keep && title.length() < MAX_TITLE_CHARS) {
                    if (c == '&') {
                        appendEntity(src, title);
                    } else {
                        title.append((char) c);
                    }
                }
                continue;
            }
            // Début de balise : lire jusqu'à '>' avec borne dure.
            String tag = readTag(src);
            if (tag == null) break; // fin de flux au milieu d'une balise
            if (tag.startsWith("!--")) {
                skipUntil(src, "-->");
                continue;
            }
            if (tag.startsWith("![CDATA[")) {
                // Le contenu CDATA a déjà été lu comme « balise » jusqu'au
                // premier '>' ; on récupère ce qui précède "]]>" si présent,
                // sinon on continue jusqu'à "]]>".
                String content = tag.substring("![CDATA[".length());
                int end;
                if (content.endsWith("]]")) {
                    // Cas normal : readTag a consommé le '>' final de "]]>".
                    end = content.length() - 2;
                } else if (content.contains("]]")) {
                    end = content.indexOf("]]");
                } else {
                    // '>' dans le contenu CDATA : continuer jusqu'à "]]>".
                    content = content + ">" + readUntil(src, "]]>");
                    end = content.length();
                }
                if (inTitle && keep) {
                    appendCapped(title, content.substring(0, end));
                }
                continue;
            }
            if (tag.startsWith("!") || tag.startsWith("?")) {
                continue; // DOCTYPE, déclaration XML, instructions
            }
            boolean closing = tag.startsWith("/");
            String body = closing ? tag.substring(1).trim() : tag.trim();
            boolean selfClosing = body.endsWith("/");
            if (selfClosing) body = body.substring(0, body.length() - 1).trim();
            String name = tagName(body);

            if (!closing && "programme".equals(name)) {
                epg.scanned++;
                if (epg.scanned > MAX_PROGRAMMES_SCANNED) {
                    epg.truncated = true;
                    break;
                }
                String channelAttr = attribute(body, "channel");
                channel = channelAttr == null ? null
                        : channelAttr.trim().toLowerCase(Locale.ROOT);
                title.setLength(0);
                inTitle = false;
                // Dates parsées seulement pour les chaînes
                // voulues (avant : 2 dates par programme du
                // guide entier, même hors catalogue).
                if (channel != null
                        && (wanted == null || wanted.contains(channel))) {
                    start = parseDate(attribute(body, "start"));
                    stop = parseDate(attribute(body, "stop"));
                    keep = isRelevant(start, stop, nowMs);
                } else {
                    start = 0;
                    stop = 0;
                    keep = false;
                }
                if ((epg.scanned & 4095) == 0) {
                    if (cancelled != null && cancelled.getAsBoolean()) {
                        epg.cancelled = true;
                        break;
                    }
                    long now = System.currentTimeMillis();
                    if (deadlineMs > 0 && now > deadlineMs) {
                        epg.truncated = true;
                        break;
                    }
                    if (progress != null
                            && epg.channelCount() != lastProgressChannels
                            && now - lastProgressMs >= 2000) {
                        lastProgressMs = now;
                        lastProgressChannels = epg.channelCount();
                        progress.onProgress(epg.snapshot());
                    }
                }
                if (selfClosing) {
                    if (keep) epg.offer(channel, start, stop, "", nowMs);
                    channel = null;
                    keep = false;
                }
            } else if (!closing && "title".equals(name) && channel != null) {
                inTitle = true;
                if (selfClosing) inTitle = false;
            } else if (closing && "title".equals(name)) {
                inTitle = false;
            } else if (closing && "programme".equals(name)) {
                if (keep && channel != null) {
                    epg.offer(channel, start, stop,
                            title.toString().trim(), nowMs);
                    if (!needPast && wanted != null
                            && epg.coveredChannels >= wanted.size()) {
                        epg.completeCoverage = true;
                        break;
                    }
                }
                channel = null;
                keep = false;
                inTitle = false;
            }
        }
        return epg;
    }

    /** Compatibilité/tests : petit XML en mémoire, borné comme le flux. */
    public static Epg parse(String xml) {
        if (xml == null || xml.isEmpty()) return new Epg();
        try {
            return parse(new StringReader(xml), null, System.currentTimeMillis());
        } catch (IOException e) {
            return new Epg();
        }
    }

    private static boolean isRelevant(long start, long stop, long nowMs) {
        if (start == 0) return false;
        if (start <= nowMs) {
            // En cours, ou passé récent pour le replay (7 jours bornés).
            return start >= nowMs - PAST_WINDOW_MS;
        }
        return start <= nowMs + NEXT_WINDOW_MS;
    }

    /** Ne conserve que le meilleur « en cours » et le « suivant » le plus proche. */
    private void offer(String channel, long start, long stop, String title, long nowMs) {
        NowNext nn = byChannel.get(channel);
        if (nn == null) {
            if (byChannel.size() >= MAX_CHANNELS_KEPT) {
                truncated = true;
                return;
            }
            nn = new NowNext();
            byChannel.put(channel, nn);
        }
        Programme p = new Programme();
        p.channelId = channel == null ? "" : channel;
        p.start = start;
        p.stop = stop;
        p.title = title.length() > MAX_TITLE_CHARS
                ? title.substring(0, MAX_TITLE_CHARS) : title;
        if (start <= nowMs && (stop == 0 || nowMs < stop)) {
            if (nn.current == null || start >= nn.current.start) nn.current = p;
        } else if (start > nowMs) {
            if (nn.next == null || start < nn.next.start) nn.next = p;
        }
        if (!nn.coverageCounted && nn.current != null
                && nn.next != null) {
            nn.coverageCounted = true;
            coveredChannels++;
        }
        if (start > nowMs && !p.title.isEmpty()
                && nn.future.size() < MAX_FUTURE_PER_CHANNEL
                && futureTotal < MAX_FUTURE_TOTAL) {
            nn.future.add(p);
            futureTotal++;
        }
        if (stop != 0 && stop <= nowMs && start >= nowMs - PAST_WINDOW_MS
                && !p.title.isEmpty()) {
            if (pastTotal >= MAX_PAST_TOTAL) {
                truncated = true;
            } else {
                nn.past.add(p);
                pastTotal++;
                if (nn.past.size() > MAX_PAST_PER_CHANNEL) {
                    nn.past.remove(0);
                    pastTotal--;
                }
            }
        }
    }

    /** Copie instantanée sûre entre fils (programmes
     *  immuables partagés, listes copiées). */
    public Epg snapshot() {
        Epg copy = new Epg();
        copy.scanned = scanned;
        copy.truncated = truncated;
        copy.cancelled = cancelled;
        copy.completeCoverage = completeCoverage;
        copy.pastTotal = pastTotal;
        copy.futureTotal = futureTotal;
        copy.coveredChannels = coveredChannels;
        for (Map.Entry<String, NowNext> e : byChannel.entrySet()) {
            NowNext nn = new NowNext();
            nn.current = e.getValue().current;
            nn.next = e.getValue().next;
            nn.past.addAll(e.getValue().past);
            nn.future.addAll(e.getValue().future);
            nn.coverageCounted = e.getValue().coverageCounted;
            copy.byChannel.put(e.getKey(), nn);
        }
        return copy;
    }

    /** "En cours : …  •  Ensuite : …" ou chaîne vide. */
    public String nowNext(String tvgId) {
        if (tvgId == null || tvgId.trim().isEmpty()) return "";
        NowNext nn = byChannel.get(tvgId.trim().toLowerCase(Locale.ROOT));
        if (nn == null) return "";
        long now = System.currentTimeMillis();
        Programme current = nn.current;
        Programme next = nn.next;
        // Le temps a pu passer depuis le chargement : reclasser prudemment.
        if (current != null && current.stop != 0 && now >= current.stop) {
            current = null;
        }
        if (next != null && next.start <= now) {
            if (current == null && (next.stop == 0 || now < next.stop)) {
                current = next;
            }
            next = null;
        }
        StringBuilder sb = new StringBuilder();
        if (current != null && !current.title.isEmpty()) {
            sb.append("En cours : ").append(current.title);
        }
        if (next != null && !next.title.isEmpty()) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Ensuite : ").append(next.title);
        }
        return sb.toString();
    }

    /**
     * Programmes passés récents d'une chaîne (replay), du plus récent au
     * plus ancien, bornés à la fenêtre d'archive de la chaîne.
     */
    public List<Programme> pastProgrammes(String tvgId, int archiveDays) {
        List<Programme> out = new ArrayList<>();
        if (tvgId == null || tvgId.trim().isEmpty() || archiveDays <= 0) return out;
        NowNext nn = byChannel.get(tvgId.trim().toLowerCase(Locale.ROOT));
        if (nn == null) return out;
        long earliest = System.currentTimeMillis()
                - Math.min(archiveDays, 7) * 24L * 60 * 60 * 1000;
        for (Programme p : nn.past) {
            if (p.start >= earliest) out.add(p);
        }
        Collections.sort(out, Comparator.comparingLong((Programme p) -> p.start)
                .reversed());
        return out;
    }

    /** Guide construit depuis des programmes déjà parsés
     *  (EPG portail Stalker get_epg_info, 1.6.29) : en cours
     *  + suivant par chaîne, mêmes règles d'affichage. */
    public static Epg fromProgrammes(
            Map<String, List<Programme>> programmes,
            long nowMs) {
        Epg epg = new Epg();
        if (programmes == null) return epg;
        for (Map.Entry<String, List<Programme>> entry
                : programmes.entrySet()) {
            if (epg.byChannel.size() >= MAX_CHANNELS_KEPT) break;
            NowNext nn = new NowNext();
            for (Programme p : entry.getValue()) {
                epg.scanned++;
                if (p.channelId == null || p.channelId.isEmpty()) {
                    p.channelId = entry.getKey().trim()
                            .toLowerCase(Locale.ROOT);
                }
                if (p.start > nowMs && p.title != null
                        && !p.title.isEmpty()
                        && nn.future.size() < MAX_FUTURE_PER_CHANNEL
                        && epg.futureTotal < MAX_FUTURE_TOTAL) {
                    nn.future.add(p);
                    epg.futureTotal++;
                }
                if (p.stop != 0 && p.stop <= nowMs
                        && p.start >= nowMs - PAST_WINDOW_MS
                        && p.title != null && !p.title.isEmpty()
                        && nn.past.size() < MAX_PAST_PER_CHANNEL
                        && epg.pastTotal < MAX_PAST_TOTAL) {
                    nn.past.add(p);
                    epg.pastTotal++;
                }
                if (p.start <= nowMs
                        && (p.stop == 0 || nowMs < p.stop)) {
                    if (nn.current == null
                            || p.start > nn.current.start) {
                        nn.current = p;
                    }
                } else if (p.start > nowMs
                        && p.start - nowMs <= NEXT_WINDOW_MS) {
                    if (nn.next == null || p.start < nn.next.start) {
                        nn.next = p;
                    }
                }
            }
            if (nn.current != null || nn.next != null
                    || !nn.future.isEmpty() || !nn.past.isEmpty()) {
                epg.byChannel.put(entry.getKey().trim()
                        .toLowerCase(Locale.ROOT), nn);
            }
        }
        return epg;
    }

    /**
     * Tous les programmes conservés d'une chaîne (passés
     * bornés + en cours + futurs bornés), triés par début,
     * dédoublonnés par début+titre. Guide 1.6.41 : lecture
     * seule, aucune requête, fenêtre d'affichage bornée
     * côté UI.
     */
    public List<Programme> programmes(String tvgId) {
        List<Programme> out = new ArrayList<>();
        if (tvgId == null || tvgId.trim().isEmpty()) return out;
        NowNext nn = byChannel.get(
                tvgId.trim().toLowerCase(Locale.ROOT));
        if (nn == null) return out;
        java.util.Set<String> seen = new HashSet<>();
        List<Programme> all = new ArrayList<>(nn.past);
        if (nn.current != null) all.add(nn.current);
        if (nn.next != null) all.add(nn.next);
        all.addAll(nn.future);
        for (Programme p : all) {
            if (p == null || p.title == null || p.title.isEmpty()) {
                continue;
            }
            if (seen.add(p.start + "|" + p.title)) out.add(p);
        }
        Collections.sort(out,
                Comparator.comparingLong((Programme p) -> p.start));
        return out;
    }

    /** Programme en cours conservé, ou null (redémarrage). */
    public Programme currentProgramme(String tvgId) {
        if (tvgId == null || tvgId.trim().isEmpty()) return null;
        NowNext nn = byChannel.get(
                tvgId.trim().toLowerCase(Locale.ROOT));
        return nn == null ? null : nn.current;
    }

    public boolean isEmpty() {
        return byChannel.isEmpty();
    }

    /** Nombre de chaînes pour lesquelles un programme est conservé. */
    public int channelCount() {
        return byChannel.size();
    }

    // ------------------------------------------------------------ XML flux

    /**
     * Lecture tamponnée par blocs de 32 K caractères
     * (1.6.25 : avant, Reader.read() caractère par
     * caractère sur des centaines de Mio de XMLTV).
     */
    private static class CharSource {
        private final Reader reader;
        private final char[] buffer = new char[32768];
        private int pos = 0;
        private int length = 0;
        private int pushed = -2; // -2 = rien, sinon caractère repoussé

        CharSource(Reader reader) {
            this.reader = reader;
        }

        int read() throws IOException {
            if (pushed != -2) {
                int c = pushed;
                pushed = -2;
                return c;
            }
            if (pos >= length) {
                length = reader.read(buffer);
                pos = 0;
                if (length == -1) return -1;
            }
            return buffer[pos++];
        }

        void unread(int c) {
            pushed = c;
        }
    }

    /**
     * Lit le contenu d'une balise après '<', jusqu'à '>' hors guillemets.
     * Borné à {@link #MAX_TAG_CHARS} : au-delà, le surplus est jeté au fil
     * de l'eau (jamais accumulé), la balise tronquée est simplement ignorée
     * par l'appelant si elle ne correspond à rien d'utile.
     *
     * @return contenu de la balise, ou null si fin de flux avant '>'
     */
    private static String readTag(CharSource src) throws IOException {
        StringBuilder sb = new StringBuilder(128);
        char quote = 0;
        int c;
        while ((c = src.read()) != -1) {
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') {
                quote = (char) c;
            } else if (c == '>') {
                return sb.toString();
            }
            if (sb.length() < MAX_TAG_CHARS) sb.append((char) c);
        }
        return null;
    }

    private static void skipUntil(CharSource src, String marker) throws IOException {
        readUntil(src, marker);
    }

    /** Lit et jette (ou rend, borné) jusqu'au marqueur inclus. */
    private static String readUntil(CharSource src, String marker) throws IOException {
        StringBuilder sb = new StringBuilder();
        int matched = 0;
        int c;
        while ((c = src.read()) != -1) {
            if (sb.length() < MAX_TITLE_CHARS) sb.append((char) c);
            if (c == marker.charAt(matched)) {
                matched++;
                if (matched == marker.length()) {
                    sb.setLength(Math.max(0, sb.length() - marker.length()));
                    return sb.toString();
                }
            } else {
                matched = c == marker.charAt(0) ? 1 : 0;
            }
        }
        return sb.toString();
    }

    private static void appendCapped(StringBuilder sb, String text) {
        int room = MAX_TITLE_CHARS - sb.length();
        if (room <= 0) return;
        sb.append(text, 0, Math.min(room, text.length()));
    }

    /** Entité XML après '&' : &amp; &lt; &gt; &quot; &apos; &#123; &#x7b; */
    private static void appendEntity(CharSource src, StringBuilder out)
            throws IOException {
        StringBuilder ent = new StringBuilder(10);
        int c;
        while ((c = src.read()) != -1) {
            if (c == ';') break;
            if (c == '<' || c == '&' || Character.isWhitespace(c)
                    || ent.length() > 12) {
                // Pas une entité : on rend les caractères tels quels.
                out.append('&').append(ent);
                src.unread(c);
                return;
            }
            ent.append((char) c);
        }
        String e = ent.toString();
        switch (e) {
            case "amp": out.append('&'); return;
            case "lt": out.append('<'); return;
            case "gt": out.append('>'); return;
            case "quot": out.append('"'); return;
            case "apos": out.append('\''); return;
            default:
                try {
                    int code;
                    if (e.startsWith("#x") || e.startsWith("#X")) {
                        code = Integer.parseInt(e.substring(2), 16);
                    } else if (e.startsWith("#")) {
                        code = Integer.parseInt(e.substring(1), 10);
                    } else {
                        out.append('&').append(e).append(';');
                        return;
                    }
                    if (code > 0 && code < 0x110000) {
                        out.append(Character.toChars(code));
                    }
                } catch (Exception ignored) {
                    out.append('&').append(e).append(';');
                }
        }
    }

    private static String tagName(String body) {
        int i = 0;
        while (i < body.length()) {
            char ch = body.charAt(i);
            if (Character.isWhitespace(ch) || ch == '/') break;
            i++;
        }
        return body.substring(0, i).toLowerCase(Locale.ROOT);
    }

    /** Valeur d'un attribut dans une balise bornée, entités décodées. */
    private static String attribute(String body, String name) {
        int i = 0;
        int n = body.length();
        while (i < n) {
            // Sauter espaces et nom de balise/valeurs.
            while (i < n && Character.isWhitespace(body.charAt(i))) i++;
            int nameStart = i;
            while (i < n && !Character.isWhitespace(body.charAt(i))
                    && body.charAt(i) != '=') i++;
            String attr = body.substring(nameStart, i);
            while (i < n && Character.isWhitespace(body.charAt(i))) i++;
            String value = null;
            if (i < n && body.charAt(i) == '=') {
                i++;
                while (i < n && Character.isWhitespace(body.charAt(i))) i++;
                if (i < n && (body.charAt(i) == '"' || body.charAt(i) == '\'')) {
                    char quote = body.charAt(i++);
                    int valueStart = i;
                    while (i < n && body.charAt(i) != quote) i++;
                    value = body.substring(valueStart, Math.min(i, n));
                    if (i < n) i++;
                } else {
                    int valueStart = i;
                    while (i < n && !Character.isWhitespace(body.charAt(i))) i++;
                    value = body.substring(valueStart, i);
                }
            }
            if (name.equalsIgnoreCase(attr)) {
                return value == null ? "" : decodeEntities(value);
            }
            if (i == nameStart) i++; // sécurité anti-boucle
        }
        return null;
    }

    private static String decodeEntities(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch != '&') {
                out.append(ch);
                i++;
                continue;
            }
            int semi = s.indexOf(';', i);
            if (semi < 0 || semi - i > 12) {
                out.append(ch);
                i++;
                continue;
            }
            String e = s.substring(i + 1, semi);
            switch (e) {
                case "amp": out.append('&'); break;
                case "lt": out.append('<'); break;
                case "gt": out.append('>'); break;
                case "quot": out.append('"'); break;
                case "apos": out.append('\''); break;
                default:
                    try {
                        int code = e.startsWith("#x") || e.startsWith("#X")
                                ? Integer.parseInt(e.substring(2), 16)
                                : e.startsWith("#")
                                        ? Integer.parseInt(e.substring(1), 10) : -1;
                        if (code > 0 && code < 0x110000) {
                            out.append(Character.toChars(code));
                        } else {
                            out.append(s, i, semi + 1);
                        }
                    } catch (Exception ex) {
                        out.append(s, i, semi + 1);
                    }
            }
            i = semi + 1;
        }
        return out.toString();
    }

    /**
     * Date XMLTV : « 20261219153000 +0100 » ou « 20261219153000 ».
     * Parsing manuel, sans allocation de formateur par programme.
     */
    static long parseDate(String s) {
        if (s == null) return 0;
        s = s.trim();
        if (s.length() < 14) return 0;
        try {
            int year = Integer.parseInt(s.substring(0, 4));
            int month = Integer.parseInt(s.substring(4, 6));
            int day = Integer.parseInt(s.substring(6, 8));
            int hour = Integer.parseInt(s.substring(8, 10));
            int minute = Integer.parseInt(s.substring(10, 12));
            int second = Integer.parseInt(s.substring(12, 14));
            LocalDateTime local = LocalDateTime.of(year, month, day, hour, minute, second);
            String rest = s.substring(14).trim();
            if (rest.length() >= 5 && (rest.charAt(0) == '+' || rest.charAt(0) == '-')) {
                int sign = rest.charAt(0) == '-' ? -1 : 1;
                int offH = Integer.parseInt(rest.substring(1, 3));
                int offM = Integer.parseInt(rest.substring(3, 5));
                ZoneOffset offset = ZoneOffset.ofHoursMinutes(
                        sign * offH, sign * offM);
                return local.toInstant(offset).toEpochMilli();
            }
            return local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }
}
