package be.donbonbon.tv;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPInputStream;

/**
 * Client HTTP minimal, orienté flux.
 *
 * <p>L'app ne contacte que les adresses choisies par l'utilisateur
 * (playlist, serveur Xtream, EPG, logos, flux vidéo), les playlists
 * publiques de la source gratuite, et depuis la 1.6.1 l'API publique
 * GitHub pour la vérification de mise à jour (voir UpdateChecker).
 *
 * <p>Correctif 1.0.1 : les grosses réponses (EPG XMLTV, playlist M3U,
 * catalogues Xtream) ne sont plus jamais accumulées entièrement en
 * mémoire. {@link #open(String)} rend un flux à parser au fil de l'eau ;
 * {@link #getText(String, int)} ne sert plus qu'aux petites réponses et
 * échoue proprement au-delà de sa borne au lieu de tronquer en silence.
 */
public final class Net {

    // 1.6.30 : keep-alive/pool de la 1.6.29 retirés. Sur
    // Formuler, une connexion réutilisée périmée ou gardée
    // ouverte vers un panneau à 1 connexion faisait attendre
    // l'auth/catalogue jusqu'aux délais+réessais (écran
    // connexion en boucle). Chaque requête catalogue ferme
    // sa connexion : un handshake de plus, jamais d'attente
    // sur un socket mort.

    private Net() {}

    /** Erreur HTTP avec son code, sans URL dans le message. */
    public static class HttpException extends IOException {
        public final int code;
        /** Retry-After serveur en ms (429), 0 si absent. */
        public final long retryAfterMs;

        public HttpException(int code) {
            this(code, 0L);
        }

        public HttpException(int code, long retryAfterMs) {
            super("HTTP " + code);
            this.code = code;
            this.retryAfterMs = Math.max(0L, retryAfterMs);
        }
    }

    // 1.6.33 : registre des réponses ouvertes, pour fermer
    // proprement TOUS les sockets à la sortie/annulation.
    // Avant, quitter pendant un chargement laissait le fil (et
    // sa connexion fournisseur) vivre dans le processus ; la
    // réouverture ouvrait une 2e connexion vers un panneau à
    // 1 connexion qui n'avait pas libéré la première.
    private static final java.util.Set<Response> OPEN =
            java.util.Collections.newSetFromMap(
                    new java.util.concurrent.ConcurrentHashMap<>());

    /** Ferme toutes les réponses HTTP ouvertes (disconnect).
     *  Rend le nombre de sockets fermés. */
    public static int closeAllOpen() {
        int closed = 0;
        for (Response response
                : new java.util.ArrayList<>(OPEN)) {
            response.close();
            closed++;
        }
        return closed;
    }

    /** Nombre de réponses HTTP actuellement ouvertes. */
    public static int openCount() {
        return OPEN.size();
    }

    /** Réponse HTTP en flux : à fermer après usage (try-with-resources). */
    public static final class Response implements Closeable {
        private final HttpURLConnection conn;
        public final InputStream stream;
        /** Statut HTTP de la réponse (journal sanitisé 1.6.32). */
        public final int statusCode;
        /** Taille annoncée par le serveur (octets bruts, avant
         *  décompression), ou -1 si non annoncée. */
        public final long contentLength;
        /** URL finale après redirections (1.6.46). */
        public final String finalUrl;
        private final AtomicLong bytesRead;
        /** Flux lu jusqu'au bout : connexion réutilisable. */
        volatile boolean eof;

        private Response(HttpURLConnection conn, InputStream stream,
                         long contentLength, AtomicLong bytesRead,
                         int statusCode) {
            this(conn, stream, contentLength, bytesRead,
                    statusCode, "");
        }

        private Response(HttpURLConnection conn, InputStream stream,
                         long contentLength, AtomicLong bytesRead,
                         int statusCode, String finalUrl) {
            this.conn = conn;
            this.stream = stream;
            this.contentLength = contentLength;
            this.bytesRead = bytesRead;
            this.statusCode = statusCode;
            this.finalUrl = finalUrl == null ? "" : finalUrl;
        }

        /** Octets bruts déjà reçus du réseau (progression réelle,
         *  lisible pendant que le parsing continue, 1.6.9). */
        public long bytesRead() {
            return bytesRead.get();
        }

        @Override
        public void close() {
            OPEN.remove(this);
            try {
                stream.close();
            } catch (Exception ignored) {
            }
            // 1.6.30 : toujours disconnect (voir ci-dessus),
            // même réponse entièrement lue. Libère la session
            // côté fournisseur dès la fin de la requête.
            try {
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Ouvre une connexion et rend le flux de la réponse, décompressé si
     * nécessaire : en-tête {@code Content-Encoding: gzip}, URL se
     * terminant par {@code .gz}, ou octets magiques gzip en tête du flux
     * (beaucoup de fournisseurs servent un XMLTV gzippé sans en-tête).
     */
    public static Response open(String url) throws Exception {
        return open(url, null);
    }

    /**
     * Comme {@link #open(String)}, avec un en-tête
     * {@code Authorization} optionnel (playlist M3U protégée par
     * identifiants, case « Utiliser des identifiants » cochée).
     * L'en-tête n'est envoyé qu'à l'URL demandée ici.
     */
    public static Response open(String url, String authorization)
            throws Exception {
        return open(url, authorization, 15000, 60000);
    }

    /** Comme {@link #open(String, String)}, délais explicites :
     *  les affiches/logos utilisent des délais courts pour qu'un
     *  hôte mort ne bloque pas le fil de téléchargement (1.6.7). */
    public static Response open(String url, String authorization,
                                int connectTimeoutMs, int readTimeoutMs)
            throws Exception {
        return open(url, authorization, connectTimeoutMs,
                readTimeoutMs, null);
    }

    /** Comme ci-dessus, en-têtes supplémentaires (portail
     *  Stalker : cookie MAC, jeton Bearer, en-têtes MAG).
     *  Un User-Agent fourni remplace celui par défaut. */
    /** Redirection à suivre manuellement (1.6.37). */
    private static final class Redirect extends Exception {
        final int code;
        final String location;
        Redirect(int code, String location) {
            this.code = code;
            this.location = location;
        }
    }

    /** Résout un Location relatif/absolu (pur, testable). */
    public static String resolveRedirect(String base,
                                         String location) {
        if (location == null || location.trim().isEmpty()) {
            return "";
        }
        try {
            return new URL(new URL(base), location.trim())
                    .toString();
        } catch (Exception e) {
            return "";
        }
    }

    static boolean sameHost(String a, String b) {
        try {
            URL ua = new URL(a);
            URL ub = new URL(b);
            return ua.getHost().equalsIgnoreCase(ub.getHost())
                    && effectivePort(ua) == effectivePort(ub);
        } catch (Exception e) {
            return false;
        }
    }

    private static int effectivePort(URL u) {
        return u.getPort() >= 0 ? u.getPort()
                : u.getDefaultPort();
    }

    static boolean isDowngrade(String from, String to) {
        return from != null && to != null
                && from.toLowerCase(Locale.ROOT)
                        .startsWith("https:")
                && to.toLowerCase(Locale.ROOT)
                        .startsWith("http:");
    }

    public static Response open(String url, String authorization,
                                int connectTimeoutMs, int readTimeoutMs,
                                java.util.Map<String, String> headers)
            throws Exception {
        // 1.6.37 : redirections suivies manuellement, y
        // compris http -> https et relatives.
        // HttpURLConnection ne suit pas entre protocoles :
        // les affiches servies en http redirigé https
        // échouaient en 301/302 (initiales à la place).
        // En-têtes sensibles (Authorization, Cookie)
        // retirés si l'hôte change ou en rétrogradation
        // https -> http ; jamais transmis à un tiers.
        String current = url;
        String auth = authorization;
        java.util.Map<String, String> hdrs = headers;
        for (int hop = 0; hop <= 5; hop++) {
            try {
                return openOnce(current, auth, connectTimeoutMs,
                        readTimeoutMs, hdrs);
            } catch (Redirect redirect) {
                String next = resolveRedirect(current,
                        redirect.location);
                if (next.isEmpty() || hop == 5) {
                    throw new HttpException(redirect.code);
                }
                if (!sameHost(current, next)
                        || isDowngrade(current, next)) {
                    auth = null;
                    if (hdrs != null) {
                        java.util.Map<String, String> clean =
                                new java.util.HashMap<>(hdrs);
                        // Ne garder que les en-têtes
                        // génériques : cookie MAC, jeton et
                        // en-têtes portail ne partent jamais
                        // vers un autre hôte.
                        clean.keySet().removeIf(k ->
                                !k.equalsIgnoreCase("User-Agent")
                                        && !k.equalsIgnoreCase(
                                                "Accept")
                                        && !k.equalsIgnoreCase(
                                                "Accept-Language"));
                        hdrs = clean;
                    }
                }
                current = next;
            }
        }
        throw new HttpException(310);
    }

    private static Response openOnce(String url,
                                String authorization,
                                int connectTimeoutMs, int readTimeoutMs,
                                java.util.Map<String, String> headers)
            throws Exception {
        java.net.URLConnection rawConn = new URL(url).openConnection();
        if (!(rawConn instanceof HttpURLConnection)) {
            throw new java.io.IOException("Adresse non HTTP(S).");
        }
        HttpURLConnection conn = (HttpURLConnection) rawConn;
        if (authorization != null && !authorization.isEmpty()) {
            conn.setRequestProperty("Authorization", authorization);
        }
        if (headers != null) {
            for (java.util.Map.Entry<String, String> h
                    : headers.entrySet()) {
                conn.setRequestProperty(h.getKey(), h.getValue());
            }
        }
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setInstanceFollowRedirects(false); // manuel, voir open()
        if (headers == null || !headers.containsKey("User-Agent")) {
            conn.setRequestProperty("User-Agent", "DonbonbonTV/1.6.3");
        }
        // Actualisation au démarrage (1.6.2) : jamais de catalogue en cache HTTP.
        conn.setUseCaches(false);
        conn.setRequestProperty("Cache-Control", "no-cache");
        conn.setRequestProperty("Pragma", "no-cache");
        conn.setRequestProperty("Accept-Encoding", "gzip");
        conn.setRequestProperty("Connection", "close");
        int code;
        try {
            code = conn.getResponseCode();
        } catch (Exception e) {
            // 1.6.33 : aucun socket orphelin sur échec d'ouverture.
            try { conn.disconnect(); } catch (Exception ignored) {}
            throw e;
        }
        if (code == 301 || code == 302 || code == 303
                || code == 307 || code == 308) {
            String location = conn.getHeaderField("Location");
            try { conn.disconnect(); } catch (Exception ignored) {}
            if (location != null && !location.trim().isEmpty()) {
                throw new Redirect(code, location);
            }
            throw new HttpException(code);
        }
        if (code < 200 || code >= 300) {
            long retryAfter = SessionPolicy.parseRetryAfterMs(
                    conn.getHeaderField("Retry-After"));
            try {
                InputStream error = conn.getErrorStream();
                if (error != null) error.close();
            } catch (Exception ignored) {
            }
            try { conn.disconnect(); } catch (Exception ignored) {}
            throw new HttpException(code, retryAfter);
        }
        try {
        long contentLength = conn.getContentLengthLong();
        AtomicLong bytesRead = new AtomicLong(0);
        final Response[] holder = new Response[1];
        InputStream counted = new FilterInputStream(conn.getInputStream()) {
            @Override
            public int read() throws IOException {
                int b = super.read();
                if (b != -1) bytesRead.incrementAndGet();
                else if (holder[0] != null) holder[0].eof = true;
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len)
                    throws IOException {
                int n = super.read(b, off, len);
                if (n > 0) bytesRead.addAndGet(n);
                else if (n == -1 && holder[0] != null) {
                    holder[0].eof = true;
                }
                return n;
            }
        };
        InputStream in = new BufferedInputStream(counted, 32768);
        String encoding = conn.getContentEncoding();
        boolean gzip = encoding != null
                && encoding.toLowerCase(Locale.ROOT).contains("gzip");
        if (!gzip) {
            String path = conn.getURL().getPath();
            gzip = path != null && path.toLowerCase(Locale.ROOT).endsWith(".gz");
        }
        if (!gzip) {
            // Détection par octets magiques (1f 8b), sans consommer le flux.
            PushbackInputStream peek = new PushbackInputStream(in, 2);
            int b1 = peek.read();
            int b2 = b1 == -1 ? -1 : peek.read();
            if (b2 != -1) peek.unread(b2);
            if (b1 != -1) peek.unread(b1);
            gzip = b1 == 0x1f && b2 == 0x8b;
            in = peek;
        }
        if (gzip) {
            in = new BufferedInputStream(new GZIPInputStream(in, 32768), 32768);
        }
        Response response = new Response(conn, in,
                contentLength, bytesRead, code, url);
        holder[0] = response;
        OPEN.add(response);
        return response;
        } catch (Exception e) {
            try { conn.disconnect(); } catch (Exception ignored) {}
            throw e;
        }
    }

    /**
     * Lit une <b>petite</b> réponse texte (authentification Xtream…).
     * Échoue proprement si la réponse dépasse {@code maxChars} caractères
     * au lieu d'allouer sans borne : c'est l'accumulation illimitée qui
     * provoquait l'OutOfMemoryError de la 1.0.0 sur les gros EPG.
     */
    public static String getText(String url, int maxChars) throws Exception {
        return getText(url, maxChars, 15000, 60000, null);
    }

    /** Comme {@link #getText(String, int)}, délais explicites et
     *  compteur vivant optionnel (requêtes catalogue, 1.6.9) :
     *  {@code live} reçoit la taille annoncée et les octets reçus. */
    public static String getText(String url, int maxChars,
                                 int connectTimeoutMs, int readTimeoutMs,
                                 CatalogFetch.LiveProgress live)
            throws Exception {
        return getText(url, maxChars, connectTimeoutMs, readTimeoutMs,
                live, 0);
    }

    /** Comme ci-dessus, avec date limite totale de l'essai
     *  (authentification Xtream, 1.6.10) : un serveur qui envoie
     *  sa petite réponse au compte-gouttes ne bloque plus
     *  l'étape « Connexion à la source ». 0 = pas de date limite. */
    public static String getText(String url, int maxChars,
                                 int connectTimeoutMs, int readTimeoutMs,
                                 CatalogFetch.LiveProgress live,
                                 long deadlineMs)
            throws Exception {
        try (Response response = open(url, null, connectTimeoutMs,
                readTimeoutMs);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(deadlineMs > 0
                             ? CatalogFetch.deadlineStream(
                                     response.stream, deadlineMs)
                             : response.stream,
                             StandardCharsets.UTF_8), 8192)) {
            if (live != null) {
                live.attachStream(response.contentLength,
                        response::bytesRead);
            }
            StringBuilder sb = new StringBuilder(Math.min(maxChars, 8192));
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                if (sb.length() + n > maxChars) {
                    throw new IOException("Réponse trop volumineuse (plus de "
                            + maxChars + " caractères).");
                }
                sb.append(buf, 0, n);
            }
            return sb.toString();
        }
    }

    /** Texte + statut + URL finale (redirections portail). */
    public static final class TextResult {
        public final String text;
        public final int statusCode;
        public final String finalUrl;
        TextResult(String text, int statusCode, String finalUrl) {
            this.text = text;
            this.statusCode = statusCode;
            this.finalUrl = finalUrl;
        }
    }

    public static TextResult getTextWithHeadersResult(String url,
                                 int maxChars,
                                 int connectTimeoutMs,
                                 int readTimeoutMs,
                                 java.util.Map<String, String> headers)
            throws Exception {
        try (Response response = open(url, null, connectTimeoutMs,
                readTimeoutMs, headers);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(response.stream,
                             StandardCharsets.UTF_8), 8192)) {
            StringBuilder sb = new StringBuilder(
                    Math.min(maxChars, 8192));
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                if (sb.length() + n > maxChars) {
                    throw new IOException("Réponse trop volumineuse "
                            + "(plus de " + maxChars
                            + " caractères).");
                }
                sb.append(buf, 0, n);
            }
            return new TextResult(sb.toString(),
                    response.statusCode, response.finalUrl);
        }
    }

    /** Petite réponse texte avec en-têtes (Stalker). */
    public static String getTextWithHeaders(String url,
                                 int maxChars,
                                 int connectTimeoutMs,
                                 int readTimeoutMs,
                                 java.util.Map<String, String> headers)
            throws Exception {
        try (Response response = open(url, null, connectTimeoutMs,
                readTimeoutMs, headers);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(response.stream,
                             StandardCharsets.UTF_8), 8192)) {
            StringBuilder sb = new StringBuilder(
                    Math.min(maxChars, 8192));
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                if (sb.length() + n > maxChars) {
                    throw new IOException("Réponse trop volumineuse "
                            + "(plus de " + maxChars
                            + " caractères).");
                }
                sb.append(buf, 0, n);
            }
            return sb.toString();
        }
    }

    /**
     * Flux borné en octets (après décompression) : lève une
     * {@link IOException} claire au-delà de la borne au lieu de laisser
     * la mémoire exploser. À placer autour des flux parsés en streaming
     * quand on veut un plafond dur sur le volume lu.
     */
    public static InputStream bounded(InputStream in, long maxBytes) {
        return new FilterInputStream(in) {
            private long total = 0;

            @Override
            public int read() throws IOException {
                int b = super.read();
                if (b != -1) count(1);
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                if (n > 0) count(n);
                return n;
            }

            private void count(int n) throws IOException {
                total += n;
                if (total > maxBytes) {
                    throw new IOException("Flux trop volumineux (plus de "
                            + (maxBytes / (1024 * 1024)) + " Mio lus).");
                }
            }
        };
    }
}
