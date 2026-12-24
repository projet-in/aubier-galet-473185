package be.donbonbon.tv;

import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Requêtes catalogue bornées et réessayées (1.6.9 / 1.7.6),
 * logique pure testable hors Android.
 *
 * <p>Retour terrain : sur smartphone, l'écran bloquant restait à
 * « 0 % » plus d'une minute. Cause : le pourcentage ne bougeait
 * qu'à la fin d'une section entière, et chaque requête catalogue
 * héritait d'un délai de lecture de 60 s sans réessai — un serveur
 * qui accepte la connexion puis ne répond pas (ou répond au
 * compte-gouttes) figeait l'écran, sans aucun signe de vie.
 *
 * <p>Correctif, par requête catalogue :
 * <ul>
 *   <li>délais courts (1.6.12) : connexion 5 s, lecture sans
 *       données 12 s (petites réponses) / 20 s (gros catalogues,
 *       génération JSON lente côté panneau) — un catalogue qui
 *       coule n'est jamais coupé, seul le silence l'est ;</li>
 *   <li>date limite par essai, pour le serveur qui envoie un octet
 *       de temps en temps sans jamais finir ;</li>
 *   <li>réessai automatique limité (3 essais, pauses croissantes),
 *       seulement pour les échecs transitoires (délai, connexion,
 *       HTTP 429/5xx, flux coupé) — jamais pour un refus
 *       d'identifiants ou un HTTP 4xx ;</li>
 *   <li>annulation respectée entre deux essais (touche Retour) ;</li>
 *   <li>progression réelle partagée ({@link LiveProgress}) :
 *       étape, essai, octets reçus, entrées lues, relue chaque
 *       seconde par l'écran de chargement ;</li>
 *   <li>journal sanitisé : section, étape, essai, durée, type
 *       d'erreur et code HTTP seulement — jamais d'URL, d'adresse
 *       de serveur ni d'identifiant (les messages d'exception
 *       réseau, qui peuvent contenir l'hôte, ne sont jamais
 *       recopiés).</li>
 * </ul>
 */
public final class CatalogFetch {

    private CatalogFetch() {}

    /** Délai de connexion d'une requête catalogue (1.6.12 :
     *  8 s -> 5 s, un TCP qui n'aboutit pas en 5 s est mort ;
     *  le réessai prend le relais). */
    public static final int CONNECT_TIMEOUT_MS = 5_000;
    /** Délai de lecture sans aucune donnée, petite réponse
     *  (auth, catégories) : 20 s -> 12 s (1.6.12). */
    public static final int READ_TIMEOUT_MS = 12_000;
    /** Délai de lecture sans aucune donnée, gros catalogue :
     *  gardé à 20 s (1.6.12) car un panneau Xtream lent peut
     *  mettre ce temps à générer le JSON avant le premier octet ;
     *  couper plus tôt créerait de faux échecs répétés. */
    public static final int READ_TIMEOUT_LARGE_MS = 20_000;
    /** Essais par requête catalogue principale (1.6.33 : 1 seul,
     *  partout. Les réessais automatiques martelaient un panneau
     *  à 1 connexion et entretenaient refus/rate-limit ; seul
     *  Actualiser, après refroidissement, relance). */
    public static final int MAX_ATTEMPTS = 1;
    /** Essais de l'étape connexion (1.6.32) : 1 seul, sous
     *  la date limite globale LoadWatchdog.CONNECTION_MS.
     *  Retour David : le compte à rebours de connexion
     *  repartait à chaque réessai automatique (boucle perçue).
     *  Le décompte reste affiché, mais à zéro l'écran sort
     *  vers cache/secours/sources, sans recommencer la
     *  connexion : seule une action explicite relance. */
    public static final int MAX_ATTEMPTS_CONNECTION = 1;
    /** Essais pour une requête optionnelle (catégories VOD/séries,
     *  playlist de la source gratuite) : son échec n'est pas fatal,
     *  elle ne doit pas retarder le reste. */
    public static final int MAX_ATTEMPTS_OPTIONAL = 1;
    /** Date limite d'un essai « petite réponse » (auth, catégories). */
    public static final long DEADLINE_SMALL_MS = 20_000;
    /** Date limite d'un essai « gros catalogue » (flux, playlist). */
    public static final long DEADLINE_LARGE_MS = 90_000;
    /** Direct Xtream 1.6.32 : date limite courte d'un essai
     *  get_live_streams (30 s, 1 seul essai côté client) pour
     *  que les chaînes ne bloquent ni Films ni Séries ; un
     *  échec Direct conserve le cache de cette section. */
    public static final long DEADLINE_LIVE_MS = 30_000;
    /** Silence toléré get_live_streams / get_live_categories :
     *  20 s maximum avant échec de la seule section Direct. */
    public static final int READ_TIMEOUT_LIVE_MS = 20_000;
    /** Pauses avant le 2e puis le 3e essai. */
    static final long[] BACKOFF_MS = {800, 2_000};

    // ------------------------------------------------------------ Types

    /** Horloge injectable (tests). */
    public interface Clock {
        long nowMs();
    }

    /** Pause injectable (tests). */
    public interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    public static final Clock SYSTEM_CLOCK = System::currentTimeMillis;
    public static final Sleeper SYSTEM_SLEEPER = Thread::sleep;

    /** Une tentative complète : ouvrir la connexion, lire, parser.
     *  En cas de réessai, elle repart de zéro (listes fraîches). */
    public interface Operation<T> {
        T run(int attempt, int maxAttempts) throws Exception;
    }

    /** Événements de réessai/échec, pour journal et affichage.
     *  Tous les paramètres sont sanitisés par construction. */
    public interface Listener {
        default void onRetry(String section, String stage, int attempt,
                             int maxAttempts, long durationMs,
                             Throwable error, long nextDelayMs) {}
        default void onFailure(String section, String stage, int attempts,
                               long durationMs, Throwable error) {}
        /** Étape catalogue terminée (1.6.32) : requête nommée
         *  par son action seule (get_live_streams…), statut
         *  HTTP, octets reçus, nombre d'entrées, durée, type
         *  d'erreur. Jamais d'URL, d'identifiant ni de MAC :
         *  les libellés sont des constantes internes. */
        default void onStep(String section, String request,
                            int httpStatus, long bytes, int count,
                            long durationMs, Throwable error) {}
    }

    public static final Listener NO_LISTENER = new Listener() {};

    /** Échec définitif, jamais réessayé (identifiants refusés…).
     *  Le message est rédigé pour l'utilisateur, sans URL. */
    public static class NonRetryableException extends Exception {
        public NonRetryableException(String message) {
            super(message);
        }
    }

    /** Chargement annulé par l'utilisateur (Retour) entre deux
     *  essais : ne rien afficher, ne pas réessayer. */
    public static class CancelledException extends Exception {
        public CancelledException() {
            super("Chargement annulé.");
        }
    }

    /** Date limite d'essai dépassée (flux qui traîne sans finir). */
    public static class DeadlineException extends SocketTimeoutException {
        public DeadlineException() {
            super("Délai catalogue dépassé.");
        }
    }

    /**
     * Échec final après réessais (ou échec non transitoire),
     * avec le contexte sanitisé : section, étape, nombre d'essais,
     * durée totale, type d'erreur. Le message est en français,
     * prêt à afficher, sans URL ni identifiant.
     */
    public static class FailureException extends Exception {
        public final String section;
        public final String stage;
        public final int attempts;
        public final long durationMs;
        public final int httpCode; // -1 si sans objet

        FailureException(String section, String stage, int attempts,
                         long durationMs, Throwable cause) {
            super(userMessage(section, stage, attempts, durationMs,
                    cause), cause);
            this.section = section;
            this.stage = stage;
            this.attempts = attempts;
            this.durationMs = durationMs;
            this.httpCode = httpCodeOf(cause);
        }
    }

    /**
     * Progression réelle d'une section en cours, partagée entre le
     * fil de chargement (qui écrit) et l'écran (qui relit chaque
     * seconde). Les octets sont tirés d'un compteur vivant : même
     * bloqué en plein parsing, l'écran voit les octets arriver —
     * ou constate le silence et le temps qui passe.
     */
    public static final class LiveProgress {
        private volatile String stage = "";
        private volatile int attempt = 0;
        private volatile int maxAttempts = 0;
        private volatile long totalBytes = -1;
        private volatile LongSupplier bytesSupplier;
        private final AtomicLong fixedBytes = new AtomicLong(0);
        private volatile int items = 0;

        public void reset() {
            stage = "";
            attempt = 0;
            maxAttempts = 0;
            totalBytes = -1;
            bytesSupplier = null;
            fixedBytes.set(0);
            items = 0;
        }

        /** Nouvelle étape (et nouvel essai) : compteurs remis à
         *  zéro, l'écran affiche l'essai en cours. */
        public void beginStage(String stageLabel, int attemptNumber,
                               int max) {
            stage = stageLabel == null ? "" : stageLabel;
            attempt = attemptNumber;
            maxAttempts = max;
            totalBytes = -1;
            bytesSupplier = null;
            fixedBytes.set(0);
            items = 0;
        }

        /** Branche le compteur d'octets de la réponse en cours. */
        public void attachStream(long total, LongSupplier bytes) {
            totalBytes = total;
            bytesSupplier = bytes;
        }

        public void setBytes(long bytes) {
            bytesSupplier = null;
            fixedBytes.set(Math.max(0, bytes));
        }

        public void setItems(int count) {
            items = Math.max(0, count);
        }

        public String stage() { return stage; }
        public int attempt() { return attempt; }
        public int maxAttempts() { return maxAttempts; }
        public long totalBytes() { return totalBytes; }
        public int items() { return items; }

        public long bytes() {
            LongSupplier supplier = bytesSupplier;
            if (supplier != null) {
                try {
                    return Math.max(0, supplier.getAsLong());
                } catch (Throwable ignored) {
                    return 0;
                }
            }
            return fixedBytes.get();
        }
    }

    // --------------------------------------------------------- Réessais

    /**
     * Exécute une requête catalogue avec réessais limités.
     *
     * @param section nom sanitisé de la section (« Direct »…)
     * @param stage   nom sanitisé de l'étape (« réception des
     *                chaînes »…) ; peut être mis à jour pendant
     *                l'opération via {@link LiveProgress}, le
     *                journal utilise l'étape au moment de l'échec
     *                si {@code live} est fourni
     * @param cancelled vrai si l'utilisateur a annulé (Retour) :
     *                aucun nouvel essai n'est lancé
     */
    public static <T> T withRetry(String section, String stage,
                                  int maxAttempts, LiveProgress live,
                                  BooleanSupplier cancelled,
                                  Listener listener,
                                  Operation<T> operation)
            throws Exception {
        return withRetry(section, stage, maxAttempts, live, cancelled,
                listener, SYSTEM_CLOCK, SYSTEM_SLEEPER, operation);
    }

    /** Comme ci-dessus, avec date limite globale absolue
     *  (1.6.30) : aucun nouvel essai ne démarre après elle,
     *  même si des essais restent. 0 = pas de borne globale. */
    public static <T> T withRetry(String section, String stage,
                                  int maxAttempts, LiveProgress live,
                                  BooleanSupplier cancelled,
                                  Listener listener,
                                  long globalDeadlineMs,
                                  Operation<T> operation)
            throws Exception {
        return withRetry(section, stage, maxAttempts, live, cancelled,
                listener, SYSTEM_CLOCK, SYSTEM_SLEEPER,
                globalDeadlineMs, operation);
    }

    /** Variante horloge/pause injectables (tests serveur lent). */
    public static <T> T withRetry(String section, String stage,
                           int maxAttempts, LiveProgress live,
                           BooleanSupplier cancelled, Listener listener,
                           Clock clock, Sleeper sleeper,
                           Operation<T> operation) throws Exception {
        return withRetry(section, stage, maxAttempts, live,
                cancelled, listener, clock, sleeper, 0L, operation);
    }

    // ------------------------------------------------- Single-flight
    // 1.6.33 : UNE seule requête fournisseur à la fois, dans tout
    // le processus (toutes activités, toutes sections, fiches,
    // épisodes). Avant, smartphone = sections parallèles (2 à 4)
    // + EPG/affiches/fiche en plus, et une ancienne activité
    // détruite pouvait encore charger pendant que la nouvelle
    // rouvrait une connexion : panneau à 1 connexion saturé,
    // sessions non libérées, 401/429 en cascade.
    //
    // 1.6.35 : porte à propriétaire + génération, reprenable.
    // Avant (Semaphore), un fil zombie abandonné par le
    // watchdog gardait le permis jusqu'à sa fin réelle : la
    // demande suivante attendait dans acquireProviderGate
    // jusqu'à son propre watchdog, en boucle. Désormais
    // abandonProviderGate() (watchdog/annulation/secours/
    // sortie, après fermeture des sockets et interruption)
    // invalide le propriétaire : la demande suivante entre
    // immédiatement, et la libération tardive du zombie est
    // un no-op qui ne peut pas ouvrir la porte à un tiers
    // pendant que le nouveau propriétaire travaille.
    private static final Object PROVIDER_LOCK = new Object();
    private static Object providerOwner;
    private static long providerGeneration;
    private static final ThreadLocal<Object> PROVIDER_TOKEN =
            new ThreadLocal<>();
    private static final ThreadLocal<Integer> PROVIDER_DEPTH =
            ThreadLocal.withInitial(() -> 0);

    /** Une requête fournisseur est-elle en cours (autre fil) ? */
    public static boolean providerRequestInFlight() {
        synchronized (PROVIDER_LOCK) {
            return providerOwner != null
                    && providerOwner != PROVIDER_TOKEN.get();
        }
    }

    /** Génération courante de la porte (journal/tests). */
    public static long providerGateGeneration() {
        synchronized (PROVIDER_LOCK) {
            return providerGeneration;
        }
    }

    /**
     * Abandon forcé du propriétaire courant : la prochaine
     * requête entre sans attendre la fin du fil zombie.
     * À appeler après fermeture des sockets ouverts et
     * interruption du fil abandonné. Rend true si un
     * propriétaire a été invalidé.
     */
    public static boolean abandonProviderGate() {
        synchronized (PROVIDER_LOCK) {
            if (providerOwner == null) return false;
            providerOwner = null;
            providerGeneration++;
            PROVIDER_LOCK.notifyAll();
            return true;
        }
    }

    private static void acquireProviderGate(
            BooleanSupplier cancelled) throws CancelledException {
        Object token = PROVIDER_TOKEN.get();
        synchronized (PROVIDER_LOCK) {
            if (token != null && token == providerOwner
                    && PROVIDER_DEPTH.get() > 0) {
                // Réentrance même fil, toujours propriétaire.
                PROVIDER_DEPTH.set(PROVIDER_DEPTH.get() + 1);
                return;
            }
            // Ancien propriétaire abandonné (ou jamais entré) :
            // profondeur périmée effacée, acquisition normale.
            PROVIDER_DEPTH.set(0);
            PROVIDER_TOKEN.remove();
        }
        while (true) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                throw new CancelledException();
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new CancelledException();
            }
            synchronized (PROVIDER_LOCK) {
                if (providerOwner == null) {
                    Object mine = new Object();
                    providerOwner = mine;
                    providerGeneration++;
                    PROVIDER_TOKEN.set(mine);
                    PROVIDER_DEPTH.set(1);
                    return;
                }
                try {
                    PROVIDER_LOCK.wait(200L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new CancelledException();
                }
            }
        }
    }

    private static void releaseProviderGate() {
        int depth = PROVIDER_DEPTH.get();
        if (depth > 1) {
            PROVIDER_DEPTH.set(depth - 1);
            return;
        }
        PROVIDER_DEPTH.set(0);
        Object token = PROVIDER_TOKEN.get();
        PROVIDER_TOKEN.remove();
        synchronized (PROVIDER_LOCK) {
            // Libération tardive d'un zombie abandonné : no-op,
            // le nouveau propriétaire garde la porte.
            if (token != null && token == providerOwner) {
                providerOwner = null;
                PROVIDER_LOCK.notifyAll();
            }
        }
    }

    /** Exécute une requête fournisseur sous le verrou global
     *  (EPG, portail Stalker : chemins hors withRetry). */
    public interface ExclusiveOperation<T> {
        T run() throws Exception;
    }

    public static <T> T runExclusive(BooleanSupplier cancelled,
            ExclusiveOperation<T> operation) throws Exception {
        acquireProviderGate(cancelled);
        try {
            return operation.run();
        } finally {
            releaseProviderGate();
        }
    }

    /** Variante horloge/pause/borne globale injectables. */
    public static <T> T withRetry(String section, String stage,
                           int maxAttempts, LiveProgress live,
                           BooleanSupplier cancelled, Listener listener,
                           Clock clock, Sleeper sleeper,
                           long globalDeadlineMs,
                           Operation<T> operation) throws Exception {
        acquireProviderGate(cancelled);
        try {
            return withRetryLocked(section, stage, maxAttempts, live,
                    cancelled, listener, clock, sleeper,
                    globalDeadlineMs, operation);
        } finally {
            releaseProviderGate();
        }
    }

    private static <T> T withRetryLocked(String section, String stage,
                           int maxAttempts, LiveProgress live,
                           BooleanSupplier cancelled, Listener listener,
                           Clock clock, Sleeper sleeper,
                           long globalDeadlineMs,
                           Operation<T> operation) throws Exception {
        int max = Math.max(1, maxAttempts);
        Listener events = listener == null ? NO_LISTENER : listener;
        long started = clock.nowMs();
        for (int attempt = 1; attempt <= max; attempt++) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                throw new CancelledException();
            }
            if (globalDeadlineMs > 0
                    && clock.nowMs() >= globalDeadlineMs) {
                // Borne globale atteinte : pas de nouvel essai,
                // échec terminal clair (anti-boucle 1.6.30).
                DeadlineException deadline =
                        new DeadlineException();
                events.onFailure(section, stage, attempt - 1,
                        clock.nowMs() - started, deadline);
                throw new FailureException(section, stage,
                        Math.max(1, attempt - 1),
                        clock.nowMs() - started, deadline);
            }
            long attemptStarted = clock.nowMs();
            try {
                return operation.run(attempt, max);
            } catch (CancelledException | NonRetryableException e) {
                throw e;
            } catch (OutOfMemoryError e) {
                throw e;
            } catch (Throwable error) {
                String stageNow = live != null
                        && !live.stage().isEmpty() ? live.stage() : stage;
                long attemptMs = clock.nowMs() - attemptStarted;
                boolean last = attempt >= max
                        || (globalDeadlineMs > 0
                                && clock.nowMs()
                                        >= globalDeadlineMs);
                if (last || !isRetryable(error)
                        || (cancelled != null
                                && cancelled.getAsBoolean())) {
                    if (cancelled != null && cancelled.getAsBoolean()
                            && isRetryable(error)) {
                        throw new CancelledException();
                    }
                    events.onFailure(section, stageNow, attempt,
                            clock.nowMs() - started, error);
                    if (error instanceof Exception
                            && !isRetryable(error)
                            && attempt == 1 && max == 1) {
                        throw (Exception) error;
                    }
                    throw new FailureException(section, stageNow,
                            attempt, clock.nowMs() - started, error);
                }
                long delay = BACKOFF_MS[Math.min(attempt - 1,
                        BACKOFF_MS.length - 1)];
                events.onRetry(section, stageNow, attempt, max,
                        attemptMs, error, delay);
                try {
                    sleeper.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new CancelledException();
                }
            }
        }
        // Inatteignable : la boucle rend ou lève toujours.
        throw new FailureException(section, stage, max,
                clock.nowMs() - started,
                new IOException("Échec catalogue."));
    }

    /**
     * Échec transitoire digne d'un réessai : délai, connexion
     * impossible/coupée, DNS, HTTP 429/5xx, flux tronqué, réponse
     * JSON illisible (souvent un flux coupé). Jamais : HTTP 4xx
     * (adresse/identifiants), certificat, mémoire.
     */
    public static boolean isRetryable(Throwable error) {
        if (error == null) return false;
        if (error instanceof NonRetryableException
                || error instanceof CancelledException
                || error instanceof OutOfMemoryError) {
            return false;
        }
        int code = httpCodeOf(error);
        // 1.6.33 : 429 jamais réessayé automatiquement (le
        // refroidissement persisté SessionPolicy prend le relais).
        if (code > 0) return code >= 500;
        if (error instanceof SocketTimeoutException
                || error instanceof ConnectException
                || error instanceof UnknownHostException
                || error instanceof EOFException
                || error instanceof SocketException) {
            return true;
        }
        // IOException générique pendant la lecture/parsing d'un flux
        // catalogue (connexion réinitialisée, JSON tronqué…) :
        // un réessai borné vaut mieux qu'un échec sec. Les erreurs
        // de certificat (SSLException, sous-classe d'IOException)
        // ne se réparent pas en réessayant.
        if (error instanceof IOException) {
            String name = error.getClass().getName();
            return !name.contains("SSL") && !name.contains("Certificate");
        }
        return false;
    }

    /** Code HTTP porté par l'erreur, ou -1. Lit {@link Net.HttpException}
     *  et, par compatibilité, les anciens messages « HTTP 503 ». */
    public static int httpCodeOf(Throwable error) {
        // 1.6.33 : traverse les causes (FailureException enveloppe
        // souvent le HttpException d'origine).
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof Net.HttpException) {
                return ((Net.HttpException) e).code;
            }
            String msg = e.getMessage();
            if (msg != null && msg.startsWith("HTTP ")) {
                try {
                    return Integer.parseInt(msg.substring(5).trim());
                } catch (Exception ignored) {
                    // continuer vers la cause
                }
            }
            if (e.getCause() == e) break;
        }
        return -1;
    }

    /** Retry-After (ms) porté par l'erreur ou sa cause, 0 sinon. */
    public static long retryAfterMsOf(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof Net.HttpException) {
                return ((Net.HttpException) e).retryAfterMs;
            }
            if (e.getCause() == e) break;
        }
        return 0L;
    }

    // ------------------------------------------------------ Date limite

    /**
     * Flux qui lève {@link DeadlineException} si l'essai dépasse
     * sa date limite, même si des octets continuent d'arriver au
     * compte-gouttes. Le silence total, lui, est coupé par le
     * délai de lecture de la connexion.
     */
    public static InputStream deadlineStream(InputStream in,
                                             long deadlineMs,
                                             Clock clock) {
        final Clock effective = clock == null ? SYSTEM_CLOCK : clock;
        return new FilterInputStream(in) {
            private void check() throws IOException {
                if (effective.nowMs() > deadlineMs) {
                    throw new DeadlineException();
                }
            }

            @Override
            public int read() throws IOException {
                check();
                return super.read();
            }

            @Override
            public int read(byte[] b, int off, int len)
                    throws IOException {
                check();
                return super.read(b, off, len);
            }
        };
    }

    public static InputStream deadlineStream(InputStream in,
                                             long deadlineMs) {
        return deadlineStream(in, deadlineMs, SYSTEM_CLOCK);
    }

    // ------------------------------------------------- Messages/journal

    /** Cause en français, sans URL ni identifiant. */
    public static String causeLabel(Throwable error) {
        int code = httpCodeOf(error);
        if (code > 0) return "le serveur a répondu HTTP " + code;
        if (error instanceof DeadlineException) {
            return "le serveur envoie trop lentement";
        }
        if (error instanceof SocketTimeoutException) {
            return "le serveur ne répond pas (délai dépassé)";
        }
        if (error instanceof UnknownHostException) {
            return "serveur introuvable";
        }
        if (error instanceof ConnectException) {
            return "connexion au serveur impossible";
        }
        if (error instanceof EOFException
                || error instanceof SocketException) {
            return "connexion coupée pendant la réception";
        }
        if (error instanceof IOException) {
            String name = error.getClass().getSimpleName();
            if (name.contains("SSL") || name.contains("Certificate")) {
                return "problème de certificat HTTPS du serveur";
            }
            return "réponse du serveur illisible ou interrompue";
        }
        return "échec du chargement";
    }

    /** Message utilisateur complet, prêt à afficher. */
    public static String userMessage(String section, String stage,
                                     int attempts, long durationMs,
                                     Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append(section).append(" : ").append(causeLabel(error));
        if (stage != null && !stage.isEmpty()) {
            sb.append(" pendant « ").append(stage).append(" »");
        }
        if (attempts > 1) {
            sb.append(", après ").append(attempts).append(" essais");
        }
        if (durationMs >= 1_000) {
            sb.append(" (").append(Math.round(durationMs / 1000.0))
                    .append(" s)");
        }
        sb.append(". Vérifie ta connexion et l'adresse de la source, "
                + "puis réessaie.");
        return sb.toString();
    }

    /**
     * Ligne de journal sanitisée : section, étape, essai, durée,
     * type d'erreur, code HTTP. Jamais le message d'exception
     * (il peut contenir l'hôte ou l'URL), jamais d'identifiant.
     * Les noms de section/étape sont des constantes internes,
     * re-nettoyées ici par prudence.
     */
    public static String logLine(String event, String section,
                                 String stage, int attempt,
                                 int maxAttempts, long durationMs,
                                 Throwable error) {
        int code = httpCodeOf(error);
        return "catalogue " + clean(event)
                + " section=" + clean(section)
                + " etape=" + clean(stage)
                + " essai=" + attempt + "/" + maxAttempts
                + " duree_ms=" + Math.max(0, durationMs)
                + " erreur=" + (error == null ? "-"
                        : error.getClass().getSimpleName())
                + " http=" + (code > 0 ? String.valueOf(code) : "-");
    }

    /** Ligne de journal d'étape sanitisée (1.6.32) : requête
     *  (action seule), statut, taille, nombre, durée, erreur.
     *  Aucune URL, aucun identifiant, aucune MAC par
     *  construction ; libellés re-nettoyés par prudence. */
    public static String stepLogLine(String section, String request,
                                     int httpStatus, long bytes,
                                     int count, long durationMs,
                                     Throwable error) {
        int code = httpStatus > 0 ? httpStatus : httpCodeOf(error);
        return "catalogue etape section=" + clean(section)
                + " requete=" + clean(request)
                + " statut=" + (code > 0
                        ? String.valueOf(code) : "-")
                + " octets=" + Math.max(0L, bytes)
                + " nombre=" + Math.max(0, count)
                + " duree_ms=" + Math.max(0L, durationMs)
                + " erreur=" + (error == null ? "-"
                        : error.getClass().getSimpleName());
    }

    private static String clean(String value) {
        if (value == null || value.isEmpty()) return "-";
        // Constantes internes uniquement ; ce nettoyage garantit
        // qu'aucune URL ni aucun secret ne peut transiter ici.
        String cleaned = value.replaceAll("[^\\p{L}\\p{N} _'\\-]", " ")
                .trim().replaceAll("\\s+", "_");
        if (cleaned.length() > 60) cleaned = cleaned.substring(0, 60);
        return cleaned.isEmpty() ? "-" : cleaned;
    }
}
