package be.donbonbon.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLException;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

/**
 * Donbonbon TV — lecteur IPTV pour les sources légales de l'utilisateur.
 * Aucune publicité, aucun tracking, aucun backend : les données saisies
 * restent sur l'appareil (stockage local chiffré) et le réseau ne va que
 * vers les serveurs choisis par l'utilisateur.
 */
public class MainActivity extends Activity {

    private static final int REQ_FILE = 42;
    private static final int REQ_IMPORT = 43;
    private static final int REQ_BACKUP_SAVE = 44;
    private static final int REQ_BACKUP_OPEN = 45;
    /** Rendu borné des listes (optimisation gros catalogues). */
    private static final int PAGE_SIZE = 500;
    // Palette cinéma premium 1.6.39 / store 1.7.36 : noir
    // chaud, or/ambre, rouge discret (badge lecture, liserés).
    private static final int BG = 0xFF050505;
    private static final int PANEL = 0xFF171310;
    private static final int PANEL_HI = 0xFF2A2015;
    private static final int LINE = 0xFF4A3A26;
    private static final int GOLD_LINE = 0xFF6B4E22;
    // Thème d'accent 1.6.41 : or cinéma par défaut, réglable
    // dans Paramètres (appliqué avant buildUi, recreate au
    // changement). Fond noir premium inchangé.
    private static int ACCENT = 0xFFE9B949;
    private static int AMBER = 0xFFF6D27A;
    private static final int RED = 0xFFC1272D;
    private static final int RED_DARK = 0xFF7A161C;
    private static final int TEXT = 0xFFFFF8EC;
    private static final int MUTED = 0xFFCBBFA9;
    private static final int INK = 0xFF1A1206;
    private static final Typeface FONT_MEDIUM =
            Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Store store;
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    // Perf 1.6.25 : fils dédiés basse priorité, séparés du
    // catalogue/réseau (io) et des affiches (logoIo).
    // - listIo : filtrage/tri/rangées/recherche acteur, un
    //   seul fil (les demandes périmées s'annulent par
    //   génération, jamais de file de résultats obsolètes) ;
    // - epgIo : guide des programmes, ne peut ni retarder
    //   les chaînes ni concurrencer la recherche.
    private final ExecutorService listIo = Executors
            .newSingleThreadExecutor(task -> {
                Thread t = new Thread(task, "donbonbon-listes");
                t.setPriority(Math.max(Thread.MIN_PRIORITY,
                        Thread.NORM_PRIORITY - 1));
                t.setDaemon(true);
                return t;
            });
    private final ExecutorService epgIo = Executors
            .newSingleThreadExecutor(task -> {
                Thread t = new Thread(task, "donbonbon-epg");
                t.setPriority(Math.max(Thread.MIN_PRIORITY,
                        Thread.NORM_PRIORITY - 2));
                t.setDaemon(true);
                return t;
            });
    /** Génération de la liste affichée : incrémentée à
     *  chaque frappe et chaque demande de rafraîchissement ;
     *  seul le résultat de la dernière génération est
     *  appliqué sur le fil principal. */
    private final java.util.concurrent.atomic.AtomicInteger
            listGeneration =
            new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger
            actorGeneration =
            new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger
            epgGeneration =
            new java.util.concurrent.atomic.AtomicInteger();
    /** Anti-rebond recherche (1.6.25). */
    private static final long SEARCH_DEBOUNCE_MS = 300;
    /** Délai total recherche acteur (fiche), borné. */
    private static final long ACTOR_SEARCH_TIMEOUT_MS = 15_000;
    /** EPG : délai total et volume décompressé bornés. */
    private static final long EPG_TIMEOUT_MS = 60_000;
    private static final long EPG_MAX_BYTES = 256L * 1024 * 1024;
    /** Cache EPG mémoire (30 min, par source+guide haché :
     *  aucune URL/identifiant conservé en clair). */
    private static final long EPG_CACHE_TTL_MS = 30 * 60_000L;
    private String epgCacheKey = "";
    private Epg epgCacheValue;
    private long epgCacheAtMs = 0;
    /** Cache résultat acteur (personne+source+catalogue). */
    private String actorCacheKey = "";
    private List<Channel> actorCacheResults;
    private boolean actorCacheComplete;
    /** Caches UI anti-rebalayage : catégories/années par
     *  identité de liste catalogue (1.6.25). */
    private List<String> cachedCategoryItems;
    private List<String> appliedCategoryItems;
    private boolean updatingCategorySpinner;
    private List<String> appliedYearLabels;
    private Object cachedCategorySource;
    private String cachedCategoryTab = "";
    private int cachedCategorySize = -1;
    private List<String> cachedYearLabels;
    private List<Integer> cachedYearValues;
    private Object cachedYearSource;
    private int cachedYearSize = -1;
    /** Anti-relayout : dernier état chrome/contenu appliqué. */
    private String lastChromeKey = "";
    private String lastContentLayoutKey = "";
    private int posterPruneCounter = 0;
    // Affiches/logos (1.6.7) : politique selon l'appareil — mode
    // léger automatique sur boîtier faible (RAM + écran TV compact),
    // réglages normaux sur smartphone/tablette. Voir PosterPolicy.
    private PosterPolicy posterPolicy = PosterPolicy.normal();
    /** RAM/classe mémoire détectées : parallélisme adaptatif. */
    private long deviceTotalRamBytes;
    private int deviceMemoryClassMb;
    private LruCache<String, Bitmap> logoCache;
    private java.util.concurrent.ThreadPoolExecutor logoIo;
    /** Téléchargements d'images en cours, dédupliqués par clé :
     *  carte + grande affiche + doublons Favoris/catégorie ne
     *  téléchargent plus la même affiche plusieurs fois. */
    private final Map<String, ImageRequest> imageInFlight = new HashMap<>();
    private final java.util.concurrent.atomic.AtomicLong
            imageSequence =
            new java.util.concurrent.atomic.AtomicLong();
    /** Cartes Films/Séries construites, pour le chargement
     *  paresseux des affiches visibles (voir requestVisiblePosters). */
    private final List<PosterSlot> posterSlots = new ArrayList<>();
    private final Handler posterHandler =
            new Handler(Looper.getMainLooper());
    private boolean posterScanScheduled;
    private long posterRetryScheduledAt;
    // Fluidité boîtier (1.6.40) : dernier focus carte
    // (scroll instantané si navigation rapide), hero
    // coalescé, tableaux réutilisés du scan affiches.
    private long lastCardFocusMs;
    private Runnable pendingHeroRender;
    private final int[] posterCardLoc = new int[2];
    private final int[] posterViewLoc = new int[2];
    /** Cache résultat liste Films/Séries (1.6.36) : retour
     *  Films <-> Séries instantané, clé = identité+taille du
     *  catalogue + paramètres + empreintes favoris/récents/
     *  catégories. Borné à 6 résultats (références seules). */
    private final Map<String, ListResult> listResultCache =
            new java.util.LinkedHashMap<>(8, 0.75f, true);
    /** Squelette immédiat au prochain rendu catalogue
     *  (bascule d'onglet seulement, pas la recherche). */
    private boolean skeletonOnNextCatalogList;
    private String heroPosterUrl = "";
    // Rangées construites par tranches en mode léger : la suite
    // s'ajoute au défilement/focus, sans perdre l'accès au reste.
    private List<CatalogRows.Row> pendingCatalogRows = new ArrayList<>();
    private int builtCatalogCards;
    private final Map<String, View> catalogCardByKey = new HashMap<>();

    private List<Source> sources = new ArrayList<>();
    private Source active;
    private List<Channel> live = new ArrayList<>();
    private List<Channel> vod = new ArrayList<>();
    private List<Channel> series = new ArrayList<>();
    /** Épisodes regroupés par série (clé = clé du conteneur, 1.6.0). */
    private final Map<String, List<Channel>> m3uEpisodes = new HashMap<>();
    /** Conteneurs séries M3U (domaine public gratuit ou personnel). */
    private List<Channel> m3uSeriesContainers = new ArrayList<>();
    /** Items Internet Archive classic_tv chargés (avant regroupement). */
    private final List<Channel> iaSeriesItems = new ArrayList<>();
    private final Set<String> iaGroupKeys = new HashSet<>();
    private Map<String, String> liveCategories = new HashMap<>();
    private Map<String, String> vodCategories = new HashMap<>();
    private Map<String, String> seriesCategories = new HashMap<>();
    /** Catégorie films/séries Xtream déjà chargée (null = rien, "" = toutes). */
    private String loadedVodCategory = null;
    private String loadedSeriesCategory = null;
    private boolean vodCatalogComplete = false;
    private boolean seriesCatalogComplete = false;
    private boolean vodCatalogLoading = false;
    private boolean seriesCatalogLoading = false;
    // Internet Archive (1.5.0, source gratuite uniquement) : pages
    // bornées chargées à la demande dans Films/Séries, signature
    // recherche+tri+année pour ne recharger que si elle change,
    // génération pour ignorer les réponses d'une source quittée.
    private int iaFilmsPage = 0;
    private int iaFilmsTotal = -1;
    private String iaFilmsSignature = "";
    private boolean iaFilmsLoading = false;
    private int iaSeriesPage = 0;
    private int iaSeriesTotal = -1;
    private String iaSeriesSignature = "";
    private boolean iaSeriesLoading = false;
    private int iaGeneration = 0;
    private int lastFilteredTotal = 0;
    /** Épisodes/parties Internet Archive déjà résolus, par item. */
    private final Map<String, List<Channel>> iaFilesCache = new HashMap<>();
    private Map<String, Channel> channelByKey = new HashMap<>();
    private Epg epg;
    private String tab = "direct"; // direct | films | series | replay | favoris | recents | adultes
    private Button replayTabButton;
    private Button moreButton;
    private int displayLimit = PAGE_SIZE;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    /** Échecs affiches avec réessai (1.6.37) : jamais
     *  définitifs en session, délai par raison/essai
     *  (PosterPolicy.retryDelayMs), re-scan visible. */
    private static final class PosterFailure {
        int attempts;
        long nextRetryMs;
        String reason = "";
    }
    private final Map<String, PosterFailure> logoFailures =
            java.util.Collections.synchronizedMap(
                    new HashMap<>());
    /** Compteurs affiches journal sanitisé (sans URL). */
    private final java.util.concurrent.atomic.AtomicLong
            posterRequested = new java.util.concurrent
                    .atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong
            posterMemoryHits = new java.util.concurrent
                    .atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong
            posterDiskHits = new java.util.concurrent
                    .atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong
            posterNetworkOk = new java.util.concurrent
                    .atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong
            posterDeferred = new java.util.concurrent
                    .atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong
            posterRetries = new java.util.concurrent
                    .atomic.AtomicLong();
    private final Map<String, Long> posterFailuresByReason =
            java.util.Collections.synchronizedMap(
                    new HashMap<>());
    private final java.util.concurrent.atomic.AtomicLong
            posterFinished = new java.util.concurrent
                    .atomic.AtomicLong();
    private String category = "";
    private String query = "";
    // 1.6.41 : PIN déverrouillé pour la session (jamais persisté),
    // sauvegarde en attente de choix de fichier, rappels déjà
    // signalés cette session.
    private boolean parentalUnlockedSession = false;
    // 1.6.45 : onglet Chaînes adultes déverrouillé seulement
    // tant qu'on y reste (jamais persisté, reverrouillé en
    // quittant l'onglet) ; pastille RAM activable.
    private boolean adultUnlockedSession = false;
    private TextView ramOverlay;
    private final Handler ramHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable ramTicker = new Runnable() {
        @Override
        public void run() {
            updateRamOverlay();
            if (ramOverlayEnabled() && activityResumed) {
                ramHandler.postDelayed(this, 1000L);
            }
        }
    };
    private String pendingBackupEncrypted = "";
    private String pendingRestoreEncrypted = "";
    private int guideWindowStart = -1;
    // 1.6.42 : grille EPG 2D (page/décalage horaire bornés),
    // étoile Direct au focus D-pad explicite, appui long OK,
    // apprentissage touche Favori, appui long alimentation.
    private int guideGridPage = -1;
    private int guideGridShiftSlots = 0;
    private int directStarFocusPos = -1;
    private long okDownMs = 0;
    private boolean okLongHandled = false;
    private boolean learnFavoriteKey = false;
    // Appui long alimentation (post-1.6.43) : minuteur +
    // ACTION_UP (RemoteKeys.PowerLongPress), apprentissage
    // séparé power_key_code. L'apprentissage Favori
    // ci-dessus est inchangé.
    private boolean learnPowerKey = false;
    private final RemoteKeys.PowerLongPress powerLongPress =
            new RemoteKeys.PowerLongPress();
    private final Handler powerHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable powerTimer = () -> {
        if (powerLongPress.onTimer(System.currentTimeMillis())
                == RemoteKeys.PowerAction.OPEN_MENU) {
            showAppControlDialog();
        }
    };
    private final java.util.Set<String> remindersShown =
            new java.util.HashSet<>();
    private String sortFilms = CatalogFilter.SORT_DEFAULT;
    private String sortSeries = CatalogFilter.SORT_DEFAULT;
    private int yearFilms = CatalogFilter.YEAR_ALL;
    private int yearSeries = CatalogFilter.YEAR_ALL;
    private boolean updatingCatalogControls = false;
    private final List<Integer> yearOptionValues = new ArrayList<>();

    private TextView titleView;
    private TextView sourceView;
    private TextView statusView;
    private ProgressBar progress;
    private ListView listView;
    private Button categoryButton;
    private EditText searchField;
    private Button clearSearchButton;
    private LinearLayout catalogFiltersLayout;
    private Button sortButton;
    private Button yearButton;
    /** Filtre « Favoris seulement » (1.6.20), par section. */
    private Button favoritesFilterButton;
    private Button previewFavoriteButton;
    private Button heroFavoriteButton;
    private Channel heroChannel;
    private boolean preserveCatalogScrollOnce;
    private TextView resultCountView;
    // Chargement catalogue en arrière-plan (1.6.7 / 1.7.4) :
    // progression par section Direct/Films/Séries, cache local
    // chiffré affiché tout de suite puis actualisé. Données
    // seulement : les affiches restent paresseuses.
    private CatalogCache catalogCache;
    /** Écritures cache sérialisées : un snapshot partiel par
     *  section (1.6.32) ne peut pas être écrasé par un
     *  snapshot plus ancien terminé après lui. */
    private final ExecutorService catalogCacheIo =
            Executors.newSingleThreadExecutor();
    private final CatalogLoadProgress catalogProgress =
            new CatalogLoadProgress();
    private LinearLayout loadProgressLayout;
    private TextView loadProgressLabel;
    private boolean genericLoading;
    private boolean catalogFromCache;
    /** Reprise rapide : Films/Séries du cache doivent quand même
     *  être réactualisés en arrière-plan (pas sautés comme
     *  « déjà complets »). */
    private boolean forceSectionRefresh;
    // Écran de chargement bloquant (1.6.8 / 1.7.5) : tant que
    // Direct/Films/Séries ne sont pas terminés, l'interface
    // principale est inaccessible (D-pad et tactile ignorés,
    // aucun aperçu) — interagir pendant le chargement faisait
    // ramer, voire quitter, le Formuler Z10 SE. Retour annule
    // proprement (catalogue de repli ou sortie). Voir
    // CatalogLoadGate.
    private final CatalogLoadGate loadGate = new CatalogLoadGate();
    private FrameLayout loadingOverlay;
    private LinearLayout loadingBox;
    private LinearLayout loadingActionsTop;
    private LinearLayout loadingActionsBottom;
    private TextView loadingTitle;
    private TextView loadingSections;
    private TextView loadingDetail;
    private TextView loadingNote;
    private ProgressBar loadingBar;
    // Deux barres distinctes (1.6.11 / 1.7.8) : connexion
    // animée indéterminée (sous-étape/essai/temps, pas de faux
    // pourcentage), puis catalogue en pourcentage réel.
    private TextView loadingConnectionLabel;
    private ProgressBar loadingConnectionBar;
    private TextView loadingCatalogLabel;
    // Accès MAJ/sources dès l'écran connexion (1.6.12) :
    // indépendants du catalogue et de la connexion source.
    private Button loadingUpdateButton;
    private Button loadingSourcesButton;
    private Button loadingCancelButton;
    // 1.6.31 : secours + journal visibles dès l'écran
    // connexion, sans attendre la fin ni passer par les
    // réglages. Secours = connexion directe séquentielle,
    // sans lecture du cache ni actualisation arrière-plan.
    private Button loadingRescueButton;
    private Button loadingJournalButton;
    // Garde-fou global (1.6.30) : jamais d'écran connexion
    // infini. Voir LoadWatchdog (connexion 15 s, total 240 s,
    // section 150 s, lecture cache 90 s) puis déblocage avec
    // cache conservé + Réessayer/Utiliser le cache/Sources.
    private final Handler loadWatchdogHandler =
            new Handler(Looper.getMainLooper());
    private Runnable loadWatchdogTask;
    private int loadWatchdogGeneration = -1;
    private long loadWatchdogStartedMs;
    private long loadWatchdogTotalMs;
    // 1.6.31 : budgets par phase (cache / connexion /
    // catalogue), chacun démarrant à sa phase. Avant, le
    // budget connexion de 15 s démarrait avant la lecture
    // du cache : un cache lent sur Formuler le consommait
    // et le watchdog annulait l'authentification à peine
    // commencée, puis Réessayer relisait le cache (boucle).
    private String loadWatchdogPhase = "";
    private long loadWatchdogPhaseStartedMs;
    private long loadWatchdogPhaseLimitMs;
    private Runnable loadWatchdogRetry;
    /** Chargements réellement en cours de cette activité
     *  (principal + sections) : jamais deux propriétaires à
     *  la fois (panneau souvent limité à 1 connexion). */
    private final java.util.concurrent.atomic.AtomicInteger
            networkLoadsInFlight =
                    new java.util.concurrent.atomic.AtomicInteger();
    // 1.6.35 : propriétaire global du chargement, toutes
    // activités confondues, à abandon forcé. Avant, un fil
    // annulé/watchdog restait propriétaire jusqu'à sa fin
    // réelle et toute demande suivante attendait ce zombie
    // (journal Formuler 1.6.34). Désormais annulation,
    // watchdog, secours et sortie abandonnent le handle,
    // interrompent le fil, ferment les sockets et libèrent
    // la porte fournisseur : la reprise est immédiate, sur
    // un fil neuf, et la fin tardive du zombie ne libère
    // rien. Voir LoadCoordinator.
    private static final LoadCoordinator GLOBAL_LOAD =
            new LoadCoordinator();
    private volatile LoadCoordinator.Handle currentLoadHandle;
    /** Source du chargement en cours (état de session persisté). */
    private volatile Source loadingSessionSource;
    /** Dernier code HTTP / Retry-After par section (journal et
     *  refroidissement persisté, sanitisés). */
    private final int[] catalogLastHttp = {-1, -1, -1};
    private final long[] catalogLastRetryAfterMs = {0, 0, 0};
    /** Écriture cache par section (1.6.34) : coalescence par
     *  section — le dernier snapshot de chaque section
     *  compte, une section n'en écrase jamais une autre en
     *  attente, et chacune est persistée immédiatement dès
     *  qu'elle est chargée (chunks bornés, voir CatalogCache). */
    private final CatalogCacheCodec.Snapshot[]
            pendingCacheSnapshots =
            new CatalogCacheCodec.Snapshot[
                    CatalogCacheCodec.SECTIONS];
    private boolean cacheWriteRunning;
    /** Marqueur de session (1.6.34) : fermeture précédente
     *  propre/brutale, dernière phase, écriture cache en
     *  cours — journalisé sanitisé à la réouverture. */
    private SessionMarker sessionMarker;
    private final Object sessionMarkerLock = new Object();
    private volatile boolean cacheReadPhase;
    private Runnable pendingLoadFailureDialog;
    /** Dernier échec Films/Séries : pas de réessai automatique
     *  (onglet/rendu/recherche) avant refroidissement. */
    private volatile long liveSectionFailureMs;
    private volatile long vodSectionFailureMs;
    private volatile long seriesSectionFailureMs;
    // Progression réelle intra-section (1.6.9 / 1.7.6) : étape,
    // essai, octets reçus, entrées lues, relus chaque seconde par
    // le minuteur d'écran. Un serveur muet ne fige plus l'écran à
    // « 0 % » : le temps écoulé et les réessais sont visibles, et
    // chaque requête catalogue est bornée (CatalogFetch).
    private final CatalogFetch.LiveProgress[] catalogLive = {
            new CatalogFetch.LiveProgress(),
            new CatalogFetch.LiveProgress(),
            new CatalogFetch.LiveProgress()};
    /** Dernier échec sanitisé par section (message utilisateur). */
    private final String[] catalogErrorDetail = {"", "", ""};
    // Séquence stricte (1.6.10 / 1.7.7) : étape 1 « Connexion à
    // la source… » vérifiée, étape 2 catalogue seulement si elle
    // réussit. Aucune requête catalogue, aucun aperçu avant.
    private volatile boolean connectionPhase;
    private volatile String connectionType = "";
    private volatile long connectionStartedMs;
    // Durées par étape connexion (1.6.36, journal sanitisé
    // connexion-durees) : demande, cache, auth, sections.
    private volatile long loadRequestedMs;
    private volatile long loadCacheMs = -1L;
    private volatile long loadAuthMs = -1L;
    private final long[] loadSectionMs = {-1L, -1L, -1L};
    private volatile String connectionDetail = "";
    private final Handler catalogTickerHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable catalogTicker = new Runnable() {
        @Override
        public void run() {
            try {
                syncLiveProgress();
                renderLoadProgress();
            } catch (Throwable e) {
                journalStartup("progression-connexion", e);
            }
            if (loadGate.isBlocking()
                    || (catalogProgress.isActive()
                            && !catalogProgress.isComplete())) {
                catalogTickerHandler.postDelayed(this, 1000);
            }
        }
    };
    /** Journal sanitisé des réessais/échecs catalogue : section,
     *  étape, essai, durée, type d'erreur, code HTTP. Jamais
     *  d'URL, d'adresse de serveur ni d'identifiant. */
    private final CatalogFetch.Listener catalogFetchListener =
            new CatalogFetch.Listener() {
                @Override
                public void onRetry(String section, String stage,
                                    int attempt, int maxAttempts,
                                    long durationMs, Throwable error,
                                    long nextDelayMs) {
                    journalCatalog(CatalogFetch.logLine("reessai",
                            section, stage, attempt, maxAttempts,
                            durationMs, error));
                }

                @Override
                public void onFailure(String section, String stage,
                                      int attempts, long durationMs,
                                      Throwable error) {
                    journalCatalog(CatalogFetch.logLine("echec",
                            section, stage, attempts, attempts,
                            durationMs, error));
                    int index = sectionIndex(section);
                    if (index >= 0) {
                        catalogLastHttp[index] =
                                CatalogFetch.httpCodeOf(error);
                        catalogLastRetryAfterMs[index] =
                                CatalogFetch.retryAfterMsOf(error);
                    }
                    if (index >= 0) {
                        catalogErrorDetail[index] =
                                CatalogFetch.userMessage(section, stage,
                                        attempts, durationMs, error);
                    }
                }

                @Override
                public void onStep(String section, String request,
                                   int httpStatus, long bytes,
                                   int count, long durationMs,
                                   Throwable error) {
                    // Section exacte + requête exacte en échec
                    // ou en succès, sanitisées (1.6.32) :
                    // ex. section=Direct requete=get_live_streams
                    journalCatalog(CatalogFetch.stepLogLine(
                            section, request, httpStatus, bytes,
                            count, durationMs, error));
                    int index = sectionIndex(section);
                    if (index >= 0 && httpStatus > 0) {
                        catalogLastHttp[index] = httpStatus;
                        catalogLastRetryAfterMs[index] =
                                CatalogFetch.retryAfterMsOf(error);
                    }
                }
            };
    private boolean pendingUpdateCheck;
    /** EPG (1.6.43) : état explicite + replanification
     *  bornée avec backoff (voir EpgLoadPolicy). Avant, un
     *  seul essai différé de 15 s était abandonné
     *  définitivement si l'aperçu jouait / réseau occupé /
     *  refroidissement / arrière-plan, et les chemins cache
     *  seul et catalogue en mémoire ne planifiaient rien :
     *  guide vide sans réessai. */
    private final Handler epgHandler =
            new Handler(Looper.getMainLooper());
    private Runnable epgScheduledTask;
    private int epgState = EpgLoadPolicy.ABSENT;
    private String epgStateSourceId = "";
    private int epgDeferAttempts;
    private long epgLastAttemptMs;
    private boolean epgLoadInFlight;
    /** Guide déclaré dans l'en-tête M3U (x-tvg-url), mémoire
     *  seule, jamais journalisé ni persisté tel quel. */
    private String epgDiscoveredUrl = "";
    /** Direct complet confirmé (réseau ou section cache
     *  validée) : condition de l'ajout auto groupes HD. */
    private boolean liveCatalogComplete;
    private boolean favoriteGroupsAutoRunning;
    /** Dialogue guide ouvert, rafraîchi quand l'EPG arrive. */
    private AlertDialog openGuideDialog;
    private String openGuideKind = "";
    private Channel openGuideChannel;
    private boolean openGuideAwaitingEpg;
    private LinearLayout emptyLayout;
    private LinearLayout mainLayout;
    private final List<Button> tabButtons = new ArrayList<>();
    private ChannelAdapter adapter;
    private List<Channel> displayed = new ArrayList<>();

    // Refonte affichage (1.6.5 personnel / 1.7.2 store) : aperçu
    // vidéo Direct (liste à gauche, aperçu à droite ; aperçu en
    // haut sur écran étroit) et rangées d'affiches Films/Séries.
    // 1.6.36 : aperçu plus réactif au zap liste (900 -> 550 ms),
    // toujours anti-rebond : aucun flux intermédiaire en défilement rapide.
    private static final long PREVIEW_DELAY_MS = 550;
    private LinearLayout directLayout;
    private LinearLayout previewPanel;
    private PlayerView previewView;
    private TextView previewTitle;
    private TextView previewMeta;
    private TextView previewStatus;
    private ImageView previewLogo;
    private ExoPlayer previewPlayer;
    private Player.Listener previewListener;
    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingPreview;
    private Channel previewChannel;
    private String previewStartedKey = "";
    private String previewFailedKey = "";
    private boolean previewTriedAlt;
    // Image figée aperçu Direct (post-1.6.43, Z8 Pro /
    // Z+ Neo / Z10 SE) : même politique que le plein écran,
    // tick 2 s, compteur frames décodeur, aucune allocation
    // par frame. Récupération bornée : réattache, relance
    // même flux 1 fois (ancien fermé d'abord), sinon aperçu
    // arrêté proprement, liste utilisable.
    private final VideoSurfacePolicy.Tracker previewSurface =
            new VideoSurfacePolicy.Tracker();
    private VideoSurfacePolicy.VideoState previewVideoState =
            VideoSurfacePolicy.VideoState.UNKNOWN;
    private String previewCurrentUrl = "";
    private boolean previewKeepSurfacePhase;
    private final Runnable previewWatchdogTick = new Runnable() {
        @Override
        public void run() {
            if (observePreviewSurface()) {
                previewHandler.postDelayed(this,
                        PlayerWatchdog.TICK_MS);
            }
        }
    };
    private int directSelectedPos = -1;
    private Boolean lastWideLayout;
    private LinearLayout headerLayout;
    // Mise en page smartphone (1.6.11 / 1.7.8) : barre basse
    // fixe, en-tête compact, recherche repliable, pas de grande
    // affiche fixe. Voir PhoneLayout. Boîtier/TV inchangés.
    private LinearLayout headerButtonsLayout;
    private LinearLayout phoneHeaderActions;
    private Button phoneSearchButton;
    private LinearLayout bottomNavLayout;
    private final List<Button> bottomNavButtons = new ArrayList<>();
    private Button bottomReplayButton;
    private HorizontalScrollView filtersScroll;
    private LinearLayout filtersRow;
    private boolean phoneSearchOpen;
    private boolean replayAvailable;
    // Insets barres système (1.6.15 / 1.7.12) : racine de
    // l'écran principal, pour redemander les insets après
    // rotation (navigation gestuelle ou 3 boutons).
    private View rootLayout;
    private LinearLayout sideMenu;
    private View sideMenuScrim;
    private final List<Button> sideMenuButtons = new ArrayList<>();
    private final List<String> sideMenuKeys = new ArrayList<>();
    /** Focus à restaurer à la fermeture du menu latéral. */
    private View sideMenuPreviousFocus;
    private LinearLayout searchRowLayout;
    private LinearLayout tabsLayout;
    private LinearLayout heroLayout;
    private LinearLayout catalogLayout;
    private ScrollView catalogScroll;
    private LinearLayout catalogRowsLayout;
    private ImageView heroPoster;
    private TextView heroTitle;
    private TextView heroMeta;
    private String catalogFocusedKey = "";
    private boolean focusCatalogOnNextBuild;
    // Position exacte Films/Séries (1.6.37 / 1.7.34) :
    // snapshot par onglet (rangée, item, focus, recherche/
    // catégorie/tri/année/favoris, scrolls), restauré au
    // retour fiche/favori/lecture et à toute reconstruction
    // à paramètres inchangés. Voir CatalogPosition.
    private final Map<String, CatalogPosition> catalogPositions =
            new HashMap<>();
    private int catalogFocusedItem = -1;
    private String catalogFocusedRowTitle = "";
    private boolean restoringCatalogPosition;
    private boolean buildingCatalogRows;
    private int catalogDialogOpen;
    // Anti-blocage catalogue inactif (1.6.42) : reprise sans
    // reconstruction si l'écran Films/Séries construit est
    // déjà à jour, timers/affiches en pause hors premier
    // plan, watchdogs liste/images. Voir IdleCatalogPolicy.
    private boolean playerReturnPending;
    private long pausedAtMs;
    private long lastReminderCheckMs;
    private boolean catalogUiBuilt;
    private String catalogUiKey = "";
    private int lastConfigWidthDp;
    private int lastConfigHeightDp;
    private int lastConfigOrientation;
    private int lastAppliedListGeneration = -1;
    private String listWatchdogRetriedKey = "";
    private long listWatchdogRetriedAtMs;
    // Ouverture chaîne après longue inactivité (1.6.42).
    private long lastInteractionMs;
    private boolean longIdlePending;
    private boolean playerLaunchInFlight;
    /** Snapshot gelé pendant fiche/favori (1.6.38). */
    private CatalogPosition frozenCatalogPosition;
    private boolean activityResumed;

    private String pendingM3uContent = "";
    private TextView pendingM3uLabel;

    // Écran séries 1.4.0 : dernière saison/position ouverte, pour
    // revenir à la même saison après lecture si le dialogue se rouvre.
    // Vérificateur de mise à jour GitHub (1.6.1).
    private boolean updateChecking = false;
    private volatile boolean updateDownloadCancelled = false;
    /** APK téléchargé en attente d'autorisation d'installation. */
    private File pendingUpdateApk;

    private String lastSeriesKey = "";
    private int lastSeasonNumber = SeriesSeasons.UNKNOWN;
    private int lastEpisodeScrollPos = 0;
    private int lastEpisodeScrollTop = 0;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        installCrashJournal();
        // Fermeture précédente (1.6.34) : propre, crash, OOM ou
        // processus tué, dernière phase et écriture cache en
        // cours — journal sanitisé avant tout chargement.
        journalPreviousSession();
        try {
            posterPolicy = detectPosterPolicy();
        } catch (Throwable e) {
            // Détection impossible = doute = appareil faible.
            posterPolicy = PosterPolicy.light();
            journalStartup("detection-appareil", e);
        }
        logoCache = new LruCache<String, Bitmap>(
                posterPolicy.memoryCacheBytes) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        // File courte bornée : 1 téléchargement simultané et 16 en
        // attente en mode léger boîtier, 2/32 sinon (avant : 2/48
        // pour les 180 affiches lancées d'un coup).
        // 1.6.36 : file prioritaire bornée (focus > visibles
        // > marge), concurrence adaptative PosterPolicy
        // (2 léger / 3 sinon), pause réseau pendant
        // catalogue/aperçu/lecture (fetchAndDecode diffère
        // sans occuper un fil, cache disque toujours libre).
        logoIo = new java.util.concurrent.ThreadPoolExecutor(
                posterPolicy.threads, posterPolicy.threads, 30,
                java.util.concurrent.TimeUnit.SECONDS,
                new java.util.concurrent.PriorityBlockingQueue<>(),
                (task, executor) -> {
                    if (task instanceof ImageRequest) {
                        ImageRequest dropped = (ImageRequest) task;
                        imageInFlight.remove(dropped.cacheKey);
                        for (PosterSlot slot : dropped.slots) {
                            slot.requested = false;
                        }
                    }
                });
        try {
            Configuration startConfig =
                    getResources().getConfiguration();
            lastConfigWidthDp = startConfig.screenWidthDp;
            lastConfigHeightDp = startConfig.screenHeightDp;
            lastConfigOrientation = startConfig.orientation;
        } catch (Throwable ignored) {
        }
        try {
            store = new Store(this);
            catalogCache = new CatalogCache(this);
            catalogCache.setJournal(this::journalCatalog);
            StalkerClient.setJournal(this::journalCatalog);
            sortFilms = store.catalogSort("films");
            sortSeries = store.catalogSort("series");
            // Défaut 1.6.42 (une fois) : l'ancien défaut
            // « Derniers ajouts » devient « Sortie récente »
            // (dernier sorti d'abord par catégorie). Un tri
            // différent choisi par l'utilisateur est conservé ;
            // après migration, re-choisir Ajout récent reste
            // possible et persistant.
            if (store.intPref("sort_release_default_1642", 0) == 0) {
                if (CatalogFilter.SORT_RECENT.equals(sortFilms)) {
                    sortFilms = CatalogFilter.SORT_DEFAULT;
                    store.setCatalogSort("films", sortFilms);
                }
                if (CatalogFilter.SORT_RECENT.equals(sortSeries)) {
                    sortSeries = CatalogFilter.SORT_DEFAULT;
                    store.setCatalogSort("series", sortSeries);
                }
                store.setIntPref("sort_release_default_1642", 1);
            }
            yearFilms = store.catalogYear("films");
            yearSeries = store.catalogYear("series");
            int theme = TvFeatures.clampTheme(
                    store.intPref("theme", 0));
            ACCENT = TvFeatures.themeAccent(theme);
            AMBER = TvFeatures.themeAmber(theme);
        } catch (Throwable e) {
            // Préférences/cache illisibles : valeurs par défaut,
            // jamais de fermeture au démarrage (boîtier faible).
            journalStartup("init-stockage", e);
            if (store == null) {
                try { store = new Store(this); }
                catch (Throwable ignored) {}
            }
            if (catalogCache == null) {
                try {
                    catalogCache = new CatalogCache(this);
                    catalogCache.setJournal(this::journalCatalog);
                }
                catch (Throwable ignored) {}
            }
        }
        try {
            buildUi();
        } catch (Throwable e) {
            // 1.6.13 : jamais de fermeture immédiate smartphone.
            journalStartup("build-ui", e);
            try {
                buildMinimalUi();
            } catch (Throwable minimalError) {
                journalStartup("build-ui-minimal", minimalError);
                TextView fallback = new TextView(this);
                fallback.setText("Donbonbon TV\n"
                        + "Démarrage simplifié impossible. "
                        + "Ferme puis rouvre l'application, "
                        + "ou réinstalle la dernière version.");
                fallback.setTextColor(TEXT);
                fallback.setBackground(appBackground());
                fallback.setPadding(dp(24), dp(24), dp(24), dp(24));
                installSystemBarInsets(fallback, dp(24));
                mainLayout = null;
                emptyLayout = null;
                setContentView(fallback);
            }
        }
        showCrashJournalIfAny();
        try {
            reloadSourcesAndLoad();
        } catch (Throwable e) {
            journalStartup("demarrage-sources", e);
            try {
                if (emptyLayout != null) {
                    emptyLayout.setVisibility(View.VISIBLE);
                }
                if (mainLayout != null
                        && mainLayout != emptyLayout) {
                    mainLayout.setVisibility(View.GONE);
                }
            } catch (Throwable ignored) {}
        }
        // Vérification de mise à jour différée (1.6.13) : jamais
        // en concurrence avec le démarrage/connexion catalogue.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try { checkForUpdate(false); }
            catch (Throwable e) { journalStartup("maj-differee", e); }
        }, 5000);
    }

    /** Écran minimal de secours si la construction UI échoue. */
    private void buildMinimalUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.setBackground(appBackground());
        root.addView(brandHero(true));
        TextView msg = makeLabel("Démarrage simplifié. "
                + "Ouvre Mes sources ou vérifie les mises à jour.", 15, MUTED);
        msg.setGravity(Gravity.CENTER);
        root.addView(msg);
        Button sources = makeButton("Mes sources");
        sources.setOnClickListener(v -> showSourcesDialog());
        root.addView(sources);
        Button update = makeButton("Vérifier les mises à jour");
        update.setOnClickListener(v -> checkForUpdate(true));
        root.addView(update);
        installSystemBarInsets(root, dp(24));
        mainLayout = root;
        emptyLayout = root;
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        startRamOverlayIfEnabled();
        consumePendingMainMenu();
        // Thème changé depuis Paramètres : recreate() a
        // fermé les dialogues, rouvrir à la même position.
        if (store != null) {
            int reopen = store.intPref("reopen_settings_pos", 0);
            if (reopen > 0) {
                store.setIntPref("reopen_settings_pos", 0);
                settingsPosition = reopen - 1;
                new Handler(Looper.getMainLooper()).postDelayed(
                        () -> {
                            if (!loadGate.isBlocking()) {
                                showSettingsDialog();
                                showThemeDialog();
                            }
                        }, 350L);
            }
        }
        // Anti-blocage (1.6.42) : favoris/récents relus (le
        // lecteur écrit via sa propre instance), mais un
        // simple réveil après inactivité (TV/HDMI/dialogue
        // système) ne reconstruit PAS Films/Séries déjà
        // affichés : rangées, affiches, position exacte et
        // focus restent tels quels, aucun rescan catalogue,
        // aucune reconnexion (1 connexion). Reconstruction
        // seulement si paramètres changés, favoris/récents
        // changés ou retour du lecteur.
        long stampBefore = favoritesRecentsStamp();
        if (store != null) store.reloadFavoritesRecents();
        boolean dataChanged =
                stampBefore != favoritesRecentsStamp();
        boolean returningPlayer = playerReturnPending;
        playerReturnPending = false;
        playerLaunchInFlight = false;
        PlaylistHolder.freshSingleAttempt = false;
        if (pausedAtMs > 0 && IdleCatalogPolicy
                .longIdleBeforeOpen(0,
                        System.currentTimeMillis() - pausedAtMs,
                        System.currentTimeMillis())) {
            longIdlePending = true;
        }
        pausedAtMs = 0;
        if (!loadGate.isBlocking()) {
            try {
                boolean sameParams = catalogUiBuilt
                        && catalogUiKey.equals(
                                currentCatalogUiKey());
                if (IdleCatalogPolicy.resumeNeedsRefresh(
                        isCatalogTab(), sameParams,
                        dataChanged, returningPlayer)) {
                    refreshList();
                } else if (isCatalogTab()) {
                    // Écran conservé : focus récupéré s'il a
                    // été perdu pendant la veille (carte
                    // recyclée/null = D-pad mort), puis un
                    // seul scan d'affiches visibles.
                    ensureCatalogFocusAfterResume();
                } else if ("direct".equals(tab)) {
                    // Direct : aperçu relancé (arrêté en
                    // onPause), liste non reconstruite.
                    schedulePreviewForSelection();
                }
                schedulePosterScan();
            } catch (Throwable e) {
                journalStartup("reprise", e);
            }
        }
        checkWatchlistReminders();
        // Retour premier plan (pause, plein écran, veille) :
        // si le guide n'est toujours pas chargé pour la
        // source active, replanifier (borné, jamais pendant
        // un chargement catalogue : le report s'en charge).
        ensureEpgLoaded("reprise", false,
                EpgLoadPolicy.INITIAL_DELAY_MS);
        if (pendingLoadFailureDialog != null) {
            Runnable pending = pendingLoadFailureDialog;
            pendingLoadFailureDialog = null;
            pending.run();
        }
        // Retour des réglages « installer des apps inconnues » : 
        // si l'autorisation vient d'être accordée, lancer l'installeur.
        try {
            if (pendingUpdateApk != null && canInstallPackages()) {
                File apk = pendingUpdateApk;
                pendingUpdateApk = null;
                launchUpdateInstaller(apk);
            }
        } catch (Throwable e) {
            journalStartup("reprise-installeur", e);
        }
    }

    /** Empreinte favoris/récents de la source active. */
    private long favoritesRecentsStamp() {
        if (store == null) return 0L;
        try {
            return entriesStamp(store.favoritesForSource(
                    activeSourceId())) * 31L
                    + entriesStamp(store.recentsForSource(
                            activeSourceId()));
        } catch (Throwable e) {
            return 0L;
        }
    }

    /** Clé de l'écran catalogue construit (paramètres +
     *  identité/taille du catalogue de l'onglet). */
    private String currentCatalogUiKey() {
        List<Channel> base = "series".equals(tab) ? series : vod;
        return tab + "|" + category + "|" + query + "|"
                + currentSort() + "|" + currentYear() + "|"
                + favoritesOnlyCurrent() + "|"
                + System.identityHashCode(base) + "|"
                + base.size() + "|" + activeSourceId();
    }

    /** Focus D-pad récupéré après veille si perdu/invisible :
     *  position exacte d'abord, sinon carte focalisée connue,
     *  sinon première carte construite. Jamais de rebuild. */
    private void ensureCatalogFocusAfterResume() {
        View focused = getCurrentFocus();
        if (focused != null && focused.isShown()) return;
        if (restoreCatalogFocus()) return;
        View card = catalogCardByKey.get(catalogFocusedKey);
        if (card != null && card.isShown()) {
            card.requestFocus();
            return;
        }
        for (CatalogRowState st : catalogRowStates) {
            if (!st.built || st.row.items.isEmpty()) continue;
            View first = catalogCardAt(st, 0);
            if (first != null) {
                first.requestFocus();
                return;
            }
        }
    }

    @Override
    protected void onPause() {
        ramHandler.removeCallbacks(ramTicker);
        powerHandler.removeCallbacks(powerTimer);
        powerLongPress.cancel();
        // Position exacte avant lecture plein écran (1.6.37).
        captureCatalogPosition();
        journalPosterStats();
        activityResumed = false;
        pausedAtMs = System.currentTimeMillis();
        // Pause longue : le report EPG est annulé, l'état
        // repasse absent (pas échec) ; onResume replanifie.
        if (epgScheduledTask != null) {
            cancelScheduledEpg();
            if (epgState == EpgLoadPolicy.SCHEDULED) {
                epgState = EpgLoadPolicy.ABSENT;
            }
            journalCatalog("epg differe raison=pause"
                    + " replanifie=au-retour");
        }
        // Anti-blocage (1.6.42) : aucun timer d'affiche,
        // retry, hero ou recherche ne continue écran éteint /
        // app en arrière-plan ; les demandes d'image pas
        // encore commencées sont retirées de la file (les
        // cartes redemanderont les visibles au retour, un
        // seul scan). Les téléchargements commencés finissent
        // bornés dans le cache, sans relancer de scan.
        posterHandler.removeCallbacksAndMessages(null);
        posterScanScheduled = false;
        posterRetryScheduledAt = 0;
        pendingHeroRender = null;
        searchHandler.removeCallbacksAndMessages(null);
        cancelQueuedPosterRequests();
        // Une seule connexion flux à la fois : l'aperçu s'arrête dès
        // que l'écran n'est plus au premier plan (plein écran,
        // dialogue système, autre app). Il repart au retour via
        // refreshList() dans onResume(), après le délai anti-rebond.
        try { stopPreview(); }
        catch (Throwable e) { journalStartup("pause-apercu", e); }
        super.onPause();
    }

    /** Retire de la file les images pas encore commencées
     *  et réarme leurs cartes (reprise = visibles seules). */
    private void cancelQueuedPosterRequests() {
        if (logoIo == null) return;
        for (ImageRequest request
                : new ArrayList<>(imageInFlight.values())) {
            if (request.started) continue;
            if (logoIo.remove(request)) {
                imageInFlight.remove(request.cacheKey);
                for (PosterSlot slot : request.slots) {
                    slot.requested = false;
                }
            }
        }
    }

    /** Mode léger affiches : RAM faible + écran TV compact ou
     *  leanback, ou appareil low-RAM déclaré par Android. */
    private PosterPolicy detectPosterPolicy() {
        long totalRam = 0;
        int memoryClass = 0;
        boolean lowRam = false;
        ActivityManager am =
                getSystemService(ActivityManager.class);
        if (am != null) {
            memoryClass = am.getMemoryClass();
            lowRam = am.isLowRamDevice();
            ActivityManager.MemoryInfo info =
                    new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            totalRam = info.totalMem;
        }
        deviceTotalRamBytes = totalRam;
        deviceMemoryClassMb = memoryClass;
        Configuration c = getResources().getConfiguration();
        boolean compact = CatalogLayout.forScreen(
                c.screenWidthDp, c.screenHeightDp).compact;
        boolean leanback = getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_LEANBACK);
        return PosterPolicy.forDevice(totalRam, memoryClass, lowRam,
                compact, leanback);
    }

    @Override
    protected void onDestroy() {
        powerHandler.removeCallbacks(powerTimer);
        powerLongPress.cancel();
        try {
            // 1.6.33 : sortie = annulation réelle du chargement,
            // fermeture de tous les sockets HTTP (libère la
            // session fournisseur) et arrêt des fils réseau.
            // Avant, l'ancien fil continuait dans le processus
            // et la réouverture ouvrait une connexion parallèle.
            loadGate.cancel();
            // 1.6.35 : abandon immédiat du fil de chargement
            // (interruption + sockets + porte fournisseur) :
            // la réouverture ne peut pas hériter d'un zombie.
            abandonCurrentLoad("sortie");
            io.shutdownNow();
            cancelScheduledEpg();
            epgIo.shutdownNow();
            // 1.6.34 : attendre la fin réelle des écritures
            // cache par section (borné) avant de marquer la
            // sortie propre ; catalogCacheIo n'est jamais
            // arrêté, une écriture en retard finit si le
            // processus survit, et chaque section déjà validée
            // est de toute façon persistée.
            boolean cacheFlushed = flushCatalogCache(8_000L);
            journalCatalog("session evenement=sortie"
                    + " cache_valide=" + (cacheFlushed
                            ? "oui" : "non")
                    + " direct=" + live.size()
                    + " films=" + vod.size()
                    + " series=" + series.size());
            updateSessionMarker(SessionMarker.PHASE_SORTIE,
                    cacheFlushed, "-");
            stopCatalogTicker();
            if (logoIo != null) logoIo.shutdownNow();
            listGeneration.incrementAndGet();
            actorGeneration.incrementAndGet();
            epgGeneration.incrementAndGet();
            listIo.shutdownNow();
            epgIo.shutdownNow();
            stopPreview();
            if (previewPlayer != null) {
                previewPlayer.release();
                previewPlayer = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    /** Journal de plantage local lisible (sans URL ni identifiants),
     *  consultable dans Mes sources. */
    private void installCrashJournal() {
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                // Pile sanitisée (1.6.12) : classe d'erreur et
                // cadres de l'app seulement (classe/méthode/ligne),
                // jamais le message (peut contenir URL/identifiant).
                StringBuilder msg = new StringBuilder(error == null
                        ? "?" : error.getClass().getName());
                if (error != null && error.getCause() != null
                        && error.getCause() != error) {
                    msg.append("\ncause=")
                            .append(error.getCause().getClass()
                                    .getName());
                }
                if (error != null) {
                    int frames = 0;
                    for (StackTraceElement frame
                            : error.getStackTrace()) {
                        // Toutes les frames (classe/méthode/ligne
                        // seulement, jamais le message) : un crash
                        // framework (ex. LayoutParams) n'a aucune
                        // frame de l'app, il doit rester lisible.
                        msg.append("\n  ").append(
                                frame.getClassName()).append('.')
                                .append(frame.getMethodName())
                                .append(':').append(
                                        frame.getLineNumber());
                        if (++frames >= 12) break;
                    }
                }
                java.io.File f = new java.io.File(getFilesDir(),
                        "crash.txt");
                try (java.io.FileWriter w = new java.io.FileWriter(f)) {
                    w.write(new java.util.Date() + "\n" + msg
                            + "\n");
                }
                // Marqueur de session (1.6.34) : crash/OOM
                // distingué d'une sortie propre à la
                // réouverture, classe d'erreur seulement.
                synchronized (sessionMarkerLock) {
                    if (sessionMarker != null) {
                        sessionMarker.phase =
                                SessionMarker.PHASE_CRASH;
                        sessionMarker.cleanExit = false;
                        sessionMarker.crashClass = error == null
                                ? "-" : error.getClass()
                                        .getSimpleName();
                        sessionMarker.updatedMs =
                                System.currentTimeMillis();
                        writeSessionMarkerLocked();
                    }
                }
            } catch (Throwable ignored) {}
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    /** Journal du crash précédent, montré une fois au démarrage
     *  suivant (sanitisé : aucune URL ni identifiant) pour pouvoir
     *  le signaler, puis effacé. Jamais bloquant. */
    private void showCrashJournalIfAny() {
        try {
            java.io.File f = new java.io.File(getFilesDir(),
                    "crash.txt");
            if (!f.isFile() || f.length() == 0
                    || f.length() > 8192) return;
            String text = new String(java.nio.file.Files
                    .readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            showStyledDialog(new AlertDialog.Builder(this)
                    .setTitle("Fermeture précédente")
                    .setMessage("L'application s'était fermée "
                            + "brutalement. Détail technique "
                            + "(sans adresse ni identifiant) :\n\n"
                            + DiagnosticLog.sanitize(
                                    text.trim()))
                    .setPositiveButton("OK", null)
                    );
        } catch (Throwable ignored) {
        }
    }

    /** Journal sanitisé d'un échec non fatal de démarrage. */
    private void journalStartup(String where, Throwable error) {
        try {
            journalCatalog("demarrage " + where + " erreur="
                    + (error == null ? "-"
                            : error.getClass().getSimpleName()));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Boîtier faible : libérer affiches et aperçu dès la pression.
        if (logoCache != null) logoCache.evictAll();
        // Anti-blocage (1.6.42) : file d'images en attente et
        // cache de résultats liste libérés aussi, sans
        // reconstruire l'écran (les cartes visibles
        // redemanderont leurs affiches au prochain scan).
        cancelQueuedPosterRequests();
        synchronized (listResultCache) {
            listResultCache.clear();
        }
        if (level >= TRIM_MEMORY_RUNNING_LOW) stopPreview();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            onConfigurationChangedInternal(newConfig);
        } catch (Throwable e) {
            journalStartup("changement-configuration", e);
        }
    }

    private void onConfigurationChangedInternal(
            Configuration newConfig) {
        // Rotation sans recréation (configChanges du manifeste) :
        // basculer liste/aperçu côte à côte ou empilés.
        // Passage en paysage TV compact sur appareil faible :
        // activer le mode léger affiches (jamais l'inverse en
        // cours de session, les tailles de cache/fil restent
        // celles du démarrage).
        // Anti-blocage (1.6.42) : réveil HDMI/TV renotifiant
        // la même géométrie = aucun rebuild catalogue.
        if (IdleCatalogPolicy.sameGeometry(
                lastConfigWidthDp, lastConfigHeightDp,
                lastConfigOrientation,
                newConfig.screenWidthDp,
                newConfig.screenHeightDp,
                newConfig.orientation)
                && catalogUiBuilt) {
            if (rootLayout != null) {
                rootLayout.requestApplyInsets();
            }
            return;
        }
        lastConfigWidthDp = newConfig.screenWidthDp;
        lastConfigHeightDp = newConfig.screenHeightDp;
        lastConfigOrientation = newConfig.orientation;
        PosterPolicy detected = detectPosterPolicy();
        if (detected.light && !posterPolicy.light) {
            posterPolicy = detected;
        }
        lastWideLayout = null;
        applyLoadingLayout();
        // Rotation : la barre système peut changer de côté ou
        // de hauteur (3 boutons en paysage), redemander les
        // insets pour replacer la barre basse au-dessus.
        if (rootLayout != null) rootLayout.requestApplyInsets();
        applyPhoneChrome();
        refreshList();
    }

    // ------------------------------------------------------------------ UI

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setLetterSpacing(0.01f);
        b.setMinHeight(dp(44));
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        styleButton(b, false);
        b.setFocusable(true);
        // D-pad total (1.6.40) : focusable même en mode
        // tactile/souris (Formuler). Sans ceci, après un
        // usage souris, requestFocus() échoue et les flèches
        // ne naviguent plus (écran connexion, dialogues…).
        b.setFocusableInTouchMode(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private EditText makeField(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setBackground(topBarFieldBackground(false));
        e.setPadding(dp(18), dp(12), dp(18), dp(12));
        e.setSingleLine(true);
        e.setFocusable(true);
        e.setFocusableInTouchMode(true);
        if (password) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        e.setLayoutParams(lp);
        return e;
    }

    private TextView makeLabel(String text, float size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }


    // ------------------------------------------- Thème cinéma 1.6.39
    // Premium perceptible, pensé boîtier faible RAM : noir
    // chaud en dégradé statique + halo or en haut et voile
    // rouge discret en bas (3 couches pré-créées par écran,
    // jamais par carte), aucun flou, aucune animation, aucun
    // relayout au focus. Navigation/boutons/champs en pilules,
    // cartes à liseré bronze fin, ombre statique seulement sur
    // panneaux uniques et carte au focus, échelle visuelle
    // instantanée de la carte au focus (transform, pas de
    // mesure). Drawables d'état créés une fois par vue.
    // Focus D-pad : or franc + contour blanc épais, lisible
    // à 3 m comme sur smartphone.

    /** Fond d'écran : noir cinéma, halo or haut, rouge bas. */
    private LayerDrawable appBackground() {
        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF201409, BG, 0xFF000000});
        GradientDrawable halo = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x38E9B949, 0x00E9B949});
        GradientDrawable foot = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x2EC1272D, 0x00C1272D});
        LayerDrawable layers = new LayerDrawable(
                new android.graphics.drawable.Drawable[]{
                        base, halo, foot});
        layers.setLayerHeight(1, dp(190));
        layers.setLayerGravity(1, Gravity.TOP);
        layers.setLayerHeight(2, dp(150));
        layers.setLayerGravity(2, Gravity.BOTTOM);
        return layers;
    }

    /** Marque hero : badge lecture rouge cerclé or, nom en
     *  capitales espacées (TV en or), sous-titre cinéma.
     *  Vues uniques (accueil, connexion, menu, secours). */
    private LinearLayout brandHero(boolean centered) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(centered
                ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(10));
        TextView badge = new TextView(this);
        badge.setText("\u25B6");
        badge.setTextColor(TEXT);
        android.content.res.Configuration brandCfg =
                getResources().getConfiguration();
        int brandSmallest = brandCfg.smallestScreenWidthDp > 0
                ? brandCfg.smallestScreenWidthDp
                : brandCfg.screenWidthDp;
        badge.setTextSize(MobileLayoutPolicy.brandBadgeDp(
                centered, brandSmallest, brandCfg.fontScale)
                >= 72 ? 26 : 19);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable disc = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{RED, RED_DARK});
        disc.setShape(GradientDrawable.OVAL);
        disc.setStroke(dp(2), ACCENT);
        badge.setBackground(disc);
        int discDp = MobileLayoutPolicy.brandBadgeDp(
                centered, brandSmallest, brandCfg.fontScale);
        LinearLayout.LayoutParams badgeLp =
                new LinearLayout.LayoutParams(dp(discDp), dp(discDp));
        badgeLp.setMargins(0, 0, dp(14), 0);
        badge.setLayoutParams(badgeLp);
        badge.setFocusable(false);
        badge.setClickable(false);
        row.addView(badge);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(centered
                ? Gravity.CENTER_VERTICAL : Gravity.CENTER_VERTICAL);
        android.text.SpannableString name =
                new android.text.SpannableString("DONBONBON TV");
        name.setSpan(new android.text.style
                        .ForegroundColorSpan(ACCENT),
                10, 12, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextColor(TEXT);
        title.setTextSize(MobileLayoutPolicy.brandTitleSp(
                centered, brandSmallest, brandCfg.fontScale));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.05f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        TextView sub = makeLabel(
                "CIN\u00C9MA  \u2022  DIRECT  \u2022  S\u00C9RIES",
                MobileLayoutPolicy.brandSubtitleSp(
                        centered, brandSmallest,
                        brandCfg.fontScale), AMBER);
        sub.setTypeface(FONT_MEDIUM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setLetterSpacing(MobileLayoutPolicy
                .brandSubtitleSpacing(centered, brandSmallest,
                        brandCfg.fontScale));
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts);
        row.setContentDescription("Donbonbon TV");
        return row;
    }

    /** Panneau/carte : dégradé vertical léger + liseré. */
    private GradientDrawable panelBackground(int top, int bottom,
            int stroke, int strokeDp, int radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bottom});
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private GradientDrawable panelBackground() {
        return panelBackground(PANEL_HI, PANEL, LINE, 1, 14);
    }

    /** Affiche/logo en attente : placeholder dégradé arrondi. */
    private GradientDrawable posterPlaceholder() {
        return panelBackground(0xFF2E2114, 0xFF120D08,
                GOLD_LINE, 1, 14);
    }

    /** Sélecteur de liste D-pad : voile orange + contour franc. */
    private GradientDrawable listSelector() {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x4DE9B949, 0x2EE9B949});
        d.setCornerRadius(dp(14));
        d.setStroke(dp(2), ACCENT);
        return d;
    }

    /** Bouton générique : pressé ambre, focus orange/blanc,
     *  repos panneau dégradé. Primaire = orange au repos. */
    private StateListDrawable buttonBackground(boolean primary) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                panelBackground(0xFFF6D27A, 0xFFE8B33D,
                        TEXT, 3, 999));
        states.addState(new int[]{android.R.attr.state_focused},
                panelBackground(primary ? 0xFFF2C14E : 0xFF45331D,
                        primary ? ACCENT : 0xFF2E2114,
                        TEXT, 3, 999));
        states.addState(new int[]{},
                primary
                        ? panelBackground(0xFFF2C14E, 0xFFD98E1F,
                                AMBER, 1, 999)
                        : panelBackground(PANEL_HI, PANEL,
                                LINE, 1, 999));
        return states;
    }

    /** Style complet d'un bouton (fond d'état + texte + gras
     *  au focus via le restyle existant des barres). */
    private void styleButton(Button b, boolean primary) {
        b.setBackground(buttonBackground(primary));
        b.setTextColor(primary ? INK : TEXT);
        b.setTypeface(FONT_MEDIUM);
    }

    /** Coins arrondis réels pour une affiche unique (hero,
     *  fiche) : clip d'outline, réservé aux vues peu nombreuses
     *  (jamais par carte de catalogue, coût boîtier). */
    private void clipRounded(final View v, final int radiusDp) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view,
                    android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(),
                        view.getHeight(), dp(radiusDp));
            }
        });
        v.setClipToOutline(true);
    }

    /** Titre de section (fiche, rangées) : gras, espacé, accent. */
    private TextView sectionLabel(String text, float size) {
        TextView t = makeLabel(text, size, ACCENT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.06f);
        t.setAllCaps(true);
        t.setPadding(dp(2), dp(14), 0, dp(4));
        return t;
    }

    /** Sous-titre d'en-tête : source active, une ligne, ellipsis. */
    private void setHeaderSource(String label) {
        if (sourceView != null) sourceView.setText(label == null ? "" : label);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(appBackground());
        rootLayout = root;
        // Insets des barres système en padding de la racine
        // (smartphone/tablette tactiles) : tout le contenu,
        // barre basse comprise, reste hors des zones système.
        installSystemBarInsets(root, 0);

        mainLayout = new LinearLayout(this);
        mainLayout.setOrientation(LinearLayout.VERTICAL);
        mainLayout.setPadding(dp(12), dp(10), dp(12), dp(8));

        // En-tête empilé (1.6.3) : titre une ligne, source active en
        // sous-titre une ligne avec ellipsis, boutons sur leur propre
        // rangée. Avant, titre et boutons partageaient une rangée et
        // le titre se repliait mot à mot en colonne sur téléphone.
        LinearLayout header = new LinearLayout(this);
        headerLayout = header;
        header.setOrientation(LinearLayout.VERTICAL);
        LinearLayout headerTop = new LinearLayout(this);
        headerTop.setOrientation(LinearLayout.HORIZONTAL);
        headerTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headerTexts = new LinearLayout(this);
        headerTexts.setOrientation(LinearLayout.VERTICAL);
        headerTexts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View headerAccent = new View(this);
        headerAccent.setBackground(panelBackground(
                RED, ACCENT, 0, 0, 3));
        LinearLayout.LayoutParams accentLp =
                new LinearLayout.LayoutParams(dp(6), dp(44));
        accentLp.setMargins(0, dp(4), dp(10), dp(4));
        headerAccent.setLayoutParams(accentLp);
        headerTop.addView(headerAccent);
        titleView = makeLabel("DONBONBON TV", 23, TEXT);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setLetterSpacing(0.05f);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        headerTexts.addView(titleView);
        sourceView = makeLabel("", 13, AMBER);
        sourceView.setLetterSpacing(0.03f);
        sourceView.setSingleLine(true);
        sourceView.setEllipsize(TextUtils.TruncateAt.END);
        sourceView.setPadding(0, 0, 0, dp(2));
        sourceView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        headerTexts.addView(sourceView);
        headerTop.addView(headerTexts);
        // Actions smartphone : icônes seules (recherche repliable,
        // actualiser, menu Favoris/Récents/Confidentialité…),
        // masquées hors smartphone où les boutons libellés restent.
        phoneHeaderActions = new LinearLayout(this);
        phoneHeaderActions.setOrientation(LinearLayout.HORIZONTAL);
        phoneHeaderActions.setGravity(Gravity.CENTER_VERTICAL);
        phoneSearchButton = makePhoneIconButton("\uD83D\uDD0D",
                "Rechercher");
        phoneSearchButton.setOnClickListener(v -> togglePhoneSearch());
        phoneHeaderActions.addView(phoneSearchButton);
        Button phoneRefreshButton = makePhoneIconButton("\u21BB",
                "Actualiser");
        phoneRefreshButton.setOnClickListener(
                v -> loadActiveSourceExplicit());
        phoneHeaderActions.addView(phoneRefreshButton);
        Button phoneMenuButton = makePhoneIconButton("\u22EE",
                "Plus d'options");
        phoneMenuButton.setOnClickListener(v -> showPhoneMenuDialog());
        phoneHeaderActions.addView(phoneMenuButton);
        phoneHeaderActions.setVisibility(View.GONE);
        headerTop.addView(phoneHeaderActions);
        header.addView(headerTop);
        LinearLayout headerButtons = new LinearLayout(this);
        headerButtonsLayout = headerButtons;
        headerButtons.setOrientation(LinearLayout.HORIZONTAL);
        Button refreshBtn = makeButton("↻ Actualiser");
        refreshBtn.setOnClickListener(
                v -> loadActiveSourceExplicit());
        headerButtons.addView(refreshBtn);
        Button sourcesBtn = makeButton("Sources");
        sourcesBtn.setOnClickListener(v -> showSourcesDialog());
        headerButtons.addView(sourcesBtn);
        Button privacyBtn = makeButton("Confidentialité");
        privacyBtn.setOnClickListener(v -> showPrivacyDialog());
        headerButtons.addView(privacyBtn);
        for (int i = 0; i < headerButtons.getChildCount(); i++) {
            if (!(headerButtons.getChildAt(i) instanceof Button)) continue;
            Button b = (Button) headerButtons.getChildAt(i);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setTextSize(14);
            b.setPadding(dp(6), dp(8), dp(6), dp(8));
            b.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final Button headerButton = b;
            installTopBarFocus(b,
                    () -> styleTopBarButton(headerButton, false));
            styleTopBarButton(b, false);
        }
        header.addView(headerButtons);
        mainLayout.addView(header);

        LinearLayout searchRow = new LinearLayout(this);
        searchRowLayout = searchRow;
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchField = makeField("Rechercher une chaîne…", false);
        searchField.setContentDescription("Recherche");
        installTopBarFocus(searchField, this::styleSearchField);
        styleSearchField();
        searchField.setInputType(InputType.TYPE_CLASS_TEXT);
        searchField.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchField.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                final String q = s.toString().trim();
                if (clearSearchButton != null) {
                    clearSearchButton.setVisibility(
                            q.isEmpty() ? View.GONE : View.VISIBLE);
                }
                styleSearchField();
                // Recherche locale débouncée 300 ms (1.6.25) ;
                // chaque frappe périme immédiatement tout
                // filtrage en cours (génération), même avant
                // l'échéance du debounce : aucun résultat
                // d'une lettre précédente ne s'applique.
                listGeneration.incrementAndGet();
                if (loadGate.isBlocking()) return;
                searchHandler.removeCallbacksAndMessages(null);
                searchHandler.postDelayed(() -> {
                    if (loadGate.isBlocking()) return;
                    query = q;
                    if (q.length() >= 2 && store != null) {
                        store.setListPref("search_history",
                                TvFeatures.addSearchHistory(
                                        store.listPref(
                                                "search_history"), q));
                    }
                    applyPhoneChrome();
                    displayLimit = PAGE_SIZE;
                    // Films/Séries : catalogue complet Xtream, ou
                    // recherche Internet Archive si source gratuite
                    // (y compris recherche effacée = retour au
                    // catalogue classique paginé).
                    if (isCatalogTab()) ensureCatalogLoaded();
                    refreshList();
                }, SEARCH_DEBOUNCE_MS);
            }
            public void afterTextChanged(Editable s) {}
        });
        searchRow.addView(searchField);
        clearSearchButton = makeButton("Effacer");
        installTopBarFocus(clearSearchButton,
                () -> styleTopBarButton(clearSearchButton, false));
        styleTopBarButton(clearSearchButton, false);
        clearSearchButton.setVisibility(View.GONE);
        clearSearchButton.setOnClickListener(v -> {
            searchField.setText("");
            query = "";
            phoneSearchOpen = true; // rester ouvert pour ressaisir
            applyPhoneChrome();
            displayLimit = PAGE_SIZE;
            if (isCatalogTab()) ensureCatalogLoaded();
            refreshList();
        });
        searchRow.addView(clearSearchButton);
        mainLayout.addView(searchRow);

        LinearLayout tabs = new LinearLayout(this);
        tabsLayout = tabs;
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        String[][] tabDefs = {{"direct", "Direct"}, {"films", "Films"},
                {"series", "Séries"}, {"replay", "Replay"},
                {"favoris", "Favoris"}, {"recents", "Récents"},
                {AdultChannels.TAB, "🔒 Adultes"}};
        for (String[] def : tabDefs) {
            Button b = makeButton(def[1]);
            b.setTag(def[0]);
            b.setContentDescription(def[1]);
            installTopBarFocus(b, this::updateTabStyles);
            b.setOnClickListener(v -> selectTab(def[0]));
            if ("replay".equals(def[0])) {
                replayTabButton = b;
                b.setVisibility(View.GONE); // seulement si la source le propose
            }
            tabButtons.add(b);
            tabs.addView(b);
        }
        mainLayout.addView(tabs);
        updateTabStyles();

        filtersScroll = new HorizontalScrollView(this);
        filtersScroll.setFocusable(false);
        filtersScroll.setFillViewport(true);
        filtersScroll.setHorizontalScrollBarEnabled(false);
        filtersScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        filtersRow = new LinearLayout(this);
        filtersRow.setOrientation(LinearLayout.VERTICAL);
        // Enfant d'un HorizontalScrollView (FrameLayout) :
        // FrameLayout.LayoutParams obligatoire, sinon
        // ClassCastException framework à la mesure (crash 1.6.13).
        filtersRow.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        filtersScroll.addView(filtersRow);
        mainLayout.addView(filtersScroll);

        // Filtre « Favoris seulement » (1.6.20) : visible et
        // focusable télécommande dans Direct/Films/Séries, en
        // tête des filtres (smartphone : visible sans défiler).
        favoritesFilterButton = makeButton("☆ Favoris");
        favoritesFilterButton.setContentDescription(
                "Afficher seulement les favoris de cette section");
        favoritesFilterButton.setSingleLine(true);
        favoritesFilterButton.setMinHeight(dp(42));
        installTopBarFocus(favoritesFilterButton,
                this::updateFavoritesFilterButton);
        favoritesFilterButton.setOnClickListener(
                v -> toggleFavoritesFilter());
        filtersRow.addView(favoritesFilterButton);

        // Tri/année/catégorie en BOUTONS (1.6.43) : un
        // Spinner Android consomme Gauche/Droite pour
        // changer de valeur, donc depuis la recherche ou la
        // catégorie le D-pad ne pouvait jamais atteindre le
        // tri placé à droite (invisible/inatteignable sur
        // boîtier malgré 1.6.42). Boutons + dialogues liste
        // D-pad, libellé courant toujours lisible, tri placé
        // AVANT la catégorie dans la ligne.
        catalogFiltersLayout = new LinearLayout(this);
        catalogFiltersLayout.setOrientation(LinearLayout.HORIZONTAL);
        catalogFiltersLayout.setGravity(Gravity.CENTER_VERTICAL);
        sortButton = makeButton("Tri : Sortie récente \u25BE");
        sortButton.setContentDescription(
                "Tri des films et séries : sortie récente par"
                + " défaut, sortie ancienne, ajout récent ou"
                + " ancien, année récente ou ancienne, A à Z,"
                + " note");
        sortButton.setSingleLine(true);
        sortButton.setEllipsize(TextUtils.TruncateAt.END);
        sortButton.setTextSize(15);
        sortButton.setPadding(dp(12), dp(8), dp(12), dp(8));
        installTopBarFocus(sortButton, this::styleTopBarSpinners);
        sortButton.setOnClickListener(v -> showSortDialog());
        sortButton.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        catalogFiltersLayout.addView(sortButton);
        yearButton = makeButton("Année : Toutes \u25BE");
        yearButton.setContentDescription(
                "Filtre par année de sortie");
        yearButton.setSingleLine(true);
        yearButton.setEllipsize(TextUtils.TruncateAt.END);
        yearButton.setTextSize(15);
        yearButton.setPadding(dp(12), dp(8), dp(12), dp(8));
        installTopBarFocus(yearButton, this::styleTopBarSpinners);
        yearButton.setOnClickListener(v -> showYearDialog());
        yearButton.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        catalogFiltersLayout.addView(yearButton);
        catalogFiltersLayout.setVisibility(View.GONE);
        filtersRow.addView(catalogFiltersLayout);

        categoryButton = makeButton("Toutes les catégories \u25BE");
        categoryButton.setContentDescription("Catégorie");
        categoryButton.setSingleLine(true);
        categoryButton.setEllipsize(TextUtils.TruncateAt.END);
        categoryButton.setTextSize(15);
        categoryButton.setPadding(dp(12), dp(8), dp(12), dp(8));
        installTopBarFocus(categoryButton,
                this::styleTopBarSpinners);
        categoryButton.setOnClickListener(
                v -> showCategoryDialog());
        filtersRow.addView(categoryButton);
        styleTopBarSpinners();
        updateFavoritesFilterButton();

        loadProgressLayout = new LinearLayout(this);
        loadProgressLayout.setOrientation(LinearLayout.VERTICAL);
        loadProgressLayout.setVisibility(View.GONE);
        loadProgressLabel = makeLabel("", 13, TEXT);
        loadProgressLabel.setMaxLines(2);
        loadProgressLabel.setEllipsize(TextUtils.TruncateAt.END);
        loadProgressLayout.addView(loadProgressLabel);
        progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        progress.setProgressTintList(ColorStateList.valueOf(ACCENT));
        progress.setProgressBackgroundTintList(
                ColorStateList.valueOf(LINE));
        progress.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        loadProgressLayout.addView(progress);
        mainLayout.addView(loadProgressLayout);

        statusView = makeLabel("", 13, MUTED);
        mainLayout.addView(statusView);
        resultCountView = makeLabel("", 13, AMBER);
        resultCountView.setTypeface(FONT_MEDIUM);
        mainLayout.addView(resultCountView);

        adapter = new ChannelAdapter();
        listView = new ListView(this);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(LINE));
        listView.setDividerHeight(1);
        // Focus D-pad bien visible sur la ligne sélectionnée.
        listView.setSelector(listSelector());
        listView.setDrawSelectorOnTop(true);
        listView.setFocusable(true);
        listView.setFocusableInTouchMode(true);
        listView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Validation D-pad/télécommande (OK) = plein écran.
        listView.setOnItemClickListener((parent, view, pos, id) -> playAt(pos));
        // Sélection stable (D-pad) = aperçu débouncé, sans zapping
        // sauvage : un seul flux, démarré après PREVIEW_DELAY_MS.
        listView.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view,
                                       int pos, long id) {
                directSelectedPos = pos;
                if ("direct".equals(tab) && pos >= 0
                        && pos < displayed.size()) {
                    schedulePreview(displayed.get(pos), PREVIEW_DELAY_MS);
                }
            }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        listView.setOnItemLongClickListener((parent, view, pos, id) -> {
            if (pos < displayed.size()) {
                toggleFavoriteUi(displayed.get(pos), null);
            }
            return true;
        });

        // Aperçu Direct : vidéo + titre + programme en cours.
        // Clic/OK sur l'aperçu = plein écran sur la même chaîne.
        previewPanel = new LinearLayout(this);
        previewPanel.setOrientation(LinearLayout.VERTICAL);
        previewPanel.setPadding(dp(14), dp(14), dp(14), dp(14));
        previewPanel.setElevation(dp(6));
        previewPanel.setFocusable(true);
        previewPanel.setFocusableInTouchMode(true);
        previewPanel.setContentDescription(
                "Aperçu de la chaîne sélectionnée, valider pour le plein écran");
        // Deux états créés une fois, échangés au focus (aucune
        // allocation par déplacement D-pad).
        final GradientDrawable previewBg = panelBackground(
                0xFF2E2114, 0xFF120D08, GOLD_LINE, 1, 18);
        final GradientDrawable previewBgFocus = panelBackground(
                0xFF3D2C17, PANEL_HI, ACCENT, 3, 18);
        previewPanel.setBackground(previewBg);
        previewPanel.setOnFocusChangeListener((v, hasFocus) -> {
            previewPanel.setBackground(
                    hasFocus ? previewBgFocus : previewBg);
            previewPanel.setElevation(hasFocus ? dp(10) : dp(6));
        });
        previewPanel.setOnClickListener(v -> {
            if (previewChannel != null) {
                int pos = displayed.indexOf(previewChannel);
                if (pos >= 0) playAt(pos);
            }
        });
        previewView = new PlayerView(this);
        previewView.setUseController(false);
        // Cadrage FIT explicite (VideoLayout) : aperçu sans
        // zoom/recadrage, bas de l'image (sous-titres
        // incrustés) jamais rogné ; sous-titres de piste
        // remontés comme en plein écran.
        try {
            previewView.setResizeMode(
                    AspectRatioFrameLayout.RESIZE_MODE_FIT);
            SubtitleView previewSubtitles =
                    previewView.getSubtitleView();
            if (previewSubtitles != null) {
                previewSubtitles.setBottomPaddingFraction(
                        VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION);
                // Blanc/contour noir/sans rectangle (1.6.40),
                // comme le plein écran.
                PlayerSubtitles.applyStyle(previewSubtitles);
            }
        } catch (Throwable e) {
            journalStartup("apercu-cadrage-fit", e);
        }
        previewView.setFocusable(false);
        previewView.setClickable(false);
        previewView.setBackgroundColor(0xFF000000);
        clipRounded(previewView, 12);
        previewView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(200)));
        previewPanel.addView(previewView);
        LinearLayout previewInfo = new LinearLayout(this);
        previewInfo.setOrientation(LinearLayout.HORIZONTAL);
        previewInfo.setGravity(Gravity.CENTER_VERTICAL);
        previewInfo.setPadding(0, dp(8), 0, 0);
        previewLogo = new ImageView(this);
        previewLogo.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(40)));
        previewLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewLogo.setBackground(posterPlaceholder());
        clipRounded(previewLogo, 8);
        previewLogo.setFocusable(false);
        previewLogo.setClickable(false);
        previewInfo.addView(previewLogo);
        LinearLayout previewTexts = new LinearLayout(this);
        previewTexts.setOrientation(LinearLayout.VERTICAL);
        previewTexts.setPadding(dp(10), 0, 0, 0);
        previewTexts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        previewTitle = makeLabel("Sélectionne une chaîne", 21, TEXT);
        previewTitle.setTypeface(Typeface.DEFAULT_BOLD);
        previewTitle.setMaxLines(1);
        previewTitle.setEllipsize(TextUtils.TruncateAt.END);
        previewTexts.addView(previewTitle);
        previewMeta = makeLabel("", 13, MUTED);
        previewMeta.setMaxLines(2);
        previewMeta.setEllipsize(TextUtils.TruncateAt.END);
        previewTexts.addView(previewMeta);
        previewStatus = makeLabel("", 12, ACCENT);
        previewStatus.setMaxLines(2);
        previewStatus.setEllipsize(TextUtils.TruncateAt.END);
        previewTexts.addView(previewStatus);
        previewInfo.addView(previewTexts);
        // Favori visible de la chaîne en aperçu : tactile et
        // focusable télécommande (en plus de l'étoile de ligne,
        // de l'appui long et de la touche Favoris/Jaune/F).
        previewFavoriteButton = makeButton("☆ Favori");
        previewFavoriteButton.setSingleLine(true);
        previewFavoriteButton.setMinHeight(dp(48));
        previewFavoriteButton.setOnClickListener(v -> {
            if (previewChannel != null) {
                toggleFavoriteUi(previewChannel, null);
            }
        });
        previewInfo.addView(previewFavoriteButton);
        previewPanel.addView(previewInfo);

        directLayout = new LinearLayout(this);
        directLayout.setOrientation(LinearLayout.HORIZONTAL);
        directLayout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        directLayout.addView(listView);
        directLayout.addView(previewPanel);
        mainLayout.addView(directLayout);

        // Films/Séries façon Netflix : grande affiche + détail de
        // l'élément au focus en haut, rangées horizontales dessous.
        catalogLayout = new LinearLayout(this);
        catalogLayout.setOrientation(LinearLayout.VERTICAL);
        catalogLayout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        catalogLayout.setVisibility(View.GONE);
        LinearLayout hero = new LinearLayout(this);
        heroLayout = hero;
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setBackground(panelBackground(
                0xFF3A2410, 0xFF120D08, GOLD_LINE, 1, 20));
        hero.setElevation(dp(6));
        hero.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams heroLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.setMargins(dp(2), dp(2), dp(2), dp(8));
        hero.setLayoutParams(heroLp);
        heroPoster = new ImageView(this);
        heroPoster.setLayoutParams(new LinearLayout.LayoutParams(dp(92), dp(138)));
        heroPoster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroPoster.setBackground(posterPlaceholder());
        clipRounded(heroPoster, 14);
        heroPoster.setElevation(dp(4));
        heroPoster.setFocusable(false);
        heroPoster.setClickable(false);
        hero.addView(heroPoster);
        LinearLayout heroTexts = new LinearLayout(this);
        heroTexts.setOrientation(LinearLayout.VERTICAL);
        heroTexts.setPadding(dp(12), 0, 0, 0);
        heroTexts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView heroKicker = makeLabel(
                "\u2605  \u00C0 L'AFFICHE", 11, AMBER);
        heroKicker.setTypeface(Typeface.DEFAULT_BOLD);
        heroKicker.setLetterSpacing(0.22f);
        heroKicker.setPadding(0, dp(2), 0, 0);
        heroTexts.addView(heroKicker);
        heroTitle = makeLabel("", 26, TEXT);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTitle.setLetterSpacing(0.01f);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTexts.addView(heroTitle);
        heroMeta = makeLabel("", 15, MUTED);
        heroMeta.setLineSpacing(0, 1.25f);
        heroMeta.setMaxLines(5);
        heroMeta.setEllipsize(TextUtils.TruncateAt.END);
        heroTexts.addView(heroMeta);
        // Favori visible de l'affiche au focus : tactile et
        // focusable télécommande (étoile de carte + appui long
        // + touche Favoris/Jaune/F en plus).
        heroFavoriteButton = makeButton("☆ Ajouter aux favoris");
        heroFavoriteButton.setSingleLine(true);
        heroFavoriteButton.setMinHeight(dp(42));
        heroFavoriteButton.setOnClickListener(v -> {
            if (heroChannel != null) {
                toggleFavoriteUi(heroChannel, null);
            }
        });
        heroTexts.addView(heroFavoriteButton);
        hero.addView(heroTexts);
        catalogLayout.addView(hero);
        catalogScroll = new ScrollView(this);
        catalogScroll.setFocusable(false);
        catalogScroll.setOnScrollChangeListener(
                (v, x, y, oldX, oldY) -> {
                    if (!restoringCatalogPosition
                            && !buildingCatalogRows) {
                        captureCatalogScroll();
                    }
                    schedulePosterScan();
                    maybeAppendCatalogRows();
                });
        catalogScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        catalogRowsLayout = new LinearLayout(this);
        catalogRowsLayout.setOrientation(LinearLayout.VERTICAL);
        catalogRowsLayout.setPadding(0, dp(4), 0, dp(12));
        catalogScroll.addView(catalogRowsLayout);
        catalogLayout.addView(catalogScroll);
        mainLayout.addView(catalogLayout);
        moreButton = makeButton("Afficher plus");
        moreButton.setVisibility(View.GONE);
        moreButton.setOnClickListener(v -> {
            if (displayed.size() < lastFilteredTotal) {
                displayLimit += PAGE_SIZE;
                refreshList();
            } else {
                // Tout le chargé est affiché : page Internet Archive
                // suivante (source gratuite, Films/Séries).
                maybeLoadArchive(true);
            }
        });
        mainLayout.addView(moreButton);
        buildBottomNav();
        mainLayout.addView(bottomNavLayout);
        root.addView(mainLayout);

        // Écran d'accueil sans source
        emptyLayout = new LinearLayout(this);
        emptyLayout.setOrientation(LinearLayout.VERTICAL);
        emptyLayout.setGravity(Gravity.CENTER);
        emptyLayout.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyLayout.setBackground(appBackground());
        emptyLayout.addView(brandHero(true));
        TextView sub = makeLabel("Commence en un toucher avec la source "
                + "gratuite, ou ajoute ta propre source légale :\n"
                + "playlist M3U ou accès Xtream Codes.\n"
                + "Sans publicité et sans tracking.", 15, MUTED);
        sub.setGravity(Gravity.CENTER);
        emptyLayout.addView(sub);
        Button freeBtn = makeButton(FreeSource.BUTTON_LABEL);
        styleButton(freeBtn, true);
        freeBtn.setOnClickListener(v -> activateFreeSource());
        emptyLayout.addView(freeBtn);
        TextView freeNote = makeLabel(FreeSource.HONESTY_TEXT, 13, MUTED);
        freeNote.setGravity(Gravity.CENTER);
        emptyLayout.addView(freeNote);
        Button addBtn = makeButton("Ajouter une source");
        addBtn.setOnClickListener(v -> showAddSourceDialog());
        emptyLayout.addView(addBtn);
        Button importBtn = makeButton("Importer depuis USB/fichier");
        importBtn.setOnClickListener(v -> showImportSourcePicker());
        emptyLayout.addView(importBtn);
        Button privacyBtn2 = makeButton("Confidentialité : qui voit mes données ?");
        privacyBtn2.setOnClickListener(v -> showPrivacyDialog());
        emptyLayout.addView(privacyBtn2);
        emptyLayout.setVisibility(View.GONE);
        root.addView(emptyLayout);
        buildSideMenu(root);
        buildLoadingOverlay(root);
        buildRamOverlay(root);
        applyPhoneChrome();

        setContentView(root);
    }

    /**
     * Barre du haut (1.6.24) : focus D-pad/tactile très
     * visible sur recherche, Effacer, onglets Direct/Films/
     * Séries/Replay/Favoris/Récents, filtre Favoris,
     * catégorie, tri, année et boutons d'en-tête. Avant :
     * fond plat PANEL sans aucun style de focus, impossible
     * de savoir où est la télécommande dans la barre haut.
     * Focus = fond éclairci (ou orange si actif) + contour
     * blanc épais 3 dp + texte gras ; pressé tactile = fond
     * ambre + contour blanc ; actif non focusé = fond orange
     * + contour ambre + texte sombre gras (onglet courant,
     * filtre favoris, recherche/catégorie/tri/année en
     * cours), distinct du simple focus.
     */
    private GradientDrawable topBarDrawable(int bg, int stroke,
                                            int strokeDp) {
        // Dégradé statique très léger : haut éclairci de ~6 %
        // (mélange vers le blanc), bas = couleur demandée.
        int top = android.graphics.Color.rgb(
                Math.min(255, android.graphics.Color.red(bg) + 14),
                Math.min(255, android.graphics.Color.green(bg) + 14),
                Math.min(255, android.graphics.Color.blue(bg) + 14));
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bg});
        d.setCornerRadius(dp(999));
        d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private StateListDrawable topBarBackground(boolean active) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                topBarDrawable(AMBER, TEXT, 3));
        states.addState(new int[]{android.R.attr.state_focused},
                topBarDrawable(active ? ACCENT : 0xFF3A2C1B,
                        TEXT, 3));
        states.addState(new int[]{},
                topBarDrawable(active ? ACCENT : PANEL,
                        active ? AMBER : LINE,
                        active ? 2 : 1));
        return states;
    }

    private StateListDrawable topBarFieldBackground(boolean active) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                topBarDrawable(0xFF2A2015, TEXT, 3));
        states.addState(new int[]{android.R.attr.state_focused},
                topBarDrawable(0xFF2A2015, TEXT, 3));
        states.addState(new int[]{},
                topBarDrawable(PANEL,
                        active ? ACCENT : LINE,
                        active ? 2 : 1));
        return states;
    }

    /** Focusable D-pad même après toucher/souris, id stable,
     *  restyle à chaque gain/perte de focus. */
    private void installTopBarFocus(View v, Runnable restyle) {
        if (v.getId() == View.NO_ID) {
            v.setId(View.generateViewId());
        }
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        v.setOnFocusChangeListener((view, hasFocus) -> restyle.run());
    }

    private void styleTopBarButton(Button b, boolean active) {
        if (b == null) return;
        b.setBackground(topBarBackground(active));
        b.setTextColor(active ? INK : TEXT);
        b.setTypeface(active || b.hasFocus()
                ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        b.setSelected(active);
    }

    private void styleSearchField() {
        if (searchField == null) return;
        boolean active = searchField.getText() != null
                && !searchField.getText().toString().trim().isEmpty();
        searchField.setBackground(topBarFieldBackground(active));
        searchField.setTextColor(TEXT);
        searchField.setHintTextColor(MUTED);
        searchField.setTypeface(searchField.hasFocus()
                ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        searchField.setSelected(active);
    }

    private void styleTopBarSpinners() {
        if (categoryButton != null) {
            boolean active = category != null && !category.isEmpty();
            styleTopBarButton(categoryButton, active);
        }
        if (sortButton != null) {
            // Toujours accentué : le tri doit se voir d'un
            // coup d'œil sur boîtier (1.6.43).
            styleTopBarButton(sortButton, true);
        }
        if (yearButton != null) {
            boolean active = currentYear() != CatalogFilter.YEAR_ALL;
            styleTopBarButton(yearButton, active);
        }
    }

    /** Libellés courants des boutons tri/année/catégorie. */
    private void updateCatalogButtonLabels() {
        if (sortButton != null) {
            sortButton.setText(CatalogFilter.SORT_LABELS[
                    sortPosition(currentSort())] + " \u25BE");
        }
        if (yearButton != null) {
            int year = currentYear();
            yearButton.setText((year == CatalogFilter.YEAR_ALL
                    ? "Année : Toutes"
                    : year == CatalogFilter.YEAR_NONE
                    ? "Année : Sans année"
                    : "Année : " + year) + " \u25BE");
        }
        if (categoryButton != null) {
            categoryButton.setText((category == null
                    || category.isEmpty()
                    ? "Toutes les catégories" : category)
                    + " \u25BE");
        }
    }

    /** Choix du tri (dialogue liste D-pad, courant coché). */
    private void showSortDialog() {
        if (!isCatalogTab()) return;
        String[] labels = CatalogFilter.SORT_LABELS.clone();
        int current = sortPosition(currentSort());
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i == current ? "\u2713 " : "")
                    + labels[i];
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Tri des "
                        + ("films".equals(tab)
                                ? "films" : "séries"))
                .setItems(labels, (dialog, pos) -> {
                    captureCatalogPosition();
                    setCurrentSort(sortValueAt(pos));
                    updateCatalogButtonLabels();
                    styleTopBarSpinners();
                    displayLimit = PAGE_SIZE;
                    ensureCatalogLoaded();
                    refreshList();
                })
                .setNegativeButton("Fermer", null));
    }

    /** Choix de l'année de sortie (dialogue liste D-pad). */
    private void showYearDialog() {
        if (!isCatalogTab()) return;
        refreshYearOptions();
        if (appliedYearLabels == null
                || appliedYearLabels.isEmpty()) return;
        String[] labels = appliedYearLabels.toArray(
                new String[0]);
        int current = yearOptionValues.indexOf(currentYear());
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i == current ? "\u2713 " : "")
                    + labels[i];
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Année de sortie")
                .setItems(labels, (dialog, pos) -> {
                    if (pos < 0
                            || pos >= yearOptionValues.size()) {
                        return;
                    }
                    captureCatalogPosition();
                    setCurrentYear(yearOptionValues.get(pos));
                    updateCatalogButtonLabels();
                    styleTopBarSpinners();
                    displayLimit = PAGE_SIZE;
                    ensureCatalogLoaded();
                    refreshList();
                })
                .setNegativeButton("Fermer", null));
    }

    /** Choix de la catégorie (dialogue liste D-pad). */
    private void showCategoryDialog() {
        refreshCategories();
        if (appliedCategoryItems == null
                || appliedCategoryItems.isEmpty()) return;
        String[] labels = appliedCategoryItems.toArray(
                new String[0]);
        int current = category == null || category.isEmpty()
                ? 0 : appliedCategoryItems.indexOf(category);
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i == current ? "\u2713 " : "")
                    + labels[i];
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Catégorie")
                .setItems(labels, (dialog, pos) -> {
                    if (pos < 0
                            || pos >= appliedCategoryItems.size()) {
                        return;
                    }
                    String sel = appliedCategoryItems.get(pos);
                    category = "Toutes les catégories".equals(sel)
                            ? "" : sel;
                    updateCatalogButtonLabels();
                    styleTopBarSpinners();
                    displayLimit = PAGE_SIZE;
                    ensureCatalogLoaded();
                    refreshList();
                })
                .setNegativeButton("Fermer", null));
    }

    private void updateTabStyles() {
        for (Button b : tabButtons) {
            boolean selected = tab.equals(b.getTag());
            styleTopBarButton(b, selected);
        }
        updateBottomNavStyles();
    }

    private void selectTab(String newTab) {
        if (loadGate.isBlocking()) return;
        // Onglet Adultes verrouillé (1.6.45) : PIN avant
        // d'entrer (défaut 0000, modifiable dans Paramètres >
        // Contrôle parental) ; quitter l'onglet reverrouille.
        if (AdultChannels.TAB.equals(newTab)
                && !adultUnlockedSession) {
            stopPreview();
            promptPin("🔒 Chaînes adultes",
                    "Saisis le PIN pour ouvrir les chaînes "
                            + "adultes de ta source."
                            + (AdultChannels.usesDefaultPin(
                                    store == null ? ""
                                            : store.stringPref(
                                                    "pin_hash", ""))
                                    ? " PIN par défaut : 0000 "
                                            + "(modifiable dans "
                                            + "Paramètres > "
                                            + "Contrôle parental)."
                                    : ""),
                    () -> {
                        adultUnlockedSession = true;
                        selectTabInternal(newTab);
                    }, true);
            return;
        }
        if (!AdultChannels.TAB.equals(newTab)) {
            adultUnlockedSession = false;
        }
        selectTabInternal(newTab);
    }

    private void selectTabInternal(String newTab) {
        if (loadGate.isBlocking()) return;
        stopPreview();
        boolean tabChanged = !newTab.equals(tab);
        tab = newTab;
        // Transition instantanée (1.6.36) : squelette dès la
        // bascule Films/Séries si le résultat n'est pas en
        // cache, au lieu de garder les anciennes rangées
        // figées pendant le calcul.
        skeletonOnNextCatalogList = tabChanged && isCatalogTab();
        directStarFocusPos = -1;
        if (query == null || query.isEmpty()) phoneSearchOpen = false;
        applyPhoneChrome();
        category = "";
        catalogFocusedKey = "";
        catalogFocusedItem = -1;
        catalogFocusedRowTitle = "";
        // Bascule d'onglet = repartir en haut (volontaire) ;
        // la restauration exacte vise fiche/favori/lecture.
        if (isCatalogTab()) catalogPositions.remove(tab);
        focusCatalogOnNextBuild = isCatalogTab();
        displayLimit = PAGE_SIZE;
        updateTabStyles();
        updateFavoritesFilterButton();
        refreshCategories();
        updateCatalogControls();
        refreshList();
        ensureCatalogLoaded();
    }


    // ------------------- Mise en page smartphone (1.6.11 / 1.7.8)

    /** Smartphone tactile < 600 dp (plus petite largeur), jamais
     *  boîtier/TV (leanback, mode TV, sans tactile) ni tablette. */
    private boolean isPhoneLayout() {
        Configuration c = getResources().getConfiguration();
        boolean leanback = getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_LEANBACK);
        boolean television = (c.uiMode
                & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_TELEVISION;
        boolean notouch = c.touchscreen
                == Configuration.TOUCHSCREEN_NOTOUCH;
        return PhoneLayout.isPhone(c.screenWidthDp,
                c.smallestScreenWidthDp, leanback, television, notouch);
    }

    /** MAC Stalker bloquée sur smartphone (boîtier Android
     *  uniquement) ; Formuler/TV jamais bloqués. */
    private boolean stalkerBlockedOnPhone() {
        return !PhoneLayout.stalkerMacAllowed(isPhoneLayout());
    }

    private Button makePhoneIconButton(String icon, String description) {
        Button b = makeButton(icon);
        b.setContentDescription(description);
        installTopBarFocus(b, () -> {
            if (b == phoneSearchButton) {
                styleTopBarButton(b, phoneSearchOpen
                        || (query != null && !query.isEmpty()));
            } else {
                styleTopBarButton(b, false);
            }
        });
        styleTopBarButton(b, false);
        b.setTextSize(19);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * Insets des barres système (1.6.15 personnel / 1.7.12
     * store). Cause du bug : targetSdk 35/36 impose le dessin
     * bord à bord dès Android 15, sans aucun inset appliqué la
     * barre basse smartphone (Direct/Films/Séries/Replay/
     * Sources) passait sous les boutons tactiles système
     * (navigation 3 boutons, ~48 dp) ou la barre gestuelle.
     * Ici, sur écran tactile (smartphone/tablette) seulement :
     * dessin bord à bord explicite (cohérent avant Android 15)
     * et insets des barres système + encoche ajoutés en
     * padding de la racine, donc barre basse entièrement
     * au-dessus de la zone système et en-tête sous la barre de
     * statut, en gestuel comme en 3 boutons, portrait comme
     * paysage. Boîtier/TV (leanback, mode TV, sans tactile) :
     * rien n'est installé, mise en page inchangée.
     */
    private void installSystemBarInsets(final View root,
                                        final int basePaddingPx) {
        try {
            installSystemBarInsetsInternal(root, basePaddingPx);
        } catch (Throwable e) {
            // Insets impossibles (boîtier exotique) : mise en
            // page d'origine conservée, jamais de plantage.
            journalStartup("insets-barres-systeme", e);
        }
    }

    private void installSystemBarInsetsInternal(final View root,
                                        final int basePaddingPx) {
        Configuration c = getResources().getConfiguration();
        boolean leanback = getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_LEANBACK);
        boolean television = (c.uiMode
                & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_TELEVISION;
        boolean notouch = c.touchscreen
                == Configuration.TOUCHSCREEN_NOTOUCH;
        final boolean apply = PhoneLayout.applySystemBarInsets(
                leanback, television, notouch);
        if (!apply) return;
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            // Avant Android 11 : même dessin bord à bord via
            // les drapeaux de mise en page (sans masquer les
            // barres système, juste dessiner derrière).
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        root.setOnApplyWindowInsetsListener((v, insets) -> {
          try {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(
                    PhoneLayout.contentPaddingPx(true,
                            basePaddingPx, left),
                    PhoneLayout.contentPaddingPx(true,
                            basePaddingPx, top),
                    PhoneLayout.contentPaddingPx(true,
                            basePaddingPx, right),
                    PhoneLayout.contentPaddingPx(true,
                            basePaddingPx, bottom));
          } catch (Throwable e) {
            journalStartup("insets-appliques", e);
          }
            return insets;
        });
        root.requestApplyInsets();
    }

    /** Barre basse fixe smartphone : icônes + libellés
     *  Direct/Films/Séries/Replay/Sources. Replay masqué si la
     *  source ne le propose pas (comme l'ancien onglet). */
    private void buildBottomNav() {
        bottomNavLayout = new LinearLayout(this);
        bottomNavLayout.setOrientation(LinearLayout.HORIZONTAL);
        bottomNavLayout.setBackground(panelBackground(
                PANEL_HI, 0xFF0E0A06, GOLD_LINE, 1, 20));
        bottomNavLayout.setElevation(dp(6));
        bottomNavLayout.setPadding(dp(6), dp(6), dp(6), dp(6));
        bottomNavLayout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String[][] defs = {
                {"direct", "▶", "Direct"},
                {"films", "🎬", "Films"},
                {"series", "📺", "Séries"},
                {"replay", "↺", "Replay"},
                {"sources", "⚙", "Sources"}};
        for (String[] def : defs) {
            Button b = makeButton(def[1] + "\n" + def[2]);
            b.setTag(def[0]);
            b.setContentDescription(def[2]);
            installTopBarFocus(b, this::updateBottomNavStyles);
            b.setTextSize(MobileLayoutPolicy.bottomNavTextSp(
                    getResources().getConfiguration()
                            .fontScale));
            b.setMaxLines(2);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(4), dp(6), dp(4), dp(6));
            // Zone tactile >= 48 dp garantie : hauteur fixe
            // 56 dp, largeur minimale 48 dp (poids égaux, voir
            // PhoneLayout.bottomNavButtonWidthDp).
            b.setMinWidth(dp(
                    PhoneLayout.BOTTOM_NAV_MIN_TOUCH_TARGET_DP));
            b.setMinimumWidth(dp(
                    PhoneLayout.BOTTOM_NAV_MIN_TOUCH_TARGET_DP));
            int navHeight = Math.max(
                    PhoneLayout.BOTTOM_NAV_BUTTON_HEIGHT_DP,
                    MobileLayoutPolicy.bottomNavHeightDp(
                            getResources().getConfiguration()
                                    .fontScale));
            b.setMinHeight(dp(navHeight));
            b.setMinimumHeight(dp(navHeight));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(navHeight),
                    1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            b.setLayoutParams(lp);
            if ("sources".equals(def[0])) {
                b.setOnClickListener(v -> showSourcesDialog());
            } else {
                b.setOnClickListener(v -> selectTab(def[0]));
            }
            if ("replay".equals(def[0])) {
                bottomReplayButton = b;
                b.setVisibility(View.GONE);
            }
            bottomNavButtons.add(b);
            bottomNavLayout.addView(b);
        }
        bottomNavLayout.setVisibility(View.GONE);
        updateBottomNavStyles();
    }

    private void updateBottomNavStyles() {
        for (Button b : bottomNavButtons) {
            boolean selected = tab.equals(b.getTag());
            styleTopBarButton(b, selected);
        }
        if (bottomReplayButton != null) {
            bottomReplayButton.setVisibility(replayAvailable
                    ? View.VISIBLE : View.GONE);
        }
    }

    /** Recherche smartphone repliable via l'icône loupe. */
    private void togglePhoneSearch() {
        boolean visible = PhoneLayout.searchVisible(true,
                phoneSearchOpen, query);
        phoneSearchOpen = !visible;
        applyPhoneChrome();
        InputMethodManager imm =
                getSystemService(InputMethodManager.class);
        if (phoneSearchOpen && searchField != null) {
            searchField.requestFocus();
            if (imm != null) {
                imm.showSoftInput(searchField,
                        InputMethodManager.SHOW_IMPLICIT);
            }
        } else if (imm != null && searchField != null) {
            imm.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
            searchField.clearFocus();
        }
    }

    /** Menu smartphone (⋮) : Favoris/Récents (retirés de la barre
     *  basse), Actualiser, Confidentialité, Paramètres. */
    private void showPhoneMenuDialog() {
        String[] items = {"★ Favoris", "◷ Récents",
                "🔒 Chaînes adultes", "↻ Actualiser",
                "Confidentialité", "Paramètres"};
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Donbonbon TV")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: selectTab("favoris"); break;
                        case 1: selectTab("recents"); break;
                        case 2: selectTab(AdultChannels.TAB); break;
                        case 3: loadActiveSourceExplicit(); break;
                        case 4: showPrivacyDialog(); break;
                        default: showSettingsDialog(); break;
                    }
                })
                .setNegativeButton("Fermer", null));
    }

    /**
     * Applique/retire le chrome smartphone : en-tête compact
     * (titre + source, icônes recherche/actualiser/menu),
     * recherche repliée, onglets du haut remplacés par la barre
     * basse, filtres sur une ligne défilante, grande affiche
     * fixe masquée. Hors smartphone, tout est restauré comme
     * avant (boîtier/TV/tablette inchangés).
     */
    /** Chrome smartphone protégé (1.6.12) : un échec de mise en
     *  page ne doit jamais fermer l'app au démarrage ; repli sur
     *  le chrome classique visible. */
    private void applyPhoneChrome() {
        try {
            applyPhoneChromeInternal();
        } catch (Throwable e) {
            journalStartup("chrome-smartphone", e);
            try {
                if (bottomNavLayout != null) {
                    bottomNavLayout.setVisibility(View.GONE);
                }
                if (tabsLayout != null) {
                    tabsLayout.setVisibility(View.VISIBLE);
                }
                if (headerButtonsLayout != null) {
                    headerButtonsLayout.setVisibility(View.VISIBLE);
                }
                if (phoneHeaderActions != null) {
                    phoneHeaderActions.setVisibility(View.GONE);
                }
                if (searchRowLayout != null) {
                    searchRowLayout.setVisibility(View.VISIBLE);
                }
                if (heroLayout != null) {
                    heroLayout.setVisibility(View.VISIBLE);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyPhoneChromeInternal() {
        if (mainLayout == null || bottomNavLayout == null) return;
        boolean phone = isPhoneLayout();
        // Anti-relayout (1.6.25) : état inchangé = aucun
        // setLayoutParams/setPadding (chaque frappe de
        // recherche repassait ici et relayoutait tout).
        android.content.res.Configuration cfg =
                getResources().getConfiguration();
        String chromeKey = phone + "|" + tab + "|" + phoneSearchOpen
                + "|" + (query == null || query.isEmpty())
                + "|" + cfg.screenWidthDp + "x" + cfg.screenHeightDp
                + "|" + cfg.fontScale
                + "|" + posterPolicy.light;
        if (chromeKey.equals(lastChromeKey)) return;
        lastChromeKey = chromeKey;
        // Boîtier/TV Films/Séries : recherche + catégorie + tri +
        // année sur une seule ligne (retour David 2026-12-22),
        // au lieu de trois rangées qui écrasaient les affiches.
        boolean tvCatalogLine = !phone && isWideLayout()
                && isCatalogTab();
        mainLayout.setPadding(dp(phone ? 8 : 12), dp(phone ? 6 : 10),
                dp(phone ? 8 : 12), dp(phone ? 4 : 8));
        boolean phoneShortLand = phone
                && MobileLayoutPolicy.shortLandscape(
                        cfg.screenWidthDp, cfg.screenHeightDp);
        if (titleView != null) {
            titleView.setTextSize(phoneShortLand ? 16
                    : phone ? 19 : 23);
            titleView.setPadding(0, phone ? dp(2) : dp(6), 0, 0);
        }
        if (sourceView != null) {
            sourceView.setTextSize(phone ? 12 : 14);
            // Paysage smartphone : sous-titre source masqué,
            // la hauteur va au catalogue (1.6.48).
            sourceView.setVisibility(phoneShortLand
                    ? View.GONE : View.VISIBLE);
        }
        if (headerButtonsLayout != null) {
            headerButtonsLayout.setVisibility(phone
                    ? View.GONE : View.VISIBLE);
        }
        if (phoneHeaderActions != null) {
            phoneHeaderActions.setVisibility(phone
                    ? View.VISIBLE : View.GONE);
        }
        if (searchRowLayout != null && filtersRow != null) {
            // La recherche rejoint la ligne des filtres en
            // catalogue boîtier/TV, et reprend sa rangée sinon.
            if (tvCatalogLine
                    && searchRowLayout.getParent() != filtersRow) {
                mainLayout.removeView(searchRowLayout);
                filtersRow.addView(searchRowLayout, 0);
            } else if (!tvCatalogLine
                    && searchRowLayout.getParent() == filtersRow) {
                filtersRow.removeView(searchRowLayout);
                mainLayout.addView(searchRowLayout, 1);
            }
            searchRowLayout.setVisibility(tvCatalogLine
                    || PhoneLayout.searchVisible(
                            phone, phoneSearchOpen, query)
                    ? View.VISIBLE : View.GONE);
            searchRowLayout.setLayoutParams(tvCatalogLine
                    ? new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
                    : new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            if (searchField != null) {
                int screenW = getResources().getConfiguration()
                        .screenWidthDp;
                searchField.setLayoutParams(tvCatalogLine
                        ? new LinearLayout.LayoutParams(
                                dp(PhoneLayout
                                        .catalogFilterWidthsDp(
                                                screenW, false,
                                                true)[0]),
                                dp(42))
                        : new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f));
                searchField.setPadding(dp(18),
                        tvCatalogLine ? dp(4) : dp(10), dp(18),
                        tvCatalogLine ? dp(4) : dp(10));
            }
            if (clearSearchButton != null) {
                clearSearchButton.setText(tvCatalogLine
                        ? "✕" : "Effacer");
            }
        }
        if (phoneSearchButton != null) {
            boolean activeSearch = phoneSearchOpen
                    || (query != null && !query.isEmpty());
            styleTopBarButton(phoneSearchButton, activeSearch);
        }
        if (tabsLayout != null) {
            // 1.6.42 : smartphone = barre basse seule, jamais
            // d'onglets haut en doublon (PhoneLayout).
            tabsLayout.setVisibility(PhoneLayout.showTopTabs(
                    phone, isWideLayout())
                    ? View.VISIBLE : View.GONE);
        }
        bottomNavLayout.setVisibility(PhoneLayout.showBottomNav(phone)
                ? View.VISIBLE : View.GONE);
        updateBottomNavStyles();
        // Filtres (1.6.42, tri restauré visible) :
        // boîtier/TV catalogue une ligne aux largeurs
        // proportionnelles bornées à l'écran (tri/année
        // toujours visibles, plus hors champ à droite) ;
        // smartphone catalogue empilé (catégorie pleine
        // largeur, tri + année côte à côte pleine largeur,
        // tactiles) ; smartphone Direct une ligne défilante ;
        // tablette portrait empilé pleine largeur.
        boolean phoneCatalog = phone && isCatalogTab();
        boolean phoneLandCatalog = MobileLayoutPolicy
                .phoneLandscapeCatalog(phone, cfg.screenWidthDp,
                        cfg.screenHeightDp, isCatalogTab());
        boolean oneLine = tvCatalogLine
                || (phone && !phoneCatalog)
                || phoneLandCatalog;
        int filterH = dp(MobileLayoutPolicy
                .filterHeightDp(cfg.fontScale));
        int screenW = getResources().getConfiguration().screenWidthDp;
        int[] filterWidths = PhoneLayout.catalogFilterWidthsDp(
                screenW, phone, tvCatalogLine);
        if (filtersRow != null) {
            filtersRow.setOrientation(oneLine
                    ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            filtersRow.setLayoutParams(new FrameLayout.LayoutParams(
                    oneLine ? ViewGroup.LayoutParams.WRAP_CONTENT
                            : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (categoryButton != null) {
            categoryButton.setLayoutParams(
                    phoneCatalog && !phoneLandCatalog
                    ? new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            filterH)
                    : phone
                    ? new LinearLayout.LayoutParams(dp(168), filterH)
                    : tvCatalogLine
                    ? new LinearLayout.LayoutParams(
                            dp(filterWidths[2]), filterH)
                    : new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (favoritesFilterButton != null) {
            favoritesFilterButton.setLayoutParams(phone
                    ? new LinearLayout.LayoutParams(dp(118), filterH)
                    : tvCatalogLine
                    ? new LinearLayout.LayoutParams(
                            dp(filterWidths[1]), filterH)
                    : new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            filterH));
            favoritesFilterButton.setTextSize(phone ? 13 : 14);
        }
        if (catalogFiltersLayout != null) {
            // Visible Films/Séries, masqué sinon : jamais
            // dépendant d'un autre rafraîchissement.
            catalogFiltersLayout.setVisibility(isCatalogTab()
                    ? View.VISIBLE : View.GONE);
            catalogFiltersLayout.setLayoutParams(oneLine
                    ? new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (sortButton != null) {
            sortButton.setFocusable(true);
            sortButton.setFocusableInTouchMode(true);
            sortButton.setLayoutParams(tvCatalogLine
                    ? new LinearLayout.LayoutParams(
                            dp(filterWidths[3]), filterH)
                    : phoneLandCatalog
                    ? new LinearLayout.LayoutParams(dp(190), filterH)
                    : new LinearLayout.LayoutParams(
                            0, filterH, 1f));
        }
        if (yearButton != null) {
            yearButton.setFocusable(true);
            yearButton.setFocusableInTouchMode(true);
            yearButton.setLayoutParams(tvCatalogLine
                    ? new LinearLayout.LayoutParams(
                            dp(filterWidths[4]), filterH)
                    : phoneLandCatalog
                    ? new LinearLayout.LayoutParams(dp(140), filterH)
                    : new LinearLayout.LayoutParams(
                            0, filterH, 1f));
        }
        // Chaîne D-pad explicite de la ligne filtres
        // (1.6.43) : Recherche -> Favoris -> Tri -> Année
        // -> Catégorie, et retour. Sans elle, le champ
        // recherche (curseur) et l'ancien Spinner catégorie
        // piégeaient Gauche/Droite avant le tri. Haut depuis
        // le favori hero = Tri directement.
        if (searchField != null && favoritesFilterButton != null
                && sortButton != null && yearButton != null
                && categoryButton != null) {
            if (isCatalogTab()) {
                searchField.setNextFocusRightId(
                        favoritesFilterButton.getId());
                favoritesFilterButton.setNextFocusLeftId(
                        searchField.getId());
                favoritesFilterButton.setNextFocusRightId(
                        sortButton.getId());
                sortButton.setNextFocusLeftId(
                        favoritesFilterButton.getId());
                sortButton.setNextFocusRightId(
                        yearButton.getId());
                yearButton.setNextFocusLeftId(
                        sortButton.getId());
                yearButton.setNextFocusRightId(
                        categoryButton.getId());
                categoryButton.setNextFocusLeftId(
                        yearButton.getId());
                if (heroFavoriteButton != null) {
                    heroFavoriteButton.setNextFocusUpId(
                            sortButton.getId());
                    sortButton.setNextFocusDownId(
                            heroFavoriteButton.getId());
                }
            } else {
                searchField.setNextFocusRightId(View.NO_ID);
                favoritesFilterButton.setNextFocusLeftId(
                        View.NO_ID);
                favoritesFilterButton.setNextFocusRightId(
                        categoryButton.getId());
                categoryButton.setNextFocusLeftId(
                        favoritesFilterButton.getId());
                if (heroFavoriteButton != null) {
                    heroFavoriteButton.setNextFocusUpId(
                            View.NO_ID);
                }
                sortButton.setNextFocusDownId(View.NO_ID);
            }
        }
        // Grande affiche fixe : jamais sur smartphone, les rangées
        // remontent ; détail seulement au toucher d'une affiche.
        if (heroLayout != null) {
            heroLayout.setVisibility(PhoneLayout.showFixedHero(phone)
                    ? View.VISIBLE : View.GONE);
        }
        if (statusView != null) {
            statusView.setTextSize(phone ? 12 : 13);
            statusView.setMaxLines(phone ? 1 : Integer.MAX_VALUE);
            statusView.setEllipsize(phone
                    ? TextUtils.TruncateAt.END : null);
            statusView.setPadding(0, phone ? dp(2) : dp(6), 0,
                    phone ? 0 : dp(2));
            if (phone) syncPhoneStatusVisibility();
        }
        if (resultCountView != null) {
            resultCountView.setTextSize(phone ? 12 : 13);
            resultCountView.setMaxLines(phone ? 1 : Integer.MAX_VALUE);
            resultCountView.setEllipsize(phone
                    ? TextUtils.TruncateAt.END : null);
            resultCountView.setPadding(0, phone ? 0 : dp(6), 0,
                    phone ? dp(2) : dp(2));
        }
    }

    /** Sur smartphone, la ligne de statut vide ne prend pas de
     *  place ; un message réel reste visible sur une ligne. */
    private void syncPhoneStatusVisibility() {
        if (statusView == null || !isPhoneLayout()) return;
        CharSequence text = statusView.getText();
        statusView.setVisibility(text == null
                || text.toString().trim().isEmpty()
                ? View.GONE : View.VISIBLE);
    }

    /** Détail smartphone au toucher d'une affiche Films/Séries :
     *  titre, métadonnées, lecture (ou saisons/épisodes) et
     *  favori. Remplace la grande affiche fixe ; l'appui long
     *  favori et la lecture restent inchangés. */
    private void showPhoneCatalogDetail(Channel channel) {
        if (channel == null) return;
        captureCatalogPosition();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        if (PosterPolicy.isLoadableImageUrl(channel.logo)) {
            ImageView poster = new ImageView(this);
            poster.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(110), dp(165)));
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(posterPolicy.light
                ? solidCard(0xFF171310, LINE, 1)
                : posterPlaceholder());
            clipRounded(poster, 14);
            box.addView(poster);
            loadPoster(channel.logo, poster, null);
        }
        TextView meta = makeLabel(catalogDetailMeta(channel), 14, MUTED);
        box.addView(meta);
        boolean seriesItem = "series".equals(tab)
                || (channel.series && channel.url.isEmpty());
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(channel.name)
                .setView(box)
                .setPositiveButton(phoneDetailPlayLabel(
                        channel, seriesItem),
                        (d, w) -> {
                            int pos = displayed.indexOf(channel);
                            if (pos >= 0) playAt(pos);
                        })
                .setNegativeButton("Fermer", null);
        if (channel.isFavoriteable()) {
            builder.setNeutralButton(favoriteButtonLabel(channel),
                    (d, w) -> toggleFavoriteUi(channel, null));
        }
        AlertDialog phoneDialog = builder.create();
        catalogDialogOpen++;
        phoneDialog.setOnDismissListener(d -> {
            catalogDialogOpen =
                    Math.max(0, catalogDialogOpen - 1);
            if (!restoreCatalogFocus()) {
                catalogScroll.post(this::restoreCatalogFocus);
            }
        });
        phoneDialog.show();
        prepareDialogButtons(phoneDialog, null);
    }

    private String catalogDetailMeta(Channel channel) {
        StringBuilder sb = new StringBuilder();
        if (channel.group != null && !channel.group.isEmpty()) {
            sb.append(channel.group);
        }
        String groupedMeta = SeriesGrouping.containerMeta(channel);
        if (!groupedMeta.isEmpty()) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(groupedMeta);
        } else if (channel.releaseYear > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(channel.releaseYear);
        }
        if (channel.rating >= 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Note ").append(String.format(
                    java.util.Locale.FRANCE, "%.1f/10", channel.rating));
        }
        if (channel.addedAtMs > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Ajouté le ").append(new java.text.SimpleDateFormat(
                    "dd/MM/yyyy", java.util.Locale.FRANCE)
                    .format(new java.util.Date(channel.addedAtMs)));
        }
        if (channel.isFavoriteable() && store.isFavorite(channel)) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("★ Favori");
        }
        String resume = Library.isSeriesContainer(channel)
                ? seriesResumeLabel(channel) : resumeLabel(channel);
        if (!resume.isEmpty()) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(resume);
        }
        return sb.toString();
    }

    /**
     * Menu latéral télécommande (touche Menu Formuler et
     * équivalents) : Chaînes / Films / Séries / Favoris /
     * Récents / Sources / Paramètres / Quitter (1.6.23 :
     * focus D-pad réparé).
     *
     * Avant : boutons au fond uni PANEL sans style de focus
     * (focus invisible), requestFocus() synchrone unique —
     * inefficace quand l'appareil est en mode tactile après
     * un usage souris (boutons non focusables en mode
     * tactile) — et aucune navigation explicite : le focus
     * pouvait fuir vers le contenu derrière le menu, d'où
     * « souris obligée » sur boîtier.
     *
     * Maintenant : boutons focusables en mode tactile, style
     * de focus franc (fond accent, texte sombre, liseré
     * clair), section courante marquée, ids + nextFocus
     * haut/bas explicites bornés aux extrémités (gauche/
     * droite sur soi), voile plein écran qui consomme le
     * tactile hors menu (clic = fermer), bringToFront +
     * requestFocus immédiat et différé (post). Les touches
     * sont en plus piégées dans dispatchKeyEvent tant que le
     * menu est ouvert : haut/bas déplacent, OK/Entrée
     * valident, Droite/Retour/Échap/Menu ferment en
     * restaurant le focus précédent, Gauche reste sur place
     * (bord gauche de l'écran). Le focus ne peut donc pas
     * passer derrière le menu, même s'il y était déjà.
     */
    private void buildSideMenu(FrameLayout root) {
        // Voile : assombrit le contenu, consomme les clics
        // hors menu (fermeture), jamais focusable D-pad.
        sideMenuScrim = new View(this);
        sideMenuScrim.setBackgroundColor(0xB3000000);
        sideMenuScrim.setVisibility(View.GONE);
        sideMenuScrim.setClickable(true);
        sideMenuScrim.setFocusable(false);
        sideMenuScrim.setOnClickListener(v -> closeSideMenu());
        root.addView(sideMenuScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        sideMenu = new LinearLayout(this);
        sideMenu.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sideBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF52E2114, 0xF50B0805});
        float r = dp(20);
        sideBg.setCornerRadii(new float[]{
                0, 0, r, r, r, r, 0, 0});
        sideBg.setStroke(dp(1), LINE);
        sideMenu.setBackground(sideBg);
        sideMenu.setElevation(dp(16));
        sideMenu.setPadding(dp(18), dp(20), dp(18), dp(18));
        sideMenu.setVisibility(View.GONE);
        sideMenu.setClickable(true);
        sideMenu.setFocusable(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(280), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.START;
        sideMenu.setLayoutParams(lp);
        sideMenu.addView(brandHero(false));
        ScrollView sideScroll = new ScrollView(this);
        sideScroll.setFocusable(false);
        LinearLayout sideList = new LinearLayout(this);
        sideList.setOrientation(LinearLayout.VERTICAL);
        sideScroll.addView(sideList);
        sideMenu.addView(sideScroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        String[][] items = {
                {"direct", "Chaînes"}, {"guide", "Guide TV"},
                {"films", "Films"}, {"series", "Séries"},
                {"search", "Recherche universelle"},
                {"previous", "Chaîne précédente"},
                {"favoris", "★ Favoris"},
                {"recents", "◷ Récents"},
                {AdultChannels.TAB, "🔒 Chaînes adultes"},
                {"sources", "Sources"},
                {"settings", "Paramètres"},
                {"quit", "Quitter l'application"}};
        sideMenuButtons.clear();
        sideMenuKeys.clear();
        for (String[] item : items) {
            Button b = makeButton(item[1]);
            b.setId(View.generateViewId());
            b.setTag(item[0]);
            b.setContentDescription(item[1]);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setTextSize(17);
            b.setMinHeight(dp(52));
            b.setPadding(dp(14), dp(12), dp(14), dp(12));
            // Focusable même en mode tactile (souris utilisée
            // avant la télécommande) : sinon requestFocus()
            // échoue et le D-pad ne voit aucun focus initial.
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
            LinearLayout.LayoutParams blp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(0, dp(3), 0, dp(3));
            b.setLayoutParams(blp);
            styleSideMenuButton(b, false);
            b.setOnFocusChangeListener((v, hasFocus) ->
                    styleSideMenuButton(b, hasFocus));
            b.setOnClickListener(v -> {
                // L'action gère la suite du focus (onglet,
                // dialogue, sortie) : pas de restauration ici.
                closeSideMenu(false);
                switch (item[0]) {
                    case "sources": showSourcesDialog(); break;
                    case "settings": showSettingsDialog(); break;
                    case "guide": showGuideDialog(); break;
                    case "search": showUniversalSearchDialog(); break;
                    case "previous": goPreviousChannel(); break;
                    case "quit": confirmQuit(); break;
                    default:
                        selectTab(item[0]);
                        focusContentAfterSideMenu();
                        break;
                }
            });
            sideMenuButtons.add(b);
            sideMenuKeys.add(item[0]);
            sideList.addView(b);
        }
        // Navigation explicite : haut/bas dans la liste,
        // bornée aux extrémités ; gauche/droite sur soi
        // (le piège dispatchKeyEvent ferme sur Droite).
        for (int i = 0; i < sideMenuButtons.size(); i++) {
            Button b = sideMenuButtons.get(i);
            Button up = sideMenuButtons.get(Math.max(0, i - 1));
            Button down = sideMenuButtons.get(
                    Math.min(sideMenuButtons.size() - 1, i + 1));
            b.setNextFocusUpId(up.getId());
            b.setNextFocusDownId(down.getId());
            b.setNextFocusLeftId(b.getId());
            b.setNextFocusRightId(b.getId());
            b.setNextFocusForwardId(down.getId());
        }
        root.addView(sideMenu);
    }

    /** Focus menu latéral : fond accent + liseré clair,
     *  section courante en gras visuel (liseré accent). */
    private void styleSideMenuButton(Button b, boolean focused) {
        boolean current = tab != null && tab.equals(b.getTag());
        b.setBackground(focused
                ? panelBackground(0xFFF2C14E, ACCENT, TEXT, 3, 999)
                : panelBackground(PANEL_HI, PANEL,
                        current ? ACCENT : LINE,
                        current ? 2 : 1, 999));
        b.setTextColor(focused ? INK : TEXT);
        b.setTypeface(focused || current
                ? Typeface.DEFAULT_BOLD : FONT_MEDIUM);
    }

    private void refreshSideMenuStyles() {
        for (Button b : sideMenuButtons) {
            styleSideMenuButton(b, b.hasFocus());
        }
    }

    private boolean sideMenuOpen() {
        return sideMenu != null
                && sideMenu.getVisibility() == View.VISIBLE;
    }

    private boolean isInSideMenu(View v) {
        for (View cur = v; cur != null;
                cur = cur.getParent() instanceof View
                        ? (View) cur.getParent() : null) {
            if (cur == sideMenu) return true;
        }
        return false;
    }

    private void openSideMenu() {
        if (sideMenu == null || loadGate.isBlocking()) return;
        View focused = getCurrentFocus();
        if (focused != null && !isInSideMenu(focused)) {
            sideMenuPreviousFocus = focused;
        }
        if (sideMenuScrim != null) {
            sideMenuScrim.setVisibility(View.VISIBLE);
            sideMenuScrim.bringToFront();
        }
        sideMenu.setVisibility(View.VISIBLE);
        sideMenu.bringToFront();
        // Focus initial : section courante si elle est dans le
        // menu, sinon premier élément (Chaînes).
        Button target = sideMenuButtons.isEmpty()
                ? null : sideMenuButtons.get(0);
        for (Button b : sideMenuButtons) {
            if (tab != null && tab.equals(b.getTag())) {
                target = b;
                break;
            }
        }
        refreshSideMenuStyles();
        if (target != null) {
            final Button initial = target;
            initial.requestFocus();
            // Après mise en page (visibilité à peine changée,
            // mode tactile souris…) : redemander une fois le
            // menu affiché, sinon le focus reste derrière.
            sideMenu.post(() -> {
                if (sideMenuOpen()) initial.requestFocus();
            });
        }
    }

    /** Ferme et restaure le focus d'avant l'ouverture. */
    private void closeSideMenu() {
        closeSideMenu(true);
    }

    private void closeSideMenu(boolean restoreFocus) {
        boolean wasOpen = sideMenuOpen();
        if (sideMenu != null) sideMenu.setVisibility(View.GONE);
        if (sideMenuScrim != null) {
            sideMenuScrim.setVisibility(View.GONE);
        }
        View previous = sideMenuPreviousFocus;
        sideMenuPreviousFocus = null;
        if (!wasOpen || !restoreFocus || previous == null) return;
        // Restaurer seulement une vue encore affichée (la
        // liste a pu être reconstruite entre-temps).
        previous.post(() -> {
            if (!sideMenuOpen() && previous.isShown()) {
                previous.requestFocus();
            }
        });
    }

    /** Index du bouton menu au focus, -1 si le focus est
     *  ailleurs (derrière le menu). */
    private int sideMenuFocusedIndex() {
        View focused = getCurrentFocus();
        for (int i = 0; i < sideMenuButtons.size(); i++) {
            if (sideMenuButtons.get(i) == focused) return i;
        }
        return -1;
    }

    private void focusSideMenuButton(int index) {
        if (sideMenuButtons.isEmpty()) return;
        int clamped = Math.max(0,
                Math.min(sideMenuButtons.size() - 1, index));
        Button b = sideMenuButtons.get(clamped);
        b.requestFocus();
        b.post(b::requestFocus);
    }

    /**
     * Après validation d'une section au menu : le bouton du
     * menu vient de disparaître, son focus est perdu.
     * Films/Séries retrouvent la première affiche
     * (focusCatalogOnNextBuild de selectTab) ; Direct/
     * Favoris/Récents doivent rendre le focus à la liste,
     * sinon le D-pad repart de nulle part. Ne vole rien si
     * un focus valide existe déjà ; en mode tactile
     * (souris) requestFocus reste sans effet visuel.
     */
    private void focusContentAfterSideMenu() {
        if (sideMenu == null) return;
        sideMenu.post(() -> {
            if (sideMenuOpen()) return;
            View focused = getCurrentFocus();
            if (focused != null && focused.isShown()
                    && !isInSideMenu(focused)) {
                return;
            }
            if (isCatalogTab()) {
                View card = catalogCardByKey.get(catalogFocusedKey);
                if (card == null && !catalogCardByKey.isEmpty()) {
                    card = catalogCardByKey.values().iterator().next();
                }
                if (card != null && card.isShown()) {
                    card.requestFocus();
                    return;
                }
                if (searchField != null && searchField.isShown()) {
                    searchField.requestFocus();
                }
            } else if (listView != null && listView.isShown()) {
                listView.requestFocus();
            }
        });
    }

    /**
     * Piège touches du menu latéral ouvert, appelé en tête
     * de dispatchKeyEvent (avant la vue au focus, qui peut
     * être derrière le menu). true = touche consommée.
     * Haut/bas : déplacement borné ; OK/Entrée : valider ;
     * Droite/Retour/Échap/Menu/Réglages : fermer +
     * restaurer ; Gauche : rester (bord gauche). Les autres
     * touches de navigation (Tab, page…) sont consommées
     * pour ne pas fuir derrière ; volume/muet passent.
     */
    private boolean handleSideMenuKey(KeyEvent event) {
        if (!sideMenuOpen()) return false;
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) {
                    int i = sideMenuFocusedIndex();
                    focusSideMenuButton(i < 0
                            ? sideMenuButtons.size() - 1 : i - 1);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) {
                    int i = sideMenuFocusedIndex();
                    focusSideMenuButton(i < 0 ? 0 : i + 1);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                // Bord gauche : rien à gauche du menu.
                if (down && sideMenuFocusedIndex() < 0) {
                    focusSideMenuButton(0);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS:
            case KeyEvent.KEYCODE_BUTTON_MODE:
                if (down && event.getRepeatCount() == 0) {
                    closeSideMenu();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (down && event.getRepeatCount() == 0) {
                    int i = sideMenuFocusedIndex();
                    if (i >= 0) {
                        sideMenuButtons.get(i).performClick();
                    } else {
                        focusSideMenuButton(0);
                    }
                }
                return true;
            case KeyEvent.KEYCODE_TAB:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_MOVE_HOME:
            case KeyEvent.KEYCODE_MOVE_END:
                return true;
            default:
                return false;
        }
    }

    /**
     * Dialogue à liste commun (AlertDialog items : Paramètres,
     * Mes sources, actions source, Replay, suppression,
     * fichiers USB, menu smartphone…) — 1.6.23 focus explicite,
     * 1.6.24 : sélecteur orange/blanc très visible, barre de
     * défilement permanente, D-pad haut/bas explicite jusqu'au
     * dernier élément (défilement suit le focus, aucun élément
     * sauté), bas sur le dernier -> Fermer/Annuler (ou autre
     * bouton du dialogue), haut depuis un bouton -> dernier
     * élément, boutons au focus visible. Retour ferme toujours.
     */

    /** Premier bouton visible d'un conteneur : focus initial
     *  D-pad (accueil sans source, secours), différé après
     *  mise en page, sans effet gênant au tactile. */
    private void focusFirstButton(View root) {
        if (root == null) return;
        Button target = findFirstButton(root);
        if (target == null) return;
        target.requestFocus();
        target.post(target::requestFocus);
    }

    private Button findFirstButton(View v) {
        if (v instanceof Button && v.getVisibility() == View.VISIBLE) {
            return (Button) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findFirstButton(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Boutons natifs d'un dialogue (1.6.40) : focusables en
     * mode tactile (souris puis télécommande), focus orange/
     * blanc visible, focus initial explicite (vue demandée,
     * sinon Positif, sinon Négatif, sinon Neutre). Sans ceci
     * les dialogues message/formulaire exigeaient la souris
     * sur boîtier après un usage souris.
     */
    private void prepareDialogButtons(AlertDialog dialog,
                                      View initialFocus) {
        if (dialog == null) return;
        Button[] buttons = {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE),
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE),
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)};
        Button first = null;
        for (Button b : buttons) {
            if (b == null) continue;
            if (first == null) first = b;
            final Button button = b;
            installTopBarFocus(b,
                    () -> styleTopBarButton(button, false));
            styleTopBarButton(b, false);
        }
        View target = initialFocus != null ? initialFocus : first;
        if (target != null) {
            final View t = target;
            t.requestFocus();
            t.post(t::requestFocus);
        }
    }

    /** Dialogue simple (message/formulaire) montré avec
     *  boutons D-pad préparés ; retourne le dialogue. */
    private AlertDialog showStyledDialog(
            AlertDialog.Builder builder) {
        return showStyledDialog(builder, null);
    }

    private AlertDialog showStyledDialog(
            AlertDialog.Builder builder, View initialFocus) {
        AlertDialog dialog = builder.create();
        dialog.show();
        prepareDialogButtons(dialog, initialFocus);
        return dialog;
    }

    private AlertDialog showItemsDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.show();
        ListView list = dialog.getListView();
        Button[] buttons = {
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE),
                dialog.getButton(AlertDialog.BUTTON_POSITIVE),
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)};
        Button closeButton = null;
        for (Button b : buttons) {
            if (b == null) continue;
            if (closeButton == null) closeButton = b;
            final Button button = b;
            installTopBarFocus(b,
                    () -> styleTopBarButton(button, false));
            styleTopBarButton(b, false);
        }
        final Button closeRef = closeButton;
        if (list != null && list.getAdapter() != null
                && list.getAdapter().getCount() > 0) {
            list.setFocusable(true);
            list.setFocusableInTouchMode(true);
            list.setItemsCanFocus(false);
            list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
            list.setBackgroundColor(0x00000000);
            list.setDivider(new ColorDrawable(LINE));
            list.setDividerHeight(1);
            list.setSelector(listSelector());
            list.setDrawSelectorOnTop(true);
            list.setVerticalScrollBarEnabled(true);
            list.setScrollbarFadingEnabled(false);
            list.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            list.setSelection(0);
            list.requestFocus();
            list.post(() -> {
                if (dialog.isShowing()) {
                    list.requestFocus();
                    if (list.getSelectedItemPosition() < 0) {
                        list.setSelection(0);
                    }
                }
            });
            dialog.setOnKeyListener((d, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                int count = list.getAdapter() == null
                        ? 0 : list.getAdapter().getCount();
                if (count == 0) return false;
                boolean onButton = false;
                for (Button b : buttons) {
                    if (b != null && b.hasFocus()) onButton = true;
                }
                if (onButton) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        list.requestFocus();
                        selectListPosition(list, count - 1, false);
                        return true;
                    }
                    return keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (!list.hasFocus()) return false;
                int current = list.getSelectedItemPosition();
                if (current < 0) current = 0;
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_DOWN: {
                        int target = EpisodePickerNav.moveDown(
                                current, count);
                        if (target == EpisodePickerNav.CLOSE) {
                            if (closeRef != null) {
                                closeRef.requestFocus();
                            }
                        } else {
                            selectListPosition(list, target, true);
                        }
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_UP: {
                        int target = EpisodePickerNav.moveUp(
                                current, count);
                        if (target != EpisodePickerNav.HEADER) {
                            selectListPosition(list, target, false);
                        } // premier élément : rester, pas de fuite
                        return true;
                    }
                    case KeyEvent.KEYCODE_PAGE_DOWN:
                        selectListPosition(list,
                                EpisodePickerNav.page(
                                        current, count, 10), true);
                        return true;
                    case KeyEvent.KEYCODE_PAGE_UP:
                        selectListPosition(list,
                                EpisodePickerNav.page(
                                        current, count, -10), false);
                        return true;
                    case KeyEvent.KEYCODE_MOVE_HOME:
                        selectListPosition(list, 0, false);
                        return true;
                    case KeyEvent.KEYCODE_MOVE_END:
                        selectListPosition(list, count - 1, true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        return true;
                    default:
                        return false;
                }
            });
        } else if (closeRef != null) {
            closeRef.requestFocus();
            closeRef.post(closeRef::requestFocus);
        }
        return dialog;
    }


    // ---- Dialogues persistants Paramètres (1.6.43) ----
    // Avant : setItems fermait Paramètres à chaque choix,
    // le sous-dialogue fermé ne rouvrait rien (retour
    // manuel). Désormais Paramètres et la section ouverte
    // restent affichés sous le sous-dialogue, position de
    // liste et focus conservés ; fermeture seulement par
    // Retour/Fermer de David. Exceptions plein écran
    // (lecteur, guide, sélecteur fichier système,
    // redémarrage) : le dialogue reste dessous et réapparaît
    // au retour, sauf arrêt/redémarrage de l'app.
    private final java.util.Map<String, AlertDialog>
            persistentDialogs = new java.util.HashMap<>();
    private final java.util.Map<String, ArrayAdapter<String>>
            persistentAdapters = new java.util.HashMap<>();
    private final java.util.Map<String,
            java.util.function.IntConsumer> persistentHandlers =
            new java.util.HashMap<>();
    private final java.util.Map<String,
            java.util.function.Supplier<java.util.List<String>>>
            persistentSuppliers = new java.util.HashMap<>();
    private int settingsPosition;
    private boolean reopenSettingsAfterLearn;
    private java.util.List<Runnable> settingsActions;
    private java.util.List<Runnable> favGroupActions;
    private java.util.List<Runnable> favKeyActions;
    private java.util.List<Runnable> powerKeyActions;
    private java.util.List<Runnable> parentalActions;
    private java.util.List<Runnable> appControlActions;
    private java.util.List<String> groupsDialogGroups;
    private java.util.List<String> watchlistEntries;

    private void refreshPersistentDialog(String key) {
        ArrayAdapter<String> adapter = persistentAdapters.get(key);
        java.util.function.Supplier<java.util.List<String>> supplier =
                persistentSuppliers.get(key);
        AlertDialog dialog = persistentDialogs.get(key);
        if (adapter == null || supplier == null
                || dialog == null || !dialog.isShowing()) return;
        ListView list = dialog.getListView();
        int pos = list == null ? 0
                : list.getSelectedItemPosition();
        java.util.List<String> labels = supplier.get();
        adapter.clear();
        adapter.addAll(labels);
        adapter.notifyDataSetChanged();
        if (list != null && !labels.isEmpty()) {
            list.setSelection(DialogNavPolicy.clampPosition(
                    Math.max(0, pos), labels.size()));
        }
    }

    private void dismissPersistentDialog(String key) {
        AlertDialog dialog = persistentDialogs.get(key);
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    /**
     * Liste qui ne se ferme pas au choix : l'action tourne,
     * les libellés se rafraîchissent en place, la position
     * est conservée. Réappel pendant qu'elle est ouverte
     * (actions qui rouvraient le dialogue) = simple
     * rafraîchissement, jamais un doublon empilé.
     */
    private AlertDialog showPersistentItemsDialog(
            String key, String title,
            java.util.function.Supplier<java.util.List<String>>
                    supplier,
            java.util.function.IntConsumer handler,
            int initialPosition) {
        persistentSuppliers.put(key, supplier);
        persistentHandlers.put(key, handler);
        AlertDialog existing = persistentDialogs.get(key);
        if (existing != null && existing.isShowing()) {
            refreshPersistentDialog(key);
            return existing;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1,
                new ArrayList<>(supplier.get())) {
            @Override
            public View getView(int pos, View convertView,
                                ViewGroup parent) {
                View v = super.getView(pos, convertView, parent);
                if (v instanceof TextView) {
                    styleChoiceRow((TextView) v, false);
                }
                return v;
            }
        };
        persistentAdapters.put(key, adapter);
        AlertDialog dialog = showItemsDialog(
                new AlertDialog.Builder(this)
                        .setTitle(title)
                        .setAdapter(adapter, null)
                        .setNegativeButton("Fermer", null));
        persistentDialogs.put(key, dialog);
        ListView list = dialog.getListView();
        if (list != null) {
            // Remplace le listener framework (qui fermait le
            // dialogue à chaque choix) : action sans fermeture.
            list.setOnItemClickListener((parent, view, pos, id) -> {
                if ("settings".equals(key)) {
                    settingsPosition = pos;
                }
                java.util.function.IntConsumer h =
                        persistentHandlers.get(key);
                if (h != null) h.accept(pos);
                refreshPersistentDialog(key);
                if ("settings".equals(key)) {
                    refreshPersistentDialog("settings");
                }
            });
            int target = DialogNavPolicy.clampPosition(initialPosition,
                    adapter.getCount());
            list.post(() -> {
                if (dialog.isShowing()) {
                    list.requestFocus();
                    selectListPosition(list, target, true);
                }
            });
        }
        dialog.setOnDismissListener(d -> {
            persistentDialogs.remove(key);
            persistentAdapters.remove(key);
            persistentHandlers.remove(key);
            persistentSuppliers.remove(key);
            // Retour au Paramètres resté ouvert dessous :
            // libellés (thème, décalage, aperçu…) à jour,
            // même position.
            if (!"settings".equals(key)) {
                refreshPersistentDialog("settings");
            }
        });
        return dialog;
    }

    /**
     * Sélection D-pad dans une ListView de dialogue avec
     * défilement garanti : ligne cible entièrement visible
     * gardée à sa place, sinon amenée en bas (descente) ou
     * en haut (montée). Partagé dialogue épisodes / listes
     * de choix.
     */
    private void selectListPosition(ListView list, int pos,
                                    boolean movingDown) {
        int count = list.getAdapter() == null
                ? 0 : list.getAdapter().getCount();
        if (count <= 0) return;
        int target = EpisodePickerNav.clamp(pos, count);
        int first = list.getFirstVisiblePosition();
        View child = list.getChildAt(target - first);
        int listHeight = list.getHeight();
        if (child != null && listHeight > 0
                && child.getTop() >= 0
                && child.getBottom() <= listHeight) {
            list.setSelectionFromTop(target, child.getTop());
        } else if (movingDown && listHeight > 0) {
            View anyChild = list.getChildAt(0);
            int rowHeight = anyChild != null
                    ? anyChild.getHeight() : dp(56);
            list.setSelectionFromTop(target,
                    Math.max(0, listHeight - rowHeight));
        } else {
            list.setSelectionFromTop(target, 0);
        }
    }

    /** Ligne de liste déroulante (Spinner) : élément courant
     *  orange/gras/✓, curseur D-pad fond éclairci + contour
     *  blanc épais, pressé tactile ambre (1.6.24). */
    private void styleChoiceRow(TextView t, boolean current) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},
                topBarDrawable(AMBER, TEXT, 3));
        bg.addState(new int[]{android.R.attr.state_focused},
                topBarDrawable(current ? ACCENT : 0xFF3A2C1B,
                        TEXT, 3));
        bg.addState(new int[]{android.R.attr.state_selected},
                topBarDrawable(current ? ACCENT : 0xFF3A2C1B,
                        TEXT, 3));
        bg.addState(new int[]{},
                topBarDrawable(current ? ACCENT : PANEL,
                        current ? AMBER : LINE,
                        current ? 2 : 1));
        t.setBackground(bg);
        int[][] states = {
                {android.R.attr.state_pressed},
                {android.R.attr.state_focused},
                {android.R.attr.state_selected},
                {}};
        int[] colors = {INK,
                current ? INK : TEXT,
                current ? INK : TEXT,
                current ? INK : TEXT};
        t.setTextColor(new android.content.res.ColorStateList(
                states, colors));
        t.setTypeface(current
                ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setMinHeight(dp(52));
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
    }

    // ------------------------------------------------ Fonctions TV 1.6.41
    // Guide EPG, recherche universelle, groupes, PIN parental,
    // zapping, watchlist/rappels, thèmes, sauvegarde chiffrée.
    // Tout est local : aucune requête réseau ajoutée, aucune
    // seconde connexion fournisseur, fenêtres bornées pour
    // boîtier 2 Go, D-pad via les dialogues à liste existants.

    private java.util.List<String> pinnedGroups() {
        return store == null ? new ArrayList<>()
                : store.listPref("pinned_groups");
    }

    private java.util.Set<String> hiddenGroups() {
        return store == null ? new java.util.HashSet<>()
                : new java.util.LinkedHashSet<>(
                        store.listPref("hidden_groups"));
    }

    private java.util.Set<String> lockedGroups() {
        return store == null ? new java.util.HashSet<>()
                : new java.util.LinkedHashSet<>(
                        store.listPref("locked_groups"));
    }

    private java.util.Set<String> lockedChannelKeys() {
        return store == null ? new java.util.HashSet<>()
                : new java.util.LinkedHashSet<>(
                        store.listPref("locked_channels"));
    }

    private boolean isChannelLocked(Channel channel) {
        if (channel == null || store == null) return false;
        // Chaîne adulte hors onglet Adultes déverrouillé :
        // verrouillée partout (Direct exclu, Favoris,
        // recherche, guide, récents), PIN défaut 0000 ou
        // PIN parental personnalisé.
        if (AdultChannels.isAdult(channel)
                && !adultUnlockedSession) {
            return true;
        }
        return !store.stringPref("pin_hash", "").isEmpty()
                && TvFeatures.isLocked(channel,
                        lockedChannelKeys(), lockedGroups());
    }

    /** true = lecture autorisée ; sinon dialogue PIN puis proceed. */
    private boolean checkParental(Channel channel, Runnable proceed) {
        boolean adult = AdultChannels.isAdult(channel)
                && !adultUnlockedSession;
        if (!adult && (!isChannelLocked(channel)
                || parentalUnlockedSession)) return true;
        stopPreview();
        promptPin(adult ? "🔒 Chaînes adultes"
                        : "🔒 Contrôle parental",
                "« " + channel.name + " » est verrouillé. "
                        + "Saisis le PIN pour cette session.",
                () -> {
                    if (adult) {
                        // Déverrouillage durable seulement
                        // dans l'onglet Adultes ; depuis
                        // Favoris/recherche, lecture ponctuelle
                        // sans ouvrir l'onglet ensuite.
                        if (AdultChannels.TAB.equals(tab)) {
                            adultUnlockedSession = true;
                        }
                    } else {
                        parentalUnlockedSession = true;
                    }
                    proceed.run();
                }, adult);
        return false;
    }

    private void promptPin(String title, String message,
                           Runnable onOk) {
        promptPin(title, message, onOk, false);
    }

    /**
     * Dialogue PIN. {@code adultPin} : PIN de l'onglet
     * Adultes (défaut 0000 si aucun PIN personnalisé) ;
     * sinon PIN parental strict (hash requis).
     */
    private void promptPin(String title, String message,
                           Runnable onOk, boolean adultPin) {
        EditText field = makeField("PIN (4 à 8 chiffres)", true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(makeLabel(message, 15, TEXT));
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Valider", (d, w) -> {
                    String pin = field.getText().toString().trim();
                    boolean ok = adultPin
                            ? AdultChannels.pinMatches(
                                    store.stringPref("pin_salt", ""),
                                    store.stringPref("pin_hash", ""),
                                    pin)
                            : TvFeatures.pinMatches(
                                    store.stringPref("pin_salt", ""),
                                    store.stringPref("pin_hash", ""),
                                    pin);
                    if (ok) {
                        onOk.run();
                    } else {
                        Toast.makeText(this, "PIN incorrect",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.show();
        prepareDialogButtons(dialog, field);
    }

    /** Confirmation quitter racine (1.6.41), Non par défaut, D-pad. */
    private void confirmQuit() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Quitter l'application ?")
                .setMessage("Veux-tu quitter Donbonbon TV ?")
                .setPositiveButton("Oui", (d, w) -> {
                    stopPreview();
                    finishAffinity();
                })
                .setNegativeButton("Non", null)
                .setNeutralButton("↻ Redémarrer l'app",
                        (d, w) -> restartApp1642())
                .create();
        dialog.show();
        // Focus initial sur Non (choix sûr), gauche/droite D-pad
        // bascule Oui/Non explicitement.
        prepareDialogButtons(dialog,
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE));
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) {
                return false;
            }
            Button oui = dialog.getButton(
                    AlertDialog.BUTTON_POSITIVE);
            Button non = dialog.getButton(
                    AlertDialog.BUTTON_NEGATIVE);
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                Button target = oui != null && oui.hasFocus()
                        ? non : oui;
                if (target != null) target.requestFocus();
                return true;
            }
            return false;
        });
    }

    private void recordZap(Channel channel) {
        if (store == null || channel == null || channel.vod
                || channel.series || channel.transientPlayback) {
            return;
        }
        store.setListPref("zap_history", TvFeatures.pushZap(
                store.listPref("zap_history"), channel.key()));
    }

    /** Ouvre une chaîne/film/série depuis guide/recherche/historique. */
    private void openChannel1641(Channel channel) {
        if (channel == null) return;
        if (!checkParental(channel,
                () -> openChannel1641(channel))) return;
        if (channel.vod || Library.isSeriesContainer(channel)) {
            showTitleDetail(channel);
            return;
        }
        if (stalkerUnresolved(channel)) {
            resolveStalkerThen(channel,
                    () -> openChannel1641(channel));
            return;
        }
        if (!playableUrl(channel.url)) {
            showErrorDialog("Flux indisponible",
                    "« " + channel.name + " » n'a pas de lien "
                            + "de lecture utilisable dans ta source.");
            return;
        }
        if (playerLaunchInFlight) return;
        playerLaunchInFlight = true;
        stopPreview();
        java.util.List<Channel> playlist = new ArrayList<>();
        for (Channel c : live) {
            if (AdultChannels.isAdult(c)
                    && !AdultChannels.isAdult(channel)) {
                continue;
            }
            if (!TvFeatures.isHidden(c.group, hiddenGroups())) {
                playlist.add(c);
            }
        }
        int index = playlist.indexOf(channel);
        if (index < 0) {
            playlist = new ArrayList<>(
                    java.util.Collections.singletonList(channel));
            index = 0;
        }
        PlaylistHolder.parentChannel = null;
        PlaylistHolder.source = active;
        PlaylistHolder.channels = playlist;
        PlaylistHolder.index = index;
        store.addRecent(channel);
        recordZap(channel);
        if (!prepareFreshChannelOpen(channel)) {
            cancelCatalogLoadForPlayback();
        }
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    private void goPreviousChannel() {
        if (store == null) return;
        String current = previewChannel == null
                ? "" : previewChannel.key();
        String key = TvFeatures.previousZapKey(
                store.listPref("zap_history"), current);
        Channel target = key.isEmpty() ? null
                : channelByKey.get(key);
        if (target == null) {
            Toast.makeText(this,
                    "Aucune chaîne précédente dans l'historique",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        openChannel1641(target);
    }

    private void showZapHistoryDialog() {
        java.util.List<Channel> channels = new ArrayList<>();
        if (store != null) {
            for (String key : store.listPref("zap_history")) {
                Channel c = channelByKey.get(key);
                if (c != null && !channels.contains(c)) {
                    channels.add(c);
                }
            }
        }
        if (channels.isEmpty()) {
            showErrorDialog("Historique de zapping",
                    "Aucune chaîne regardée pour l'instant "
                            + "dans cette source.");
            return;
        }
        String[] labels = new String[channels.size()];
        for (int i = 0; i < channels.size(); i++) {
            Channel c = channels.get(i);
            labels[i] = (i == 0 ? "▶ " : "↺ ") + c.name
                    + (c.group == null || c.group.isEmpty()
                            ? "" : "  •  " + c.group);
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Historique de zapping")
                .setItems(labels, (d, which) ->
                        openChannel1641(channels.get(which)))
                .setNegativeButton("Fermer", null));
    }

    // ---- Guide TV ----

    private String programmeTimeLabel(Epg.Programme p) {
        int offset = store.intPref("epg_offset_min", 0);
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("EEE dd/MM HH:mm",
                        java.util.Locale.FRENCH);
        String start = fmt.format(new java.util.Date(
                TvFeatures.shiftedMs(p.start, offset)));
        String stop = p.stop > p.start
                ? "–" + new java.text.SimpleDateFormat("HH:mm",
                        java.util.Locale.FRENCH).format(
                        new java.util.Date(TvFeatures.shiftedMs(
                                p.stop, offset)))
                : "";
        return start + stop;
    }

    /**
     * Grille guide légère : fenêtre bornée de chaînes
     * (catégorie Direct courante si active), programme en
     * cours + suivant par ligne, OK = guide 1 chaîne
     * (passé catchup, en cours redémarrage, futur rappel).
     * Données EPG déjà chargées, aucun scan bloquant.
     */
    /** Guide TV (1.6.42) : grille 2D par défaut. */
    private void showGuideDialog() {
        showGuideGridDialog();
    }

    /** Guide maintenant/suivant 1.6.41, conservé. */
    private void showGuideNowNextDialog() {
        triggerEpgOnGuideOpen();
        checkWatchlistReminders();
        if (live.isEmpty()) {
            showErrorDialog("Guide TV",
                    "Aucune chaîne chargée pour l'instant.");
            return;
        }
        java.util.List<Channel> channels = new ArrayList<>();
        for (Channel c : live) {
            if (AdultChannels.isAdult(c)
                    && !(AdultChannels.TAB.equals(tab)
                            && adultUnlockedSession)) {
                continue;
            }
            if (TvFeatures.isHidden(c.group, hiddenGroups())) {
                continue;
            }
            if ("direct".equals(tab) && !category.isEmpty()
                    && !category.equals(
                            c.group == null ? "" : c.group.trim())) {
                continue;
            }
            channels.add(c);
        }
        if (channels.isEmpty()) {
            channels = AdultChannels.filterNonAdult(live);
        }
        int focus = guideWindowStart >= 0 ? guideWindowStart
                : previewChannel == null
                        ? 0 : Math.max(0,
                                channels.indexOf(previewChannel));
        int[] window = TvFeatures.guideWindow(channels.size(),
                focus, TvFeatures.GUIDE_CHANNEL_WINDOW);
        // guideWindow centre : recaler sur le début demandé
        // pour la pagination Suivantes/Précédentes.
        if (guideWindowStart >= 0) {
            int start = Math.max(0, Math.min(
                    Math.max(0, channels.size()
                            - TvFeatures.GUIDE_CHANNEL_WINDOW),
                    guideWindowStart));
            window = new int[]{start, Math.min(channels.size(),
                    start + TvFeatures.GUIDE_CHANNEL_WINDOW)};
        }
        final int[] guideWindow = window;
        final int guideTotal = channels.size();
        java.util.List<Channel> shown = new ArrayList<>(
                channels.subList(window[0], window[1]));
        String[] labels = new String[shown.size()];
        for (int i = 0; i < shown.size(); i++) {
            Channel c = shown.get(i);
            String nowNext = epg == null ? ""
                    : epg.nowNext(c.tvgId);
            labels[i] = (isChannelLocked(c) ? "🔒 " : "")
                    + c.name
                    + (nowNext.isEmpty()
                            ? "\n" + epgEmptyChannelLabel()
                            : "\n" + nowNext);
        }
        String epgLabel = epgStatusLabel();
        String title = "Guide TV"
                + (epgLabel.isEmpty() ? ""
                        : " (" + epgLabel + ")")
                + " — " + (guideWindow[0] + 1) + "–" + guideWindow[1]
                + " / " + guideTotal;
        final boolean epgMissing = epg == null || epg.isEmpty();
        AlertDialog guideDialog = showItemsDialog(
                new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(labels, (d, which) ->
                        showChannelGuide(shown.get(which)))
                .setNeutralButton(epgMissing
                                ? "↻ Réessayer le guide"
                                : "Décalage…",
                        (d, w) -> {
                            if (epgMissing) {
                                retryEpgFromGuide();
                                showGuideNowNextDialog();
                            } else {
                                showEpgOffsetDialog();
                            }
                        })
                .setPositiveButton(guideWindow[1] < guideTotal
                                ? "Chaînes suivantes ▶"
                                : guideWindow[0] > 0
                                        ? "◀ Chaînes précédentes"
                                        : "Fermer",
                        (d, w) -> {
                            if (guideWindow[1] < guideTotal) {
                                guideWindowStart = guideWindow[1];
                                showGuideDialog();
                            } else if (guideWindow[0] > 0) {
                                guideWindowStart = Math.max(0,
                                        guideWindow[0]
                                                - TvFeatures
                                                        .GUIDE_CHANNEL_WINDOW);
                                showGuideDialog();
                            }
                        })
                .setNegativeButton("Fermer", (d, w) ->
                        guideWindowStart = -1));
        registerOpenGuideDialog(guideDialog, "maintenant", null);
    }

    /** Guide 1 chaîne : passé/en cours/futur, actions selon état. */
    private void showChannelGuide(Channel channel) {
        triggerEpgOnGuideOpen();
        java.util.List<Epg.Programme> programmes = epg == null
                ? new ArrayList<>() : epg.programmes(channel.tvgId);
        long now = System.currentTimeMillis();
        // Fenêtre utile : 24 derniers passés + en cours + futurs.
        java.util.List<Epg.Programme> shown = new ArrayList<>();
        for (Epg.Programme p : programmes) {
            if (p.stop == 0 || p.stop > now - 24L * 3600_000L) {
                shown.add(p);
            }
        }
        if (shown.size() > 60) {
            shown = new ArrayList<>(shown.subList(
                    shown.size() - 60, shown.size()));
        }
        if (shown.isEmpty()) {
            String epgLabel = epgStatusLabel();
            boolean epgMissing = epg == null || epg.isEmpty();
            AlertDialog emptyDialog = showItemsDialog(
                    new AlertDialog.Builder(this)
                    .setTitle("Guide — " + channel.name)
                    .setMessage(epgMissing
                            ? epgLabel + ". "
                                    + (epgState
                                            == EpgLoadPolicy
                                                    .UNAVAILABLE
                                            ? "Ta source ne déclare "
                                                    + "pas de guide "
                                                    + "exploitable "
                                                    + "pour ses "
                                                    + "chaînes."
                                            : "Le chargement est "
                                                    + "planifié sans "
                                                    + "concurrencer "
                                                    + "le flux (1 "
                                                    + "connexion) ; "
                                                    + "ce dialogue se "
                                                    + "mettra à jour "
                                                    + "à l'arrivée du "
                                                    + "guide.")
                            : "Aucun programme dans le guide "
                                    + "pour cette chaîne "
                                    + "(identifiant de chaîne "
                                    + "non reconnu par le "
                                    + "guide du fournisseur).")
                    .setPositiveButton("Lire la chaîne",
                            (d, w) -> openChannel1641(channel))
                    .setNeutralButton(epgMissing
                                    ? "↻ Réessayer le guide"
                                    : null,
                            (d, w) -> {
                                retryEpgFromGuide();
                                showChannelGuide(channel);
                            })
                    .setNegativeButton("Fermer", null));
            registerOpenGuideDialog(emptyDialog, "chaine",
                    channel);
            return;
        }
        final java.util.List<Epg.Programme> list = shown;
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Epg.Programme p = list.get(i);
            TvFeatures.ProgrammeState state =
                    TvFeatures.programmeState(p.start, p.stop, now);
            String icon = state == TvFeatures.ProgrammeState.CURRENT
                    ? "▶ " : state == TvFeatures.ProgrammeState.PAST
                            ? "↺ " : "🔔 ";
            labels[i] = icon + programmeTimeLabel(p)
                    + " — " + p.title;
        }
        AlertDialog channelDialog = showItemsDialog(
                new AlertDialog.Builder(this)
                .setTitle("Guide — " + channel.name)
                .setItems(labels, (d, which) ->
                        onGuideProgramme(channel, list.get(which)))
                .setPositiveButton("Lire la chaîne",
                        (d, w) -> openChannel1641(channel))
                .setNegativeButton("Fermer", null));
        registerOpenGuideDialog(channelDialog, "chaine", channel);
    }

    private void onGuideProgramme(Channel channel,
                                  Epg.Programme programme) {
        long now = System.currentTimeMillis();
        TvFeatures.ProgrammeState state = TvFeatures.programmeState(
                programme.start, programme.stop, now);
        long duration = programme.stop > programme.start
                ? programme.stop - programme.start : 3600_000L;
        if (state == TvFeatures.ProgrammeState.FUTURE) {
            addWatchlist(channel, programme);
            return;
        }
        if (!checkParental(channel,
                () -> onGuideProgramme(channel, programme))) {
            return;
        }
        if (state == TvFeatures.ProgrammeState.CURRENT) {
            java.util.List<String> labels = new ArrayList<>();
            java.util.List<Runnable> actions = new ArrayList<>();
            labels.add("▶ Lire en direct");
            actions.add(() -> openChannel1641(channel));
            if (TvFeatures.canRestart(channel.hasReplay(),
                    programme.start, programme.stop, now)) {
                labels.add("↺ Redémarrer le programme (replay)");
                actions.add(() -> playCatchup(channel,
                        programme.title + " (redémarrage)",
                        programme.start, duration));
            }
            labels.add("🔔 Rappeler / watchlist");
            actions.add(() -> addWatchlist(channel, programme));
            showItemsDialog(new AlertDialog.Builder(this)
                    .setTitle(programme.title)
                    .setItems(labels.toArray(new String[0]),
                            (d, which) -> actions.get(which).run())
                    .setNegativeButton("Fermer", null));
            return;
        }
        // Passé : catchup si le fournisseur le propose.
        if (TvFeatures.canCatchup(channel.hasReplay(),
                channel.replayDays(), programme.start, now)) {
            playCatchup(channel, programme.title + " (replay)",
                    programme.start, duration);
        } else {
            showErrorDialog("Replay",
                    "Le replay n'est pas proposé pour ce "
                            + "programme par ta source (archive "
                            + "absente ou programme trop ancien).");
        }
    }

    private void showEpgOffsetDialog() {
        java.util.List<Integer> offsets = new ArrayList<>();
        for (int m = -360; m <= 360; m += 30) offsets.add(m);
        int current = TvFeatures.clampEpgOffsetMinutes(
                store.intPref("epg_offset_min", 0));
        // Persistant (1.6.43) : choix appliqué, ✓ déplacé,
        // dialogue et Paramètres restent ouverts (avant :
        // fermeture + ouverture forcée du guide).
        showPersistentItemsDialog("epg-offset",
                "Décalage horaire EPG (affichage)",
                () -> {
                    int cur = TvFeatures.clampEpgOffsetMinutes(
                            store.intPref("epg_offset_min", 0));
                    java.util.List<String> labels =
                            new ArrayList<>();
                    for (int m : offsets) {
                        labels.add((m == cur ? "✓ " : "")
                                + (m == 0 ? "Aucun décalage"
                                        : (m > 0 ? "+" : "")
                                                + (m / 60) + " h"
                                                + (m % 60 == 0 ? ""
                                                        : " " + Math.abs(m % 60)
                                                                + " min")));
                    }
                    return labels;
                },
                which -> {
                    store.setIntPref("epg_offset_min",
                            offsets.get(which));
                    Toast.makeText(this,
                            "Décalage EPG : " + epgOffsetLabel(),
                            Toast.LENGTH_SHORT).show();
                },
                Math.max(0, offsets.indexOf(current)));
    }

    // ---- Recherche universelle ----

    private void showUniversalSearchDialog() {
        java.util.List<String> history = store == null
                ? new ArrayList<>()
                : store.listPref("search_history");
        java.util.List<String> labels = new ArrayList<>();
        labels.add("🔍 Nouvelle recherche…");
        for (String h : history) labels.add("◷ " + h);
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Recherche universelle (source active)")
                .setItems(labels.toArray(new String[0]),
                        (d, which) -> {
                            if (which == 0) {
                                promptUniversalSearch("");
                            } else {
                                runUniversalSearch(
                                        history.get(which - 1));
                            }
                        })
                .setNegativeButton("Fermer", null));
    }

    private void promptUniversalSearch(String initial) {
        EditText field = makeField(
                "Chaîne, film, série ou programme…", false);
        field.setText(initial);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(makeLabel(
                "Source active seulement, aucun réseau : "
                        + "chaînes, films, séries et programmes "
                        + "du guide déjà chargé.", 14, MUTED));
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Recherche universelle")
                .setView(box)
                .setPositiveButton("Rechercher", (d, w) ->
                        runUniversalSearch(
                                field.getText().toString()))
                .setNegativeButton("Annuler", null)
                .create();
        dialog.show();
        prepareDialogButtons(dialog, field);
    }

    private void runUniversalSearch(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim();
        if (q.length() < 2) {
            Toast.makeText(this,
                    "Saisis au moins 2 caractères",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        store.setListPref("search_history",
                TvFeatures.addSearchHistory(
                        store.listPref("search_history"), q));
        java.util.List<Channel> liveCopy =
                AdultChannels.filterNonAdult(live);
        java.util.List<Channel> vodCopy = new ArrayList<>(vod);
        java.util.List<Channel> seriesCopy = new ArrayList<>(series);
        Epg epgCopy = epg;
        executeListIo(() -> {
            java.util.List<TvFeatures.SearchHit> hits =
                    TvFeatures.universalSearch(q, liveCopy, vodCopy,
                            seriesCopy, epgCopy);
            runOnUiThread(() -> showUniversalResults(q, hits));
        });
    }

    private void showUniversalResults(
            String q, java.util.List<TvFeatures.SearchHit> hits) {
        if (hits.isEmpty()) {
            showErrorDialog("Recherche universelle",
                    "Aucun résultat pour « " + q + " » dans la "
                            + "source active (catalogue/guide "
                            + "chargés).");
            return;
        }
        String[] labels = new String[hits.size()];
        for (int i = 0; i < hits.size(); i++) {
            labels[i] = hits.get(i).label();
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Résultats — " + q)
                .setItems(labels, (d, which) -> {
                    TvFeatures.SearchHit hit = hits.get(which);
                    if (!hit.programmeTitle.isEmpty()) {
                        showChannelGuide(hit.channel);
                    } else {
                        openChannel1641(hit.channel);
                    }
                })
                .setNegativeButton("Fermer", null));
    }

    // ---- Groupes épinglés/masqués/verrouillés ----

    private java.util.List<String> allDirectGroups() {
        java.util.LinkedHashSet<String> groups =
                new java.util.LinkedHashSet<>();
        for (Channel c : live) {
            if (c.group != null && !c.group.trim().isEmpty()) {
                groups.add(c.group.trim());
            }
        }
        for (String g : liveCategories.values()) {
            if (g != null && !g.trim().isEmpty()) groups.add(g.trim());
        }
        return new ArrayList<>(groups);
    }

    private void showGroupsDialog() {
        java.util.List<String> groups = allDirectGroups();
        if (groups.isEmpty()) {
            showErrorDialog("Groupes Direct",
                    "Aucune catégorie Direct chargée pour "
                            + "l'instant. Actualise la source, "
                            + "puis réessaie.");
            return;
        }
        groupsDialogGroups = groups;
        showPersistentItemsDialog("groups",
                "Groupes Direct (📌 épinglé, 🙈 masqué, 🔒 verrouillé)",
                () -> {
                    java.util.List<String> pinned = pinnedGroups();
                    java.util.Set<String> hidden = hiddenGroups();
                    java.util.Set<String> locked = lockedGroups();
                    java.util.List<String> labels =
                            new ArrayList<>();
                    for (String g : groupsDialogGroups) {
                        labels.add((pinned.contains(g) ? "📌 " : "")
                                + (hidden.contains(g) ? "🙈 " : "")
                                + (locked.contains(g) ? "🔒 " : "")
                                + g);
                    }
                    return labels;
                },
                which -> showGroupActions(
                        groupsDialogGroups.get(which)),
                0);
    }

    private void showGroupActions(String group) {
        // Persistant : épingler/masquer/verrouiller sans
        // fermer, libellés rafraîchis en place ; Retour
        // revient à la liste des groupes restée ouverte.
        showPersistentItemsDialog("group-actions", group,
                () -> {
                    java.util.List<String> pinned = pinnedGroups();
                    java.util.Set<String> hidden = hiddenGroups();
                    java.util.Set<String> locked = lockedGroups();
                    return java.util.Arrays.asList(
                            pinned.contains(group)
                                    ? "Retirer l'épingle"
                                    : "📌 Épingler en haut",
                            hidden.contains(group)
                                    ? "Afficher ce groupe"
                                    : "🙈 Masquer ce groupe",
                            locked.contains(group)
                                    ? "Déverrouiller (PIN)"
                                    : "🔒 Verrouiller par PIN",
                            "Ouvrir cette catégorie");
                },
                which -> {
                    java.util.List<String> pinned = pinnedGroups();
                    java.util.Set<String> hidden = hiddenGroups();
                    if (which == 0) {
                        if (pinned.contains(group)) {
                            pinned.remove(group);
                        } else {
                            pinned.add(0, group);
                        }
                        store.setListPref("pinned_groups", pinned);
                        afterGroupsChanged();
                    } else if (which == 1) {
                        if (hidden.contains(group)) {
                            hidden.remove(group);
                        } else {
                            hidden.add(group);
                            if (group.equals(category)) category = "";
                        }
                        store.setListPref("hidden_groups",
                                new ArrayList<>(hidden));
                        afterGroupsChanged();
                    } else if (which == 2) {
                        toggleGroupLock(group);
                    } else {
                        // Ouvrir la catégorie : plein écran,
                        // les dialogues se ferment (exception
                        // justifiée, on quitte les réglages).
                        dismissPersistentDialog("group-actions");
                        dismissPersistentDialog("groups");
                        dismissPersistentDialog("settings");
                        tab = "direct";
                        category = group;
                        updateTabStyles();
                        refreshCategories();
                        refreshList();
                    }
                }, 0);
    }

    private void afterGroupsChanged() {
        // Invalide le cache catégories + reliste Direct.
        cachedCategoryItems = null;
        appliedCategoryItems = null;
        refreshCategories();
        refreshList();
        // Rafraîchit en place, sans empiler ni fermer.
        refreshPersistentDialog("groups");
        refreshPersistentDialog("group-actions");
    }

    private void toggleGroupLock(String group) {
        if (store.stringPref("pin_hash", "").isEmpty()) {
            showErrorDialog("Contrôle parental",
                    "Définis d'abord un PIN dans Paramètres > "
                            + "Contrôle parental.");
            return;
        }
        Runnable toggle = () -> {
            java.util.Set<String> locked = lockedGroups();
            if (locked.contains(group)) locked.remove(group);
            else locked.add(group);
            store.setListPref("locked_groups",
                    new ArrayList<>(locked));
            parentalUnlockedSession = false;
            afterGroupsChanged();
        };
        if (parentalUnlockedSession) {
            toggle.run();
        } else {
            promptPin("🔒 Contrôle parental",
                    "Saisis le PIN pour modifier le verrouillage.",
                    () -> {
                        parentalUnlockedSession = true;
                        toggle.run();
                    });
        }
    }

    // ---- Contrôle parental ----

    private void showParentalDialog() {
        showPersistentItemsDialog("parental",
                "Contrôle parental",
                this::buildParentalLabels,
                which -> {
                    if (parentalActions != null
                            && which < parentalActions.size()) {
                        parentalActions.get(which).run();
                    }
                }, 0);
    }

    private java.util.List<String> buildParentalLabels() {
        boolean hasPin = !store.stringPref("pin_hash", "").isEmpty();
        Channel selected = previewChannel;
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add(hasPin
                ? "Changer le PIN (Adultes + contrôle parental)"
                : "Définir un PIN (remplace le 0000 des Adultes)");
        actions.add(this::promptSetPin);
        labels.add(AdultChannels.usesDefaultPin(
                        store.stringPref("pin_hash", ""))
                ? "🔒 Chaînes adultes : PIN par défaut 0000"
                : "🔒 Chaînes adultes : PIN personnalisé");
        actions.add(this::promptSetPin);
        if (hasPin) {
            labels.add("Supprimer le PIN perso et les verrous"
                    + " (Adultes : retour au 0000)");
            actions.add(this::promptRemovePin);
            labels.add(parentalUnlockedSession
                    ? "Verrouiller la session maintenant"
                    : "Déverrouiller pour cette session");
            actions.add(() -> {
                if (parentalUnlockedSession) {
                    parentalUnlockedSession = false;
                    adultUnlockedSession = false;
                    stopPreview();
                    if (AdultChannels.TAB.equals(tab)) {
                        selectTabInternal("direct");
                    } else {
                        refreshList();
                    }
                    showParentalDialog();
                } else {
                    promptPin("🔒 Contrôle parental",
                            "Saisis le PIN.", () -> {
                                parentalUnlockedSession = true;
                                showParentalDialog();
                            });
                }
            });
        }
        if (selected != null) {
            boolean locked = lockedChannelKeys()
                    .contains(selected.key());
            labels.add((locked ? "Déverrouiller la chaîne : "
                    : "🔒 Verrouiller la chaîne : ") + selected.name);
            actions.add(() -> toggleChannelLock(selected));
        }
        labels.add("Verrouiller / masquer / épingler un groupe…");
        actions.add(this::showGroupsDialog);
        parentalActions = actions;
        return labels;
    }

    private void promptSetPin() {
        boolean hasPin = !store.stringPref("pin_hash", "").isEmpty();
        Runnable askNew = () -> {
            EditText field = makeField("Nouveau PIN (4 à 8 chiffres)",
                    true);
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(20), dp(8), dp(20), dp(8));
            box.addView(makeLabel(
                    "Le PIN est stocké haché et salé, jamais "
                            + "en clair. Il remplace le 0000 "
                            + "par défaut de l'onglet Chaînes "
                            + "adultes.",
                    14, MUTED));
            box.addView(field);
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("PIN parental")
                    .setView(box)
                    .setPositiveButton("Enregistrer", (d, w) -> {
                        String pin = field.getText().toString().trim();
                        if (!TvFeatures.validPinFormat(pin)) {
                            Toast.makeText(this,
                                    "PIN invalide (4 à 8 chiffres)",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        String salt = TvFeatures.newSalt();
                        store.setStringPrefSync("pin_salt", salt);
                        store.setStringPrefSync("pin_hash",
                                TvFeatures.pinHash(salt, pin));
                        parentalUnlockedSession = true;
                        Toast.makeText(this, "PIN enregistré",
                                Toast.LENGTH_SHORT).show();
                        showParentalDialog();
                    })
                    .setNegativeButton("Annuler", null)
                    .create();
            dialog.show();
            prepareDialogButtons(dialog, field);
        };
        if (!parentalUnlockedSession) {
            // PIN actuel requis : personnalisé, ou 0000 par
            // défaut des Adultes (sinon n'importe qui pourrait
            // le changer depuis Paramètres).
            promptPin("🔒 Contrôle parental",
                    hasPin ? "Saisis le PIN actuel."
                            : "Saisis le PIN actuel "
                                    + "(0000 par défaut).",
                    () -> {
                        parentalUnlockedSession = true;
                        askNew.run();
                    }, true);
        } else {
            askNew.run();
        }
    }

    private void promptRemovePin() {
        Runnable remove = () -> {
            store.setStringPrefSync("pin_salt", "");
            store.setStringPrefSync("pin_hash", "");
            store.setListPref("locked_groups", new ArrayList<>());
            store.setListPref("locked_channels", new ArrayList<>());
            parentalUnlockedSession = false;
            adultUnlockedSession = false;
            Toast.makeText(this,
                    "PIN personnalisé supprimé — Chaînes "
                            + "adultes : retour au PIN 0000",
                    Toast.LENGTH_LONG).show();
            if (AdultChannels.TAB.equals(tab)) {
                selectTabInternal("direct");
            } else {
                refreshList();
            }
        };
        if (parentalUnlockedSession) {
            remove.run();
        } else {
            promptPin("🔒 Contrôle parental",
                    "Saisis le PIN pour tout déverrouiller.",
                    remove);
        }
    }

    private void toggleChannelLock(Channel channel) {
        if (store.stringPref("pin_hash", "").isEmpty()) {
            showErrorDialog("Contrôle parental",
                    "Définis d'abord un PIN.");
            return;
        }
        Runnable toggle = () -> {
            java.util.Set<String> locked = lockedChannelKeys();
            if (locked.contains(channel.key())) {
                locked.remove(channel.key());
            } else {
                locked.add(channel.key());
            }
            store.setListPref("locked_channels",
                    new ArrayList<>(locked));
            parentalUnlockedSession = false;
            stopPreview();
            refreshList();
            Toast.makeText(this,
                    "Verrouillage mis à jour : " + channel.name,
                    Toast.LENGTH_SHORT).show();
        };
        if (parentalUnlockedSession) {
            toggle.run();
        } else {
            promptPin("🔒 Contrôle parental",
                    "Saisis le PIN pour modifier le verrouillage.",
                    () -> {
                        parentalUnlockedSession = true;
                        toggle.run();
                    });
        }
    }

    // ---- Watchlist / rappels ----

    private void addWatchlist(Channel channel,
                              Epg.Programme programme) {
        java.util.List<String> entries =
                store.listPref("watchlist");
        String entry = TvFeatures.watchlistEntry(channel.key(),
                channel.name, programme.title, programme.start);
        entries.remove(entry);
        entries.add(0, entry);
        while (entries.size() > TvFeatures.MAX_WATCHLIST) {
            entries.remove(entries.size() - 1);
        }
        store.setListPref("watchlist", entries);
        Toast.makeText(this,
                "🔔 Watchlist : " + programme.title
                        + " (" + channel.name + ")",
                Toast.LENGTH_LONG).show();
    }

    private void showWatchlistDialog() {
        java.util.List<String> entries =
                store.listPref("watchlist");
        if (entries.isEmpty()) {
            showErrorDialog("Watchlist",
                    "Aucun programme suivi. Dans le Guide TV, "
                            + "choisis un programme futur pour "
                            + "l'ajouter avec un rappel local.");
            return;
        }
        watchlistEntries = entries;
        showPersistentItemsDialog("watchlist",
                "Watchlist et rappels",
                () -> {
                    java.util.List<String> labels =
                            new ArrayList<>();
                    for (String entry : watchlistEntries) {
                        String[] parts =
                                TvFeatures.parseWatchlistEntry(entry);
                        labels.add(parts == null ? entry
                                : "🔔 " + parts[2] + "\n"
                                        + parts[1] + " — "
                                        + new java.text.SimpleDateFormat(
                                                "EEE dd/MM HH:mm",
                                                java.util.Locale.FRENCH)
                                                .format(new java.util.Date(
                                                        parseLongSafe(parts[3]))));
                    }
                    return labels;
                },
                which -> {
                    java.util.List<String> entriesNow =
                            watchlistEntries;
                    String[] parts = TvFeatures.parseWatchlistEntry(
                            entriesNow.get(which));
                    Channel channel = parts == null ? null
                            : channelByKey.get(parts[0]);
                    java.util.List<String> actions = new ArrayList<>();
                    if (channel != null) {
                        actions.add("Ouvrir la chaîne");
                        actions.add("Guide de la chaîne");
                    }
                    actions.add("Retirer de la watchlist");
                    showItemsDialog(new AlertDialog.Builder(this)
                            .setTitle(parts == null ? "Programme"
                                    : parts[2])
                            .setItems(actions.toArray(new String[0]),
                                    (dd, w) -> {
                                        String action = actions.get(w);
                                        if ("Ouvrir la chaîne"
                                                .equals(action)) {
                                            openChannel1641(channel);
                                        } else if ("Guide de la chaîne"
                                                .equals(action)) {
                                            showChannelGuide(channel);
                                        } else {
                                            entriesNow.remove(which);
                                            store.setListPref(
                                                    "watchlist",
                                                    entriesNow);
                                            if (entriesNow.isEmpty()) {
                                                dismissPersistentDialog(
                                                        "watchlist");
                                            } else {
                                                refreshPersistentDialog(
                                                        "watchlist");
                                            }
                                        }
                                    })
                            .setNegativeButton("Fermer", null));
                }, 0);
    }

    private static long parseLongSafe(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Rappels locaux : à l'ouverture/retour, programme < 10 min. */
    private void checkWatchlistReminders() {
        if (store == null) return;
        // Anti-blocage (1.6.42) : au plus un contrôle/minute,
        // jamais de travail répété écran catalogue inactif.
        long nowMs = System.currentTimeMillis();
        if (!IdleCatalogPolicy.reminderCheckDue(
                lastReminderCheckMs, nowMs)) return;
        lastReminderCheckMs = nowMs;
        try {
            long now = nowMs;
            for (String entry : store.listPref("watchlist")) {
                String[] parts = TvFeatures.parseWatchlistEntry(entry);
                if (parts == null) continue;
                long start = parseLongSafe(parts[3]);
                if (TvFeatures.reminderDue(start, now, 10 * 60_000L)
                        && remindersShown.add(entry)) {
                    Toast.makeText(this,
                            "🔔 Bientôt : " + parts[2]
                                    + " sur " + parts[1],
                            Toast.LENGTH_LONG).show();
                }
            }
        } catch (Throwable ignored) {
            // Rappel best-effort, jamais bloquant.
        }
    }

    // ---- Thèmes ----

    private void showThemeDialog() {
        int current = TvFeatures.clampTheme(
                store.intPref("theme", 0));
        showPersistentItemsDialog("theme",
                "Thème couleur (fond noir premium)",
                () -> {
                    int cur = TvFeatures.clampTheme(
                            store.intPref("theme", 0));
                    java.util.List<String> labels =
                            new ArrayList<>();
                    for (int i = 0;
                            i < TvFeatures.THEME_NAMES.length;
                            i++) {
                        labels.add((i == cur ? "✓ " : "")
                                + TvFeatures.THEME_NAMES[i]);
                    }
                    return labels;
                },
                which -> {
                    store.setIntPref("theme", which);
                    ACCENT = TvFeatures.themeAccent(which);
                    AMBER = TvFeatures.themeAmber(which);
                    Toast.makeText(this,
                            "Thème : " + TvFeatures.THEME_NAMES[which],
                            Toast.LENGTH_SHORT).show();
                    if (!loadGate.isBlocking()) {
                        // recreate() détruit les dialogues :
                        // rouvrir Paramètres à la même
                        // position au retour (1.6.43).
                        if (persistentDialogs.containsKey(
                                "settings")) {
                            store.setIntPref(
                                    "reopen_settings_pos",
                                    settingsPosition + 1);
                        }
                        recreate();
                    }
                }, current);
    }

    // ---- Sauvegarde / restauration chiffrées ----

    private String buildBackupPayload() throws Exception {
        org.json.JSONObject root = new org.json.JSONObject();
        root.put("app", "donbonbon-tv");
        root.put("version", 1);
        root.put("createdMs", System.currentTimeMillis());
        root.put("sources", new org.json.JSONArray(
                store.sourcesJson()));
        root.put("favorites", new org.json.JSONArray(
                store.favoritesJson()));
        root.put("recents", new org.json.JSONArray(
                store.recentsJson()));
        root.put("activeSourceId", store.activeSourceId());
        org.json.JSONObject settings = new org.json.JSONObject();
        settings.put("theme", store.intPref("theme", 0));
        settings.put("epgOffsetMin",
                store.intPref("epg_offset_min", 0));
        settings.put("previewEnabled",
                store.previewEnabled() == null
                        ? org.json.JSONObject.NULL
                        : store.previewEnabled());
        settings.put("sortFilms", store.catalogSort("films"));
        settings.put("sortSeries", store.catalogSort("series"));
        settings.put("yearFilms", store.catalogYear("films"));
        settings.put("yearSeries", store.catalogYear("series"));
        settings.put("pinSalt", store.stringPref("pin_salt", ""));
        settings.put("pinHash", store.stringPref("pin_hash", ""));
        String[] listKeys = {"pinned_groups", "hidden_groups",
                "locked_groups", "locked_channels",
                "search_history", "zap_history", "watchlist"};
        for (String key : listKeys) {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String v : store.listPref(key)) arr.put(v);
            settings.put(key, arr);
        }
        root.put("settings", settings);
        return root.toString();
    }

    private void showBackupDialog() {
        EditText field = makeField(
                "Mot de passe de sauvegarde (6 min)", true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(makeLabel(
                "Sources, favoris, récents et réglages seront "
                        + "chiffrés (AES-GCM) avec ce mot de passe. "
                        + "Aucun identifiant en clair dans le "
                        + "fichier. Garde le mot de passe : sans "
                        + "lui, la sauvegarde est illisible.", 14, TEXT));
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Sauvegarde chiffrée")
                .setView(box)
                .setPositiveButton("Chiffrer et enregistrer…",
                        (d, w) -> {
                            String password = field.getText()
                                    .toString();
                            executeIo(() -> {
                                try {
                                    String encrypted =
                                            TvFeatures.encryptBackup(
                                                    buildBackupPayload(),
                                                    password);
                                    runOnUiThread(() -> {
                                        pendingBackupEncrypted =
                                                encrypted;
                                        launchBackupSavePicker();
                                    });
                                } catch (Exception e) {
                                    runOnUiThread(() -> showErrorDialog(
                                            "Sauvegarde impossible",
                                            e.getMessage() == null
                                                    ? "Échec du chiffrement."
                                                    : e.getMessage()));
                                }
                            });
                        })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.show();
        prepareDialogButtons(dialog, field);
    }

    private void launchBackupSavePicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.setType("application/octet-stream");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_TITLE,
                    "donbonbon-sauvegarde.dbb");
            startActivityForResult(intent, REQ_BACKUP_SAVE);
        } catch (Exception e) {
            // Boîtier sans sélecteur système : dossier externe app.
            writeBackupToAppStorage();
        }
    }

    private void writeBackupToAppStorage() {
        executeIo(() -> {
            try {
                java.io.File dir = getExternalFilesDir(null);
                if (dir == null) dir = getFilesDir();
                java.io.File file = new java.io.File(dir,
                        "donbonbon-sauvegarde.dbb");
                try (java.io.FileOutputStream out =
                             new java.io.FileOutputStream(file)) {
                    out.write(pendingBackupEncrypted.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                }
                String path = file.getAbsolutePath();
                runOnUiThread(() -> showErrorDialog(
                        "Sauvegarde enregistrée",
                        "Fichier chiffré enregistré :\n" + path));
            } catch (Exception e) {
                runOnUiThread(() -> showErrorDialog(
                        "Sauvegarde impossible",
                        "Écriture du fichier impossible sur cet "
                                + "appareil."));
            }
        });
    }

    private void showRestoreDialog() {
        executeIo(() -> {
            java.util.List<java.io.File> files = scanStorageFiles(
                    new String[]{"donbonbon-sauvegarde.dbb"},
                    new String[]{".dbb"});
            runOnUiThread(() -> showStorageFilePicker(
                    "Restaurer une sauvegarde",
                    "Aucune sauvegarde .dbb détectée sur la clé "
                            + "USB ou le stockage. Branche la clé "
                            + "avec donbonbon-sauvegarde.dbb à la "
                            + "racine, puis « Réessayer », ou "
                            + "choisis le fichier manuellement.",
                    files, REQ_BACKUP_OPEN,
                    this::showRestoreDialog,
                    file -> executeIo(() -> {
                        try {
                            String content = readStorageFile(
                                    file, 20_000_000);
                            runOnUiThread(() ->
                                    promptRestorePassword(content));
                        } catch (Exception e) {
                            runOnUiThread(() -> showErrorDialog(
                                    "Restauration impossible",
                                    "Fichier illisible ou trop "
                                            + "volumineux."));
                        }
                    })));
        });
    }

    private void promptRestorePassword(String encrypted) {
        pendingRestoreEncrypted = encrypted == null ? "" : encrypted;
        EditText field = makeField("Mot de passe de la sauvegarde",
                true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(makeLabel(
                "La restauration remplace sources, récents et "
                        + "réglages actuels ; les favoris sont "
                        + "fusionnés (aucun favori actuel perdu).",
                        14, TEXT));
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Restaurer la sauvegarde")
                .setView(box)
                .setPositiveButton("Restaurer", (d, w) -> {
                    String password = field.getText().toString();
                    executeIo(() -> {
                        try {
                            String plain = TvFeatures.decryptBackup(
                                    pendingRestoreEncrypted, password);
                            runOnUiThread(() ->
                                    applyBackupPayload(plain));
                        } catch (Exception e) {
                            runOnUiThread(() -> showErrorDialog(
                                    "Restauration impossible",
                                    "Mot de passe incorrect ou "
                                            + "fichier endommagé."));
                        }
                    });
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.show();
        prepareDialogButtons(dialog, field);
    }

    private void applyBackupPayload(String plain) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(plain);
            if (!"donbonbon-tv".equals(root.optString("app"))) {
                throw new IllegalArgumentException("format");
            }
            org.json.JSONArray sourcesArr =
                    root.optJSONArray("sources");
            org.json.JSONArray favsArr =
                    root.optJSONArray("favorites");
            org.json.JSONArray recentsArr =
                    root.optJSONArray("recents");
            if (sourcesArr == null) {
                throw new IllegalArgumentException("sources");
            }
            store.restoreJson(sourcesArr.toString(),
                    favsArr == null ? "[]" : favsArr.toString(),
                    recentsArr == null ? "[]" : recentsArr.toString());
            String activeId = root.optString("activeSourceId", "");
            if (!activeId.isEmpty()) store.setActiveSourceId(activeId);
            org.json.JSONObject settings =
                    root.optJSONObject("settings");
            if (settings != null) {
                store.setIntPref("theme", settings.optInt("theme", 0));
                store.setIntPref("epg_offset_min",
                        settings.optInt("epgOffsetMin", 0));
                if (!settings.isNull("previewEnabled")) {
                    store.setPreviewEnabled(
                            settings.optBoolean("previewEnabled"));
                }
                store.setCatalogSort("films",
                        settings.optString("sortFilms",
                                CatalogFilter.SORT_DEFAULT));
                store.setCatalogSort("series",
                        settings.optString("sortSeries",
                                CatalogFilter.SORT_DEFAULT));
                store.setCatalogYear("films",
                        settings.optInt("yearFilms",
                                CatalogFilter.YEAR_ALL));
                store.setCatalogYear("series",
                        settings.optInt("yearSeries",
                                CatalogFilter.YEAR_ALL));
                store.setStringPref("pin_salt",
                        settings.optString("pinSalt", ""));
                store.setStringPref("pin_hash",
                        settings.optString("pinHash", ""));
                String[] listKeys = {"pinned_groups", "hidden_groups",
                        "locked_groups", "locked_channels",
                        "search_history", "zap_history", "watchlist"};
                for (String key : listKeys) {
                    org.json.JSONArray arr =
                            settings.optJSONArray(key);
                    java.util.List<String> values = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            values.add(arr.optString(i, ""));
                        }
                    }
                    store.setListPref(key, values);
                }
            }
            parentalUnlockedSession = false;
            cachedCategoryItems = null;
            appliedCategoryItems = null;
            Toast.makeText(this, "Sauvegarde restaurée",
                    Toast.LENGTH_LONG).show();
            clearCatalogForSourceSwitch();
            reloadSourcesAndLoad();
        } catch (Exception e) {
            showErrorDialog("Restauration impossible",
                    "Contenu de sauvegarde invalide.");
        }
    }

    // ------------------------------------------------ 1.6.42
    // Grille EPG 2D, groupes favoris HD, tuner DVB-T USB
    // honnête, touche Favori apprise, étoile Direct D-pad,
    // appui long OK/alimentation, arrêt/redémarrage app.
    // Tout est local et borné : aucun réseau ajouté, aucune
    // seconde connexion, favoris manuels jamais écrasés.

    /**
     * Touches 1.6.42 avant le reste de dispatchKeyEvent.
     * Retourne true si la touche est consommée ici.
     */
    /** Après apprentissage touche Favori : rouvre
     *  Paramètres (même position) + section touche. */
    private void reopenSettingsAfterLearnIfNeeded() {
        if (!reopenSettingsAfterLearn) return;
        reopenSettingsAfterLearn = false;
        showSettingsDialog();
        showFavoriteKeyDialog();
    }

    private boolean handleRemoteKeys1642(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        // Apprentissage touche Favori : prochaine touche
        // apprenable = touche favori persistée ; Retour annule.
        if (learnFavoriteKey) {
            if (!down) return true;
            if (code == KeyEvent.KEYCODE_BACK
                    || code == KeyEvent.KEYCODE_ESCAPE) {
                learnFavoriteKey = false;
                Toast.makeText(this,
                        "Apprentissage annulé", Toast.LENGTH_SHORT)
                        .show();
                reopenSettingsAfterLearnIfNeeded();
                return true;
            }
            if (RemoteKeys.isLearnable(code)) {
                learnFavoriteKey = false;
                if (store != null) {
                    store.setIntPref("favorite_key_code", code);
                }
                Toast.makeText(this, "★ Touche Favori apprise"
                        + " (code " + code + ") : elle bascule"
                        + " désormais le favori de la chaîne"
                        + " sélectionnée.", Toast.LENGTH_LONG).show();
                reopenSettingsAfterLearnIfNeeded();
                return true;
            }
            Toast.makeText(this, "Cette touche est réservée"
                    + " (navigation/Retour/volume). Appuie sur"
                    + " le bouton Favori/étoile de la"
                    + " télécommande, ou Retour pour annuler.",
                    Toast.LENGTH_LONG).show();
            return true;
        }
        // Apprentissage touche Alimentation (séparé, sans
        // toucher l'apprentissage Favori ci-dessus) : pour
        // un bouton éteindre au code vendeur inconnu. Si le
        // firmware intercepte l'appui avant l'app, aucun
        // code n'arrive et rien ne peut être appris.
        if (learnPowerKey) {
            if (!down) return true;
            if (code == KeyEvent.KEYCODE_BACK
                    || code == KeyEvent.KEYCODE_ESCAPE) {
                learnPowerKey = false;
                Toast.makeText(this,
                        "Apprentissage annulé", Toast.LENGTH_SHORT)
                        .show();
                showPowerKeyDialog();
                return true;
            }
            int learnedFav = store == null ? 0
                    : store.intPref("favorite_key_code", 0);
            if (RemoteKeys.isPowerKey(code)) {
                learnPowerKey = false;
                Toast.makeText(this, "Cette touche est déjà"
                        + " reconnue comme alimentation (code "
                        + code + ") : appui long = menu"
                        + " Redémarrer / Arrêter l'app.",
                        Toast.LENGTH_LONG).show();
                showPowerKeyDialog();
                return true;
            }
            if (RemoteKeys.canLearnPowerKey(code, learnedFav)) {
                learnPowerKey = false;
                if (store != null) {
                    store.setIntPref("power_key_code", code);
                }
                Toast.makeText(this, "⏻ Touche Alimentation"
                        + " apprise (code " + code + ") : appui"
                        + " long = menu Redémarrer / Arrêter"
                        + " l'app.", Toast.LENGTH_LONG).show();
                showPowerKeyDialog();
                return true;
            }
            Toast.makeText(this, "Cette touche est réservée"
                    + " (navigation/Retour/volume/Favori)."
                    + " Appuie sur le bouton éteindre de la"
                    + " télécommande, ou Retour pour annuler.",
                    Toast.LENGTH_LONG).show();
            return true;
        }
        // Appui long alimentation : géré en tête de
        // dispatchKeyEvent (handlePowerKey), avant le
        // chargement bloquant, pour ne pas le perdre.
        // Étoile Direct au focus D-pad explicite.
        if (directStarFocusPos >= 0 && "direct".equals(tab)) {
            if (handleDirectStarKey(event)) return true;
        }
        // Droite depuis la liste Direct : focus étoile de la
        // chaîne sélectionnée, sans lancer la lecture.
        if (down && event.getRepeatCount() == 0
                && code == KeyEvent.KEYCODE_DPAD_RIGHT
                && "direct".equals(tab) && !sideMenuOpen()
                && getCurrentFocus() == listView) {
            int pos = listView.getSelectedItemPosition();
            if (pos < 0) pos = directSelectedPos;
            if (pos >= 0 && pos < displayed.size()
                    && displayed.get(pos).isFavoriteable()) {
                directStarFocusPos = pos;
                directSelectedPos = pos;
                if (adapter != null) adapter.notifyDataSetChanged();
                Toast.makeText(this, "★ Étoile : OK = favori,"
                        + " Haut/Bas = chaîne, Gauche = retour"
                        + " liste", Toast.LENGTH_SHORT).show();
                return true;
            }
        }
        // Appui long OK en Direct : favori sans lancer.
        // L'appui court garde son rôle (plein écran) : on ne
        // consomme que lorsque le seuil long est franchi, et
        // l'appui long tactile existant reste inchangé.
        if (RemoteKeys.isOkKey(code) && "direct".equals(tab)
                && !sideMenuOpen()
                && getCurrentFocus() == listView) {
            if (down && event.getRepeatCount() == 0) {
                okDownMs = System.currentTimeMillis();
                okLongHandled = false;
                return false;
            }
            if (down && !okLongHandled
                    && (event.isLongPress()
                            || RemoteKeys.isLongPress(okDownMs,
                                    System.currentTimeMillis(),
                                    RemoteKeys.LONG_OK_MS))) {
                int pos = listView.getSelectedItemPosition();
                if (pos < 0) pos = directSelectedPos;
                if (pos >= 0 && pos < displayed.size()) {
                    okLongHandled = true;
                    toggleFavoriteUi(displayed.get(pos), null);
                    return true;
                }
            }
            if (!down && okLongHandled) {
                okLongHandled = false;
                return true; // ne pas lancer après le favori
            }
            if (down && okLongHandled) return true;
        }
        // Journal sanitisé touche inconnue (diagnostic code
        // vendeur, ex. Favori Formuler) : codes seulement.
        if (down && event.getRepeatCount() == 0
                && !RemoteKeys.isKnownKey(code)
                && !isFavoriteKey(code) && store != null) {
            Log.i("DonbonbonKeys",
                    RemoteKeys.unknownKeyLogLine(code,
                            event.getScanCode()));
            store.setIntPref("last_unknown_key_code", code);
            store.setIntPref("last_unknown_scan_code",
                    event.getScanCode());
        }
        return false;
    }

    /** Touches quand l'étoile Direct a le focus D-pad. */
    private boolean handleDirectStarKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (!down) {
            return RemoteKeys.isOkKey(code);
        }
        if (event.getRepeatCount() > 0
                && code != KeyEvent.KEYCODE_DPAD_UP
                && code != KeyEvent.KEYCODE_DPAD_DOWN) {
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                directStarFocusPos = -1;
                if (adapter != null) adapter.notifyDataSetChanged();
                if (listView != null) listView.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                // Deuxième Droite : bouton favori de l'aperçu
                // (focus réel) ou panneau aperçu.
                directStarFocusPos = -1;
                if (adapter != null) adapter.notifyDataSetChanged();
                if (previewFavoriteButton != null
                        && previewFavoriteButton.getVisibility()
                                == View.VISIBLE) {
                    previewFavoriteButton.requestFocus();
                } else if (previewPanel != null) {
                    previewPanel.requestFocus();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int delta = code == KeyEvent.KEYCODE_DPAD_UP
                        ? -1 : 1;
                int pos = Math.max(0, Math.min(
                        displayed.size() - 1,
                        directStarFocusPos + delta));
                directStarFocusPos = pos;
                directSelectedPos = pos;
                if (listView != null) listView.setSelection(pos);
                if (adapter != null) adapter.notifyDataSetChanged();
                return true;
            }
            default:
                if (RemoteKeys.isOkKey(code)) {
                    int pos = directStarFocusPos;
                    if (pos >= 0 && pos < displayed.size()) {
                        toggleFavoriteUi(displayed.get(pos), null);
                    }
                    return true;
                }
                if (isFavoriteKey(code)) {
                    int pos = directStarFocusPos;
                    if (pos >= 0 && pos < displayed.size()) {
                        toggleFavoriteUi(displayed.get(pos), null);
                    }
                    return true;
                }
                return false;
        }
    }

    // ---- Arrêt / redémarrage application (pas le boîtier) ----

    private void showAppControlDialog() {
        showPersistentItemsDialog("app-control",
                "Arrêt / redémarrage — Donbonbon TV",
                this::buildAppControlLabels,
                which -> {
                    if (appControlActions != null
                            && which < appControlActions.size()) {
                        appControlActions.get(which).run();
                    }
                }, 0);
    }

    private java.util.List<String> buildAppControlLabels() {
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add("⏹ Arrêter la lecture (aperçu) et revenir"
                + " à la liste");
        actions.add(() -> {
            stopPreview();
            directStarFocusPos = -1;
            if (listView != null) listView.requestFocus();
            Toast.makeText(this, "Lecture arrêtée",
                    Toast.LENGTH_SHORT).show();
        });
        String[] core = RemoteKeys.powerMenuLabels();
        labels.add(core[0]);
        actions.add(this::restartApp1642);
        labels.add(core[1]);
        actions.add(this::confirmForceStopApp1642);
        // Limite boîtier écrite dans le menu même, pas
        // seulement après un clic.
        labels.add(core[2]);
        actions.add(() -> showErrorDialog("Alimentation",
                RemoteKeys.POWER_BOX_LIMIT_TEXT));
        appControlActions = actions;
        return labels;
    }

    /** Redémarrage propre : nouvelle tâche Main, ancienne fermée. */
    private void restartApp1642() {
        try {
            // Récupération propre : flux, catalogue et sockets
            // fermés avant relance, boîtier non redémarré.
            stopPreview();
            cancelCatalogLoading();
            Net.closeAllOpen();
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finishAffinity();
        } catch (Throwable e) {
            Toast.makeText(this, "Redémarrage impossible :"
                    + " ferme et rouvre l'application.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void confirmForceStopApp1642() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Forcer l'arrêt ?")
                .setMessage("Donbonbon TV va se fermer"
                        + " complètement (le boîtier reste"
                        + " allumé). Sources, favoris et réglages"
                        + " sont conservés ; rouvre l'app depuis"
                        + " l'écran d'accueil.")
                .setPositiveButton("Forcer l'arrêt", (d, w) -> {
                    try {
                        stopPreview();
                        cancelCatalogLoading();
                        Net.closeAllOpen();
                        finishAffinity();
                    } catch (Throwable ignored) {
                    }
                    // Arrêt du processus de l'app seulement,
                    // après fermeture des activités.
                    new Handler(Looper.getMainLooper())
                            .postDelayed(() -> {
                                android.os.Process.killProcess(
                                        android.os.Process.myPid());
                            }, 300L);
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.show();
        prepareDialogButtons(dialog,
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE));
    }

    // ---- Touche Favori : apprentissage + diagnostic ----

    private void showFavoriteKeyDialog() {
        showPersistentItemsDialog("favorite-key",
                "Touche Favori télécommande",
                this::buildFavoriteKeyLabels,
                which -> {
                    if (favKeyActions != null
                            && which < favKeyActions.size()) {
                        favKeyActions.get(which).run();
                    }
                }, 0);
    }

    private java.util.List<String> buildFavoriteKeyLabels() {
        int learned = store == null ? 0
                : store.intPref("favorite_key_code", 0);
        int unknown = store == null ? 0
                : store.intPref("last_unknown_key_code", 0);
        int scan = store == null ? 0
                : store.intPref("last_unknown_scan_code", 0);
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add("Apprendre la touche Favori de ma"
                + " télécommande");
        actions.add(() -> {
            // Mécanisme d'apprentissage 1.6.42 inchangé :
            // la touche doit arriver à l'activité, donc les
            // dialogues se ferment le temps de l'appui, puis
            // Paramètres + cette section rouvrent au même
            // endroit (appris ou annulé).
            reopenSettingsAfterLearn =
                    persistentDialogs.containsKey("settings");
            dismissPersistentDialog("favorite-key");
            dismissPersistentDialog("settings");
            learnFavoriteKey = true;
            Toast.makeText(this, "Appuie maintenant sur le"
                    + " bouton Favori/étoile de la"
                    + " télécommande (Retour pour annuler).",
                    Toast.LENGTH_LONG).show();
        });
        if (learned > 0) {
            labels.add("Oublier la touche apprise (code "
                    + learned + ")");
            actions.add(() -> {
                store.setIntPref("favorite_key_code", 0);
                Toast.makeText(this, "Touche apprise oubliée",
                        Toast.LENGTH_SHORT).show();
                showFavoriteKeyDialog();
            });
        }
        labels.add("Codes reconnus d'office");
        actions.add(() -> showErrorDialog("Touche Favori",
                "Reconnus sans apprentissage : Favori/étoile"
                + " standard (BOOKMARK 174), étoile (17),"
                + " étoile pavé (155), bouton jaune (185),"
                + " touche F (34)"
                + (learned > 0
                        ? ", plus ta touche apprise (code "
                                + learned + ")"
                        : "")
                + ".\n\nEn Direct : étoile au focus avec"
                + " Droite puis OK, appui long OK, appui long"
                + " tactile, ou touche Favori — sans lancer"
                + " la lecture et sans souris."
                + (unknown > 0
                        ? "\n\nDernière touche inconnue vue :"
                                + " code " + unknown + ", scan "
                                + scan + " (journal sanitisé,"
                                + " aucune donnée personnelle)."
                        : "\n\nAucune touche inconnue vue pour"
                                + " l'instant.")));
        favKeyActions = actions;
        return labels;
    }

    // ---- Touche Alimentation : apprentissage séparé ----

    private void showPowerKeyDialog() {
        showPersistentItemsDialog("power-key",
                "Touche Alimentation télécommande",
                this::buildPowerKeyLabels,
                which -> {
                    if (powerKeyActions != null
                            && which < powerKeyActions.size()) {
                        powerKeyActions.get(which).run();
                    }
                }, 0);
    }

    private java.util.List<String> buildPowerKeyLabels() {
        int learned = store == null ? 0
                : store.intPref("power_key_code", 0);
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add("Apprendre le bouton éteindre de ma"
                + " télécommande");
        actions.add(() -> {
            dismissPersistentDialog("power-key");
            dismissPersistentDialog("settings");
            learnPowerKey = true;
            Toast.makeText(this, "Appuie maintenant sur le"
                    + " bouton éteindre de la télécommande"
                    + " (Retour pour annuler). Si rien ne se"
                    + " passe, le firmware du boîtier garde"
                    + " cette touche pour lui.",
                    Toast.LENGTH_LONG).show();
        });
        if (learned > 0) {
            labels.add("Oublier la touche apprise (code "
                    + learned + ")");
            actions.add(() -> {
                store.setIntPref("power_key_code", 0);
                Toast.makeText(this, "Touche apprise oubliée",
                        Toast.LENGTH_SHORT).show();
                showPowerKeyDialog();
            });
        }
        labels.add("Codes reconnus et limite boîtier");
        actions.add(() -> showErrorDialog("Alimentation",
                "Reconnus sans apprentissage, si le firmware"
                + " les transmet à l'app : POWER (26),"
                + " TV_POWER (177), STB_POWER (179),"
                + " AVR_POWER (181), SLEEP (223), WAKEUP"
                + " (224), SOFT_SLEEP (276)"
                + (learned > 0
                        ? ", plus ta touche apprise (code "
                                + learned + ")"
                        : "")
                + ". Appui long (environ 1 s) = menu"
                + " Redémarrer / Arrêter l'app, écran"
                + " principal et lecteur. Appui court :"
                + " laissé au système.\n\n"
                + RemoteKeys.POWER_BOX_LIMIT_TEXT));
        powerKeyActions = actions;
        return labels;
    }

    // ---- Groupes favoris HD préprogrammés ----

    private java.util.List<Channel> favoriteGroupChannels(
            String groupId) {
        java.util.List<Channel> out = new ArrayList<>();
        if (store == null) return out;
        for (String key : store.listPref(FavoriteGroups.prefKey(
                activeSourceId(), groupId))) {
            Channel c = channelByKey.get(key);
            if (c != null && !out.contains(c)) out.add(c);
        }
        return out;
    }

    private void regenerateFavoriteGroups(boolean announce) {
        java.util.Map<String, java.util.List<Channel>> groups =
                FavoriteGroups.generate(live);
        StringBuilder summary = new StringBuilder();
        for (String groupId : FavoriteGroups.GROUP_IDS) {
            java.util.List<Channel> channels = groups.get(groupId);
            if (store != null) {
                store.setListPref(FavoriteGroups.prefKey(
                        activeSourceId(), groupId),
                        FavoriteGroups.keysOf(channels));
            }
            if (summary.length() > 0) summary.append(" · ");
            summary.append(FavoriteGroups.labelOf(groupId))
                    .append(" : ").append(channels.size());
        }
        if (announce) {
            Toast.makeText(this, "Groupes HD générés — "
                    + summary + " (HD/FHD strict dans le nom,"
                    + " SD et 4K exclus ; favoris manuels"
                    + " intacts)", Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Ajout automatique des groupes HD (1.6.43) : au premier
     * catalogue Direct complet d'une source, générer les
     * trois groupes ET ajouter toutes leurs chaînes aux
     * favoris, une seule fois par source (drapeau persisté
     * hashé). Scan hors fil principal (listIo basse
     * priorité) sur instantané ; application seulement si
     * la source n'a pas changé entre-temps et si le drapeau
     * n'a pas été posé entre-temps (« Effacer les groupes »
     * pendant le scan = pas d'ajout). Catalogue complet
     * sans match HD : drapeau posé quand même, pas de
     * rescan à chaque chargement. Favoris manuels jamais
     * retirés (ajout en masse dédoublonné seulement).
     */
    private void maybeAutoFavoriteGroups() {
        if (store == null || active == null
                || favoriteGroupsAutoRunning) {
            return;
        }
        final Source source = active;
        boolean done = store.intPref(
                FavoriteGroups.autoPrefKey(source.id), 0) != 0;
        if (!FavoriteGroups.shouldAutoAdd(done, live.size(),
                liveCatalogComplete)) {
            return;
        }
        favoriteGroupsAutoRunning = true;
        final java.util.List<Channel> snapshot =
                new ArrayList<>(live);
        boolean started = executeListIo(() -> {
            java.util.Map<String, java.util.List<Channel>>
                    groups = FavoriteGroups.generate(snapshot);
            java.util.List<Channel> unique =
                    FavoriteGroups.uniqueChannels(groups);
            runOnUiThread(() -> {
                favoriteGroupsAutoRunning = false;
                if (store == null || active == null
                        || !source.id.equals(active.id)) {
                    // Source changée pendant le scan : rien
                    // n'est marqué, la nouvelle source aura
                    // son propre premier catalogue complet.
                    return;
                }
                if (store.intPref(FavoriteGroups
                        .autoPrefKey(source.id), 0) != 0) {
                    return; // effacé/fait entre-temps
                }
                for (String groupId
                        : FavoriteGroups.GROUP_IDS) {
                    store.setListPref(FavoriteGroups.prefKey(
                            source.id, groupId),
                            FavoriteGroups.keysOf(
                                    groups.get(groupId)));
                }
                int added = store.addFavoritesBulk(unique);
                // Drapeau « déjà fait » seulement si l'écriture
                // favoris est confirmée sur disque (correctif
                // post-1.6.43, stockage lent/plein Z8 Pro /
                // Z+ Neo / Z10 SE) : sinon nouvel essai au
                // prochain catalogue complet, ajout en masse
                // idempotent, aucun doublon, favoris manuels
                // intacts. Favoris d'abord, drapeau ensuite :
                // mourir entre les deux = ré-ajout sans effet.
                boolean persisted = !store.favoritesDirty();
                if (persisted) {
                    store.setIntPref(FavoriteGroups
                            .autoPrefKey(source.id), 1);
                }
                journalCatalog("groupes-hd auto france="
                        + groups.get(FavoriteGroups.FRANCE_HD)
                                .size()
                        + " belgique="
                        + groups.get(
                                FavoriteGroups.BELGIQUE_HD)
                                .size()
                        + " sport="
                        + groups.get(FavoriteGroups.SPORT_HD)
                                .size()
                        + " ajoutes=" + added
                        + " deja=" + (unique.size() - added)
                        + " enregistre=" + (persisted
                                ? "oui" : "non-reessai"));
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
                updatePreviewFavoriteButton();
                if (!unique.isEmpty()) {
                    // Idempotent (groupes déjà activés
                    // manuellement en 1.6.42) : toast honnête,
                    // 0 nouveau annoncé comme tel.
                    Toast.makeText(this,
                            (added == 0
                                    ? "★ Groupes HD déjà dans"
                                            + " tes favoris"
                                    : "★ Groupes HD ajoutés"
                                            + " aux favoris")
                                    + " — France HD : "
                                    + groups.get(FavoriteGroups
                                            .FRANCE_HD).size()
                                    + " · Belgique HD : "
                                    + groups.get(FavoriteGroups
                                            .BELGIQUE_HD).size()
                                    + " · Sport HD : "
                                    + groups.get(FavoriteGroups
                                            .SPORT_HD).size()
                                    + " (" + added
                                    + " nouveau(x) favori(s),"
                                    + " une seule fois par"
                                    + " source)"
                                    + (persisted ? ""
                                            : " — enregistrement"
                                            + " disque en attente,"
                                            + " nouvel essai"
                                            + " automatique"),
                            Toast.LENGTH_LONG).show();
                }
            });
        });
        if (!started) favoriteGroupsAutoRunning = false;
    }

    private void showFavoriteGroupsDialog() {
        if (live.isEmpty()) {
            showErrorDialog("Groupes favoris HD",
                    "Aucune chaîne chargée pour l'instant :"
                    + " connecte une source d'abord.");
            return;
        }
        // Première ouverture : génération immédiate depuis
        // le catalogue actif (aucun réseau).
        boolean anyGenerated = false;
        for (String groupId : FavoriteGroups.GROUP_IDS) {
            if (store != null && !store.listPref(
                    FavoriteGroups.prefKey(activeSourceId(),
                            groupId)).isEmpty()) {
                anyGenerated = true;
            }
        }
        if (!anyGenerated) regenerateFavoriteGroups(false);
        showPersistentItemsDialog("favorite-groups",
                "Groupes favoris HD (source active)",
                this::buildFavoriteGroupLabels,
                which -> {
                    if (favGroupActions != null
                            && which < favGroupActions.size()) {
                        favGroupActions.get(which).run();
                    }
                }, 0);
    }

    private java.util.List<String> buildFavoriteGroupLabels() {
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        boolean autoDone = store != null && store.intPref(
                FavoriteGroups.autoPrefKey(activeSourceId()),
                0) != 0;
        labels.add(autoDone
                ? "ℹ Ajout automatique déjà fait pour cette"
                        + " source (une seule fois)"
                : "ℹ Ajout automatique au premier catalogue"
                        + " Direct complet de cette source");
        actions.add(() -> showErrorDialog("Groupes HD",
                "Au premier catalogue Direct complet d'une"
                + " source, France HD / Belgique HD / Sport HD"
                + " sont générés et ajoutés automatiquement"
                + " aux favoris, une seule fois par source."
                + "\n\nEnsuite, aucun ré-ajout automatique :"
                + " un favori retiré manuellement reste"
                + " retiré, et « Effacer les groupes » n'est"
                + " pas annulé au chargement suivant."
                + " Régénérer / Tout ajouter restent"
                + " manuels ici."));
        for (String groupId : FavoriteGroups.GROUP_IDS) {
            final String gid = groupId;
            int count = favoriteGroupChannels(gid).size();
            labels.add("★ " + FavoriteGroups.labelOf(gid)
                    + " — " + count + " chaîne(s) : voir");
            actions.add(() -> showFavoriteGroupList(gid));
            labels.add("➕ Tout ajouter aux favoris : "
                    + FavoriteGroups.labelOf(gid)
                    + " (" + count + ")");
            actions.add(() -> addFavoriteGroupToFavorites(gid));
        }
        labels.add("↻ Régénérer les 3 groupes depuis le"
                + " catalogue");
        actions.add(() -> regenerateFavoriteGroups(true));
        labels.add("Effacer les groupes (favoris conservés,"
                + " pas de ré-ajout automatique)");
        actions.add(() -> {
            for (String groupId : FavoriteGroups.GROUP_IDS) {
                if (store != null) {
                    store.setListPref(FavoriteGroups.prefKey(
                            activeSourceId(), groupId),
                            new ArrayList<>());
                }
            }
            // Opt-out définitif pour cette source : le
            // prochain chargement ne régénère ni ne ré-ajoute
            // rien automatiquement.
            if (store != null) {
                store.setIntPref(FavoriteGroups.autoPrefKey(
                        activeSourceId()), 1);
            }
            Toast.makeText(this, "Groupes effacés ; tes"
                    + " favoris sont conservés et rien ne sera"
                    + " ré-ajouté automatiquement.",
                    Toast.LENGTH_LONG).show();
        });
        labels.add("Règles HD strict");
        actions.add(() -> showErrorDialog("Groupes HD strict",
                "France HD / Belgique HD / Sport HD, depuis"
                + " le catalogue de la source active.\n\n"
                + "• Qualité dans le NOM de la chaîne : HD,"
                + " FHD, Full HD ou 1080 seulement.\n"
                + "• SD exclu même si la catégorie dit HD ;"
                + " 4K/UHD/2160 exclus (HD strictement).\n"
                + "• France/Belgique/Sport d'après la"
                + " catégorie ou le nom (FR/BE/Sport…).\n"
                + "• Groupes persistés par source,"
                + " régénération sans doublons, ajout en"
                + " masse sans jamais retirer un favori"
                + " manuel.\n"
                + "• Premier catalogue complet : groupes"
                + " générés et ajoutés aux favoris"
                + " automatiquement, une seule fois par"
                + " source ; ensuite manuel seulement."));
        favGroupActions = actions;
        return labels;
    }

    private void showFavoriteGroupList(String groupId) {
        java.util.List<Channel> channels =
                favoriteGroupChannels(groupId);
        if (channels.isEmpty()) {
            showErrorDialog(FavoriteGroups.labelOf(groupId),
                    "Aucune chaîne HD stricte trouvée dans ce"
                    + " groupe pour la source active (nom sans"
                    + " HD/FHD/1080, ou SD/4K). Régénère après"
                    + " une actualisation du catalogue si ta"
                    + " source a changé.");
            return;
        }
        String[] labels = new String[channels.size()];
        for (int i = 0; i < channels.size(); i++) {
            Channel c = channels.get(i);
            labels[i] = (store != null && store.isFavorite(c)
                    ? "★ " : "☆ ") + c.name
                    + (c.group == null || c.group.isEmpty()
                            ? "" : "  •  " + c.group);
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle(FavoriteGroups.labelOf(groupId)
                        + " — " + channels.size() + " chaîne(s)")
                .setItems(labels, (d, which) ->
                        openChannel1641(channels.get(which)))
                .setPositiveButton("Tout ajouter aux favoris",
                        (d, w) -> addFavoriteGroupToFavorites(
                                groupId))
                .setNegativeButton("Fermer", null));
    }

    private void addFavoriteGroupToFavorites(String groupId) {
        java.util.List<Channel> channels =
                favoriteGroupChannels(groupId);
        int added = store == null ? 0
                : store.addFavoritesBulk(channels);
        if (adapter != null) adapter.notifyDataSetChanged();
        updatePreviewFavoriteButton();
        Toast.makeText(this, "★ "
                + FavoriteGroups.labelOf(groupId) + " : "
                + added + " favori(s) ajouté(s), "
                + (channels.size() - added)
                + " déjà favori(s). Aucun favori manuel"
                + " retiré.", Toast.LENGTH_LONG).show();
    }

    // ---- Tuner DVB-T USB / entrées TV système ----

    private void showDvbDialog() {
        // Entrées TV système (Android TV Input Framework).
        java.util.List<android.media.tv.TvInputInfo> inputs =
                new ArrayList<>();
        boolean tunerPresent = false;
        boolean passthroughPresent = false;
        try {
            android.media.tv.TvInputManager manager =
                    (android.media.tv.TvInputManager)
                            getSystemService(
                                    android.content.Context
                                            .TV_INPUT_SERVICE);
            if (manager != null) {
                java.util.List<android.media.tv.TvInputInfo> list =
                        manager.getTvInputList();
                if (list != null) inputs.addAll(list);
            }
        } catch (Throwable ignored) {
            // Service absent (smartphone) : verdict honnête.
        }
        for (android.media.tv.TvInputInfo info : inputs) {
            try {
                if (info.getType() == DvbTuner.TYPE_TUNER) {
                    tunerPresent = true;
                }
                if (info.isPassthroughInput()) {
                    passthroughPresent = true;
                }
            } catch (Throwable ignored) {
            }
        }
        // Périphériques USB (détection seulement, aucun
        // numéro de série lu, aucune permission demandée).
        java.util.List<String> usbLabels = new ArrayList<>();
        int knownUsb = 0;
        int otherUsb = 0;
        try {
            android.hardware.usb.UsbManager usb =
                    (android.hardware.usb.UsbManager)
                            getSystemService(
                                    android.content.Context
                                            .USB_SERVICE);
            if (usb != null && usb.getDeviceList() != null) {
                for (android.hardware.usb.UsbDevice device
                        : usb.getDeviceList().values()) {
                    String known = DvbTuner.knownUsbTunerName(
                            device.getVendorId(),
                            device.getProductId());
                    if (!known.isEmpty()) {
                        knownUsb++;
                        usbLabels.add("📡 " + known + " ("
                                + DvbTuner.usbIdLabel(
                                        device.getVendorId(),
                                        device.getProductId())
                                + ")");
                    } else {
                        otherUsb++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        DvbTuner.Verdict verdict = DvbTuner.verdict(
                tunerPresent, passthroughPresent,
                knownUsb, otherUsb);
        StringBuilder message = new StringBuilder();
        switch (verdict) {
            case TUNER_INPUT_PRESENT:
                message.append("Une entrée tuner système est"
                        + " présente sur cet appareil : elle"
                        + " peut être ouverte ci-dessous"
                        + " (lecture par le système/fabricant,"
                        + " pas par Donbonbon TV).");
                break;
            case USB_KNOWN_NO_DRIVER:
                message.append("Stick DVB-T USB reconnu, mais"
                        + " aucune entrée TV système ne le"
                        + " pilote : Android ne fournit pas de"
                        + " pilote DVB-T générique aux"
                        + " applications, Donbonbon TV ne peut"
                        + " donc pas lire ce tuner directement."
                        + " Il faudrait le pilote/app du"
                        + " fabricant du boîtier ou du stick,"
                        + " qui exposerait une entrée TV"
                        + " système ; elle apparaîtra alors"
                        + " ici et sera lançable.");
                break;
            case PASSTHROUGH_ONLY:
                message.append("Entrées TV système présentes"
                        + " (HDMI/passthrough), mais aucun tuner"
                        + " DVB-T : ce modèle ne semble pas"
                        + " équipé TNT, ou le stick USB n'est"
                        + " pas piloté par le système.");
                break;
            case USB_UNKNOWN:
                message.append("Périphérique(s) USB présent(s)"
                        + " mais aucun tuner DVB-T connu ni"
                        + " entrée TV système : lecture TNT"
                        + " impossible depuis Donbonbon TV sur"
                        + " ce modèle en l'état.");
                break;
            default:
                message.append("Aucun tuner DVB-T ni entrée TV"
                        + " système détectés : ce modèle ne"
                        + " semble pas équipé TNT. Brancher un"
                        + " stick USB ne suffit pas sans pilote"
                        + " du fabricant exposant une entrée"
                        + " TV système.");
                break;
        }
        if (!usbLabels.isEmpty()) {
            message.append("\n\nUSB détecté :");
            for (String label : usbLabels) {
                message.append("\n").append(label);
            }
        }
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        for (android.media.tv.TvInputInfo info : inputs) {
            final android.media.tv.TvInputInfo input = info;
            String label;
            try {
                CharSequence name = input.loadLabel(this);
                label = (name == null ? "Entrée TV"
                        : name.toString())
                        + " — " + DvbTuner.inputTypeLabel(
                                input.getType())
                        + (input.isPassthroughInput()
                                ? " (passthrough)" : "");
            } catch (Throwable e) {
                label = "Entrée TV — "
                        + DvbTuner.inputTypeLabel(input.getType());
            }
            labels.add("▶ Ouvrir : " + label);
            actions.add(() -> launchTvInput1642(input));
        }
        if (labels.isEmpty()) {
            labels.add("Aucune entrée TV système à ouvrir");
            actions.add(() -> Toast.makeText(this,
                    "Aucune entrée TV système sur cet appareil",
                    Toast.LENGTH_LONG).show());
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(makeLabel(message.toString(), 15, TEXT));
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Tuner DVB-T USB / entrées TV")
                .setView(scroll)
                .setNegativeButton("Fermer", null)
                .create();
        Button firstInputButton = null;
        for (int i = 0; i < labels.size(); i++) {
            final int which = i;
            Button b = makeButton(labels.get(i));
            if (firstInputButton == null) firstInputButton = b;
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            b.setOnClickListener(v -> {
                dialog.dismiss();
                actions.get(which).run();
            });
            box.addView(b);
        }
        dialog.show();
        prepareDialogButtons(dialog, firstInputButton);
    }

    /** Lance une entrée TV système quand Android le permet. */
    private void launchTvInput1642(
            android.media.tv.TvInputInfo info) {
        try {
            if (info.isPassthroughInput()) {
                Intent intent = new Intent(Intent.ACTION_VIEW,
                        android.media.tv.TvContract
                                .buildChannelUriForPassthroughInput(
                                        info.getId()));
                startActivity(intent);
                return;
            }
            Intent setup = info.createSetupIntent();
            if (setup != null) {
                startActivity(setup);
                return;
            }
            // Tuner sans écran de réglage exposé : ouverture
            // via le sélecteur d'entrées du système si présent.
            Intent view = new Intent(Intent.ACTION_VIEW,
                    android.media.tv.TvContract
                            .buildChannelsUriForInput(info.getId()));
            startActivity(view);
        } catch (Throwable e) {
            showErrorDialog("Entrée TV",
                    "Le système refuse d'ouvrir cette entrée"
                    + " depuis Donbonbon TV. Ouvre-la depuis"
                    + " le menu Entrées/Source de la"
                    + " télécommande du boîtier ou de la TV.");
        }
    }

    // ---- Grille EPG 2D chaînes × heures ----

    private java.util.List<Channel> guideChannels1642() {
        java.util.List<Channel> channels = new ArrayList<>();
        for (Channel c : live) {
            if (AdultChannels.isAdult(c)
                    && !(AdultChannels.TAB.equals(tab)
                            && adultUnlockedSession)) {
                continue;
            }
            if (TvFeatures.isHidden(c.group, hiddenGroups())) {
                continue;
            }
            if ("direct".equals(tab) && !category.isEmpty()
                    && !category.equals(
                            c.group == null ? "" : c.group.trim())) {
                continue;
            }
            channels.add(c);
        }
        if (channels.isEmpty()) {
            channels = AdultChannels.filterNonAdult(live);
        }
        return channels;
    }

    private String gridTimeLabel(long ms) {
        int offset = store == null ? 0
                : store.intPref("epg_offset_min", 0);
        return new java.text.SimpleDateFormat("HH:mm",
                java.util.Locale.FRENCH).format(
                new java.util.Date(
                        TvFeatures.shiftedMs(ms, offset)));
    }

    /**
     * Grille 2D fenêtrée : 12 chaînes/page, fenêtre 4 h,
     * cellules proportionnelles focusables D-pad
     * (gauche/droite programme, haut/bas chaîne), OK =
     * action programme existante (direct/catchup/rappel).
     * Aucun chargement complet, aucun réseau, aucune image.
     */
    private void showGuideGridDialog() {
        triggerEpgOnGuideOpen();
        checkWatchlistReminders();
        if (live.isEmpty()) {
            showErrorDialog("Guide TV",
                    "Aucune chaîne chargée pour l'instant.");
            return;
        }
        java.util.List<Channel> channels = guideChannels1642();
        int focusIndex = previewChannel == null ? 0
                : Math.max(0, channels.indexOf(previewChannel));
        if (guideGridPage < 0) {
            guideGridPage = EpgGrid.pageOfIndex(focusIndex);
        }
        int[] page = EpgGrid.pageWindow(channels.size(),
                guideGridPage);
        guideGridPage = page[2];
        long now = System.currentTimeMillis();
        long windowStart = EpgGrid.windowStartMs(now,
                guideGridShiftSlots);
        final int pxPerMinute = 3;
        final int channelWidthDp = 150;
        final int timelineWidthDp = 240 * pxPerMinute;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(10), dp(6), dp(10), dp(6));

        // Barre d'actions grille (D-pad/tactile).
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button prevChannels = makeButton("◀ Chaînes");
        prevChannels.setEnabled(page[2] > 0);
        Button nextChannels = makeButton("Chaînes ▶");
        nextChannels.setEnabled(page[2] < page[3]);
        Button earlier = makeButton("−2 h");
        Button nowButton = makeButton("Maintenant");
        Button later = makeButton("+2 h");
        Button nowNextButton = makeButton("Maintenant/suivant");
        Button offsetButton = makeButton("Décalage…");
        Button retryEpgButton =
                makeButton("↻ Réessayer le guide");
        retryEpgButton.setVisibility(
                epg == null || epg.isEmpty()
                        ? View.VISIBLE : View.GONE);
        actions.addView(prevChannels);
        actions.addView(nextChannels);
        actions.addView(earlier);
        actions.addView(nowButton);
        actions.addView(later);
        actions.addView(nowNextButton);
        actions.addView(offsetButton);
        actions.addView(retryEpgButton);
        HorizontalScrollView actionsScroll =
                new HorizontalScrollView(this);
        actionsScroll.setFocusable(false);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        actionsScroll.addView(actions);
        root.addView(actionsScroll);

        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        hScroll.setFocusable(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        hScroll.addView(grid);
        ScrollView vScroll = new ScrollView(this);
        vScroll.setFocusable(false);
        vScroll.addView(hScroll);
        int gridHeightDp = Math.max(220, Math.min(430,
                getResources().getConfiguration().screenHeightDp
                        - 190));
        root.addView(vScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(gridHeightDp)));

        // En-tête heures.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        TextView corner = makeLabel("Chaîne \\ Heure", 13, MUTED);
        corner.setLayoutParams(new LinearLayout.LayoutParams(
                dp(channelWidthDp), dp(36)));
        header.addView(corner);
        FrameLayout headerTimeline = new FrameLayout(this);
        headerTimeline.setLayoutParams(new LinearLayout.LayoutParams(
                dp(timelineWidthDp), dp(36)));
        for (int slot = 0; slot < EpgGrid.slotCount(); slot++) {
            long slotMs = windowStart + slot * EpgGrid.SLOT_MS;
            TextView label = makeLabel(gridTimeLabel(slotMs),
                    13, AMBER);
            FrameLayout.LayoutParams lp =
                    new FrameLayout.LayoutParams(
                            dp(30 * pxPerMinute), dp(36));
            lp.leftMargin = dp(slot * 30 * pxPerMinute);
            label.setLayoutParams(lp);
            headerTimeline.addView(label);
        }
        header.addView(headerTimeline);
        grid.addView(header);

        java.util.List<Button> channelButtons = new ArrayList<>();
        java.util.List<java.util.List<Button>> rowCells =
                new ArrayList<>();
        for (int i = page[0]; i < page[1]; i++) {
            Channel channel = channels.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            Button channelButton = makeButton(
                    (isChannelLocked(channel) ? "🔒 " : "")
                            + channel.name);
            channelButton.setId(View.generateViewId());
            channelButton.setTextSize(14);
            channelButton.setSingleLine(true);
            channelButton.setEllipsize(
                    android.text.TextUtils.TruncateAt.END);
            channelButton.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            dp(channelWidthDp), dp(54)));
            channelButton.setContentDescription(
                    "Guide de la chaîne " + channel.name);
            channelButton.setOnClickListener(
                    v -> showChannelGuide(channel));
            row.addView(channelButton);
            channelButtons.add(channelButton);

            FrameLayout timeline = new FrameLayout(this);
            timeline.setLayoutParams(new LinearLayout.LayoutParams(
                    dp(timelineWidthDp), dp(54)));
            java.util.List<EpgGrid.Cell> cells = EpgGrid.cells(
                    epg == null ? null
                            : epg.programmes(channel.tvgId),
                    windowStart);
            java.util.List<Button> cellButtons = new ArrayList<>();
            if (cells.isEmpty()) {
                TextView empty = makeLabel(
                        epgEmptyChannelLabel(), 13, MUTED);
                empty.setLayoutParams(new FrameLayout.LayoutParams(
                        dp(timelineWidthDp), dp(54)));
                timeline.addView(empty);
            }
            for (EpgGrid.Cell cell : cells) {
                Epg.Programme programme = cell.programme;
                TvFeatures.ProgrammeState state =
                        TvFeatures.programmeState(programme.start,
                                programme.stop, now);
                String icon = state
                        == TvFeatures.ProgrammeState.CURRENT
                        ? "▶ " : state
                                == TvFeatures.ProgrammeState.PAST
                                ? "↺ " : "🔔 ";
                Button cellButton = makeButton(icon
                        + gridTimeLabel(programme.start)
                        + " " + programme.title);
                cellButton.setId(View.generateViewId());
                cellButton.setTextSize(13);
                cellButton.setSingleLine(true);
                cellButton.setEllipsize(
                        android.text.TextUtils.TruncateAt.END);
                cellButton.setGravity(Gravity.START
                        | Gravity.CENTER_VERTICAL);
                cellButton.setContentDescription(
                        programme.title + ", "
                        + programmeTimeLabel(programme)
                        + ", " + channel.name);
                int widthDp = Math.max(54,
                        cell.widthMinutes() * pxPerMinute - 4);
                FrameLayout.LayoutParams lp =
                        new FrameLayout.LayoutParams(
                                dp(widthDp), dp(50));
                lp.leftMargin = dp(cell.offsetMinutes(windowStart)
                        * pxPerMinute + 2);
                lp.topMargin = dp(2);
                cellButton.setLayoutParams(lp);
                // Programme en cours distinct, focus visible
                // via le style bouton standard au focus.
                if (state == TvFeatures.ProgrammeState.CURRENT) {
                    styleTopBarButton(cellButton, true);
                    cellButton.setOnFocusChangeListener(
                            (v, hasFocus) -> styleTopBarButton(
                                    cellButton, true));
                }
                cellButton.setOnClickListener(v ->
                        onGuideProgramme(channel, programme));
                timeline.addView(cellButton);
                cellButtons.add(cellButton);
            }
            rowCells.add(cellButtons);
            row.addView(timeline);
            grid.addView(row);
        }

        // Navigation D-pad explicite 2D, bornée.
        for (int r = 0; r < channelButtons.size(); r++) {
            Button channelButton = channelButtons.get(r);
            java.util.List<Button> cells = rowCells.get(r);
            Button upChannel = channelButtons.get(
                    Math.max(0, r - 1));
            Button downChannel = channelButtons.get(Math.min(
                    channelButtons.size() - 1, r + 1));
            channelButton.setNextFocusUpId(r == 0
                    ? nowButton.getId() : upChannel.getId());
            channelButton.setNextFocusDownId(downChannel.getId());
            channelButton.setNextFocusLeftId(channelButton.getId());
            channelButton.setNextFocusRightId(cells.isEmpty()
                    ? channelButton.getId() : cells.get(0).getId());
            for (int c = 0; c < cells.size(); c++) {
                Button cell = cells.get(c);
                cell.setNextFocusLeftId(c == 0
                        ? channelButton.getId()
                        : cells.get(c - 1).getId());
                cell.setNextFocusRightId(
                        cells.get(Math.min(cells.size() - 1,
                                c + 1)).getId());
                java.util.List<Button> upRow = rowCells.get(
                        Math.max(0, r - 1));
                java.util.List<Button> downRow = rowCells.get(
                        Math.min(rowCells.size() - 1, r + 1));
                cell.setNextFocusUpId(r == 0 ? nowButton.getId()
                        : upRow.isEmpty()
                                ? channelButtons.get(r - 1).getId()
                                : upRow.get(Math.min(c,
                                        upRow.size() - 1)).getId());
                cell.setNextFocusDownId(downRow.isEmpty()
                        ? channelButtons.get(Math.min(
                                channelButtons.size() - 1,
                                r + 1)).getId()
                        : downRow.get(Math.min(c,
                                downRow.size() - 1)).getId());
            }
        }
        for (Button b : new Button[]{prevChannels, nextChannels,
                earlier, nowButton, later, nowNextButton,
                offsetButton, retryEpgButton}) {
            b.setId(View.generateViewId());
            if (!channelButtons.isEmpty()) {
                b.setNextFocusDownId(
                        channelButtons.get(0).getId());
            }
        }

        String gridEpgLabel = epgStatusLabel();
        String title = "Guide TV — grille "
                + gridTimeLabel(windowStart) + "–"
                + gridTimeLabel(windowStart + EpgGrid.WINDOW_MS)
                + " · chaînes " + (page[0] + 1) + "–" + page[1]
                + " / " + channels.size()
                + (gridEpgLabel.isEmpty() ? ""
                        : " (" + gridEpgLabel + ")");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(root)
                .setNegativeButton("Fermer", (d, w) -> {
                    guideGridPage = -1;
                    guideGridShiftSlots = 0;
                })
                .create();
        prevChannels.setOnClickListener(v -> {
            guideGridPage = Math.max(0, page[2] - 1);
            dialog.dismiss();
            showGuideGridDialog();
        });
        nextChannels.setOnClickListener(v -> {
            guideGridPage = Math.min(page[3], page[2] + 1);
            dialog.dismiss();
            showGuideGridDialog();
        });
        earlier.setOnClickListener(v -> {
            guideGridShiftSlots = Math.max(
                    EpgGrid.MIN_SHIFT_SLOTS,
                    guideGridShiftSlots - 4);
            dialog.dismiss();
            showGuideGridDialog();
        });
        later.setOnClickListener(v -> {
            guideGridShiftSlots = Math.min(
                    EpgGrid.MAX_SHIFT_SLOTS,
                    guideGridShiftSlots + 4);
            dialog.dismiss();
            showGuideGridDialog();
        });
        nowButton.setOnClickListener(v -> {
            guideGridShiftSlots = 0;
            dialog.dismiss();
            showGuideGridDialog();
        });
        nowNextButton.setOnClickListener(v -> {
            dialog.dismiss();
            showGuideNowNextDialog();
        });
        offsetButton.setOnClickListener(v -> {
            dialog.dismiss();
            showEpgOffsetDialog();
        });
        retryEpgButton.setOnClickListener(v -> {
            retryEpgFromGuide();
            dialog.dismiss();
            showGuideGridDialog();
        });
        registerOpenGuideDialog(dialog, "grille", null);
        dialog.show();
        prepareDialogButtons(dialog, null);
        // Focus initial : chaîne en aperçu de la page, sinon
        // première chaîne. Jamais de souris requise.
        Button initial = channelButtons.isEmpty() ? nowButton
                : channelButtons.get(Math.max(0, Math.min(
                        channelButtons.size() - 1,
                        focusIndex - page[0])));
        initial.requestFocus();
        initial.post(initial::requestFocus);
    }

    // ---- Suivi RAM (1.6.45) + retour menu lecteur ----

    private boolean ramOverlayEnabled() {
        return store != null
                && store.intPref("ram_overlay", 0) != 0;
    }

    private void buildRamOverlay(FrameLayout root) {
        ramOverlay = makeLabel("", 13, TEXT);
        ramOverlay.setTypeface(Typeface.DEFAULT_BOLD);
        ramOverlay.setBackground(panelBackground(
                0xE62A2015, 0xE6171310, GOLD_LINE, 1, 999));
        ramOverlay.setPadding(dp(14), dp(6), dp(14), dp(6));
        ramOverlay.setFocusable(false);
        ramOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.setMargins(dp(12), dp(12), dp(12), dp(12));
        ramOverlay.setLayoutParams(lp);
        root.addView(ramOverlay);
    }

    private void startRamOverlayIfEnabled() {
        ramHandler.removeCallbacks(ramTicker);
        updateRamOverlay();
        if (ramOverlayEnabled() && activityResumed) {
            ramHandler.postDelayed(ramTicker, 1000L);
        }
    }

    private void updateRamOverlay() {
        if (ramOverlay == null) return;
        if (!ramOverlayEnabled()) {
            ramOverlay.setVisibility(View.GONE);
            return;
        }
        long total = 0L;
        long avail = 0L;
        long appPss = 0L;
        try {
            ActivityManager am =
                    getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo info =
                        new ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                total = info.totalMem;
                avail = info.availMem;
                android.os.Debug.MemoryInfo[] mine =
                        am.getProcessMemoryInfo(
                                new int[]{android.os.Process
                                        .myPid()});
                if (mine != null && mine.length > 0
                        && mine[0] != null) {
                    appPss = mine[0].getTotalPss() * 1024L;
                }
            }
        } catch (Throwable ignored) {}
        ramOverlay.setText(RamInfo.label(total, avail, appPss));
        ramOverlay.setVisibility(View.VISIBLE);
        ramOverlay.bringToFront();
    }

    /**
     * Retour du menu principal du lecteur (1.6.45, touche
     * Menu pendant la lecture) : ouvrir l'onglet demandé,
     * ou Paramètres. Consommé une seule fois, jamais pendant
     * un chargement bloquant (reporté à la reprise suivante
     * si besoin par le prochain onResume).
     */
    private void consumePendingMainMenu() {
        String pending = PlaylistHolder.pendingMainTab;
        if (!PlayerMainMenu.isValidPending(pending)) {
            PlaylistHolder.pendingMainTab = "";
            return;
        }
        if (loadGate.isBlocking()) return;
        PlaylistHolder.pendingMainTab = "";
        new Handler(Looper.getMainLooper()).post(() -> {
            if (loadGate.isBlocking()) return;
            if (PlayerMainMenu.isSettings(pending)) {
                showSettingsDialog();
            } else {
                selectTab(PlayerMainMenu.tabFor(pending));
                focusContentAfterSideMenu();
            }
        });
    }

    private void showSettingsDialog() {
        // 1.6.43 : Paramètres persistant — reste ouvert
        // après chaque action, même position ; fermeture
        // seulement Retour/Fermer.
        showPersistentItemsDialog("settings", "Paramètres",
                this::buildSettingsLabels,
                which -> {
                    if (settingsActions != null
                            && which < settingsActions.size()) {
                        settingsActions.get(which).run();
                    }
                }, settingsPosition);
    }

    private java.util.List<String> buildSettingsLabels() {
        // 1.6.41 : réglages TV type MyTVOnline, tous locaux,
        // aucun réseau, aucune reconnexion déclenchée ici.
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add(previewEnabled()
                ? "◉ Aperçu des chaînes : activé"
                : "○ Aperçu des chaînes : désactivé");
        actions.add(() -> {
            store.setPreviewEnabled(!previewEnabled());
            stopPreview();
            lastWideLayout = null;
            refreshList();
        });
        labels.add("Guide TV (grille 2D chaînes × heures)");
        actions.add(this::showGuideDialog);
        labels.add("Guide maintenant / suivant");
        actions.add(this::showGuideNowNextDialog);
        labels.add("Groupes favoris HD (France / Belgique / Sport)");
        actions.add(this::showFavoriteGroupsDialog);
        labels.add("Touche Favori télécommande (apprendre / diagnostic)");
        actions.add(this::showFavoriteKeyDialog);
        labels.add("Touche Alimentation télécommande"
                + " (appui long, apprendre)");
        actions.add(this::showPowerKeyDialog);
        labels.add("Tuner DVB-T USB / entrées TV système");
        actions.add(this::showDvbDialog);
        labels.add("Arrêter / redémarrer l'application");
        actions.add(this::showAppControlDialog);
        labels.add("Recherche universelle (chaînes/films/séries/programmes)");
        actions.add(this::showUniversalSearchDialog);
        labels.add("Chaîne précédente / historique de zapping");
        actions.add(this::showZapHistoryDialog);
        labels.add("Groupes Direct : épingler / masquer");
        actions.add(this::showGroupsDialog);
        labels.add("Contrôle parental (PIN, chaînes/catégories)");
        actions.add(this::showParentalDialog);
        labels.add("Watchlist et rappels de programmes");
        actions.add(this::showWatchlistDialog);
        labels.add("Décalage horaire EPG : "
                + epgOffsetLabel());
        actions.add(this::showEpgOffsetDialog);
        labels.add("Thème couleur : " + TvFeatures.THEME_NAMES[
                TvFeatures.clampTheme(store.intPref("theme", 0))]);
        actions.add(this::showThemeDialog);
        labels.add("Sauvegarde chiffrée (fichier/USB)");
        actions.add(this::showBackupDialog);
        labels.add("Restaurer une sauvegarde chiffrée");
        actions.add(this::showRestoreDialog);
        labels.add("Réouverture : catalogue local, sans "
                + "reconnexion automatique");
        actions.add(() -> {
            Toast.makeText(this,
                    "À la réouverture, le catalogue "
                            + "local s'affiche sans "
                            + "reconnexion. Touche "
                            + "Actualiser pour mettre "
                            + "à jour depuis le serveur.",
                    Toast.LENGTH_LONG).show();
        });
        labels.add(ramOverlayEnabled()
                ? "◉ Suivi RAM à l'écran : activé"
                : "○ Suivi RAM à l'écran : désactivé");
        actions.add(() -> {
            boolean enabled = !ramOverlayEnabled();
            store.setIntPref("ram_overlay", enabled ? 1 : 0);
            if (enabled) {
                startRamOverlayIfEnabled();
                Toast.makeText(this,
                        "RAM affichée en bas à droite "
                                + "(libre / totale / utilisée / "
                                + "app). Android ne donne pas la "
                                + "consommation exacte d'une "
                                + "autre app : relève le libre "
                                + "avant/pendant pour estimer.",
                        Toast.LENGTH_LONG).show();
            } else {
                ramHandler.removeCallbacks(ramTicker);
                updateRamOverlay();
            }
        });
        labels.add("Confidentialité");
        actions.add(this::showPrivacyDialog);
        settingsActions = actions;
        return labels;
    }

    private String epgOffsetLabel() {
        int offset = TvFeatures.clampEpgOffsetMinutes(
                store.intPref("epg_offset_min", 0));
        if (offset == 0) return "aucun";
        return (offset > 0 ? "+" : "") + (offset / 60) + " h"
                + (offset % 60 == 0 ? ""
                        : " " + Math.abs(offset % 60) + " min");
    }

    /**
     * Toutes les touches passent ici d'abord. Pendant le
     * chargement bloquant, D-pad/OK/Menu/chiffres… sont consommés
     * et ignorés sans crash ; Retour/Échap annule proprement ;
     * volume/muet restent au système.
     */
    /**
     * Appui long alimentation, en tête de dispatch (avant
     * chargement bloquant) : minuteur au DOWN, ouverture
     * au minuteur / répétition tardive / UP long. Appui
     * court non consommé, laissé au système. Retourne
     * true si consommée. Pendant un apprentissage
     * (Favori ou Alimentation), les touches appartiennent
     * à l'apprentissage.
     */
    private boolean handlePowerKey(KeyEvent event) {
        if (learnFavoriteKey || learnPowerKey) return false;
        int learnedPower = store == null ? 0
                : store.intPref("power_key_code", 0);
        if (!RemoteKeys.isPowerKey(event.getKeyCode(),
                learnedPower)) {
            return false;
        }
        long nowMs = System.currentTimeMillis();
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            RemoteKeys.PowerAction action =
                    powerLongPress.onDown(nowMs,
                            event.getRepeatCount());
            if (action
                    == RemoteKeys.PowerAction.SCHEDULE_TIMER) {
                powerHandler.removeCallbacks(powerTimer);
                powerHandler.postDelayed(powerTimer,
                        RemoteKeys.LONG_POWER_MS);
                return false; // court : système
            }
            if (action == RemoteKeys.PowerAction.OPEN_MENU) {
                powerHandler.removeCallbacks(powerTimer);
                showAppControlDialog();
                return true;
            }
            return action == RemoteKeys.PowerAction.CONSUME;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            powerHandler.removeCallbacks(powerTimer);
            RemoteKeys.PowerAction action =
                    powerLongPress.onUp(nowMs, event.isLongPress());
            if (action == RemoteKeys.PowerAction.OPEN_MENU) {
                showAppControlDialog();
                return true;
            }
            return action == RemoteKeys.PowerAction.CONSUME;
        }
        return false;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (handlePowerKey(event)) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            noteUserInteraction();
            // Récupération sans redémarrer le boîtier : Menu
            // ouvre toujours arrêt/redémarrage de l'APP, même
            // pendant un chargement bloquant ou après veille.
            int recoveryCode = event.getKeyCode();
            if ((recoveryCode == KeyEvent.KEYCODE_MENU
                    || recoveryCode == KeyEvent.KEYCODE_SETTINGS)
                    && event.getRepeatCount() == 0
                    && loadGate.isBlocking()) {
                showAppControlDialog();
                return true;
            }
        }
        if (loadGate.isBlocking()) {
            // Navigation explicite 1.6.45 (LoadingNav) : ne
            // plus dépendre de la recherche de focus Android
            // ni d'un overlay qui reprend le focus à chaque
            // rafraîchissement (constat David : seul Journal
            // atteignable). Flèches = déplacement calculé sur
            // la grille des 5 boutons (Connexion directe,
            // Journal, Vérifier MAJ, Mes sources, Annuler),
            // Droite boucle sur tous ; OK = valider le bouton
            // au focus (sans focus : atterrir sur Journal,
            // sans effet de bord). Retour inchangé ci-dessous.
            int code = event.getKeyCode();
            boolean arrow = code == KeyEvent.KEYCODE_DPAD_LEFT
                    || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_UP
                    || code == KeyEvent.KEYCODE_DPAD_DOWN;
            boolean okKey = code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || code == KeyEvent.KEYCODE_BUTTON_A;
            if (arrow || okKey) {
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && !(okKey
                                && event.getRepeatCount() > 0)) {
                    handleLoadingNavKey(code, okKey);
                }
                return true;
            }
            CatalogLoadGate.KeyAction action =
                    loadGate.onKey(event.getKeyCode());
            if (action == CatalogLoadGate.KeyAction.PASS) {
                return super.dispatchKeyEvent(event);
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0) {
                if (action
                        == CatalogLoadGate.KeyAction.CANCEL_TO_CATALOG) {
                    cancelCatalogLoading();
                } else if (action
                        == CatalogLoadGate.KeyAction.CANCEL_AND_EXIT) {
                    // 1.6.30 : Retour annule toujours, sans
                    // quitter l'app ni relancer la connexion :
                    // direction Mes sources pour corriger.
                    cancelCatalogLoading();
                    showSourcesDialog();
                }
            }
            return true; // consommée : aucun effet, aucun crash
        }
        // Actualisation arrière-plan (cache/ancien catalogue
        // affiché, 1.6.27) : Retour l'annule et conserve
        // l'ancien catalogue, au lieu de quitter ou de vider.
        // Menu latéral / recherche smartphone ouverts gardent
        // leur Retour habituel (fermeture d'abord).
        if (loadGate.isBackground() && loadGate.hasUsableCatalog()
                && !sideMenuOpen()
                && !(isPhoneLayout() && phoneSearchOpen)
                && (event.getKeyCode() == KeyEvent.KEYCODE_BACK
                        || event.getKeyCode()
                                == KeyEvent.KEYCODE_ESCAPE)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0) {
                cancelCatalogLoading();
            }
            return true;
        }
        // 1.6.42 : apprentissage touche Favori, appui long
        // alimentation, étoile Direct D-pad, appui long OK,
        // journal sanitisé des touches inconnues.
        if (handleRemoteKeys1642(event)) return true;
        // Menu latéral ouvert (1.6.23) : piège D-pad/OK/Retour
        // avant la vue au focus, même si elle est derrière le
        // menu. Fermé : touche Menu ouvre ici aussi, sans
        // dépendre de la vue au focus (liste, carte, champ).
        if (handleSideMenuKey(event)) return true;
        int menuCode = event.getKeyCode();
        if (menuCode == KeyEvent.KEYCODE_MENU
                || menuCode == KeyEvent.KEYCODE_SETTINGS
                || menuCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0) {
                openSideMenu();
            }
            return true;
        }
        // Touche favori télécommande (Favoris/étoile, bouton
        // jaune, F au clavier) : bascule l'élément sélectionné
        // ou au focus, Direct/Films/Séries. Jamais pendant une
        // saisie de recherche (F doit taper la lettre).
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0
                && isFavoriteKey(event.getKeyCode())
                && !(getCurrentFocus() instanceof EditText)
                && !sideMenuOpen()) {
            Channel target = favoriteKeyTarget();
            if (target != null && target.isFavoriteable()) {
                toggleFavoriteUi(target, null);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    /** Tactile pendant le chargement : l'overlay opaque plein
     *  écran consomme tout, sauf ses boutons MAJ/Mes sources
     *  (1.6.12) qui doivent rester touchables. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            noteUserInteraction();
        }
        if (!loadGate.touchAllowed()
                && (loadingOverlay == null
                        || loadingOverlay.getVisibility()
                                != View.VISIBLE)) {
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (loadGate.isBlocking()) return true;
        // Touche Menu des Formuler et équivalents télécommandes.
        if (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_SETTINGS
                || keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (sideMenuOpen()) closeSideMenu();
            else openSideMenu();
            return true;
        }
        if ((keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_ESCAPE)
                && sideMenuOpen()) {
            closeSideMenu();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && isPhoneLayout()
                && phoneSearchOpen) {
            togglePhoneSearch();
            return true;
        }
        // Touche Guide télécommande (1.6.41).
        if (keyCode == KeyEvent.KEYCODE_GUIDE
                || keyCode == KeyEvent.KEYCODE_TV) {
            showGuideDialog();
            return true;
        }
        // Chaîne précédente télécommande (1.6.41).
        if (keyCode == KeyEvent.KEYCODE_LAST_CHANNEL) {
            goPreviousChannel();
            return true;
        }
        // Retour racine (1.6.41) : filtres -> onglet -> confirmation.
        if (keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (getCurrentFocus() instanceof EditText
                    && keyCode == KeyEvent.KEYCODE_ESCAPE) {
                return super.onKeyDown(keyCode, event);
            }
            TvFeatures.BackAction action = TvFeatures.backAction(
                    tab, query, category, sideMenuOpen(),
                    isPhoneLayout() && phoneSearchOpen);
            switch (action) {
                case CLOSE_MENU:
                    closeSideMenu();
                    return true;
                case CLOSE_SEARCH:
                    togglePhoneSearch();
                    return true;
                case CLEAR_FILTERS:
                    category = "";
                    query = "";
                    if (searchField != null) searchField.setText("");
                    displayLimit = PAGE_SIZE;
                    refreshCategories();
                    refreshList();
                    return true;
                case GO_DIRECT:
                    selectTab("direct");
                    return true;
                default:
                    confirmQuit();
                    return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    // --------------------------------- Écran de chargement bloquant

    /** Plein écran opaque au-dessus de tout : titre, progression
     *  Direct/Films/Séries, note (cache de repli, Retour). */
    private void buildLoadingOverlay(FrameLayout root) {
        loadingOverlay = new FrameLayout(this);
        loadingOverlay.setBackground(appBackground());
        loadingOverlay.setClickable(true);
        loadingOverlay.setFocusable(true);
        loadingOverlay.setFocusableInTouchMode(true);
        loadingOverlay.setVisibility(View.GONE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(panelBackground(
                0xFF2E2114, 0xFF0D0A07, GOLD_LINE, 1, 24));
        box.setElevation(dp(8));
        loadingBox = box;
        android.content.res.Configuration loadCfg =
                getResources().getConfiguration();
        int loadSmallest = loadCfg.smallestScreenWidthDp > 0
                ? loadCfg.smallestScreenWidthDp
                : loadCfg.screenWidthDp;
        int loadMargin = MobileLayoutPolicy
                .loadingMarginDp(loadSmallest);
        box.setPadding(dp(MobileLayoutPolicy
                        .loadingPaddingDp(loadSmallest)),
                dp(MobileLayoutPolicy.loadingPaddingVDp(
                        loadCfg.screenHeightDp)),
                dp(MobileLayoutPolicy
                        .loadingPaddingDp(loadSmallest)),
                dp(MobileLayoutPolicy.loadingPaddingVDp(
                        loadCfg.screenHeightDp)));
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.gravity = Gravity.CENTER;
        boxLp.setMargins(dp(loadMargin), dp(loadMargin),
                dp(loadMargin), dp(loadMargin));
        box.setLayoutParams(boxLp);
        LinearLayout loadingBrand = brandHero(true);
        loadingBrand.setGravity(Gravity.CENTER);
        box.addView(loadingBrand);
        loadingTitle = makeLabel("Chargement du catalogue…", 28, TEXT);
        loadingTitle.setTypeface(Typeface.DEFAULT_BOLD);
        loadingTitle.setGravity(Gravity.CENTER);
        box.addView(loadingTitle);
        loadingConnectionLabel = makeLabel(
                "Étape 1/2 — Connexion au serveur", 15, AMBER);
        loadingConnectionLabel.setGravity(Gravity.CENTER);
        box.addView(loadingConnectionLabel);
        loadingConnectionBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        loadingConnectionBar.setMax(100);
        loadingConnectionBar.setProgress(0);
        loadingConnectionBar.setIndeterminate(true);
        loadingConnectionBar.setIndeterminateTintList(
                ColorStateList.valueOf(ACCENT));
        loadingConnectionBar.setProgressTintList(
                ColorStateList.valueOf(ACCENT));
        loadingConnectionBar.setProgressBackgroundTintList(
                ColorStateList.valueOf(LINE));
        LinearLayout.LayoutParams connBarLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        connBarLp.setMargins(0, dp(6), 0, dp(14));
        loadingConnectionBar.setLayoutParams(connBarLp);
        box.addView(loadingConnectionBar);
        loadingCatalogLabel = makeLabel(
                "Étape 2/2 — Catalogue", 15, AMBER);
        loadingCatalogLabel.setGravity(Gravity.CENTER);
        box.addView(loadingCatalogLabel);
        loadingBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        loadingBar.setMax(100);
        loadingBar.setProgress(0);
        loadingBar.setProgressTintList(
                ColorStateList.valueOf(ACCENT));
        loadingBar.setProgressBackgroundTintList(
                ColorStateList.valueOf(LINE));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        barLp.setMargins(0, dp(6), 0, dp(10));
        loadingBar.setLayoutParams(barLp);
        box.addView(loadingBar);
        loadingSections = makeLabel("", 16, TEXT);
        loadingSections.setGravity(Gravity.CENTER);
        box.addView(loadingSections);
        loadingDetail = makeLabel("", 15, ACCENT);
        loadingDetail.setGravity(Gravity.CENTER);
        box.addView(loadingDetail);
        loadingNote = makeLabel("", 14, MUTED);
        loadingNote.setGravity(Gravity.CENTER);
        box.addView(loadingNote);
        // Même si la connexion source échoue ou traîne : vérifier
        // une mise à jour ou ouvrir Mes sources sans attendre le
        // catalogue (retour boîtier 2026-12-22).
        LinearLayout loadingActions = new LinearLayout(this);
        loadingActions.setOrientation(LinearLayout.VERTICAL);
        loadingActions.setGravity(Gravity.CENTER);
        LinearLayout loadingActionsTop = new LinearLayout(this);
        this.loadingActionsTop = loadingActionsTop;
        loadingActionsTop.setOrientation(LinearLayout.HORIZONTAL);
        loadingActionsTop.setGravity(Gravity.CENTER);
        loadingRescueButton = makeButton(
                "Connexion directe (secours, sans cache)");
        loadingRescueButton.setOnClickListener(
                v -> startRescueConnection());
        loadingActionsTop.addView(loadingRescueButton);
        loadingJournalButton = makeButton("Journal de connexion");
        loadingJournalButton.setOnClickListener(
                v -> showDiagnosticJournal());
        loadingActionsTop.addView(loadingJournalButton);
        loadingActions.addView(loadingActionsTop);
        LinearLayout loadingActionsBottom = new LinearLayout(this);
        this.loadingActionsBottom = loadingActionsBottom;
        loadingActionsBottom.setOrientation(
                LinearLayout.HORIZONTAL);
        loadingActionsBottom.setGravity(Gravity.CENTER);
        loadingActions.addView(loadingActionsBottom);
        if (!UpdateChecker.LATEST_RELEASE_API.isEmpty()) {
            loadingUpdateButton = makeButton(
                    "Vérifier les mises à jour");
            loadingUpdateButton.setOnClickListener(
                    v -> checkForUpdate(true));
            loadingActionsBottom.addView(loadingUpdateButton);
        }
        loadingSourcesButton = makeButton("Mes sources");
        loadingSourcesButton.setOnClickListener(v -> {
            cancelCatalogLoading();
            showSourcesDialog();
        });
        loadingActionsBottom.addView(loadingSourcesButton);
        loadingCancelButton = makeButton("Annuler");
        loadingCancelButton.setOnClickListener(v -> {
            boolean usable = loadGate.hasUsableCatalog()
                    || !live.isEmpty() || !vod.isEmpty()
                    || !series.isEmpty();
            cancelCatalogLoading();
            if (!usable) showSourcesDialog();
        });
        loadingActionsBottom.addView(loadingCancelButton);
        box.addView(loadingActions);
        applyLoadingLayout();
        // Boîte défilante (1.6.48) : en paysage smartphone
        // (hauteur ~360 dp) marque + barres + boutons
        // dépassaient l'écran, haut/bas coupés.
        ScrollView loadingScroll = new ScrollView(this);
        loadingScroll.setFillViewport(true);
        loadingScroll.setFocusable(false);
        loadingScroll.addView(box);
        loadingOverlay.addView(loadingScroll,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(loadingOverlay,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
    }


    /** Mise en page chargement responsive (1.6.48) :
     *  smartphone/étroit/grande police = boutons empilés
     *  pleine largeur (avant : rangées côte à côte, boutons
     *  latéraux hors écran en portrait) ; boîtier/TV =
     *  rangées d'origine. Réappliquée à la rotation. */
    private void applyLoadingLayout() {
        if (loadingActionsTop == null
                || loadingActionsBottom == null) return;
        android.content.res.Configuration cfg =
                getResources().getConfiguration();
        boolean stack = MobileLayoutPolicy.loadingStackButtons(
                isPhoneLayout(), cfg.screenWidthDp,
                cfg.fontScale);
        for (LinearLayout row : new LinearLayout[]{
                loadingActionsTop, loadingActionsBottom}) {
            row.setOrientation(stack
                    ? LinearLayout.VERTICAL
                    : LinearLayout.HORIZONTAL);
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (!(child instanceof Button)) continue;
                Button b = (Button) child;
                b.setMaxLines(2);
                b.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                stack ? ViewGroup.LayoutParams
                                        .MATCH_PARENT
                                        : ViewGroup.LayoutParams
                                                .WRAP_CONTENT,
                                ViewGroup.LayoutParams
                                        .WRAP_CONTENT);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                b.setLayoutParams(lp);
            }
        }
        wireLoadingFocus(loadingActionsTop, loadingActionsBottom);
    }

    /**
     * Grille D-pad explicite de l'écran connexion (1.6.40) :
     * gauche/droite dans la rangée (borné), haut/bas entre
     * rangées (colonne la plus proche). Avant : boutons non
     * focusables en mode tactile et aucune navigation
     * déclarée — souris obligatoire sur Formuler.
     */
    private void wireLoadingFocus(LinearLayout topRow,
                                  LinearLayout bottomRow) {
        List<List<Button>> rows = new ArrayList<>();
        for (LinearLayout row : new LinearLayout[]{topRow, bottomRow}) {
            List<Button> buttons = new ArrayList<>();
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (child instanceof Button) {
                    Button b = (Button) child;
                    if (b.getId() == View.NO_ID) {
                        b.setId(View.generateViewId());
                    }
                    b.setFocusable(true);
                    b.setFocusableInTouchMode(true);
                    // Focus franc visible (1.6.45) : fond +
                    // contour blanc au focus, comme la barre
                    // du haut ; avant, style bouton plat.
                    final Button loadingButton = b;
                    installTopBarFocus(b, () ->
                            styleTopBarButton(loadingButton,
                                    false));
                    styleTopBarButton(b, false);
                    buttons.add(b);
                }
            }
            if (!buttons.isEmpty()) rows.add(buttons);
        }
        // Empilé smartphone (1.6.48) : chaîne haut/bas
        // séquentielle sur tous les boutons, bornée aux
        // extrémités ; gauche/droite sans effet.
        android.content.res.Configuration wireCfg =
                getResources().getConfiguration();
        if (MobileLayoutPolicy.loadingStackButtons(
                isPhoneLayout(), wireCfg.screenWidthDp,
                wireCfg.fontScale)) {
            List<Button> all = new ArrayList<>();
            for (List<Button> rowButtons : rows) {
                all.addAll(rowButtons);
            }
            for (int i = 0; i < all.size(); i++) {
                Button b = all.get(i);
                b.setNextFocusUpId(all.get(
                        Math.max(0, i - 1)).getId());
                b.setNextFocusDownId(all.get(Math.min(
                        all.size() - 1, i + 1)).getId());
                b.setNextFocusLeftId(b.getId());
                b.setNextFocusRightId(b.getId());
            }
            return;
        }
        for (int r = 0; r < rows.size(); r++) {
            List<Button> row = rows.get(r);
            for (int i = 0; i < row.size(); i++) {
                Button b = row.get(i);
                b.setNextFocusLeftId(row.get(
                        Math.max(0, i - 1)).getId());
                b.setNextFocusRightId(row.get(Math.min(
                        row.size() - 1, i + 1)).getId());
                List<Button> up = rows.get(Math.max(0, r - 1));
                List<Button> down = rows.get(
                        Math.min(rows.size() - 1, r + 1));
                b.setNextFocusUpId(up.get(Math.min(
                        i, up.size() - 1)).getId());
                b.setNextFocusDownId(down.get(Math.min(
                        i, down.size() - 1)).getId());
                b.setNextFocusForwardId(b.getNextFocusRightId());
            }
        }
    }

    private boolean isLoadingButton(View v) {
        return v != null && (v == loadingRescueButton
                || v == loadingJournalButton
                || v == loadingUpdateButton
                || v == loadingSourcesButton
                || v == loadingCancelButton);
    }

    /** Boutons de l'écran chargement, ordre d'affichage :
     *  rangée haute puis rangée basse. */
    private java.util.List<Button> loadingButtonsInOrder() {
        java.util.List<Button> out = new ArrayList<>();
        Button[] ordered = {loadingRescueButton,
                loadingJournalButton, loadingUpdateButton,
                loadingSourcesButton, loadingCancelButton};
        for (Button b : ordered) {
            if (b != null && b.getVisibility() == View.VISIBLE) {
                out.add(b);
            }
        }
        return out;
    }

    private void handleLoadingNavKey(int code, boolean okKey) {
        java.util.List<Button> buttons =
                loadingButtonsInOrder();
        if (buttons.isEmpty()) return;
        View focused = getCurrentFocus();
        int current = buttons.indexOf(focused);
        if (okKey) {
            if (current >= 0) {
                buttons.get(current).performClick();
            } else {
                // Sans focus : Journal (sans effet de bord),
                // jamais une validation surprise.
                Button journal = loadingJournalButton != null
                        ? loadingJournalButton : buttons.get(0);
                journal.requestFocus();
                journal.post(journal::requestFocus);
            }
            return;
        }
        int topCount = 0;
        if (loadingRescueButton != null) topCount++;
        if (loadingJournalButton != null) topCount++;
        int direction = code == KeyEvent.KEYCODE_DPAD_LEFT
                ? LoadingNav.LEFT
                : code == KeyEvent.KEYCODE_DPAD_RIGHT
                        ? LoadingNav.RIGHT
                        : code == KeyEvent.KEYCODE_DPAD_UP
                                ? LoadingNav.UP
                                : LoadingNav.DOWN;
        int target = LoadingNav.move(
                new int[]{topCount, buttons.size() - topCount},
                current, direction);
        if (target >= 0 && target < buttons.size()) {
            Button button = buttons.get(target);
            button.requestFocus();
            button.post(button::requestFocus);
        }
    }

    /** Affiche/met à jour l'écran bloquant depuis la progression. */
    private void renderBlockingOverlay(String note) {
        try {
            renderBlockingOverlayInternal(note);
        } catch (Throwable e) {
            journalStartup("renderBlockingOverlay", e);
        }
    }

    private void renderBlockingOverlayInternal(String note) {
        if (loadingOverlay == null) return;
        if (!loadGate.isBlocking()) {
            loadingOverlay.setVisibility(View.GONE);
            return;
        }
        stopPreview();
        closeSideMenu(false);
        loadingOverlay.setVisibility(View.VISIBLE);
        loadingOverlay.bringToFront();
        syncLiveProgress();
        if (cacheReadPhase) {
            // Lecture du cache local (1.6.31) : phase distincte
            // de la connexion, budget propre, aucun réseau.
            loadingTitle.setText("Lecture du catalogue local…");
            int overall = catalogProgress.overallPercent();
            if (loadingConnectionLabel != null) {
                loadingConnectionLabel.setText(
                        "Catalogue local — " + overall
                                + " % · aucun réseau pour "
                                + "le moment");
                loadingConnectionLabel.setTextColor(TEXT);
            }
            if (loadingConnectionBar != null) {
                loadingConnectionBar.setIndeterminate(false);
                loadingConnectionBar.setProgress(overall);
                loadingConnectionBar.setAlpha(1f);
            }
            if (loadingCatalogLabel != null) {
                loadingCatalogLabel.setText(
                        "Connexion ensuite, seulement si besoin");
                loadingCatalogLabel.setTextColor(MUTED);
            }
            loadingBar.setIndeterminate(false);
            loadingBar.setProgress(overall);
            loadingBar.setAlpha(0.6f);
            loadingSections.setText("Si le catalogue local est "
                    + "récent et complet, aucune reconnexion "
                    + "ne sera lancée.");
            if (loadingDetail != null) {
                loadingDetail.setText("Arrêt automatique dans "
                        + watchdogRemainingSeconds() + " s si "
                        + "la lecture bloque. Bouton Connexion "
                        + "directe pour ignorer le cache.");
            }
        } else if (connectionPhase) {
            // Étape 1/2 : pourcentage global évolutif basé sur
            // les étapes réelles (cache décidé, requête partie,
            // octets/éléments reçus), jamais figé sans
            // explication ; 100 seulement à la fin (1.6.35).
            loadingTitle.setText("Étape 1/2 — Connexion à la "
                    + "source…");
            int overall = catalogProgress.overallPercent();
            if (loadingConnectionLabel != null) {
                loadingConnectionLabel.setText(
                        "Étape 1/2 — Connexion au serveur — "
                                + overall + " %");
                loadingConnectionLabel.setTextColor(TEXT);
            }
            if (loadingConnectionBar != null) {
                loadingConnectionBar.setIndeterminate(false);
                loadingConnectionBar.setProgress(overall);
                loadingConnectionBar.setAlpha(1f);
            }
            if (loadingCatalogLabel != null) {
                loadingCatalogLabel.setText("Étape 2/2 — Catalogue "
                        + "(en attente de la connexion)");
                loadingCatalogLabel.setTextColor(MUTED);
            }
            loadingBar.setIndeterminate(false);
            loadingBar.setProgress(overall);
            loadingBar.setAlpha(0.45f);
            loadingSections.setText("Vérification de l'accès à la "
                    + "source avant tout chargement du catalogue.\n"
                    + catalogProgress.overallStepLabel(
                            System.currentTimeMillis()));
            if (loadingDetail != null) {
                int loading = catalogProgress.loadingSection();
                CatalogFetch.LiveProgress live = catalogLive[
                        loading >= 0 ? loading
                                : CatalogLoadProgress.DIRECT];
                loadingDetail.setText(SourceConnection.progressDetail(
                        connectionType, live.stage(), live.attempt(),
                        live.maxAttempts(),
                        connectionStartedMs > 0
                                ? System.currentTimeMillis()
                                        - connectionStartedMs
                                : -1));
            }
        } else {
            loadingTitle.setText("Étape 2/2 — Chargement du "
                    + "catalogue…");
            int overall = catalogProgress.overallPercent();
            if (loadingConnectionLabel != null) {
                loadingConnectionLabel.setText(
                        "Étape 1/2 — Connexion réussie ✓ — "
                                + "progression " + overall + " %");
                loadingConnectionLabel.setTextColor(MUTED);
            }
            if (loadingConnectionBar != null) {
                loadingConnectionBar.setIndeterminate(false);
                loadingConnectionBar.setProgress(overall);
                loadingConnectionBar.setAlpha(0.65f);
            }
            if (loadingCatalogLabel != null) {
                loadingCatalogLabel.setText("Étape 2/2 — Catalogue — "
                        + catalogProgress.percent() + " %");
                loadingCatalogLabel.setTextColor(TEXT);
            }
            loadingBar.setIndeterminate(false);
            loadingBar.setAlpha(1f);
            loadingBar.setProgress(catalogProgress.percent());
            loadingSections.setText(catalogProgress.label()
                    + "   (" + catalogProgress.percent() + " %)");
            if (loadingDetail != null) {
                String detail = catalogProgress.detailLabel(
                        System.currentTimeMillis());
                loadingDetail.setText(connectionDetail.isEmpty()
                        ? detail
                        : "Connexion réussie (" + connectionDetail
                                + ")" + (detail.isEmpty() ? ""
                                        : "\n" + detail));
            }
        }
        String base = cacheReadPhase
                ? "Retour annule. Le bouton Connexion directe "
                        + "(secours) ignore le cache et connecte "
                        + "en séquentiel simple."
                : connectionPhase
                ? "Si la connexion échoue, un message précis "
                        + "s'affichera et aucun catalogue ne sera "
                        + "demandé. Retour annule. Arrêt "
                        + "automatique dans "
                        + watchdogRemainingSeconds() + " s si le "
                        + "serveur ne répond pas."
                : loadGate.hasUsableCatalog()
                ? "Patiente la fin du chargement : l'application "
                        + "reste inactive pendant ce temps. "
                        + "Retour : utiliser tout de suite le "
                        + "catalogue déjà chargé, sans attendre."
                : "Patiente la fin du chargement : l'application "
                        + "reste inactive pendant ce temps. "
                        + "Si le serveur ne répond pas, les essais "
                        + "sont limités et un message s'affichera. "
                        + "Retour quitte l'application.";
        loadingNote.setText(note == null || note.isEmpty()
                ? base : note + "\n" + base);
        View focused = getCurrentFocus();
        if (!isLoadingButton(focused)) {
            // Focus initial sur Journal (sans effet de bord)
            // plutôt que sur l'overlay : la première flèche
            // déplace vraiment (1.6.45), et les
            // rafraîchissements de progression ne volent
            // plus le focus d'un bouton déjà choisi.
            Button initial = loadingJournalButton != null
                    ? loadingJournalButton
                    : loadingSourcesButton;
            if (initial != null) initial.requestFocus();
        }
    }

    private void hideBlockingOverlay() {
        if (loadingOverlay != null) {
            loadingOverlay.setVisibility(View.GONE);
        }
    }

    /**
     * Fin du chargement bloquant (succès ou échec terminal des
     * trois sections) : seulement maintenant l'interface et
     * l'aperçu deviennent utilisables, avec un seul rendu.
     */
    private void finishCatalogBlocking(int generation) {
        try {
            finishCatalogBlockingInternal(generation);
        } catch (Throwable e) {
            journalStartup("finishCatalogBlocking", e);
        }
    }

    private void finishCatalogBlockingInternal(int generation) {
        boolean wasBlocking = loadGate.isBlocking();
        if (!loadGate.finish(generation)) return;
        // Résumé durées connexion (1.6.36, sanitisé) : où
        // partent les secondes (cache/auth/Direct/Films/
        // Séries), pour trancher serveur vs local.
        if (loadRequestedMs > 0) {
            journalCatalog(FluidityPolicy
                    .connectionTimingLogLine(loadCacheMs,
                            loadAuthMs,
                            loadSectionMs[CatalogLoadProgress
                                    .DIRECT],
                            loadSectionMs[CatalogLoadProgress
                                    .FILMS],
                            loadSectionMs[CatalogLoadProgress
                                    .SERIES],
                            System.currentTimeMillis()
                                    - loadRequestedMs));
            loadRequestedMs = 0L;
        }
        // 100 % seulement à la fin réelle (1.6.35).
        catalogProgress.completeOverall();
        if (generation == loadWatchdogGeneration) {
            disarmLoadWatchdog();
        }
        cacheReadPhase = false;
        forceSectionRefresh = false;
        connectionPhase = false;
        stopCatalogTicker();
        updateSessionMarker(SessionMarker.PHASE_PRET, false, "-");
        // Échec Films/Séries pendant le chargement initial : le
        // détail sanitisé reste visible dans le statut, pas
        // seulement « échec » dans la barre de progression.
        for (int section = CatalogLoadProgress.DIRECT;
                section < CatalogLoadProgress.SECTIONS; section++) {
            if (catalogProgress.state(section)
                            == CatalogLoadProgress.ERROR
                    && !catalogErrorDetail[section].isEmpty()
                    && statusView != null) {
                String current = String.valueOf(statusView.getText());
                if (!current.contains(catalogErrorDetail[section])) {
                    statusView.setText((current.isEmpty() ? ""
                            : current + " — ")
                            + catalogErrorDetail[section]);
                }
            }
        }
        hideBlockingOverlay();
        renderLoadProgress();
        refreshCategories();
        updateCatalogControls();
        refreshList();
        // 1.6.43 : fin de catalogue (réseau, cache seul,
        // section, échec avec ancien catalogue) = groupes HD
        // automatiques si premier Direct complet, et EPG
        // planifié de façon fiable. Avant, seul le chemin
        // réseau posait pendingEpgLoad et son unique essai
        // différé de 15 s était abandonné définitivement si
        // aperçu/réseau/refroidissement/arrière-plan à cet
        // instant ; cache seul et mémoire ne planifiaient
        // rien. Désormais report borné avec backoff, jamais
        // de concurrence catalogue/flux (1 connexion).
        maybeAutoFavoriteGroups();
        ensureEpgLoaded("fin-catalogue", false,
                EpgLoadPolicy.INITIAL_DELAY_MS);
        if (pendingUpdateCheck) {
            pendingUpdateCheck = false;
            checkForUpdate(false);
        }
        // Reprise rapide arrière-plan : ne pas voler le focus à
        // l'utilisateur déjà en train de naviguer. Catalogue :
        // position/focus restaurés par buildCatalogRows, repli
        // première carte/recherche si aucun focus valide.
        if (wasBlocking && !isCatalogTab() && listView != null) {
            listView.requestFocus();
        } else if (wasBlocking && isCatalogTab()) {
            loadingOverlay.post(() -> {
                if (loadGate.isBlocking()) return;
                View focused = getCurrentFocus();
                if (focused != null && focused.isShown()
                        && focused != loadingOverlay) return;
                if (!restoreCatalogFocus()) {
                    View card = catalogCardByKey.get(
                            catalogFocusedKey);
                    if (card == null
                            && !catalogCardByKey.isEmpty()) {
                        card = catalogCardByKey.values()
                                .iterator().next();
                    }
                    if (card != null && card.isShown()) {
                        card.requestFocus();
                    } else if (searchField != null
                            && searchField.isShown()) {
                        searchField.requestFocus();
                    }
                }
            });
        }
    }

    /** Retour pendant un chargement avec catalogue de repli. */
    private void cancelCatalogLoading() {
        disarmLoadWatchdog();
        cacheReadPhase = false;
        boolean wasActive = loadGate.cancel();
        // 1.6.35 : abandon immédiat du fil (interruption,
        // sockets fermés, porte fournisseur libérée), même
        // si l'écran n'était plus bloquant : aucune demande
        // n'attend la fin du fil annulé.
        abandonCurrentLoad("annulation");
        if (!wasActive) return;
        forceSectionRefresh = false;
        connectionPhase = false;
        stopCatalogTicker();
        loadingSourceId = null;
        vodCatalogLoading = false;
        seriesCatalogLoading = false;
        // Annulation catalogue : l'EPG absent reste à
        // planifier après (ensureEpgLoaded en fin de
        // fonction), il n'est plus jeté silencieusement.
        // Annulation non destructive (1.6.27) : les sections
        // déjà présentes (cache/ancien catalogue) restent
        // « prêtes » avec leurs comptes ; seules les sections
        // réellement absentes/incomplètes sont en échec
        // (réessai à l'ouverture de l'onglet).
        int[] keptSizes = {live.size(), vod.size(), series.size()};
        boolean[] keptComplete = {!live.isEmpty(),
                vodCatalogComplete, seriesCatalogComplete};
        for (int section = 0;
                section < CatalogLoadProgress.SECTIONS; section++) {
            int state = catalogProgress.state(section);
            if (state == CatalogLoadProgress.PENDING
                    || state == CatalogLoadProgress.LOADING) {
                if (keptComplete[section]) {
                    catalogProgress.done(section,
                            keptSizes[section]);
                } else {
                    catalogProgress.error(section);
                }
            }
        }
        hideBlockingOverlay();
        genericLoading = false;
        statusView.setText("Actualisation annulée — catalogue "
                + (catalogFromCache ? "local " : "")
                + "conservé (" + live.size() + " chaîne(s), "
                + vod.size() + " film(s), " + series.size()
                + " série(s)).");
        renderLoadProgress();
        refreshCategories();
        updateCatalogControls();
        refreshList();
        maybeAutoFavoriteGroups();
        ensureEpgLoaded("annulation-catalogue", false,
                EpgLoadPolicy.INITIAL_DELAY_MS);
    }

    /** Retour pendant le premier chargement : sortie propre. */
    private void cancelCatalogLoadingAndExit() {
        disarmLoadWatchdog();
        cacheReadPhase = false;
        connectionPhase = false;
        loadGate.cancel();
        abandonCurrentLoad("annulation-sortie");
        stopCatalogTicker();
        loadingSourceId = null;
        cancelScheduledEpg();
        stopPreview();
        finishAffinity();
    }

    // ------------------- Garde-fou global (1.6.30)

    /** Arme le garde-fou pour cette génération de chargement.
     *  Connexion bornée à CONNECTION_MS, total à totalMs. */
    private void armLoadWatchdog(int generation, long totalMs,
                                 Runnable retry) {
        disarmLoadWatchdog();
        loadWatchdogGeneration = generation;
        loadWatchdogStartedMs = System.currentTimeMillis();
        loadWatchdogTotalMs = totalMs;
        loadWatchdogRetry = retry;
        // Phase courante au démarrage : lecture du cache si
        // elle a lieu, sinon connexion. Chaque phase a son
        // propre budget démarrant à son début (1.6.31).
        if (cacheReadPhase) {
            // Seulement si un cache est présent (1.6.34) :
            // absent/illisible sortent immédiatement.
            armWatchdogPhase("cache",
                    LoadWatchdog.cachePhaseBudgetMs(true));
        } else if (connectionPhase) {
            armWatchdogPhase("connexion",
                    LoadWatchdog.CONNECTION_MS);
        } else {
            armWatchdogPhase("catalogue", totalMs);
        }
    }

    /** (Ré)arme le budget de la phase qui commence. */
    private void armWatchdogPhase(String phase, long limitMs) {
        if (loadWatchdogGeneration < 0) return;
        if (loadWatchdogTask != null) {
            loadWatchdogHandler.removeCallbacks(loadWatchdogTask);
        }
        loadWatchdogPhase = phase;
        loadWatchdogPhaseStartedMs = System.currentTimeMillis();
        loadWatchdogPhaseLimitMs = limitMs;
        final int generation = loadWatchdogGeneration;
        final Runnable retry = loadWatchdogRetry;
        loadWatchdogTask = () -> checkLoadWatchdog(generation,
                retry);
        loadWatchdogHandler.postDelayed(loadWatchdogTask,
                limitMs);
        journalCatalog("phase=" + phase + " budget_s="
                + (limitMs / 1000L));
    }

    private void disarmLoadWatchdog() {
        if (loadWatchdogTask != null) {
            loadWatchdogHandler.removeCallbacks(loadWatchdogTask);
            loadWatchdogTask = null;
        }
        loadWatchdogGeneration = -1;
        loadWatchdogPhase = "";
    }

    /** Secondes avant arrêt automatique de la phase courante
     *  (affichage honnête, budget de phase 1.6.31). */
    private long watchdogRemainingSeconds() {
        if (loadWatchdogPhaseStartedMs <= 0
                || loadWatchdogPhaseLimitMs <= 0) {
            return LoadWatchdog.CONNECTION_MS / 1000L;
        }
        return LoadWatchdog.remainingSeconds(
                System.currentTimeMillis(),
                LoadWatchdog.deadline(
                        loadWatchdogPhaseStartedMs,
                        loadWatchdogPhaseLimitMs));
    }

    private void checkLoadWatchdog(int generation,
                                   Runnable retry) {
        if (generation != loadWatchdogGeneration
                || !loadGate.isCurrent(generation)
                || (!loadGate.isBlocking()
                        && !loadGate.isBackground())) {
            return; // terminé/annulé entre-temps
        }
        long elapsed = System.currentTimeMillis()
                - loadWatchdogPhaseStartedMs;
        if (elapsed < loadWatchdogPhaseLimitMs) {
            loadWatchdogHandler.postDelayed(loadWatchdogTask,
                    loadWatchdogPhaseLimitMs - elapsed);
            return;
        }
        onLoadWatchdogTimeout(generation, retry, elapsed);
    }

    /** Borne globale atteinte : débloquer toujours, conserver
     *  cache/ancien catalogue, erreur claire + 3 choix. Le fil
     *  réseau tardif est invalidé (génération) et ses réessais
     *  s'arrêtent au prochain contrôle d'annulation. */
    private void onLoadWatchdogTimeout(int generation,
                                       Runnable retry,
                                       long elapsedMs) {
        boolean wasConnection = "connexion".equals(
                loadWatchdogPhase) || connectionPhase;
        boolean wasCacheRead = "cache".equals(loadWatchdogPhase)
                || cacheReadPhase;
        boolean hasCache = !live.isEmpty() || !vod.isEmpty()
                || !series.isEmpty();
        journalCatalog("watchdog timeout phase="
                + (wasCacheRead ? "cache"
                        : wasConnection ? "connexion"
                                : "catalogue")
                + " duree_ms=" + elapsedMs
                + " cache=" + (hasCache ? "oui" : "non"));
        if (!wasCacheRead) {
            // Serveur muet/trop lent : refroidissement persisté,
            // sortie/rentrée ne relance pas la connexion.
            recordSessionFailure(loadingSessionSource, -1,
                    false, 0L);
        }
        // 1.6.35 : abandon réel du fil dans tous les cas
        // (cache compris : avant, le fil cache zombie gardait
        // le compteur et bloquait Réessayer/secours).
        abandonCurrentLoad(wasCacheRead ? "watchdog-cache"
                : wasConnection ? "watchdog-connexion"
                        : "watchdog-catalogue");
        disarmLoadWatchdog();
        loadGate.cancel();
        connectionPhase = false;
        cacheReadPhase = false;
        stopCatalogTicker();
        loadingSourceId = null;
        vodCatalogLoading = false;
        seriesCatalogLoading = false;
        genericLoading = false;
        // Anti-boucle : aucun réessai automatique de section.
        liveSectionFailureMs = System.currentTimeMillis();
        vodSectionFailureMs = System.currentTimeMillis();
        seriesSectionFailureMs = System.currentTimeMillis();
        int[] keptSizes = {live.size(), vod.size(), series.size()};
        boolean[] keptComplete = {!live.isEmpty(),
                vodCatalogComplete, seriesCatalogComplete};
        for (int section = 0;
                section < CatalogLoadProgress.SECTIONS; section++) {
            int state = catalogProgress.state(section);
            if (state == CatalogLoadProgress.PENDING
                    || state == CatalogLoadProgress.LOADING) {
                if (keptComplete[section]) {
                    catalogProgress.done(section,
                            keptSizes[section]);
                } else {
                    catalogProgress.error(section);
                }
            }
        }
        hideBlockingOverlay();
        statusView.setText(hasCache
                ? "Serveur trop lent — catalogue local/ancien "
                        + "conservé et utilisable."
                : "Serveur trop lent — aucun catalogue chargé.");
        renderLoadProgress();
        refreshCategories();
        updateCatalogControls();
        refreshList();
        if (wasCacheRead && !hasCache) {
            // 1.6.35 : lecture cache abandonnée (fil zombie
            // interrompu) = enchaîner immédiatement la vraie
            // connexion, sans relire le cache bloqué et sans
            // dialogue d'attente. Compte à rebours connexion
            // 15 s ensuite, sans relance automatique à zéro.
            journalCatalog("cache watchdog abandon "
                    + "connexion-immediate sans-cache");
            loadActiveSource(false, false, true);
            return;
        }
        if (!wasConnection && !wasCacheRead && hasCache) {
            // Catalogue partiel déjà utilisable (ex. chaînes
            // prêtes, Films/Séries trop lents) : sortie du
            // chargement sans dialogue bloquant ni relance ;
            // les sections présentes restent, l'échec exact
            // est dans le statut/journal ci-dessus.
            statusView.setText("Chargement arrêté (délai) — "
                    + "sections déjà chargées conservées et "
                    + "utilisables. Actualiser pour réessayer.");
            syncPhoneStatusVisibility();
            return;
        }
        // Compte à rebours à zéro (connexion/cache, ou aucun
        // catalogue) : sortie vers cache/secours/sources,
        // aucune relance automatique derrière ce dialogue.
        showLoadFailureDialog(
                wasConnection && !wasCacheRead
                        ? "Connexion au serveur trop lente"
                        : "Chargement trop lent",
                LoadWatchdog.timeoutMessage(wasConnection,
                        wasCacheRead, hasCache, elapsedMs),
                hasCache, retry);
    }

    /**
     * Dialogue d'échec unique (1.6.30) : Réessayer (explicite,
     * seul relancement), Utiliser le cache si disponible,
     * Mes sources. Différé si l'app est en arrière-plan.
     */
    private void showLoadFailureDialog(String title,
                                       String message,
                                       boolean hasCache,
                                       Runnable retry) {
        Runnable show = () -> {
            if (isFinishing() || isDestroyed()) return;
            // 1.6.31 : choix explicites seulement, dont le
            // secours direct et le journal sanitisé. Aucun
            // réessai automatique derrière ce dialogue.
            java.util.List<String> labels = new ArrayList<>();
            labels.add("Réessayer");
            labels.add("Connexion directe (secours, sans cache)");
            if (hasCache) labels.add("Utiliser le cache");
            labels.add("Journal de connexion");
            labels.add("Mes sources");
            labels.add("Fermer");
            showItemsDialog(new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(message)
                    .setItems(labels.toArray(new String[0]),
                            (d, which) -> {
                                String chosen = labels.get(which);
                                if (chosen.equals("Réessayer")) {
                                    vodSectionFailureMs = 0;
                                    seriesSectionFailureMs = 0;
                                    if (retry != null) retry.run();
                                } else if (chosen.startsWith(
                                        "Connexion directe")) {
                                    startRescueConnection();
                                } else if (chosen.equals(
                                        "Utiliser le cache")) {
                                    statusView.setText(
                                            "Catalogue local/ancien "
                                                    + "utilisé. Actualiser "
                                                    + "pour réessayer.");
                                    syncPhoneStatusVisibility();
                                } else if (chosen.equals(
                                        "Journal de connexion")) {
                                    showDiagnosticJournal();
                                } else if (chosen.equals(
                                        "Mes sources")) {
                                    showSourcesDialog();
                                }
                            }));
        };
        if (!activityResumed) {
            pendingLoadFailureDialog = show;
        } else {
            show.run();
        }
    }


    // ------------------- Favoris / récents / reprise (1.6.20)

    private String activeSourceId() {
        return active == null ? "" : active.id;
    }

    /** Filtre « Favoris seulement » actif pour la section courante. */
    private boolean favoritesOnlyCurrent() {
        return store != null
                && ("direct".equals(tab) || isCatalogTab())
                && store.favoritesOnly(tab);
    }

    private void updateFavoritesFilterButton() {
        if (favoritesFilterButton == null) return;
        boolean section = "direct".equals(tab) || isCatalogTab();
        favoritesFilterButton.setVisibility(
                section ? View.VISIBLE : View.GONE);
        if (!section) return;
        boolean only = favoritesOnlyCurrent();
        favoritesFilterButton.setText(only ? "★ Favoris ✓" : "☆ Favoris");
        styleTopBarButton(favoritesFilterButton, only);
        favoritesFilterButton.setContentDescription(only
                ? "Favoris seulement activé, toucher pour tout afficher"
                : "Afficher seulement les favoris de cette section");
    }

    private void toggleFavoritesFilter() {
        if (loadGate.isBlocking() || store == null) return;
        if (!("direct".equals(tab) || isCatalogTab())) return;
        boolean only = !store.favoritesOnly(tab);
        store.setFavoritesOnly(tab, only);
        displayLimit = PAGE_SIZE;
        updateFavoritesFilterButton();
        // Les favoris peuvent être hors de la page chargée :
        // catalogue complet demandé comme pour une recherche.
        if (isCatalogTab()) ensureCatalogLoaded();
        refreshList();
        Toast.makeText(this, only
                ? "★ Favoris seulement (cette source)"
                : "Tous les éléments affichés",
                Toast.LENGTH_SHORT).show();
    }

    /** Bascule favori avec retour visible immédiat, partout :
     *  étoile tactile, bouton aperçu/hero/dialogue, appui long,
     *  touche télécommande Favoris/Jaune/F. */
    private void toggleFavoriteUi(Channel channel, Channel parent) {
        if (channel == null || store == null
                || !channel.isFavoriteable()) return;
        captureCatalogPosition();
        boolean now = store.toggleFavorite(channel, parent);
        Toast.makeText(this, (now
                ? "★ Ajouté aux favoris : "
                : "☆ Retiré des favoris : ") + channel.name
                + (store.favoritesDirty()
                        ? " — enregistrement disque en attente"
                                + " (stockage lent/plein),"
                                + " nouvel essai automatique"
                        : ""),
                store.favoritesDirty()
                        ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT)
                .show();
        updatePreviewFavoriteButton();
        updateHeroFavoriteButton();
        if (isCatalogTab() && !favoritesOnlyCurrent()) {
            // 1.6.38 : favori catalogue = mise à jour EN PLACE
            // (étoiles/meta/hero), aucune reconstruction, donc
            // position/scrolls/focus inchangés. La rangée
            // Favoris se recalcule au prochain affichage.
            updateCatalogFavoriteInPlace(channel);
        } else if ("favoris".equals(tab)
                || favoritesOnlyCurrent()) {
            CatalogPosition frozen = catalogPositions.get(tab);
            frozenCatalogPosition = frozen == null
                    ? null : frozen.copy();
            preserveCatalogScrollOnce = true;
            boolean heroHadFocus = heroFavoriteButton != null
                    && heroFavoriteButton.hasFocus();
            refreshList();
            if (heroHadFocus && heroFavoriteButton != null) {
                heroFavoriteButton.post(
                        () -> heroFavoriteButton.requestFocus());
            }
        } else if (adapter != null) {
            // Direct : étoiles mises à jour sans couper l'aperçu.
            adapter.notifyDataSetChanged();
            showPreviewInfo(previewChannel,
                    previewStatus == null ? ""
                            : String.valueOf(previewStatus.getText()));
        }
    }

    private void updateCatalogFavoriteInPlace(Channel channel) {
        for (PosterSlot slot : posterSlots) {
            if (!slot.channel.key().equals(channel.key())) continue;
            if (slot.star != null) {
                boolean fav = store.isFavorite(slot.channel);
                slot.star.setText(fav ? "★" : "☆");
                slot.star.setTextColor(fav ? ACCENT : TEXT);
                slot.star.setContentDescription(
                        favoriteButtonLabel(slot.channel)
                        + " : " + slot.channel.name);
            }
            if (slot.meta != null) {
                slot.meta.setText(posterMeta(slot.channel));
            }
        }
        if (heroChannel != null
                && heroChannel.key().equals(channel.key())) {
            updateHero(heroChannel);
        }
    }

    private String favoriteButtonLabel(Channel channel) {
        return channel != null && store != null
                && store.isFavorite(channel)
                ? "★ Retirer des favoris" : "☆ Ajouter aux favoris";
    }

    private void updatePreviewFavoriteButton() {
        updatePreviewFavoriteButton(previewChannel);
    }

    private void updatePreviewFavoriteButton(Channel shown) {
        if (previewFavoriteButton == null) return;
        boolean show = shown != null && shown.isFavoriteable();
        previewFavoriteButton.setVisibility(
                show ? View.VISIBLE : View.GONE);
        if (show) {
            previewFavoriteButton.setText(store.isFavorite(shown)
                    ? "★ Favori" : "☆ Favori");
            previewFavoriteButton.setContentDescription(
                    favoriteButtonLabel(shown) + " : " + shown.name);
            previewFavoriteButton.setOnClickListener(
                    v -> toggleFavoriteUi(shown, null));
        }
    }

    private void updateHeroFavoriteButton() {
        if (heroFavoriteButton == null) return;
        boolean show = heroChannel != null
                && heroChannel.isFavoriteable() && !isPhoneLayout();
        heroFavoriteButton.setVisibility(
                show ? View.VISIBLE : View.GONE);
        if (show) {
            heroFavoriteButton.setText(
                    favoriteButtonLabel(heroChannel));
            heroFavoriteButton.setContentDescription(
                    favoriteButtonLabel(heroChannel)
                            + " : " + heroChannel.name);
        }
    }

    /** « ▶ Reprise à 23 min » si une position est enregistrée. */
    private String resumeLabel(Channel channel) {
        if (channel == null || store == null) return "";
        long pos = store.resumePositionMs(channel);
        if (pos <= 0) return "";
        Store.Entry e = store.recentEntry(channel);
        int pct = e == null ? -1
                : Library.progressPercent(pos, e.durationMs);
        return "▶ Reprise à " + Library.formatPosition(pos)
                + (pct >= 0 ? " (" + pct + " %)" : "");
    }

    /** Dernier épisode récent d'une série (conteneur), pour
     *  afficher la reprise sur la carte de la série. */
    private Store.Entry latestSeriesRecent(Channel container) {
        if (container == null || store == null) return null;
        for (Store.Entry e : store.recentsForSource(activeSourceId())) {
            if (container.key().equals(e.parentKey)
                    || (!e.seriesId.isEmpty()
                            && e.seriesId.equals(container.seriesId))) {
                return e;
            }
        }
        return null;
    }

    private String seriesResumeLabel(Channel container) {
        Store.Entry e = latestSeriesRecent(container);
        if (e == null) return "";
        long pos = Library.resumePositionMs(e.positionMs, e.durationMs);
        String label = e.season >= 0 && e.episode > 0
                ? "S" + e.season + "E" + e.episode : "";
        if (pos > 0) {
            return "▶ " + (label.isEmpty() ? "" : label + " · ")
                    + "Reprise à " + Library.formatPosition(pos);
        }
        return label.isEmpty() ? "" : "◷ Dernier : " + label;
    }

    // ---- Dialogue de reprise (1.6.22, étendu en 1.6.23) : au
    //      reclic sur un film, un épisode ou une série
    //      commencés, choix au lieu de la reprise automatique
    //      silencieuse. Film/épisode : Reprendre / Depuis le
    //      début / Annuler (inchangé). Série : Reprendre
    //      S..E.. à mm:ss / Reprendre l'épisode en cours
    //      depuis le début (S..E.., à 00:00) / Depuis le début
    //      de la série (S1E1) / Choisir saison/épisode (fiche,
    //      sans lecture) / Annuler. Jamais proposé au tout
    //      début ni quasi terminé (seuils Library : la
    //      position y vaut 0). Focus télécommande et tactile
    //      sur « Reprendre » d'emblée, boutons pleine largeur.

    /** Position de reprise à proposer pour ce film/épisode. */
    private long resumeOfferPosition(Channel channel) {
        if (channel == null || store == null) return 0;
        return store.resumePositionMs(channel);
    }

    /** Entrée du dernier épisode d'une série si sa reprise doit
     *  être proposée (progression par source, via les récents
     *  de la source active), sinon null. */
    private Store.Entry seriesResumeOffer(Channel container) {
        Store.Entry e = latestSeriesRecent(container);
        if (e == null) return null;
        return ResumeChoice.shouldOffer(e.positionMs, e.durationMs)
                ? e : null;
    }

    private String phoneDetailPlayLabel(Channel channel,
                                        boolean seriesItem) {
        if (seriesItem) {
            return seriesResumeOffer(channel) != null
                    ? "▶ Reprendre…" : "Saisons et épisodes";
        }
        return resumeOfferPosition(channel) > 0
                ? "▶ Reprendre…" : "▶ Lire";
    }

    /** Un choix du dialogue de reprise (action null =
     *  simple fermeture, ex. Annuler). */
    private static final class ResumeChoiceOption {
        final String label;
        final boolean primary;
        final Runnable action;

        ResumeChoiceOption(String label, boolean primary,
                           Runnable action) {
            this.label = label;
            this.primary = primary;
            this.action = action;
        }
    }

    private static ResumeChoiceOption resumeOption(
            String label, boolean primary, Runnable action) {
        return new ResumeChoiceOption(label, primary, action);
    }

    /**
     * Dialogue de reprise généralisé (1.6.23) : liste de
     * choix pleine largeur, premier choix (« Reprendre »)
     * au focus initial, navigation D-pad haut/bas explicite
     * bornée, gauche/droite sur soi, boutons focusables en
     * mode tactile (souris puis télécommande), liste
     * défilante si l'écran est bas (5 choix série en
     * paysage). Tactile : chaque bouton reste touchable.
     * Retour/Échap ferment sans action (cancelable).
     */
    private void showResumeChoiceDialog(
            String title, List<ResumeChoiceOption> options) {
        if (options == null || options.isEmpty()) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setCancelable(true)
                .create();
        List<Button> buttons = new ArrayList<>();
        for (ResumeChoiceOption option : options) {
            Button b = makeResumeChoiceButton(
                    option.label, option.primary);
            b.setOnClickListener(v -> {
                dialog.dismiss();
                // Le choix peut arriver < 900 ms après le clic
                // d'ouverture : ne pas le bloquer
                // (alreadyOpening).
                lastOpenKey = "";
                if (option.action != null) option.action.run();
            });
            buttons.add(b);
            box.addView(b);
        }
        for (int i = 0; i < buttons.size(); i++) {
            Button b = buttons.get(i);
            b.setNextFocusUpId(buttons.get(
                    Math.max(0, i - 1)).getId());
            b.setNextFocusDownId(buttons.get(Math.min(
                    buttons.size() - 1, i + 1)).getId());
            b.setNextFocusLeftId(b.getId());
            b.setNextFocusRightId(b.getId());
        }
        dialog.show();
        // Télécommande : OK immédiat = Reprendre (premier
        // choix) ; demande immédiate + différée après
        // affichage/mise en page.
        Button first = buttons.get(0);
        first.requestFocus();
        first.post(first::requestFocus);
    }

    /** Film / épisode individuel : Reprendre / Depuis le
     *  début / Annuler, inchangé (délègue à la forme
     *  généralisée). */
    private void showResumeChoiceDialog(String title,
                                        String resumeLabel,
                                        String beginningLabel,
                                        Runnable onResume,
                                        Runnable onBeginning) {
        showResumeChoiceDialog(title, java.util.Arrays.asList(
                resumeOption(resumeLabel, true, onResume),
                resumeOption(beginningLabel, false, onBeginning),
                resumeOption(ResumeChoice.cancelLabel(),
                        false, null)));
    }

    private Button makeResumeChoiceButton(String label,
                                          boolean primary) {
        Button b = makeButton(label);
        b.setId(View.generateViewId());
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setTextSize(17);
        b.setMinHeight(dp(56));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setContentDescription(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        styleResumeChoiceButton(b, primary, false);
        b.setOnFocusChangeListener((v, hasFocus) ->
                styleResumeChoiceButton(b, primary, hasFocus));
        return b;
    }

    private void styleResumeChoiceButton(Button b, boolean primary,
                                         boolean focused) {
        // Même langage visuel que barre haut / listes (1.6.24) :
        // primaire orange distinct, focus contour blanc épais
        // + gras, pressé tactile ambre.
        styleTopBarButton(b, primary);
    }

    /** Clés à garder dans le filtre Favoris de la section Séries :
     *  séries favorites + séries dont un épisode est favori. */
    private java.util.Set<String> seriesFavoriteContainerKeys() {
        java.util.Set<String> keys =
                store.favoriteKeysForSource(activeSourceId());
        for (Store.Entry e : store.favoritesForSource(activeSourceId())) {
            if (e.parentKey != null && !e.parentKey.isEmpty()) {
                keys.add(e.parentKey);
            }
        }
        return keys;
    }

    /** Récents de la rangée catalogue : films tels quels ;
     *  épisodes rattachés à leur série (carte série), dédoublonnés. */
    private List<Channel> catalogRecents() {
        return catalogRecents(
                store.recentsForSource(activeSourceId()), tab,
                channelByKey, series, active);
    }

    /** Variante instantané (fil d'arrière-plan, 1.6.25) :
     *  aucun accès aux champs mutables de l'activité. Le
     *  balayage séries par récent (jusqu'à 50 × catalogue)
     *  ne se fait plus sur le fil principal. */
    private List<Channel> catalogRecents(
            List<Store.Entry> entries, String tabSnapshot,
            Map<String, Channel> index,
            List<Channel> seriesSnapshot, Source source) {
        List<Channel> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (entries == null) return out;
        for (Store.Entry e : entries) {
            Channel c = resolveEntry(e, source, index);
            if (c == null) continue;
            if ("series".equals(tabSnapshot)
                    && Library.KIND_EPISODE.equals(Library.kindOf(c))) {
                Channel container = null;
                if (e.parentKey != null && !e.parentKey.isEmpty()
                        && index != null) {
                    container = index.get(e.parentKey);
                }
                if (container == null && !e.seriesId.isEmpty()
                        && seriesSnapshot != null) {
                    for (Channel s : seriesSnapshot) {
                        if (e.seriesId.equals(s.seriesId)) {
                            container = s;
                            break;
                        }
                    }
                }
                c = container;
            }
            if (c != null && seen.add(c.key())) out.add(c);
        }
        return out;
    }

    /** Cible de la touche favori télécommande selon l'écran. */
    private Channel favoriteKeyTarget() {
        if (isCatalogTab()) {
            for (Channel c : displayed) {
                if (c.key().equals(catalogFocusedKey)) return c;
            }
            if (heroChannel != null) return heroChannel;
        }
        int pos = listView == null ? -1
                : listView.getSelectedItemPosition();
        if (pos < 0) pos = directSelectedPos;
        if (pos >= 0 && pos < displayed.size()) return displayed.get(pos);
        return previewChannel;
    }

    private boolean isFavoriteKey(int keyCode) {
        // 1.6.42 : codes documentés larges + code appris
        // (touche Favori Formuler non standard).
        int learned = store == null ? 0
                : store.intPref("favorite_key_code", 0);
        return RemoteKeys.isFavoriteKey(keyCode, learned);
    }

    private boolean isCatalogTab() {
        return "films".equals(tab) || "series".equals(tab);
    }

    private String currentSort() {
        return "series".equals(tab) ? sortSeries : sortFilms;
    }

    private void setCurrentSort(String sort) {
        if ("series".equals(tab)) sortSeries = sort;
        else sortFilms = sort;
        store.setCatalogSort(tab, sort);
    }

    private int currentYear() {
        return "series".equals(tab) ? yearSeries : yearFilms;
    }

    private void setCurrentYear(int year) {
        if ("series".equals(tab)) yearSeries = year;
        else yearFilms = year;
        store.setCatalogYear(tab, year);
    }

    private String sortValueAt(int pos) {
        return CatalogFilter.sortValueAt(pos);
    }

    private int sortPosition(String sort) {
        return CatalogFilter.sortPosition(sort);
    }

    private ArrayAdapter<String> makeSpinnerAdapter(List<String> items) {
        return makeSpinnerAdapter(items, null);
    }

    /**
     * Adaptateur Spinner commun (catégorie, tri, année,
     * saison) : liste déroulante au focus D-pad très visible,
     * élément courant distinct (orange, gras, ✓), défilement
     * natif du popup suivant le curseur jusqu'au dernier
     * élément, Retour referme le popup (1.6.24).
     */
    private ArrayAdapter<String> makeSpinnerAdapter(
            List<String> items,
            java.util.function.IntSupplier currentPosition) {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int pos, View convertView, ViewGroup parent) {
                View v = super.getView(pos, convertView, parent);
                if (!(v instanceof TextView)) return v;
                TextView t = (TextView) v;
                t.setTextColor(TEXT);
                t.setTextSize(15);
                t.setTypeface(FONT_MEDIUM);
                t.setPadding(dp(18), dp(10), dp(18), dp(10));
                return t;
            }

            @Override
            public View getDropDownView(int pos, View convertView,
                                        ViewGroup parent) {
                View v = super.getDropDownView(
                        pos, convertView, parent);
                if (!(v instanceof TextView)) return v;
                TextView t = (TextView) v;
                boolean current = currentPosition != null
                        && pos == currentPosition.getAsInt();
                styleChoiceRow(t, current);
                if (current && t.getText() != null
                        && !t.getText().toString().startsWith("✓ ")) {
                    t.setText("✓ " + t.getText());
                }
                return t;
            }
        };
        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    /** Contrôles Films/Séries : tri, année, libellé de recherche. */
    private void updateCatalogControls() {
        try {
            updateCatalogControlsInternal();
        } catch (Throwable e) {
            journalStartup("updateCatalogControls", e);
        }
    }

    private void updateCatalogControlsInternal() {
        if (catalogFiltersLayout == null) return;
        boolean catalog = isCatalogTab();
        // Tri/année visibles dès l'onglet Films/Séries,
        // même pendant un chargement (overlay par-dessus) :
        // avant, un retour anticipé pouvait laisser le
        // contrôle masqué après déblocage.
        catalogFiltersLayout.setVisibility(
                catalog ? View.VISIBLE : View.GONE);
        if (loadGate.isBlocking()) return;
        updateFavoritesFilterButton();
        if (searchField != null) {
            searchField.setHint("films".equals(tab)
                    ? "Rechercher un film…"
                    : "series".equals(tab) ? "Rechercher une série…"
                    : "Rechercher une chaîne…");
        }
        styleSearchField();
        styleTopBarSpinners();
        if (!catalog) return;
        updatingCatalogControls = true;
        try {
            refreshYearOptions();
            updateCatalogButtonLabels();
        } finally {
            updatingCatalogControls = false;
        }
    }

    private void refreshYearOptions() {
        if (yearButton == null || !isCatalogTab()) return;
        List<Channel> catalog = "films".equals(tab) ? vod : series;
        List<String> labels;
        // Cache par identité de catalogue (1.6.25) : plus de
        // balayage des années à chaque ouverture d'onglet.
        if (catalog == cachedYearSource
                && catalog.size() == cachedYearSize
                && cachedYearLabels != null) {
            labels = cachedYearLabels;
            yearOptionValues.clear();
            yearOptionValues.addAll(cachedYearValues);
        } else {
            labels = new ArrayList<>();
            yearOptionValues.clear();
            labels.add("Année : Toutes");
            yearOptionValues.add(CatalogFilter.YEAR_ALL);
            for (int year : CatalogFilter.years(catalog)) {
                labels.add("Année : " + year);
                yearOptionValues.add(year);
            }
            if (CatalogFilter.hasUnknownYear(catalog)) {
                labels.add("Année : Sans année");
                yearOptionValues.add(CatalogFilter.YEAR_NONE);
            }
            cachedYearSource = catalog;
            cachedYearSize = catalog.size();
            cachedYearLabels = labels;
            cachedYearValues = new ArrayList<>(yearOptionValues);
        }
        appliedYearLabels = labels;
        int selected = yearOptionValues.indexOf(currentYear());
        boolean complete = "films".equals(tab)
                ? vodCatalogComplete : seriesCatalogComplete;
        if (selected < 0 && complete) {
            // Année mémorisée absente de ce catalogue : revenir à
            // toutes les années plutôt qu'à une liste vide surprise.
            setCurrentYear(CatalogFilter.YEAR_ALL);
        }
        updateCatalogButtonLabels();
    }

    /** Charge une fois le catalogue complet borné de l'onglet courant. */
    private void ensureCatalogLoaded() {
        // Actualisation arrière-plan en cours : elle charge déjà
        // toutes les sections, ne pas lancer un chargement
        // concurrent/bloquant par-dessus (1.6.27).
        if (loadGate.isBlocking() || loadGate.isBackground()) return;
        if (active != null && FreeSource.isFreeType(active.type)
                && isCatalogTab()) {
            // Source gratuite : catalogue Internet Archive paginé,
            // rechargé seulement si recherche/tri/année changent.
            maybeLoadArchive(false);
            return;
        }
        // Anti-boucle 1.6.31 : après un échec de section,
        // AUCUN réessai automatique (onglet, rendu, recherche,
        // tri), même après un délai. Seules les actions
        // explicites relancent : Réessayer, Actualiser,
        // Connexion directe (secours).
        if ("films".equals(tab)) {
            if (LoadWatchdog.sectionAutoRetryAllowed(
                    vodSectionFailureMs)) {
                maybeLoadVod("");
            }
        } else if ("series".equals(tab)) {
            if (LoadWatchdog.sectionAutoRetryAllowed(
                    seriesSectionFailureMs)) {
                maybeLoadSeries("");
            }
        }
    }

    private boolean isFreeActive() {
        return active != null && FreeSource.isFreeType(active.type);
    }

    /** Signature recherche+tri+année du catalogue Internet Archive. */
    private String archiveSignature(boolean seriesTab) {
        int year = seriesTab ? yearSeries : yearFilms;
        String sort = seriesTab ? sortSeries : sortFilms;
        return CatalogFilter.normalize(query) + "|" + sort + "|"
                + (year > 0 ? year : 0);
    }

    private int archiveLoadedCount(boolean seriesTab) {
        if (seriesTab) return iaSeriesItems.size();
        int count = 0;
        for (Channel c : vod) {
            if (!c.archiveId.isEmpty()) count++;
        }
        return count;
    }

    /** Nombre de séries Internet Archive regroupées affichées. */
    private int iaGroupedSeriesCount() {
        int count = 0;
        for (Channel c : series) if (c.groupedArchive) count++;
        return count;
    }

    /**
     * Regroupe par série les items Internet Archive chargés (1.6.0) :
     * une entrée par série dans l'onglet Séries, épisodes/items
     * fusionnés, « Charger plus » ré-applique le regroupement à
     * l'ensemble chargé sans doublon d'entrée. Les séries M3U
     * gratuites restent à côté, toujours séparées du personnel.
     */
    private void rebuildIaSeriesGroups() {
        for (String key : iaGroupKeys) m3uEpisodes.remove(key);
        iaGroupKeys.clear();
        List<Channel> rebuilt = new ArrayList<>(m3uSeriesContainers);
        for (SeriesGrouping.Group group
                : SeriesGrouping.group(iaSeriesItems, true)) {
            rebuilt.add(group.container);
            m3uEpisodes.put(group.container.key(), group.episodes);
            iaGroupKeys.add(group.container.key());
        }
        series = rebuilt;
    }

    private boolean archiveHasMore(boolean seriesTab) {
        int total = seriesTab ? iaSeriesTotal : iaFilmsTotal;
        return total > archiveLoadedCount(seriesTab);
    }

    /**
     * Catalogue Internet Archive (source gratuite uniquement) :
     * première page ou page suivante, recherche par titre, tri et
     * année via l'API publique archive.org. Échec non fatal : le
     * reste de la source gratuite (playlists, domaine public) reste
     * affiché, message français. Jamais chargé pour une source
     * personnelle : séparation stricte gratuit / personnel.
     */
    private void maybeLoadArchive(boolean nextPage) {
        if (!isFreeActive() || !isCatalogTab()) return;
        final boolean seriesTab = "series".equals(tab);
        final String signature = archiveSignature(seriesTab);
        if (seriesTab ? iaSeriesLoading : iaFilmsLoading) return;
        if (!nextPage && signature.equals(
                seriesTab ? iaSeriesSignature : iaFilmsSignature)) {
            return;
        }
        if (nextPage && !archiveHasMore(seriesTab)) return;
        final Source source = active;
        final int generation = iaGeneration;
        final int page = nextPage
                ? (seriesTab ? iaSeriesPage : iaFilmsPage) + 1 : 1;
        final String searchQuery = query;
        final String sort = seriesTab ? sortSeries : sortFilms;
        final int year = seriesTab ? yearSeries : yearFilms;
        if (seriesTab) iaSeriesLoading = true;
        else iaFilmsLoading = true;
        setLoading(true, "Chargement " + InternetArchive.LABEL + "…");
        executeIo(() -> {
            try {
                String json = Net.getText(InternetArchive.searchUrl(
                        seriesTab, searchQuery, sort,
                        year > 0 ? year : 0, page), 4_000_000,
                        CatalogFetch.CONNECT_TIMEOUT_MS, 30_000, null);
                InternetArchive.SearchResult result =
                        InternetArchive.parseSearch(
                                json, seriesTab, source.id, page);
                for (Channel c : result.channels) {
                    c.prepareSearchIndex();
                }
                runOnUiThread(() -> {
                    if (seriesTab) iaSeriesLoading = false;
                    else iaFilmsLoading = false;
                    if (!isFreeActive() || generation != iaGeneration
                            || !source.id.equals(active.id)) return;
                    int indexBase = 1_000_000 + (page - 1)
                            * InternetArchive.PAGE_SIZE;
                    int added = 0;
                    if (seriesTab) {
                        // Items bruts conservés, regroupés par série
                        // à l'affichage (1.6.0) ; page suivante =
                        // fusion dans les séries existantes.
                        if (page == 1) iaSeriesItems.clear();
                        Set<String> present = new HashSet<>();
                        for (Channel c : iaSeriesItems) {
                            present.add(c.archiveId);
                        }
                        for (Channel c : result.channels) {
                            if (!present.add(c.archiveId)) continue;
                            c.catalogIndex = indexBase + added++;
                            iaSeriesItems.add(c);
                        }
                        rebuildIaSeriesGroups();
                    } else {
                        if (page == 1) {
                            vod.removeIf(c -> !c.archiveId.isEmpty());
                        }
                        Set<String> present = new HashSet<>();
                        for (Channel c : vod) {
                            if (!c.archiveId.isEmpty()) {
                                present.add(c.archiveId);
                            }
                        }
                        for (Channel c : result.channels) {
                            if (!present.add(c.archiveId)) continue;
                            c.catalogIndex = indexBase + added++;
                            vod.add(c);
                        }
                    }
                    if (seriesTab) {
                        iaSeriesPage = page;
                        iaSeriesTotal = result.total;
                        iaSeriesSignature = signature;
                    } else {
                        iaFilmsPage = page;
                        iaFilmsTotal = result.total;
                        iaFilmsSignature = signature;
                    }
                    rebuildChannelIndex();
                    setLoading(false, InternetArchive.LABEL + " : "
                            + archiveLoadedCount(seriesTab) + " / "
                            + result.total + " chargé(s)"
                            + (seriesTab
                                    ? ", regroupés en "
                                            + iaGroupedSeriesCount()
                                            + " série(s)"
                                    : "")
                            + (result.hasMore()
                                    ? " — « Charger plus » pour la suite"
                                    : ""));
                    refreshCategories();
                    updateCatalogControls();
                    refreshList();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (seriesTab) iaSeriesLoading = false;
                    else iaFilmsLoading = false;
                    if (!isFreeActive() || generation != iaGeneration
                            || !source.id.equals(active.id)) return;
                    // Signature mémorisée : pas de réessai en boucle,
                    // un changement de recherche/tri/année réessaiera.
                    if (seriesTab) iaSeriesSignature = signature;
                    else iaFilmsSignature = signature;
                    setLoading(false, "Internet Archive indisponible "
                            + "pour le moment — le reste de la source "
                            + "gratuite reste affiché.");
                    refreshList();
                });
            }
        });
    }

    private void setLoading(boolean loading, String status) {
        runOnUiThread(() -> {
            genericLoading = loading;
            if (status != null && statusView != null) {
                statusView.setText(status);
            }
            renderLoadProgress();
        });
    }

    /** Barre + libellé de chargement : sections catalogue si un
     *  chargement catalogue est en cours, sinon indicateur
     *  générique (EPG, Internet Archive, ouverture…). Le
     *  pourcentage = sections terminées / 3, sans faux progrès. */
    private void renderLoadProgress() {
        try {
            renderLoadProgressInternal();
        } catch (Throwable e) {
            journalStartup("renderLoadProgress", e);
        }
    }

    private void renderLoadProgressInternal() {
        if (loadGate.isBlocking()) renderBlockingOverlay("");
        if (loadProgressLayout == null) return;
        boolean catalogActive = catalogProgress.isActive()
                && !catalogProgress.isComplete();
        if (catalogActive) {
            syncLiveProgress();
            loadProgressLayout.setVisibility(View.VISIBLE);
            if (cacheReadPhase) {
                progress.setIndeterminate(false);
                progress.setProgress(
                        catalogProgress.overallPercent());
                loadProgressLabel.setText(
                        "Lecture du catalogue local — "
                                + catalogProgress.overallPercent()
                                + " % · arrêt auto dans "
                                + watchdogRemainingSeconds()
                                + " s");
            } else if (connectionPhase) {
                progress.setIndeterminate(false);
                progress.setProgress(
                        catalogProgress.overallPercent());
                int loading = catalogProgress.loadingSection();
                CatalogFetch.LiveProgress live = catalogLive[
                        loading >= 0 ? loading
                                : CatalogLoadProgress.DIRECT];
                loadProgressLabel.setText("Étape 1/2 — Connexion "
                        + "au serveur — "
                        + catalogProgress.overallPercent()
                        + " % · "
                        + SourceConnection.progressDetail(
                                connectionType, live.stage(),
                                live.attempt(), live.maxAttempts(),
                                connectionStartedMs > 0
                                        ? System.currentTimeMillis()
                                                - connectionStartedMs
                                        : -1)
                        + " · arrêt auto dans "
                        + watchdogRemainingSeconds() + " s");
            } else {
                progress.setIndeterminate(false);
                progress.setProgress(
                        catalogProgress.overallPercent());
                loadProgressLabel.setText("Étape 2/2 — "
                        + "Connexion réussie ✓ · catalogue — "
                        + catalogProgress.overallPercent()
                        + " % · "
                        + catalogProgress.label(
                                System.currentTimeMillis()));
            }
        } else if (genericLoading) {
            loadProgressLayout.setVisibility(View.VISIBLE);
            progress.setIndeterminate(true);
            String status = statusView == null ? ""
                    : String.valueOf(statusView.getText());
            loadProgressLabel.setText(status.isEmpty()
                    ? "Chargement…" : status);
        } else if (catalogProgress.isActive()
                && catalogProgress.isComplete()) {
            loadProgressLayout.setVisibility(View.VISIBLE);
            progress.setIndeterminate(false);
            progress.setProgress(100);
            loadProgressLabel.setText(catalogProgress.hasError()
                    ? "Catalogue chargé avec un échec — "
                            + catalogProgress.label()
                    : "Catalogue prêt — " + catalogProgress.label());
            loadProgressLayout.postDelayed(() -> {
                if (!genericLoading && catalogProgress.isComplete()) {
                    loadProgressLayout.setVisibility(View.GONE);
                }
            }, 1500);
        } else {
            loadProgressLayout.setVisibility(View.GONE);
        }
    }

    private void catalogSectionBegin(int section) {
        // Synchrone (avant le lancement du fil réseau) pour que la
        // première étape publiée par le fil ne soit pas effacée.
        catalogProgress.begin(section);
        catalogLive[section].reset();
        catalogErrorDetail[section] = "";
        runOnUiThread(() -> {
            startCatalogTicker();
            renderLoadProgress();
        });
    }

    private static int sectionIndex(String section) {
        if ("Direct".equals(section)) return CatalogLoadProgress.DIRECT;
        if ("Films".equals(section)) return CatalogLoadProgress.FILMS;
        if ("Séries".equals(section)) return CatalogLoadProgress.SERIES;
        return -1;
    }

    /** Recopie la progression vivante des sections en cours
     *  (1.6.12 : Direct/Films/Séries en parallèle). */
    private void syncLiveProgress() {
        if (connectionPhase) {
            CatalogFetch.LiveProgress live =
                    catalogLive[CatalogLoadProgress.DIRECT];
            catalogProgress.updateConnection(live.stage(),
                    live.bytes(), live.totalBytes(),
                    live.items());
        }
        for (int section = 0;
                section < CatalogLoadProgress.SECTIONS; section++) {
            CatalogFetch.LiveProgress live = catalogLive[section];
            catalogProgress.update(section, live.stage(),
                    live.attempt(), live.maxAttempts(), live.bytes(),
                    live.totalBytes(), live.items());
        }
    }

    private void startCatalogTicker() {
        catalogTickerHandler.removeCallbacks(catalogTicker);
        catalogTickerHandler.postDelayed(catalogTicker, 1000);
    }

    private void stopCatalogTicker() {
        catalogTickerHandler.removeCallbacks(catalogTicker);
    }

    /** Journal catalogue local borné (consultable dans Mes
     *  sources) + logcat, toujours sanitisé. */
    private void journalCatalog(String line) {
        // Seconde barrière (1.6.31) : même si un libellé
        // contenait URL/identifiant/MAC, il est masqué avant
        // logcat et avant écriture du journal exportable.
        line = DiagnosticLog.sanitize(line);
        Log.w("DonbonbonCatalog", line);
        synchronized (catalogErrorDetail) {
            try {
                java.io.File file = new java.io.File(getFilesDir(),
                        "catalogue.txt");
                String stamp = new java.text.SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss", java.util.Locale.FRANCE)
                        .format(new java.util.Date());
                try (java.io.FileWriter writer =
                        new java.io.FileWriter(file, true)) {
                    writer.write(stamp + " " + line + "\n");
                }
                if (file.length() > 64 * 1024) {
                    byte[] all = java.nio.file.Files.readAllBytes(
                            file.toPath());
                    int keep = Math.min(all.length, 32 * 1024);
                    try (java.io.FileOutputStream out =
                            new java.io.FileOutputStream(file)) {
                        out.write(all, all.length - keep, keep);
                    }
                }
            } catch (Throwable ignored) {
                // Le journal ne doit jamais gêner le chargement.
            }
        }
    }

    // ---- Marqueur de session (1.6.34) ----

    private java.io.File sessionMarkerFile() {
        return new java.io.File(getFilesDir(),
                "session-marker.txt");
    }

    /** Lit le marqueur précédent, le journalise sanitisé,
     *  puis arme celui de cette session (sortie non propre
     *  jusqu'à preuve du contraire). */
    private void journalPreviousSession() {
        try {
            SessionMarker previous = null;
            java.io.File file = sessionMarkerFile();
            if (file.isFile() && file.length() > 0
                    && file.length() <= 512) {
                previous = SessionMarker.decode(new String(
                        java.nio.file.Files.readAllBytes(
                                file.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8));
            }
            journalCatalog(SessionMarker.previousLogLine(
                    previous, System.currentTimeMillis()));
            synchronized (sessionMarkerLock) {
                sessionMarker = new SessionMarker(
                        System.currentTimeMillis());
                writeSessionMarkerLocked();
            }
        } catch (Throwable ignored) {
            // Le marqueur ne doit jamais gêner le démarrage.
        }
    }

    /** Met à jour phase/comptes du marqueur (écriture
     *  atomique minuscule, aux changements de phase). */
    private void updateSessionMarker(String phase,
                                     boolean cleanExit,
                                     String cacheSection) {
        try {
            synchronized (sessionMarkerLock) {
                if (sessionMarker == null) {
                    sessionMarker = new SessionMarker(
                            System.currentTimeMillis());
                }
                sessionMarker.phase = phase;
                sessionMarker.cleanExit = cleanExit;
                sessionMarker.cacheSection = cacheSection;
                sessionMarker.direct = live.size();
                sessionMarker.films = vod.size();
                sessionMarker.series = series.size();
                sessionMarker.updatedMs =
                        System.currentTimeMillis();
                writeSessionMarkerLocked();
            }
        } catch (Throwable ignored) {
        }
    }

    private void writeSessionMarkerLocked() {
        try {
            java.io.File file = sessionMarkerFile();
            java.io.File tmp = new java.io.File(getFilesDir(),
                    "session-marker.txt.tmp");
            try (java.io.FileOutputStream out =
                         new java.io.FileOutputStream(tmp)) {
                out.write(sessionMarker.encode().getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    // ---- Exécuteurs sûrs (1.6.34) ----
    // Un execute() après shutdown (sortie/rentrée rapide,
    // activité détruite) ne doit jamais remonter en
    // RejectedExecutionException ni planter l'app : tâche
    // ignorée et journalisée, sauf écriture cache qui part
    // sur un fil de secours pour ne jamais perdre une
    // section validée.

    private boolean executeIo(Runnable task) {
        return executeIo(task, null);
    }

    /** onRejected : nettoyage obligatoire quand la tâche
     *  portait un compteur (chargement réseau en cours) —
     *  jamais de compteur bloqué après un refus. */
    private boolean executeIo(Runnable task, Runnable onRejected) {
        try {
            io.execute(task);
            return true;
        } catch (java.util.concurrent
                .RejectedExecutionException e) {
            journalCatalog("executor rejete file=io"
                    + " action=ignoree");
            if (onRejected != null) {
                try {
                    onRejected.run();
                } catch (Throwable ignored) {
                }
            }
            return false;
        }
    }

    private boolean executeListIo(Runnable task) {
        try {
            listIo.execute(task);
            return true;
        } catch (java.util.concurrent
                .RejectedExecutionException e) {
            journalCatalog("executor rejete file=listes"
                    + " action=ignoree");
            return false;
        }
    }

    private boolean executeEpgIo(Runnable task) {
        try {
            epgIo.execute(task);
            return true;
        } catch (java.util.concurrent
                .RejectedExecutionException e) {
            journalCatalog("executor rejete file=epg"
                    + " action=ignoree");
            return false;
        }
    }

    private void executeCacheIo(Runnable task) {
        try {
            catalogCacheIo.execute(task);
        } catch (java.util.concurrent
                .RejectedExecutionException e) {
            journalCatalog("executor rejete file=cache"
                    + " action=fil-secours");
            Thread fallback = new Thread(task,
                    "donbonbon-cache-secours");
            fallback.setDaemon(true);
            fallback.start();
        }
    }

    // --------------------------------- Étape 1 : connexion source

    /** Début visible de l'étape 1 (fil principal ou réseau). */
    private void beginConnectionPhase(String type) {
        boolean already = connectionPhase;
        connectionPhase = true;
        catalogProgress.cacheDone();
        catalogProgress.beginConnection();
        connectionType = type;
        if (!already) {
            connectionStartedMs = System.currentTimeMillis();
            connectionDetail = "";
            // Budget connexion démarrant à l'authentification
            // réelle, pas à la lecture du cache (1.6.31). Un
            // réessai M3U dans la même phase ne le prolonge
            // pas (already=true). Cache absent (1.6.34) : la
            // phase est déjà armée à 15 s dès le démarrage,
            // compte à rebours conservé, aucune relance auto.
            runOnUiThread(() -> armWatchdogPhase("connexion",
                    LoadWatchdog.CONNECTION_MS));
        } else if (connectionStartedMs <= 0) {
            connectionStartedMs = System.currentTimeMillis();
            connectionDetail = "";
        }
        updateSessionMarker(SessionMarker.PHASE_CONNEXION,
                false, "-");
        runOnUiThread(() -> {
            startCatalogTicker();
            renderBlockingOverlay("");
            renderLoadProgress();
        });
    }

    /** Connexion vérifiée : journal sanitisé + bascule étape 2. */
    private void endConnectionPhase(SourceConnection.Info info) {
        long duration = connectionStartedMs > 0
                ? System.currentTimeMillis() - connectionStartedMs : 0;
        loadAuthMs = duration;
        journalCatalog(SourceConnection.logLine(true,
                connectionType, duration, 200, null));
        recordSessionSuccess(loadingSessionSource);
        connectionDetail = info == null ? "" : info.detail;
        connectionPhase = false;
        catalogProgress.connectionDone();
        updateSessionMarker(SessionMarker.PHASE_CATALOGUE,
                false, "-");
        // Budget catalogue démarrant à la fin de la connexion.
        runOnUiThread(() -> {
            armWatchdogPhase("catalogue",
                    loadWatchdogTotalMs > 0 ? loadWatchdogTotalMs
                            : LoadWatchdog.TOTAL_MS);
            renderBlockingOverlay("");
        });
    }

    /** Échec de connexion : journal sanitisé, aucun catalogue. */
    private void failConnectionPhase(
            SourceConnection.Failure failure) {
        long duration = failure.durationMs > 0 ? failure.durationMs
                : connectionStartedMs > 0
                        ? System.currentTimeMillis()
                                - connectionStartedMs : 0;
        journalCatalog(SourceConnection.logLine(false,
                connectionType, duration, failure.httpCode,
                failure.category));
        recordSessionFailure(loadingSessionSource,
                failure.httpCode,
                failure.category
                        == SourceConnection.Category.REFUSED
                        || failure.category
                                == SourceConnection.Category.EXPIRED
                        || failure.category
                                == SourceConnection.Category.DISABLED,
                0L);
        connectionPhase = false;
        catalogProgress.connectionError();
    }

    /**
     * Dialogue d'échec de connexion, distinct d'un échec
     * catalogue : cause précise, Réessayer, retour aux sources.
     * L'ancien catalogue éventuel reste conservé et utilisable.
     */
    private void showConnectionFailureDialog(
            SourceConnection.Failure failure, boolean oldKept,
            Runnable retry) {
        String message = failure.getMessage()
                + "\n\nAucune requête catalogue (Direct/Films/"
                + "Séries) n'a été lancée."
                + (oldKept
                        ? "\nL'ancien catalogue est conservé et "
                                + "reste utilisable."
                        : "");
        showLoadFailureDialog(
                "Connexion à la source impossible", message,
                oldKept, retry);
    }

    /** Applique les données du cache local complet comme repli,
     *  sans aucun rendu : l'écran bloquant reste affiché jusqu'à
     *  la fin de l'actualisation (ou son échec/annulation). */
    private void applyCachedCatalogData(
            CatalogCacheCodec.Snapshot snapshot, Source source) {
        applyCachedCatalogData(snapshot, source, null);
    }

    private void applyCachedCatalogData(
            CatalogCacheCodec.Snapshot snapshot, Source source,
            Map<String, Channel> preparedIndex) {
        live = snapshot.live;
        vod = snapshot.vod;
        series = snapshot.series;
        m3uSeriesContainers = "xtream".equals(source.type)
                ? new ArrayList<>() : snapshot.series;
        m3uEpisodes.clear();
        m3uEpisodes.putAll(snapshot.episodes);
        liveCategories = snapshot.liveCategories;
        vodCategories = snapshot.vodCategories;
        seriesCategories = snapshot.seriesCategories;
        loadedVodCategory = snapshot.vodComplete ? "" : null;
        loadedSeriesCategory = snapshot.seriesComplete ? "" : null;
        vodCatalogComplete = snapshot.vodComplete;
        seriesCatalogComplete = snapshot.seriesComplete;
        // Direct cache complet seulement si sa section a été
        // validée à l'écriture (meta atomique) et non vide :
        // condition des groupes HD automatiques sur cache.
        liveCatalogComplete = snapshot.sectionOk[
                CatalogCacheCodec.SECTION_DIRECT]
                && !snapshot.live.isEmpty();
        catalogFromCache = true;
        // Index construit hors fil principal par l'appelant
        // (1.6.12 : 30 000+ clés SHA ne gèlent plus le démarrage
        // smartphone) ; repli local seulement si absent.
        channelByKey = preparedIndex != null ? preparedIndex
                : buildChannelIndex(live, vod, series, m3uEpisodes);
        updateReplayTabVisibility();
    }

    /**
     * Persiste toutes les sections présentes, une à une
     * (1.6.34) : chacune est validée sur disque dès son
     * écriture, sans attendre les autres ni encoder le
     * catalogue entier. Jamais une section vide par-dessus
     * un cache utile.
     */
    private void maybeWriteCatalogCache(Source source) {
        maybeWriteCatalogCacheSection(source,
                CatalogCacheCodec.SECTION_DIRECT);
        maybeWriteCatalogCacheSection(source,
                CatalogCacheCodec.SECTION_FILMS);
        maybeWriteCatalogCacheSection(source,
                CatalogCacheCodec.SECTION_SERIES);
        maybeWriteCatalogCacheSection(source,
                CatalogCacheCodec.SECTION_EPISODES);
    }

    /**
     * Persistance immédiate d'une section dès qu'elle est
     * chargée/appliquée (1.6.34) : snapshot limité à cette
     * section (copie de références seulement), coalescence
     * par section, écriture en flux bornée par chunks sur
     * fil dédié. Sortir de l'app juste après le chargement
     * d'une section ne la perd plus.
     */
    private void maybeWriteCatalogCacheSection(Source source,
                                               int section) {
        if (catalogCache == null || source == null) return;
        List<Channel> list;
        Map<String, String> categories;
        switch (section) {
            case CatalogCacheCodec.SECTION_DIRECT:
                list = live;
                categories = liveCategories;
                break;
            case CatalogCacheCodec.SECTION_FILMS:
                list = vod;
                categories = vodCategories;
                break;
            case CatalogCacheCodec.SECTION_SERIES:
                list = series;
                categories = seriesCategories;
                break;
            default:
                list = null;
                categories = null;
                break;
        }
        boolean episodes = section
                == CatalogCacheCodec.SECTION_EPISODES;
        if (!episodes && (list == null || list.isEmpty())) {
            return;
        }
        CatalogCacheCodec.Snapshot snapshot =
                new CatalogCacheCodec.Snapshot();
        snapshot.sourceId = source.id;
        snapshot.savedAtMs = System.currentTimeMillis();
        snapshot.vodComplete = vodCatalogComplete;
        snapshot.seriesComplete = seriesCatalogComplete;
        if (episodes) {
            for (Map.Entry<String, List<Channel>> e
                    : m3uEpisodes.entrySet()) {
                snapshot.episodes.put(e.getKey(),
                        new ArrayList<>(e.getValue()));
            }
        } else {
            List<Channel> copy = new ArrayList<>(list);
            Map<String, String> catsCopy =
                    new HashMap<>(categories);
            switch (section) {
                case CatalogCacheCodec.SECTION_DIRECT:
                    snapshot.live = copy;
                    snapshot.liveCategories = catsCopy;
                    break;
                case CatalogCacheCodec.SECTION_FILMS:
                    snapshot.vod = copy;
                    snapshot.vodCategories = catsCopy;
                    break;
                default:
                    snapshot.series = copy;
                    snapshot.seriesCategories = catsCopy;
                    break;
            }
        }
        synchronized (catalogCacheIo) {
            pendingCacheSnapshots[section] = snapshot;
            if (cacheWriteRunning) return;
            cacheWriteRunning = true;
        }
        executeCacheIo(this::drainCatalogCacheWrites);
    }

    /** Écrit les sections en attente, direct/films/séries/
     *  épisodes, toujours le snapshot le plus récent de
     *  chacune. Marqueur de session à jour pendant
     *  l'écriture (sortie brutale distinguée au retour). */
    private void drainCatalogCacheWrites() {
        while (true) {
            int section = -1;
            CatalogCacheCodec.Snapshot snapshot = null;
            synchronized (catalogCacheIo) {
                for (int i = 0;
                        i < CatalogCacheCodec.SECTIONS; i++) {
                    if (pendingCacheSnapshots[i] != null) {
                        section = i;
                        snapshot = pendingCacheSnapshots[i];
                        pendingCacheSnapshots[i] = null;
                        break;
                    }
                }
                if (snapshot == null) {
                    cacheWriteRunning = false;
                    catalogCacheIo.notifyAll();
                    return;
                }
            }
            updateSessionMarker(
                    SessionMarker.PHASE_CACHE_ECRITURE, false,
                    CatalogCacheCodec.SECTION_NAMES[section]);
            if (catalogCache != null) {
                catalogCache.writeSection(snapshot, section);
            }
            updateSessionMarker(SessionMarker.PHASE_PRET, false,
                    "-");
        }
    }

    /** Attend (borné) la fin des écritures cache en cours.
     *  True si tout est validé sur disque. */
    private boolean flushCatalogCache(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        synchronized (catalogCacheIo) {
            while (cacheWriteRunning
                    || hasPendingCacheSnapshotLocked()) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) return false;
                try {
                    catalogCacheIo.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return true;
    }

    private boolean hasPendingCacheSnapshotLocked() {
        for (CatalogCacheCodec.Snapshot snapshot
                : pendingCacheSnapshots) {
            if (snapshot != null) return true;
        }
        return false;
    }

    // ---- Session fournisseur persistée (1.6.33) ----

    /** Refroidissement restant pour cette source (ms, 0=libre).
     *  Source gratuite : jamais de refroidissement. */
    private long sessionCooldownRemainingMs(Source source) {
        if (source == null || store == null
                || FreeSource.isFreeType(source.type)) {
            return 0L;
        }
        return SessionPolicy.remainingMs(
                store.sessionCooldownUntilMs(source.id),
                System.currentTimeMillis());
    }

    /** Enregistre un échec fournisseur + refroidissement. */
    private void recordSessionFailure(Source source, int httpCode,
                                      boolean refused,
                                      long retryAfterMs) {
        if (source == null || store == null
                || FreeSource.isFreeType(source.type)) {
            return;
        }
        long cooldown = SessionPolicy.cooldownMs(httpCode,
                refused, retryAfterMs);
        long until = System.currentTimeMillis() + cooldown;
        // Ne jamais raccourcir un refroidissement plus long
        // déjà en cours (ex. 429 puis échec générique).
        until = Math.max(until,
                store.sessionCooldownUntilMs(source.id));
        store.recordSessionFailure(source.id, httpCode, until);
        journalCatalog(SessionPolicy.logLine("echec-refroidissement",
                httpCode, cooldown,
                SessionPolicy.remainingMs(until,
                        System.currentTimeMillis())));
    }

    /** Enregistre un succès fournisseur (refroidissement effacé). */
    private void recordSessionSuccess(Source source) {
        if (source == null || store == null
                || FreeSource.isFreeType(source.type)) {
            return;
        }
        store.recordSessionSuccess(source.id,
                System.currentTimeMillis());
        journalCatalog(SessionPolicy.logLine("succes", 200, 0, 0));
    }

    /** Message de refroidissement clair, temps restant inclus. */
    private String cooldownMessage(Source source) {
        long remaining = sessionCooldownRemainingMs(source);
        long seconds = (remaining + 999L) / 1000L;
        int code = store == null || source == null ? -1
                : store.sessionLastHttpCode(source.id);
        return "Le serveur a refusé ou limité la connexion"
                + (code > 0 ? " (HTTP " + code + ")" : "")
                + ". Aucune nouvelle connexion avant "
                + seconds + " s, pour laisser la session se "
                + "libérer. Le catalogue local reste utilisable ; "
                + "réessaie Actualiser après ce délai.";
    }

    /**
     * Section Xtream/Stalker terminée (1.6.32) : appliquée et
     * cachée immédiatement, sans attendre les autres sections.
     * Direct réussi = chaînes utilisables tout de suite
     * (écran bloquant levé, Films/Séries continuent en
     * arrière-plan avec progression visible). Échec d'une
     * section = repli cache/ancien conservé pour elle seule,
     * section exacte journalisée, aucune relance automatique.
     * Appelée depuis le fil de chargement ; attend
     * l'application UI pour garder l'ordre Direct/Films/Séries.
     */
    private void applyLoadedSection(Source source, int generation,
                                    String section,
                                    XtreamClient.Result r) {
        int index = sectionIndex(section);
        if (index < 0 || r == null) return;
        boolean complete;
        String error;
        List<Channel> fresh;
        Map<String, String> freshCats;
        if (index == CatalogLoadProgress.DIRECT) {
            complete = r.liveComplete;
            error = r.liveError;
            fresh = r.live;
            freshCats = r.liveCategories;
        } else if (index == CatalogLoadProgress.FILMS) {
            complete = r.vodComplete;
            error = r.vodError;
            fresh = r.vod;
            freshCats = r.vodCategories;
        } else {
            complete = r.seriesComplete;
            error = r.seriesError;
            fresh = r.series;
            freshCats = r.seriesCategories;
        }
        if (fresh == null) fresh = new ArrayList<>();
        if (freshCats == null) freshCats = new HashMap<>();
        // Clés hors fil UI (gros catalogues) ; index de
        // recherche paresseux (1.6.34) : normaliser 42 000
        // films d'avance doublait la mémoire sur boîtier,
        // searchText()/normalizedName() construisent à la
        // demande, une fois par entrée réellement filtrée/triée.
        if (complete) {
            for (Channel c : fresh) {
                c.key();
            }
        }
        final boolean sectionComplete = complete;
        final String sectionError = error == null ? "" : error;
        final List<Channel> freshList = fresh;
        final Map<String, String> freshCategories = freshCats;
        java.util.concurrent.CountDownLatch applied =
                new java.util.concurrent.CountDownLatch(1);
        runOnUiThread(() -> {
            try {
                if (!loadGate.isCurrent(generation)
                        || active == null
                        || !source.id.equals(active.id)) {
                    return;
                }
                List<Channel> old = index
                        == CatalogLoadProgress.DIRECT ? live
                        : index == CatalogLoadProgress.FILMS
                                ? vod : series;
                Map<String, String> oldCats = index
                        == CatalogLoadProgress.DIRECT
                                ? liveCategories
                        : index == CatalogLoadProgress.FILMS
                                ? vodCategories : seriesCategories;
                boolean keepOld = !sectionComplete
                        || CatalogRestorePolicy.keepOldSection(
                                freshList.size(), old.size());
                if (keepOld) {
                    catalogProgress.error(index);
                    catalogErrorDetail[index] = sectionError
                            .isEmpty()
                            ? section + " : réponse vide ou "
                                    + "incomplète, catalogue "
                                    + "précédent conservé."
                            : sectionError;
                    if (index == CatalogLoadProgress.DIRECT) {
                        liveSectionFailureMs =
                                System.currentTimeMillis();
                    } else if (index
                            == CatalogLoadProgress.FILMS) {
                        vodSectionFailureMs =
                                System.currentTimeMillis();
                        vodCatalogComplete = !vod.isEmpty()
                                && vodCatalogComplete;
                    } else {
                        seriesSectionFailureMs =
                                System.currentTimeMillis();
                        seriesCatalogComplete = !series.isEmpty()
                                && seriesCatalogComplete;
                    }
                    journalCatalog("section echec section="
                            + section + " conserve="
                            + old.size()
                            + " http=" + (catalogLastHttp[index] > 0
                                    ? catalogLastHttp[index] : "-"));
                    recordSessionFailure(source,
                            catalogLastHttp[index], false,
                            catalogLastRetryAfterMs[index]);
                } else {
                    // Catégories absentes mais flux présent :
                    // garder les noms connus (rangées) plutôt
                    // que tout repasser en « Autre ».
                    Map<String, String> cats = freshCategories
                            .isEmpty() ? oldCats : freshCategories;
                    if (freshCategories.isEmpty()
                            && !oldCats.isEmpty()) {
                        XtreamClient.assignGroups(freshList,
                                oldCats);
                    }
                    if (index == CatalogLoadProgress.DIRECT) {
                        live = freshList;
                        liveCategories = cats;
                        liveSectionFailureMs = 0;
                        updateReplayTabVisibility();
                    } else if (index
                            == CatalogLoadProgress.FILMS) {
                        vod = freshList;
                        vodCategories = cats;
                        vodCatalogComplete = true;
                        loadedVodCategory = "";
                        vodSectionFailureMs = 0;
                    } else {
                        series = freshList;
                        seriesCategories = cats;
                        seriesCatalogComplete = true;
                        loadedSeriesCategory = "";
                        seriesSectionFailureMs = 0;
                    }
                    catalogProgress.done(index, freshList.size());
                    catalogErrorDetail[index] = "";
                    if (loadRequestedMs > 0
                            && loadSectionMs[index] < 0) {
                        loadSectionMs[index] =
                                System.currentTimeMillis()
                                        - loadRequestedMs;
                    }
                    journalCatalog("section ok section=" + section
                            + " nombre=" + freshList.size()
                            + " depuis_demande_ms="
                            + loadSectionMs[index]);
                }
                boolean wasEmptyForTab =
                        (index == CatalogLoadProgress.FILMS
                                && "films".equals(tab)
                                && displayed.isEmpty())
                        || (index == CatalogLoadProgress.SERIES
                                && "series".equals(tab)
                                && displayed.isEmpty())
                        || (index == CatalogLoadProgress.DIRECT
                                && "direct".equals(tab)
                                && displayed.isEmpty());
                rebuildChannelIndex();
                boolean usable = !live.isEmpty()
                        || !vod.isEmpty() || !series.isEmpty();
                if (usable && !loadGate.isBlocking()
                        && wasEmptyForTab) {
                    // Section attendue dans l'onglet courant :
                    // affichée dès son arrivée, sans attendre
                    // les autres sections (arrière-plan).
                    refreshCategories();
                    updateCatalogControls();
                    refreshList();
                }
                if (usable && loadGate.isBlocking()) {
                    // Chaînes (ou autre section) utilisables
                    // sans attendre la fin : arrière-plan.
                    loadGate.downgradeToBackground(generation);
                    hideBlockingOverlay();
                    refreshCategories();
                    updateCatalogControls();
                    refreshList();
                }
                if (usable) {
                    statusView.setText(live.size() + " chaîne(s)"
                            + (vod.isEmpty() ? ""
                                    : ", " + vod.size()
                                            + " film(s)")
                            + (series.isEmpty() ? ""
                                    : ", " + series.size()
                                            + " série(s)")
                            + (catalogProgress.isComplete() ? ""
                                    : " — chargement des autres "
                                            + "sections en cours…"));
                    syncPhoneStatusVisibility();
                }
                renderLoadProgress();
                // Persistance immédiate de cette section
                // (1.6.34), sans attendre les autres.
                maybeWriteCatalogCacheSection(source, index);
                if (index == CatalogLoadProgress.SERIES) {
                    maybeWriteCatalogCacheSection(source,
                            CatalogCacheCodec.SECTION_EPISODES);
                }
            } catch (Throwable e) {
                journalStartup("application-section", e);
            } finally {
                applied.countDown();
            }
        });
        try {
            applied.await(30, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------- Sources

    private void reloadSourcesAndLoad() {
        sources = store.sources();
        active = null;
        String activeId = store.activeSourceId();
        for (Source s : sources) if (s.id.equals(activeId)) active = s;
        if (active == null && !sources.isEmpty()) active = sources.get(0);
        if (active == null) {
            emptyLayout.setVisibility(View.VISIBLE);
            mainLayout.setVisibility(View.GONE);
            // D-pad sans souris dès l'accueil sans source.
            focusFirstButton(emptyLayout);
            return;
        }
        emptyLayout.setVisibility(View.GONE);
        mainLayout.setVisibility(View.VISIBLE);
        setHeaderSource(active.displayLabel());
        loadActiveSource();
    }

    /**
     * Séparation stricte des sources (demande de David) : basculer de
     * source remplace entièrement le catalogue affiché. On vide
     * immédiatement chaînes/films/séries/épisodes/EPG/index et la
     * recherche, avant même le chargement, pour qu'aucune entrée de
     * l'ancienne source (personnelle ou gratuite) ne reste visible ni
     * cliquable dans la nouvelle. Favoris/récents sont résolus
     * uniquement contre le catalogue de la source active
     * (channelByKey reconstruit à chaque chargement) : ils
     * n'injectent jamais le catalogue de l'autre source.
     */
    private void clearCatalogForSourceSwitch() {
        live = new ArrayList<>();
        vod = new ArrayList<>();
        series = new ArrayList<>();
        m3uSeriesContainers = new ArrayList<>();
        iaSeriesItems.clear();
        iaGroupKeys.clear();
        m3uEpisodes.clear();
        liveCategories = new HashMap<>();
        vodCategories = new HashMap<>();
        seriesCategories = new HashMap<>();
        channelByKey.clear();
        epgGeneration.incrementAndGet();
        epg = null;
        liveCatalogComplete = false;
        resetEpgState(active == null ? "" : active.id,
                "bascule-source");
        category = "";
        query = "";
        if (searchField != null) searchField.setText("");
        displayLimit = PAGE_SIZE;
        vodCatalogComplete = false;
        seriesCatalogComplete = false;
        vodCatalogLoading = false;
        seriesCatalogLoading = false;
        // Internet Archive ne survit jamais à une bascule de source.
        iaGeneration++;
        iaFilmsPage = 0;
        iaFilmsTotal = -1;
        iaFilmsSignature = "";
        iaFilmsLoading = false;
        iaSeriesPage = 0;
        iaSeriesTotal = -1;
        iaSeriesSignature = "";
        iaSeriesLoading = false;
        iaFilesCache.clear();
        loadedVodCategory = null;
        loadedSeriesCategory = null;
        updateReplayTabVisibility();
        refreshCategories();
        updateCatalogControls();
        refreshList();
    }

    /** Démarrage sûr (SafeStartup) : smartphone, boîtier/TV,
     *  écran compact ou mode léger = bloquant, séquentiel,
     *  sans reprise cache affichée, aucun lecteur/natif avant
     *  la fin du catalogue. Détection en échec = sûr. */
    private boolean isSafeStartup() {
        try {
            Configuration c = getResources().getConfiguration();
            boolean leanback = getPackageManager()
                    .hasSystemFeature(
                            PackageManager.FEATURE_LEANBACK);
            boolean television = (c.uiMode
                    & Configuration.UI_MODE_TYPE_MASK)
                    == Configuration.UI_MODE_TYPE_TELEVISION;
            boolean notouch = c.touchscreen
                    == Configuration.TOUCHSCREEN_NOTOUCH;
            boolean compact = CatalogLayout.forScreen(
                    c.screenWidthDp, c.screenHeightDp).compact;
            return SafeStartup.safeStartup(isPhoneLayout(),
                    leanback, television, notouch, compact,
                    posterPolicy != null && posterPolicy.light);
        } catch (Throwable e) {
            journalStartup("detection-demarrage-sur", e);
            return true;
        }
    }

    private String loadingSourceId = null;

    /** Chargement automatique (démarrage, réouverture, bascule
     *  de source) : catalogue local affiché tel quel, AUCUNE
     *  reconnexion automatique (1.6.33). Réseau seulement si
     *  aucun catalogue local utilisable n'existe. */
    private void loadActiveSource() {
        loadActiveSource(false, false);
    }

    /** Actualiser explicite : seule action (avec le secours)
     *  qui rouvre une connexion fournisseur quand un catalogue
     *  local existe déjà. Refroidissement persisté respecté. */
    private void loadActiveSourceExplicit() {
        loadActiveSource(false, true);
    }

    /** Mode secours (1.6.31) : connexion directe séquentielle
     *  simple type 1.6.26, sans lecture du cache, sans
     *  actualisation arrière-plan, un seul essai par requête.
     *  Le catalogue en mémoire/cache disque n'est pas détruit :
     *  il reste le repli si la connexion directe échoue. */
    private void startRescueConnection() {
        journalCatalog("secours demande");
        if (active == null) {
            showSourcesDialog();
            return;
        }
        // Annuler le chargement courant (génération invalidée) ;
        // le secours attend la fin réelle du fil réseau pour ne
        // jamais ouvrir une 2e connexion en parallèle.
        if (loadGate.isBlocking() || loadGate.isBackground()) {
            cancelCatalogLoading();
        }
        loadActiveSource(true, true);
    }

    private void loadActiveSource(boolean rescue,
                                  boolean explicit) {
        loadActiveSource(rescue, explicit, false);
    }

    /** bypassCache : connexion directe sans relire un cache
     *  dont la lecture vient d'être abandonnée (watchdog). */
    private void loadActiveSource(boolean rescue,
                                  boolean explicit,
                                  boolean bypassCache) {
        try {
            loadActiveSourceInternal(rescue, explicit,
                    bypassCache);
        } catch (Throwable e) {
            journalStartup("demarrage-connexion", e);
            loadingSourceId = null;
            connectionPhase = false;
            cacheReadPhase = false;
            try {
                hideBlockingOverlay();
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Abandon forcé du chargement propriétaire (1.6.35) :
     * handle libéré tout de suite, fil interrompu, sockets
     * fermés, porte fournisseur invalidée. Une nouvelle
     * demande peut démarrer immédiatement sur un fil neuf ;
     * la fin tardive du zombie ne libérera rien.
     */
    private void abandonCurrentLoad(String reason) {
        LoadCoordinator.Handle handle =
                GLOBAL_LOAD.abandonCurrent();
        if (handle == null) return;
        int closed = Net.closeAllOpen();
        CatalogFetch.abandonProviderGate();
        boolean interrupted = handle.interrupt();
        if (handle == currentLoadHandle) {
            currentLoadHandle = null;
            if (GLOBAL_LOAD.accountOnce(handle)) {
                networkLoadsInFlight.decrementAndGet();
            }
        }
        journalCatalog(LoadCoordinator.abandonLogLine(handle,
                reason, System.currentTimeMillis(), interrupted,
                closed));
    }

    /** Fin réelle d'un fil de chargement : comptabilité
     *  unique, un zombie abandonné ne touche pas au nouveau
     *  propriétaire ni à son compteur. */
    private void finishLoad(LoadCoordinator.Handle handle) {
        if (handle == null) return;
        boolean first = GLOBAL_LOAD.finish(handle);
        if (first) {
            networkLoadsInFlight.decrementAndGet();
        }
        if (currentLoadHandle == handle) {
            currentLoadHandle = null;
        }
    }

    /** Démarre un chargement sur un fil dédié neuf : un fil
     *  zombie abandonné ne peut pas mettre la reprise en
     *  file derrière lui (avant : pool partagé + attente). */
    private boolean startLoadThread(
            LoadCoordinator.Handle handle, String name,
            Runnable task) {
        Thread thread = new Thread(() -> {
            try {
                task.run();
            } finally {
                finishLoad(handle);
            }
        }, name);
        thread.setDaemon(true);
        handle.setThread(thread);
        try {
            thread.start();
            return true;
        } catch (Throwable e) {
            journalStartup("demarrage-fil-chargement", e);
            finishLoad(handle);
            return false;
        }
    }

    private void loadActiveSourceInternal(boolean rescue,
                                          boolean explicit,
                                          boolean bypassCache) {
        stopPreview();
        if (active == null) return;
        if (GLOBAL_LOAD.isBusy()) {
            LoadCoordinator.Handle busy = GLOBAL_LOAD.current();
            boolean sameActiveLoad = busy != null
                    && busy.owner == this
                    && active.id.equals(loadingSourceId)
                    && (loadGate.isBlocking()
                            || loadGate.isBackground());
            if (sameActiveLoad && !rescue && !bypassCache) {
                // Actualiser pendant le chargement de la même
                // source : ne pas empiler un 2e chargement.
                journalCatalog("chargement deja en cours, "
                        + "demande ignoree");
                Toast.makeText(this,
                        "Chargement déjà en cours…",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            // 1.6.35 : secours, autre source, réessai après
            // annulation/watchdog ou sortie/rentrée : abandon
            // forcé du fil précédent et reprise immédiate.
            // Plus jamais d'attente de la fin d'un fil zombie.
            journalCatalog("chargement precedent abandonne "
                    + "reprise immediate secours=" + rescue);
            if (busy != null && busy.owner == this) {
                disarmLoadWatchdog();
                loadGate.cancel();
            }
            abandonCurrentLoad(rescue ? "secours"
                    : bypassCache ? "sans-cache"
                            : "reprise-forcee");
        }
        final Source source = active;
        final boolean hadCatalog = !live.isEmpty() || !vod.isEmpty()
                || !series.isEmpty();
        if (hadCatalog && !explicit && !rescue) {
            // 1.6.33 : catalogue déjà en mémoire + demande
            // automatique = affichage seul, aucune requête.
            journalCatalog("session evenement=automatique-memoire"
                    + " aucune_requete=oui direct=" + live.size()
                    + " films=" + vod.size()
                    + " series=" + series.size());
            refreshCategories();
            updateCatalogControls();
            refreshList();
            // 1.6.43 : catalogue en mémoire sans EPG (ex.
            // retour lecteur, réouverture) = planifier le
            // guide au lieu de repartir sans rien demander.
            maybeAutoFavoriteGroups();
            ensureEpgLoaded("catalogue-memoire", false,
                    EpgLoadPolicy.INITIAL_DELAY_MS);
            return;
        }
        if (explicit || rescue) {
            long remaining = sessionCooldownRemainingMs(source);
            if (remaining > 0) {
                // Refroidissement persisté : même Actualiser
                // n'ouvre aucune connexion avant son terme.
                journalCatalog(SessionPolicy.logLine(
                        "actualiser-bloque-refroidissement",
                        store.sessionLastHttpCode(source.id),
                        0, remaining));
                statusView.setText(cooldownMessage(source));
                syncPhoneStatusVisibility();
                Toast.makeText(this, cooldownMessage(source),
                        Toast.LENGTH_LONG).show();
                return;
            }
        }
        loadingSourceId = active.id;
        loadingSessionSource = source;
        loadRequestedMs = System.currentTimeMillis();
        loadCacheMs = -1L;
        loadAuthMs = -1L;
        loadSectionMs[0] = loadSectionMs[1] = loadSectionMs[2] = -1L;
        for (int i = 0; i < catalogLastHttp.length; i++) {
            catalogLastHttp[i] = -1;
            catalogLastRetryAfterMs[i] = 0;
        }
        // Les échecs de section précédents ne bloquent pas une
        // action explicite (le refroidissement, lui, bloque).
        liveSectionFailureMs = 0;
        vodSectionFailureMs = 0;
        seriesSectionFailureMs = 0;
        // Reprise rapide (réouverture/bascule, aucun catalogue en
        // mémoire) : décision après lecture du cache local
        // chiffré — récent et complet = affichage immédiat +
        // reconnexion/actualisation en arrière-plan ; absent,
        // trop vieux ou incomplet = écran bloquant comme avant.
        // Actualisation manuelle avec catalogue en mémoire :
        // bloquant inchangé. Aucune session Xtream n'est
        // maintenue app fermée : la reconnexion a toujours lieu,
        // simplement en arrière-plan quand le cache le permet.
        // 1.6.18 : le repli sûr smartphone 1.6.13 (bloquant,
        // aucune reprise cache affichée, catalogue séquentiel)
        // s'applique aussi au boîtier/TV et à tout appareil
        // faible ou douteux (SafeStartup) : le Formuler Z10 SE
        // plantait à la connexion en gardant reprise cache
        // affichée + catalogue parallèle (deux catalogues en
        // mémoire, 2 Go). Seule une tablette tactile non
        // légère garde reprise rapide + parallélisme.
        final boolean safeStartup = isSafeStartup();
        // 1.6.31, rollback séquentiel simple type 1.6.26 en
        // gardant le cache non destructif :
        // - secours : bloquant, aucun cache lu, séquentiel,
        //   1 essai/requête ;
        // - cache frais et complet : affiché, AUCUNE
        //   reconnexion automatique (Actualiser/secours pour
        //   forcer) — la réouverture ne relance plus la boucle ;
        // - cache ancien/partiel : affiché, actualisation
        //   séquentielle sur boîtier faible, différée ;
        // - catalogue en mémoire + Actualiser : arrière-plan
        //   non destructif.
        final int generation = (hadCatalog && !rescue)
                ? loadGate.beginBackground(true)
                : loadGate.begin(hadCatalog);
        forceSectionRefresh = false;
        catalogFromCache = false;
        // Nouveau chargement même source : un EPG déjà chargé
        // reste affiché jusqu'au nouveau catalogue ; absent/
        // échec, l'état est conservé et replanifié à la fin
        // (finishCatalogBlocking), jamais jeté ici.
        catalogProgress.reset();
        catalogProgress.begin(CatalogLoadProgress.DIRECT);
        for (int i = 0; i < CatalogLoadProgress.SECTIONS; i++) {
            catalogLive[i].reset();
            catalogErrorDetail[i] = "";
        }
        journalCatalog("demarrage-connexion mode="
                + (rescue ? "secours-direct-sans-cache"
                        : explicit ? "actualiser-explicite"
                                : "automatique-cache-seul")
                + " type=" + (FreeSource.isFreeType(source.type)
                        ? "gratuit" : source.type)
                + " memoire=" + (hadCatalog ? "oui" : "non")
                + " refroidissement_restant_s="
                + (sessionCooldownRemainingMs(source) / 1000L));
        // Cache absent = aucune phase cache (1.6.34) : pas
        // d'écran « lecture du catalogue local », pas de
        // watchdog cache 90 s, direction la connexion et
        // son compte à rebours de 15 s, intact.
        final boolean cachePresent = !hadCatalog && !rescue
                && !bypassCache && catalogCache != null
                && catalogCache.hasCache(source.id);
        connectionPhase = rescue || bypassCache
                || (!hadCatalog && !cachePresent);
        cacheReadPhase = cachePresent;
        if (cachePresent) {
            catalogProgress.beginCache();
        } else {
            // Décision immédiate : étape cache franchie.
            catalogProgress.cacheDone();
        }
        if (connectionPhase) {
            catalogProgress.beginConnection();
        }
        if (!hadCatalog && !cachePresent) {
            // Absent (ou cache écarté après abandon) : aucune
            // phase cache, aucun watchdog cache, connexion
            // immédiate avec son compte à rebours de 15 s.
            journalCatalog(LoadWatchdog.cacheDecisionLogLine(
                    bypassCache ? "ecarte" : "absent", 0L, 0L));
            journalCatalog("cache absent sortie immediate"
                    + " phase=connexion budget_s=15");
        }
        updateSessionMarker(cachePresent
                ? SessionMarker.PHASE_CACHE
                : SessionMarker.PHASE_CONNEXION, false, "-");
        armLoadWatchdog(generation, LoadWatchdog.TOTAL_MS,
                this::loadActiveSourceExplicit);
        startCatalogTicker();
        renderBlockingOverlay("");
        setLoading(true, rescue
                ? "Connexion directe (secours, sans cache)…"
                : hadCatalog
                        ? "Actualisation en arrière-plan…"
                        : cachePresent
                                ? "Lecture du catalogue local…"
                                : "Connexion à la source…");
        final LoadCoordinator.Handle loadHandle =
                GLOBAL_LOAD.tryAcquire(cachePresent ? "cache"
                        : "connexion",
                        System.currentTimeMillis(), this);
        if (loadHandle == null) {
            // Course perdue contre un autre démarrage :
            // abandon forcé et reprise immédiate, jamais
            // d'attente sur le fil concurrent.
            abandonCurrentLoad("reprise-forcee");
            loadActiveSource(rescue, explicit, bypassCache);
            return;
        }
        currentLoadHandle = loadHandle;
        networkLoadsInFlight.incrementAndGet();
        boolean started = startLoadThread(loadHandle,
                "donbonbon-chargement-" + generation, () -> {
          try {
            // Cache local chiffré, lu avant toute requête réseau :
            // complet + récent (< fraîcheur réglée, 6 h par
            // défaut) = affiché immédiatement, reconnexion et
            // actualisation en arrière-plan avec barre discrète.
            // Complet mais trop vieux = repli derrière l'écran
            // bloquant. Absent/partiel/corrompu = bloquant seul.
            // On attend l'application sur le fil principal avant
            // de lancer le réseau (ordre d'affichage garanti).
            final boolean[] freshCacheAppliedOuter = {false};
            try {
            if (cachePresent) {
                catalogLive[CatalogLoadProgress.DIRECT].beginStage(
                        "lecture du catalogue local", 0, 0);
                CatalogCache.ReadResult cacheResult =
                        catalogCache.read(source.id,
                                System.currentTimeMillis()
                                        + LoadWatchdog
                                                .CACHE_READ_MS);
                CatalogCacheCodec.Snapshot cached =
                        cacheResult.snapshot;
                boolean usable = cacheResult.usable
                        && CatalogCacheCodec.isUsableComplete(
                                cached, source.id);
                if (!usable) {
                    // Absent/illisible/vide décidé par la probe
                    // meta : sortie immédiate de la phase cache
                    // vers la connexion (15 s), sans watchdog
                    // cache consommé (1.6.35).
                    journalCatalog("cache illisible sortie"
                            + " immediate statut="
                            + cacheResult.status
                            + " duree_ms="
                            + cacheResult.durationMs
                            + " octets=" + cacheResult.fileBytes);
                }
                final CatalogRestorePolicy.Mode restoreMode =
                        CatalogRestorePolicy.decide(false, usable,
                                store.cacheFreshHours() > 0,
                                safeStartup);
                // 1.6.33 : cache utilisable + demande automatique
                // = aucune reconnexion, quel que soit l'âge ou
                // les sections manquantes. Avant, seul un cache
                // frais (<6 h) ET Films+Séries complets évitait
                // le réseau : un cache partiel/ancien relançait
                // auth + les 3 sections à chaque réouverture.
                final boolean cacheOnly = SessionPolicy
                        .reopenCacheOnly(usable, explicit);
                final boolean[] freshCacheApplied = {false};
                journalCatalog("cache lecture usable="
                        + (usable ? "oui" : "non")
                        + " statut=" + cacheResult.status
                        + " duree_ms=" + cacheResult.durationMs
                        + " octets=" + cacheResult.fileBytes
                        + " cache_seul=" + (cacheOnly ? "oui" : "non")
                        + " direct=" + (cached == null ? 0
                                : cached.live.size())
                        + " films=" + (cached == null ? 0
                                : cached.vod.size())
                        + " series=" + (cached == null ? 0
                                : cached.series.size())
                        + " films_complet=" + (cached != null
                                && cached.vodComplete ? "oui" : "non")
                        + " series_complet=" + (cached != null
                                && cached.seriesComplete
                                        ? "oui" : "non"));
                loadCacheMs = cacheResult.durationMs;
                // Index du cache (1.6.36) : Direct seul avant
                // l'affichage (essentiel immédiat), Films/
                // Séries/épisodes complétés en arrière-plan
                // après affichage — avant, les clés SHA de
                // tout le catalogue retardaient le premier
                // écran. Hors fil principal dans les deux cas.
                final Map<String, Channel> cachedIndex =
                        usable && cached != null
                                ? buildChannelIndex(cached.live,
                                        new ArrayList<>(),
                                        new ArrayList<>(),
                                        new HashMap<>())
                                : null;
                java.util.concurrent.CountDownLatch applied =
                        new java.util.concurrent.CountDownLatch(1);
                runOnUiThread(() -> {
                    try {
                        if (!loadGate.isCurrent(generation)
                                || active == null
                                || !source.id.equals(active.id)) {
                            return;
                        }
                        String when = cached != null
                                && cached.savedAtMs > 0
                                ? new java.text.SimpleDateFormat(
                                        "dd/MM HH:mm",
                                        java.util.Locale.FRANCE).format(
                                        new java.util.Date(
                                                cached.savedAtMs))
                                : "?";
                        if (CatalogRestorePolicy
                                .showOldCatalog(restoreMode)) {
                            // Cache restauré et utilisable tout de
                            // suite (quel que soit son âge) ;
                            // actualisation ensuite, arrière-plan
                            // séquentiel différé si boîtier faible.
                            applyCachedCatalogData(cached, source, cachedIndex);
                            hideBlockingOverlay();
                            refreshCategories();
                            updateCatalogControls();
                            refreshList();
                            if (cacheOnly) {
                                freshCacheApplied[0] = true;
                                forceSectionRefresh = false;
                                if (!live.isEmpty()) {
                                    catalogProgress.done(
                                            CatalogLoadProgress.DIRECT,
                                            live.size());
                                } else {
                                    catalogProgress.error(
                                            CatalogLoadProgress.DIRECT);
                                }
                                if (!vod.isEmpty()) {
                                    catalogProgress.done(
                                            CatalogLoadProgress.FILMS,
                                            vod.size());
                                } else {
                                    catalogProgress.error(
                                            CatalogLoadProgress.FILMS);
                                }
                                if (!series.isEmpty()) {
                                    catalogProgress.done(
                                            CatalogLoadProgress.SERIES,
                                            series.size());
                                } else {
                                    catalogProgress.error(
                                            CatalogLoadProgress.SERIES);
                                }
                                statusView.setText(
                                        "Catalogue local du " + when
                                                + " (" + live.size()
                                                + " chaîne(s), "
                                                + vod.size()
                                                + " film(s), "
                                                + series.size()
                                                + " série(s)) — aucune "
                                                + "reconnexion "
                                                + "automatique. "
                                                + "Actualiser pour "
                                                + "mettre à jour.");
                            } else {
                                // Actualiser explicite : cache en
                                // repli affiché, réseau séquentiel.
                                loadGate.downgradeToBackground(
                                        generation);
                                forceSectionRefresh = false;
                                statusView.setText(
                                        "Catalogue local du " + when
                                                + " — actualisation "
                                                + "demandée, "
                                                + "séquentielle en "
                                                + "arrière-plan… "
                                                + "Retour l'annule.");
                                if ("direct".equals(tab)
                                        && previewEnabled()) {
                                    showPreviewInfo(null,
                                            "Aperçu après "
                                                    + "l'actualisation…");
                                }
                            }
                            syncPhoneStatusVisibility();
                            renderLoadProgress();
                        } else if (usable) {
                            // Reprise désactivée (fraîcheur 0) :
                            // bloquant, cache en repli Retour/échec.
                            applyCachedCatalogData(cached, source, cachedIndex);
                            loadGate.markUsableCatalog(generation);
                            renderBlockingOverlay(
                                    "Catalogue local du " + when
                                            + " gardé en repli — "
                                            + "actualisation en "
                                            + "cours… Retour : "
                                            + "utiliser le catalogue "
                                            + "local.");
                        } else {
                            renderBlockingOverlay("");
                        }
                    } catch (Throwable e) {
                        // Reprise cache impossible : écran bloquant
                        // et chargement réseau, jamais un crash.
                        journalStartup("reprise-cache", e);
                        renderBlockingOverlay("");
                    } finally {
                        applied.countDown();
                    }
                });
                try {
                    // Borné et interruptible (1.6.35) : abandon
                    // watchdog/annulation interrompt cette
                    // attente, un fil UI muet ne bloque plus
                    // le chargement indéfiniment.
                    if (!applied.await(15,
                            java.util.concurrent.TimeUnit
                                    .SECONDS)) {
                        journalCatalog("cache application "
                                + "delai depasse abandon");
                        return;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    journalCatalog("cache application "
                            + "interrompue abandon");
                    return;
                }
                cacheReadPhase = false;
                if (!loadGate.isCurrent(generation)
                        || !GLOBAL_LOAD.isCurrent(loadHandle)) {
                    return;
                }
                if (usable && cached != null
                        && cachedIndex != null) {
                    // Compléter l'index cache en arrière-plan
                    // (priorité basse, aucun réseau) ; échange
                    // seulement si l'index affiché est toujours
                    // celui du cache (pas écraser un index
                    // réseau plus frais).
                    Thread indexThread = new Thread(() -> {
                        Map<String, Channel> full =
                                buildChannelIndex(cached.live,
                                        cached.vod, cached.series,
                                        cached.episodes);
                        runOnUiThread(() -> {
                            if (channelByKey == cachedIndex
                                    && active != null
                                    && source.id.equals(active.id)) {
                                channelByKey = full;
                                journalCatalog(
                                        "cache index complet"
                                                + " entrees="
                                                + full.size());
                                refreshList();
                            }
                        });
                    }, "donbonbon-index-cache");
                    indexThread.setDaemon(true);
                    indexThread.setPriority(Math.max(
                            Thread.MIN_PRIORITY,
                            Thread.NORM_PRIORITY - 2));
                    indexThread.start();
                }
                if (freshCacheApplied[0]) {
                    freshCacheAppliedOuter[0] = true;
                }
            }
            } catch (Throwable e) {
                cacheReadPhase = false;
                // Cache/préférences illisibles ou mémoire : écran
                // bloquant puis réseau, jamais un crash démarrage.
                journalStartup("lecture-cache", e);
                runOnUiThread(() -> renderBlockingOverlay(""));
            }
            catalogProgress.cacheDone();
            if (freshCacheAppliedOuter[0]) {
                // Cache utilisable, demande automatique : fin
                // sans aucun réseau (1.6.33).
                journalCatalog("cache seul, "
                        + "aucune reconnexion automatique");
                if (source.id.equals(loadingSourceId)) {
                    loadingSourceId = null;
                }
                runOnUiThread(() -> {
                    genericLoading = false;
                    finishCatalogBlocking(generation);
                });
                return;
            }
            // 1.6.33 : refroidissement persisté aussi pour le
            // premier chargement sans cache (sortie/rentrée ne
            // relance pas une connexion qui vient d'être refusée).
            long cooldownRemaining =
                    sessionCooldownRemainingMs(source);
            if (cooldownRemaining > 0) {
                journalCatalog(SessionPolicy.logLine(
                        "connexion-bloquee-refroidissement",
                        store.sessionLastHttpCode(source.id),
                        0, cooldownRemaining));
                if (source.id.equals(loadingSourceId)) {
                    loadingSourceId = null;
                }
                runOnUiThread(() -> {
                    genericLoading = false;
                    statusView.setText(cooldownMessage(source));
                    syncPhoneStatusVisibility();
                    finishCatalogBlocking(generation);
                    showLoadFailureDialog(
                            "Connexion en refroidissement",
                            cooldownMessage(source),
                            hadCatalog || catalogFromCache
                                    || !live.isEmpty()
                                    || !vod.isEmpty()
                                    || !series.isEmpty(),
                            this::loadActiveSourceExplicit);
                });
                return;
            }
            // 1.6.35 : propriétaire déjà acquis avant le fil
            // (LoadCoordinator) ; si ce handle a été abandonné
            // pendant la lecture cache, ne pas ouvrir de
            // connexion fournisseur en zombie.
            if (!GLOBAL_LOAD.isCurrent(loadHandle)
                    || !loadGate.isCurrent(generation)) {
                journalCatalog("chargement abandonne avant "
                        + "connexion aucune_requete=oui");
                return;
            }
            // Phase connexion seulement maintenant (après cache) :
            // son budget de 15 s est entier.
            cacheReadPhase = false;
            beginConnectionPhase(FreeSource.isFreeType(source.type)
                    ? "gratuit" : source.type);
            // Essais bornés (1.6.31) : secours 1, boîtier faible
            // séquentiel 2, sinon 3. Parallélisme : secours et
            // boîtier faible = 1 requête à la fois.
            // 1.6.32 : boîtier faible/secours = 1 essai par
            // requête (Direct de toute façon 1 essai/30 s) ;
            // les réessais séquentiels doublaient les durées
            // catalogue observées (~194-210 s) sur panneau
            // à 1 connexion. Autres appareils : 2 essais max.
            // 1.6.33 : 1 essai par requête, tous appareils.
            // Avant, smartphone = 2 essais x 6 requêtes en
            // parallèle adaptatif (2 à 4) vers un panneau à
            // 1 connexion : refus/rate-limit en cascade.
            final int catalogAttempts = SessionPolicy.attempts();
            final int authAttempts = 1;
            final int catalogParallelism = rescue ? 1
                    : CatalogRestorePolicy.adaptiveParallelism(
                            safeStartup,
                            hadCatalog || catalogFromCache,
                            deviceTotalRamBytes,
                            deviceMemoryClassMb);
            journalCatalog("connexion debut parallelisme="
                    + catalogParallelism + " essais="
                    + catalogAttempts + " secours=" + rescue);
            try {
                List<Channel> newLive = new ArrayList<>();
                List<Channel> newVod = new ArrayList<>();
                List<Channel> newSeries = new ArrayList<>();
                Map<String, List<Channel>> newEpisodes = new HashMap<>();
                Map<String, String> newLiveCats = new HashMap<>();
                Map<String, String> newVodCats = new HashMap<>();
                Map<String, String> newSeriesCats = new HashMap<>();
                String warning = "";
                String discoveredEpgUrl = "";
                boolean sectionLiveComplete = true;
                String sectionLiveError = "";
                boolean sectionVodComplete = true;
                boolean sectionSeriesComplete = true;
                String sectionVodError = "";
                String sectionSeriesError = "";
                if (FreeSource.isFreeType(source.type)) {
                    // Source gratuite fusionnée, relue à chaque chargement
                    // (auto-mise à jour amont), échec partiel non fatal.
                    // Étape 1 = première playlist publique accessible
                    // (contenu réutilisé) ; étape 2 = les autres.
                    FreeSource.MergeResult merged =
                            loadFreeSourceParts(generation,
                                    catalogAttempts);
                    discoveredEpgUrl = merged.epgUrl;
                    M3uParser.Result r = new M3uParser.Result();
                    r.channels.addAll(merged.channels);
                    r.truncated = merged.truncated;
                    warning = splitM3u(r, source, newLive, newVod,
                            newSeries, newEpisodes);
                    String partial = FreeSource.partialFailureWarning(merged);
                    if (!partial.isEmpty()) {
                        warning = warning.isEmpty() ? partial
                                : warning + " " + partial;
                    }
                } else if ("xtream".equals(source.type)) {
                    // Séquence stricte : connexion vérifiée d'abord,
                    // catalogue seulement si elle réussit.
                    XtreamClient.Result r =
                            SourceConnection.connectThenLoad(
                                    () -> XtreamClient.authenticate(
                                            source,
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .DIRECT],
                                            () -> !loadGate.isCurrent(
                                                    generation),
                                            catalogFetchListener,
                                            authAttempts),
                                    info -> {
                                        endConnectionPhase(info);
                                        // 1.6.12 : les 3 sections
                                        // partent en parallèle
                                        // borné après l'auth.
                                        catalogSectionBegin(
                                                CatalogLoadProgress
                                                        .FILMS);
                                        catalogSectionBegin(
                                                CatalogLoadProgress
                                                        .SERIES);
                                    },
                                    () -> XtreamClient.loadCatalog(
                                            source,
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .DIRECT],
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .FILMS],
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .SERIES],
                                            () -> !loadGate.isCurrent(
                                                    generation),
                                            catalogFetchListener,
                                            catalogParallelism,
                                            catalogAttempts,
                                            (section, partial) ->
                                                    applyLoadedSection(
                                                            source,
                                                            generation,
                                                            section,
                                                            partial)));
                    // Échec d'une section (Direct compris) :
                    // repli cache/ancien conservé pour elle
                    // seule, déjà appliqué par callback.
                    newLive = r.liveComplete ? r.live : live;
                    newVod = r.vodComplete ? r.vod : vod;
                    newSeries = r.seriesComplete ? r.series : series;
                    sectionLiveComplete = r.liveComplete;
                    sectionLiveError = r.liveError;
                    sectionVodComplete = r.vodComplete;
                    sectionSeriesComplete = r.seriesComplete;
                    sectionVodError = r.vodError;
                    sectionSeriesError = r.seriesError;
                    newLiveCats = r.liveCategories.isEmpty()
                            ? liveCategories : r.liveCategories;
                    newVodCats = r.vodCategories.isEmpty()
                            ? vodCategories : r.vodCategories;
                    newSeriesCats = r.seriesCategories.isEmpty()
                            ? seriesCategories
                            : r.seriesCategories;
                    warning = r.warning == null ? "" : r.warning;
                } else if (StalkerProtocol.TYPE.equals(source.type)) {
                    if (stalkerBlockedOnPhone()) {
                        // Source MAC existante sur smartphone :
                        // aucune connexion tentée.
                        throw new SourceConnection.Failure(
                                SourceConnection.Category.INVALID,
                                PhoneLayout.STALKER_PHONE_MESSAGE,
                                -1, 0, 1);
                    }
                    // Portail MAC : handshake + profil d'abord,
                    // catalogue seulement si la MAC est activée.
                    XtreamClient.Result r =
                            SourceConnection.connectThenLoad(
                                    () -> StalkerClient.authenticate(
                                            source,
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .DIRECT],
                                            () -> !loadGate.isCurrent(
                                                    generation)),
                                    info -> {
                                        endConnectionPhase(info);
                                        catalogSectionBegin(
                                                CatalogLoadProgress
                                                        .FILMS);
                                        catalogSectionBegin(
                                                CatalogLoadProgress
                                                        .SERIES);
                                    },
                                    () -> StalkerClient.loadCatalog(
                                            source,
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .DIRECT],
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .FILMS],
                                            catalogLive[
                                                    CatalogLoadProgress
                                                            .SERIES],
                                            () -> !loadGate.isCurrent(
                                                    generation),
                                            catalogParallelism,
                                            (section, partial) ->
                                                    applyLoadedSection(
                                                            source,
                                                            generation,
                                                            section,
                                                            partial)));
                    newLive = r.liveComplete ? r.live : live;
                    newVod = r.vodComplete ? r.vod : vod;
                    newSeries = r.seriesComplete ? r.series : series;
                    sectionLiveComplete = r.liveComplete;
                    sectionLiveError = r.liveError;
                    sectionVodComplete = r.vodComplete;
                    sectionSeriesComplete = r.seriesComplete;
                    sectionVodError = r.vodError;
                    sectionSeriesError = r.seriesError;
                    newLiveCats = r.liveCategories.isEmpty()
                            ? liveCategories : r.liveCategories;
                    newVodCats = r.vodCategories.isEmpty()
                            ? vodCategories : r.vodCategories;
                    newSeriesCats = r.seriesCategories.isEmpty()
                            ? seriesCategories
                            : r.seriesCategories;
                    warning = r.warning == null ? "" : r.warning;
                } else if (source.m3uContent != null
                        && !source.m3uContent.trim().isEmpty()) {
                    // Contenu collé/fichier déjà sur l'appareil (borné à la
                    // saisie). Étape 1 : contenu présent et
                    // reconnaissable ; étape 2 : parsing plafonné.
                    String head = source.m3uContent.substring(0,
                            Math.min(512,
                                    source.m3uContent.length()));
                    if (!SourceConnection.looksLikePlaylist(head)) {
                        throw SourceConnection.invalidPlaylist(0, 1);
                    }
                    endConnectionPhase(new SourceConnection.Info(
                            "playlist locale lisible", 0));
                    catalogLive[CatalogLoadProgress.DIRECT].beginStage(
                            "lecture de la playlist locale", 0, 0);
                    M3uParser.Result r = M3uParser.parse(
                            new java.io.StringReader(source.m3uContent),
                            catalogLive[CatalogLoadProgress.DIRECT]
                                    ::setItems);
                    discoveredEpgUrl = r.epgUrl;
                    warning = splitM3u(r, source, newLive, newVod,
                            newSeries, newEpisodes);
                } else {
                    // Playlist distante : flux parsé au fil de l'eau,
                    // jamais chargé entièrement en mémoire (correctif 1.0.1).
                    // Sans identifiants : URL telle quelle. Avec :
                    // get.php complété ou en-tête Basic (SourceCredentials).
                    String fetchUrl = SourceCredentials.m3uFetchUrl(
                            source.m3uUrl, source.useCredentials,
                            source.username, source.password);
                    String fetchAuth = SourceCredentials.basicAuthHeaderFor(
                            source.m3uUrl, source.useCredentials,
                            source.username, source.password);
                    M3uParser.Result r = loadRemoteM3u(fetchUrl,
                            fetchAuth, generation,
                            catalogAttempts);
                    discoveredEpgUrl = r.epgUrl;
                    catalogLive[CatalogLoadProgress.DIRECT].beginStage(
                            "organisation du catalogue", 0, 0);
                    warning = splitM3u(r, source, newLive, newVod,
                            newSeries, newEpisodes);
                }
                List<Channel> loadedLive = newLive;
                List<Channel> loadedVod = newVod;
                List<Channel> loadedSeries = newSeries;
                Map<String, List<Channel>> loadedEpisodes = newEpisodes;
                Map<String, String> loadedLiveCats = newLiveCats;
                Map<String, String> loadedVodCats = newVodCats;
                Map<String, String> loadedSeriesCats = newSeriesCats;
                String loadWarning = warning;
                // Réponse vide d'une section ≠ catalogue vidé :
                // l'ancienne section (cache/mémoire) est
                // conservée, signalée, et le cache n'est pas
                // écrasé par du vide (1.6.27).
                boolean keptLive = CatalogRestorePolicy
                        .keepOldSection(loadedLive.size(), live.size());
                boolean keptVod = CatalogRestorePolicy
                        .keepOldSection(loadedVod.size(), vod.size());
                boolean keptSeries = CatalogRestorePolicy
                        .keepOldSection(loadedSeries.size(),
                                series.size());
                if (keptLive) {
                    loadedLive = live;
                    loadedLiveCats = liveCategories;
                }
                if (keptVod) {
                    loadedVod = vod;
                    loadedVodCats = vodCategories;
                }
                if (keptSeries) {
                    loadedSeries = series;
                    loadedSeriesCats = seriesCategories;
                    if (loadedEpisodes.isEmpty()
                            && !m3uEpisodes.isEmpty()) {
                        loadedEpisodes =
                                new HashMap<>(m3uEpisodes);
                    }
                }
                if (keptLive || keptVod || keptSeries) {
                    String keptNote = "Réponse vide du "
                            + "fournisseur pour une section : "
                            + "ancien catalogue conservé.";
                    loadWarning = loadWarning.isEmpty() ? keptNote
                            : loadWarning + " " + keptNote;
                }
                final String loadDiscoveredEpgUrl = discoveredEpgUrl;
                // Xtream et Stalker : conteneurs séries du
                // catalogue, épisodes à la demande.
                final boolean xtream = "xtream".equals(source.type)
                        || StalkerProtocol.TYPE.equals(source.type);
                final boolean liveCompleteFinal =
                        sectionLiveComplete && !keptLive;
                final String liveErrorFinal = keptLive
                        ? "Direct : réponse vide, ancien "
                                + "catalogue conservé."
                        : sectionLiveError;
                final boolean filmsComplete = sectionVodComplete
                        && !keptVod;
                final boolean seriesComplete = sectionSeriesComplete
                        && !keptSeries;
                final String filmsError = keptVod
                        ? "Films : réponse vide, ancien catalogue "
                                + "conservé."
                        : sectionVodError;
                final String seriesError = keptSeries
                        ? "Séries : réponse vide, ancien catalogue "
                                + "conservé."
                        : sectionSeriesError;
                if (!xtream) {
                    catalogLive[CatalogLoadProgress.DIRECT].beginStage(
                            "organisation du catalogue", 0, 0);
                }
                // Index favoris/récents construit hors fil principal :
                // les trois sections sont là (Xtream parallèle
                // 1.6.12, M3U/gratuite en une lecture).
                final List<Channel> applyLive = loadedLive;
                final List<Channel> applyVod = loadedVod;
                final List<Channel> applySeries = loadedSeries;
                final Map<String, List<Channel>> applyEpisodes =
                        loadedEpisodes;
                final Map<String, String> applyLiveCats =
                        loadedLiveCats;
                final Map<String, String> applyVodCats = loadedVodCats;
                final Map<String, String> applySeriesCats =
                        loadedSeriesCats;
                final String applyWarning = loadWarning;
                final Map<String, Channel> preparedIndex =
                        buildChannelIndex(applyLive, applyVod,
                                applySeries, applyEpisodes);
                runOnUiThread(() -> {
                  try {
                    if (!loadGate.isCurrent(generation)) return;
                    if (active == null || !source.id.equals(active.id)) {
                        return;
                    }
                    live = applyLive;
                    // loadedVod/loadedSeries portent déjà le repli
                    // si la section Xtream a échoué (1.6.12).
                    vod = applyVod;
                    series = applySeries;
                    m3uSeriesContainers = xtream
                            ? new ArrayList<>() : applySeries;
                    if (!xtream) {
                        m3uEpisodes.clear();
                        m3uEpisodes.putAll(applyEpisodes);
                    }
                    liveCategories = applyLiveCats;
                    vodCategories = applyVodCats;
                    seriesCategories = applySeriesCats;
                    loadedVodCategory = filmsComplete ? "" : null;
                    loadedSeriesCategory = seriesComplete ? "" : null;
                    vodCatalogComplete = filmsComplete;
                    seriesCatalogComplete = seriesComplete;
                    vodCatalogLoading = false;
                    seriesCatalogLoading = false;
                    catalogFromCache = false;
                    if (liveCompleteFinal) {
                        catalogProgress.done(
                                CatalogLoadProgress.DIRECT,
                                live.size());
                        catalogErrorDetail[
                                CatalogLoadProgress.DIRECT] = "";
                        liveSectionFailureMs = 0;
                    } else {
                        catalogProgress.error(
                                CatalogLoadProgress.DIRECT);
                        catalogErrorDetail[
                                CatalogLoadProgress.DIRECT] =
                                liveErrorFinal;
                        liveSectionFailureMs =
                                System.currentTimeMillis();
                    }
                    epg = null;
                    liveCatalogComplete = liveCompleteFinal
                            && !applyLive.isEmpty();
                    // EPG après le catalogue complet seulement :
                    // pas de concurrence avec Films/Séries/
                    // aperçu. État réinitialisé pour cette
                    // source, guide découvert mémorisé, puis
                    // finishCatalogBlocking planifie (report
                    // borné si aperçu/réseau/refroidissement).
                    resetEpgState(source.id, "catalogue-reseau");
                    epgDiscoveredUrl = loadDiscoveredEpgUrl
                            == null ? "" : loadDiscoveredEpgUrl;
                    rememberDiscoveredEpgUrl(source,
                            epgDiscoveredUrl);
                    // Écran bloquant levé seulement ici, les trois
                    // sections terminées ou en échec signalé
                    // (Xtream parallèle 1.6.12, M3U/gratuite en une
                    // lecture ; Internet Archive reste paginé).
                    if (filmsComplete) {
                        catalogProgress.done(
                                CatalogLoadProgress.FILMS, vod.size());
                        catalogErrorDetail[CatalogLoadProgress.FILMS] = "";
                    } else {
                        catalogProgress.error(CatalogLoadProgress.FILMS);
                        catalogErrorDetail[CatalogLoadProgress.FILMS] =
                                filmsError;
                    }
                    if (seriesComplete) {
                        catalogProgress.done(
                                CatalogLoadProgress.SERIES,
                                series.size());
                        catalogErrorDetail[CatalogLoadProgress.SERIES] =
                                "";
                    } else {
                        catalogProgress.error(
                                CatalogLoadProgress.SERIES);
                        catalogErrorDetail[CatalogLoadProgress.SERIES] =
                                seriesError;
                    }
                    if (!filmsComplete) {
                        vodSectionFailureMs =
                                System.currentTimeMillis();
                    } else {
                        vodSectionFailureMs = 0;
                    }
                    if (!seriesComplete) {
                        seriesSectionFailureMs =
                                System.currentTimeMillis();
                    } else {
                        seriesSectionFailureMs = 0;
                    }
                    channelByKey = preparedIndex;
                    if (source.id.equals(loadingSourceId)) {
                        loadingSourceId = null;
                    }
                    updateReplayTabVisibility();
                    genericLoading = false;
                    statusView.setText(live.size() + " chaîne(s)"
                            + (vod.isEmpty() ? ""
                                    : ", " + vod.size() + " film(s)")
                            + (series.isEmpty() ? ""
                                    : ", " + series.size()
                                            + " série(s)")
                            + (applyWarning.isEmpty() ? ""
                                    : " — " + applyWarning));
                    finishCatalogBlocking(generation);
                    maybeWriteCatalogCache(source);
                    if (!xtream) ensureCatalogLoaded();
                  } catch (Throwable e) {
                    journalStartup("application-catalogue", e);
                    if (source.id.equals(loadingSourceId)) {
                        loadingSourceId = null;
                    }
                    genericLoading = false;
                    finishCatalogBlocking(generation);
                  }
                });
            } catch (CatalogFetch.CancelledException e) {
                // Retour pendant le chargement : génération déjà
                // invalidée, rien à afficher, aucun réessai lancé.
                return;
            } catch (SourceConnection.Failure e) {
                // Étape 1 échouée : aucune requête catalogue n'a
                // été lancée, ancien catalogue conservé, message
                // distinct immédiat avec Réessayer / Mes sources.
                failConnectionPhase(e);
                runOnUiThread(() -> {
                  try {
                    if (!loadGate.isCurrent(generation)) return;
                    if (source.id.equals(loadingSourceId)) {
                        loadingSourceId = null;
                    }
                    boolean keepShown = hadCatalog || catalogFromCache
                            || !live.isEmpty() || !vod.isEmpty()
                            || !series.isEmpty();
                    catalogProgress.error(CatalogLoadProgress.DIRECT);
                    catalogProgress.error(CatalogLoadProgress.FILMS);
                    catalogProgress.error(CatalogLoadProgress.SERIES);
                    genericLoading = false;
                    statusView.setText(keepShown
                            ? "Connexion impossible — catalogue "
                                    + "local/ancien conservé."
                            : "Connexion à la source impossible.");
                    finishCatalogBlocking(generation);
                    vodSectionFailureMs =
                            System.currentTimeMillis();
                    seriesSectionFailureMs =
                            System.currentTimeMillis();
                    if (keepShown) {
                        statusView.setText("Connexion "
                                + "impossible — catalogue "
                                + "local/ancien conservé et "
                                + "utilisable.");
                        syncPhoneStatusVisibility();
                    }
                    // 1.6.30 : erreur claire + Réessayer /
                    // Utiliser le cache / Mes sources, même
                    // avec cache (avant : statut seul, puis
                    // réessai automatique en boucle possible).
                    showConnectionFailureDialog(e, keepShown,
                            this::loadActiveSourceExplicit);
                  } catch (Throwable uiError) {
                    journalStartup("echec-connexion-ui", uiError);
                    loadingSourceId = null;
                    finishCatalogBlocking(generation);
                  }
                });
            } catch (OutOfMemoryError e) {
                journalStartup("chargement-memoire", e);
                runOnUiThread(() -> {
                  try {
                    if (!loadGate.isCurrent(generation)) return;
                    if (source.id.equals(loadingSourceId)) {
                        loadingSourceId = null;
                    }
                    // Filet de sécurité : une source démesurée ne doit
                    // plus fermer l'app (crash 1.0.0), message clair.
                    // Un catalogue de repli complet reste utilisable.
                    catalogProgress.error(CatalogLoadProgress.DIRECT);
                    catalogProgress.error(CatalogLoadProgress.FILMS);
                    catalogProgress.error(CatalogLoadProgress.SERIES);
                    genericLoading = false;
                    finishCatalogBlocking(generation);
                    showErrorDialog("Source trop volumineuse",
                            "Cette source est trop volumineuse pour la mémoire "
                                    + "de l'appareil. Essaie une playlist plus "
                                    + "légère ou désactive le guide des "
                                    + "programmes (EPG) de cette source.");
                  } catch (Throwable uiError) {
                    journalStartup("echec-memoire-ui", uiError);
                    loadingSourceId = null;
                    finishCatalogBlocking(generation);
                  }
                });
            } catch (Throwable e) {
                // Exception ou Error (mémoire, liaison, pile) :
                // message clair, jamais de fermeture à la connexion.
                journalStartup("chargement-source", e);
                runOnUiThread(() -> {
                  try {
                    if (!loadGate.isCurrent(generation)) return;
                    if (source.id.equals(loadingSourceId)) {
                        loadingSourceId = null;
                    }
                    boolean keepShown = hadCatalog || catalogFromCache
                            || !live.isEmpty() || !vod.isEmpty()
                            || !series.isEmpty();
                    catalogProgress.error(CatalogLoadProgress.DIRECT);
                    catalogProgress.error(CatalogLoadProgress.FILMS);
                    catalogProgress.error(CatalogLoadProgress.SERIES);
                    genericLoading = false;
                    statusView.setText(keepShown
                            ? "Actualisation impossible — catalogue "
                                    + "local/ancien conservé."
                            : "");
                    finishCatalogBlocking(generation);
                    vodSectionFailureMs =
                            System.currentTimeMillis();
                    seriesSectionFailureMs =
                            System.currentTimeMillis();
                    showLoadFailureDialog(
                            "Impossible de charger la source",
                            (e instanceof Exception
                                    ? friendlyError((Exception) e)
                                    : "Erreur interne pendant le "
                                            + "chargement.")
                                    + (keepShown
                                            ? "\nLe catalogue "
                                                    + "local/ancien "
                                                    + "est conservé "
                                                    + "et utilisable."
                                            : ""),
                            keepShown, this::loadActiveSourceExplicit);
                  } catch (Throwable uiError) {
                    journalStartup("echec-chargement-ui", uiError);
                    loadingSourceId = null;
                    finishCatalogBlocking(generation);
                  }
                });
            }
          } finally {
            // Fin comptabilisée par startLoadThread (1.6.35).
          }
        });
        if (!started) {
            loadingSourceId = null;
            connectionPhase = false;
            cacheReadPhase = false;
            hideBlockingOverlay();
            showLoadFailureDialog("Chargement impossible",
                    "Le fil de chargement n'a pas pu démarrer. "
                            + "Réessaie ou utilise la connexion "
                            + "directe (secours).",
                    hadCatalog, this::loadActiveSourceExplicit);
        }
    }


    /**
     * Playlist M3U distante en séquence stricte, en un seul
     * téléchargement : étape 1 = ouverture (en-têtes HTTP) +
     * premiers octets reconnaissables, étape 2 = parsing du
     * <b>même flux</b> (les octets de contrôle sont réinjectés).
     * Pas de HEAD (souvent refusé/mensonger) ni de second
     * téléchargement du gros fichier. Échec avant connexion
     * vérifiée = {@link SourceConnection.Failure} distincte ;
     * échec pendant le parsing = échec catalogue classique.
     * Réessais bornés (1.6.9) : chaque nouvel essai repasse
     * visiblement par l'étape 1.
     */
    private M3uParser.Result loadRemoteM3u(String fetchUrl,
                                           String fetchAuth,
                                           int generation,
                                           int maxAttempts)
            throws Exception {
        boolean[] connected = {false};
        long started = System.currentTimeMillis();
        try {
            return CatalogFetch.withRetry("Direct",
                    "réception de la playlist",
                    Math.max(1, maxAttempts),
                    catalogLive[CatalogLoadProgress.DIRECT],
                    () -> !loadGate.isCurrent(generation),
                    catalogFetchListener, (attempt, max) -> {
                        CatalogFetch.LiveProgress live = catalogLive[
                                CatalogLoadProgress.DIRECT];
                        connected[0] = false;
                        // 1.6.32 : un réessai catalogue ne
                        // réarme pas le compte à rebours
                        // connexion (boucle perçue) ; seul le
                        // premier essai est l'étape connexion.
                        live.beginStage("connexion à la source",
                                attempt, max);
                        try (Net.Response response = Net.open(
                                fetchUrl, fetchAuth,
                                CatalogFetch.CONNECT_TIMEOUT_MS,
                                CatalogFetch.READ_TIMEOUT_MS)) {
                            live.attachStream(response.contentLength,
                                    response::bytesRead);
                            java.io.PushbackInputStream peek =
                                    new java.io.PushbackInputStream(
                                            response.stream, 512);
                            byte[] head = new byte[512];
                            int read = 0;
                            while (read < head.length) {
                                int n = peek.read(head, read,
                                        head.length - read);
                                if (n < 0) break;
                                read += n;
                                if (SourceConnection
                                        .looksLikePlaylist(head,
                                                read)) {
                                    break;
                                }
                            }
                            if (!SourceConnection.looksLikePlaylist(
                                    head, read)) {
                                throw SourceConnection
                                        .invalidPlaylist(
                                                System
                                                        .currentTimeMillis()
                                                        - started,
                                                attempt);
                            }
                            if (read > 0) peek.unread(head, 0, read);
                            connected[0] = true;
                            endConnectionPhase(
                                    new SourceConnection.Info(
                                            "playlist accessible",
                                            0));
                            live.beginStage(
                                    "réception de la playlist",
                                    attempt, max);
                            live.attachStream(response.contentLength,
                                    response::bytesRead);
                            return M3uParser.parse(
                                    Net.bounded(
                                            CatalogFetch
                                                    .deadlineStream(
                                                            peek,
                                                            System
                                                                    .currentTimeMillis()
                                                                    + CatalogFetch.DEADLINE_LARGE_MS),
                                            512L * 1024 * 1024),
                                    live::setItems);
                        }
                    });
        } catch (CatalogFetch.CancelledException
                | SourceConnection.Failure e) {
            throw e;
        } catch (CatalogFetch.FailureException e) {
            if (!connected[0]) {
                throw SourceConnection.fromThrowable(
                        "la playlist M3U",
                        e.getCause() == null ? e : e.getCause(),
                        System.currentTimeMillis() - started,
                        e.attempts);
            }
            throw e;
        }
    }

    /**
     * Répartit une playlist M3U parsée en direct / films / séries.
     * Les épisodes de série sont regroupés par série (1.6.0,
     * SeriesGrouping) ; sans motif reconnaissable, chaque épisode
     * reste une entrée propre, sans rien inventer.
     */
    private String splitM3u(M3uParser.Result r, Source source,
                            List<Channel> outLive, List<Channel> outVod,
                            List<Channel> outSeries,
                            Map<String, List<Channel>> outEpisodes) {
        List<Channel> seriesEpisodes = new ArrayList<>();
        for (Channel c : r.channels) {
            c.sourceId = source.id;
            if (c.series) {
                seriesEpisodes.add(c);
            } else if (c.vod) {
                outVod.add(c);
            } else {
                outLive.add(c);
            }
        }
        // Regroupement par série (1.6.0) : titre normalisé, marqueurs
        // S01E02 / 1x02 / Episode 5 / Ep. 5, préfixes répétés ;
        // épisode sans série identifiable = entrée propre, jamais
        // regroupé en vrac sous son groupe d'origine.
        for (SeriesGrouping.Group group
                : SeriesGrouping.group(seriesEpisodes, false)) {
            outSeries.add(group.container);
            outEpisodes.put(group.container.key(), group.episodes);
        }
        return r.truncated
                ? "Playlist très volumineuse : seules les "
                        + M3uParser.MAX_CHANNELS
                        + " premières entrées sont chargées."
                : "";
    }

    /** Index clé -> chaîne pour favoris/récents en O(1).
     *  Construisible hors fil principal (gros catalogues).
     *  Mémoire bornée (1.6.34) : capacité au plus juste
     *  (avant : double du nombre d'entrées) et aucun index
     *  de recherche pré-construit pour tout le catalogue —
     *  il se construit paresseusement à la première
     *  recherche/tri, entrée par entrée. */
    private static Map<String, Channel> buildChannelIndex(
            List<Channel> liveList, List<Channel> vodList,
            List<Channel> seriesList,
            Map<String, List<Channel>> episodes) {
        int episodeCount = 0;
        for (List<Channel> list : episodes.values()) {
            if (list != null) episodeCount += list.size();
        }
        int total = liveList.size() + vodList.size()
                + seriesList.size() + episodeCount;
        Map<String, Channel> index = new HashMap<>(
                Math.max(16, total * 4 / 3 + 16));
        for (Channel c : liveList) {
            index.putIfAbsent(c.key(), c);
        }
        for (Channel c : vodList) {
            index.putIfAbsent(c.key(), c);
        }
        for (Channel c : seriesList) {
            index.putIfAbsent(c.key(), c);
        }
        for (List<Channel> list : episodes.values()) {
            if (list == null) continue;
            for (Channel c : list) {
                index.putIfAbsent(c.key(), c);
            }
        }
        return index;
    }

    private void rebuildChannelIndex() {
        channelByKey = buildChannelIndex(live, vod, series,
                m3uEpisodes);
    }

    /** Onglet Replay visible seulement si la source le propose réellement. */
    private void updateReplayTabVisibility() {
        boolean any = false;
        for (Channel c : live) {
            if (c.hasReplay()) { any = true; break; }
        }
        replayAvailable = any;
        if (replayTabButton != null) {
            replayTabButton.setVisibility(any ? View.VISIBLE : View.GONE);
        }
        if (!any && "replay".equals(tab)) tab = "direct";
        updateBottomNavStyles();
    }

    private String categoryIdFor(Map<String, String> cats, String categoryName) {
        if (categoryName == null || categoryName.isEmpty()) return "";
        for (Map.Entry<String, String> e : cats.entrySet()) {
            if (categoryName.equals(e.getValue())) return e.getKey();
        }
        return "";
    }

    /**
     * Catalogue films complet (borné, lu en flux), chargé une fois à la
     * demande puis gardé en cache mémoire : tri, filtre année et
     * recherche portent ainsi sur tout le catalogue, pas seulement sur
     * une catégorie. Les catégories filtrent ensuite localement.
     */
    private void maybeLoadVod(String categoryId) {
        maybeLoadVod(categoryId, false, -1, null);
    }

    /**
     * background=true : section du chargement initial, écran déjà
     * bloquant (generation du chargement). background=false :
     * réessai à l'ouverture de l'onglet après un échec — écran
     * bloquant aussi, Retour revient au catalogue utilisable.
     * Aucun rendu de liste ni aperçu avant la fin.
     */
    private void maybeLoadVod(String categoryId, boolean background,
                              int generation, Runnable onDone) {
        if (active == null || !"xtream".equals(active.type)) {
            if (onDone != null) onDone.run();
            return;
        }
        if ((vodCatalogComplete && !forceSectionRefresh)
                || vodCatalogLoading) {
            if (onDone != null) onDone.run();
            return;
        }
        if (!background && (loadGate.isBlocking()
                || loadGate.isBackground())) return;
        final Source source = active;
        final int gen = background ? generation
                : loadGate.begin(true);
        if (!background) {
            stopPreview();
            renderBlockingOverlay("");
        }
        vodCatalogLoading = true;
        if (!background) {
            catalogProgress.restartOverall();
            armLoadWatchdog(gen, LoadWatchdog.SECTION_MS,
                    () -> maybeLoadVod(categoryId));
        }
        catalogSectionBegin(CatalogLoadProgress.FILMS);
        setLoading(true, "Chargement Films…");
        if (GLOBAL_LOAD.isBusy()) {
            abandonCurrentLoad("reprise-forcee");
        }
        final LoadCoordinator.Handle loadHandle =
                GLOBAL_LOAD.tryAcquire("films",
                        System.currentTimeMillis(), this);
        if (loadHandle == null) {
            vodCatalogLoading = false;
            return;
        }
        currentLoadHandle = loadHandle;
        networkLoadsInFlight.incrementAndGet();
        startLoadThread(loadHandle, "donbonbon-films", () -> {
          try {
            if (!background && !authenticateBeforeCatalog(source,
                    gen, () -> maybeLoadVod(categoryId))) {
                return;
            }
            try {
                List<Channel> films = XtreamClient.loadVod(
                        source, vodCategories, "",
                        catalogLive[CatalogLoadProgress.FILMS],
                        () -> !loadGate.isCurrent(gen),
                        catalogFetchListener);
                runOnUiThread(() -> {
                    if (!loadGate.isCurrent(gen)) return;
                    vodCatalogLoading = false;
                    vodSectionFailureMs = 0;
                    if (active != null && source.id.equals(active.id)) {
                        vod = films;
                        loadedVodCategory = "";
                        vodCatalogComplete = true;
                        catalogProgress.done(
                                CatalogLoadProgress.FILMS, films.size());
                        catalogErrorDetail[CatalogLoadProgress.FILMS] = "";
                        if (background) {
                            renderBlockingOverlay("");
                            renderLoadProgress();
                        } else {
                            rebuildChannelIndex();
                            genericLoading = false;
                            statusView.setText(films.size()
                                    + " film(s) dans le catalogue");
                            finishCatalogBlocking(gen);
                            maybeWriteCatalogCacheSection(source,
                                    CatalogCacheCodec
                                            .SECTION_FILMS);
                        }
                    }
                    if (onDone != null) onDone.run();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (!loadGate.isCurrent(gen)) return;
                    vodCatalogLoading = false;
                    vodSectionFailureMs =
                            System.currentTimeMillis();
                    catalogProgress.error(CatalogLoadProgress.FILMS);
                    if (background) {
                        // Échec terminal de la section : le
                        // chargement initial continue (Séries),
                        // puis débloque avec l'échec signalé.
                        renderBlockingOverlay("");
                        renderLoadProgress();
                        if (onDone != null) onDone.run();
                        return;
                    }
                    genericLoading = false;
                    statusView.setText("");
                    finishCatalogBlocking(gen);
                    showErrorDialog("Films non chargés",
                            catalogErrorText(e,
                                    "Le fournisseur n'a pas renvoyé le "
                                            + "catalogue films complet "
                                            + "(ou il est trop "
                                            + "volumineux).")
                                    + " Le direct reste utilisable ; "
                                    + "réessaie avec Actualiser ou "
                                    + "Connexion directe (secours) "
                                    + "dans Mes sources.");
                    if (onDone != null) onDone.run();
                });
            }
          } finally {
            // Fin comptabilisée par startLoadThread (1.6.35).
          }
        });
    }

    /**
     * Étape 1 avant un catalogue Films/Séries relancé depuis un
     * onglet (hors préchargement initial, déjà authentifié dans
     * la même séquence) : connexion revérifiée, catalogue
     * seulement si elle réussit. Rend false si échec/annulation
     * (dialogue déjà affiché, ancien catalogue conservé).
     */
    private boolean authenticateBeforeCatalog(Source source, int gen,
                                              Runnable retry) {
        beginConnectionPhase("xtream");
        try {
            SourceConnection.Info info = XtreamClient.authenticate(
                    source,
                    catalogLive[CatalogLoadProgress.DIRECT],
                    () -> !loadGate.isCurrent(gen),
                    catalogFetchListener);
            endConnectionPhase(info);
            return true;
        } catch (CatalogFetch.CancelledException e) {
            connectionPhase = false;
            return false;
        } catch (SourceConnection.Failure e) {
            failConnectionPhase(e);
            vodSectionFailureMs = System.currentTimeMillis();
            seriesSectionFailureMs = System.currentTimeMillis();
            runOnUiThread(() -> {
                if (!loadGate.isCurrent(gen)) return;
                vodCatalogLoading = false;
                seriesCatalogLoading = false;
                genericLoading = false;
                finishCatalogBlocking(gen);
                showConnectionFailureDialog(e, true, retry);
            });
            return false;
        } catch (Throwable e) {
            journalStartup("reconnexion-section", e);
            connectionPhase = false;
            runOnUiThread(() -> {
                try {
                    if (!loadGate.isCurrent(gen)) return;
                    vodCatalogLoading = false;
                    seriesCatalogLoading = false;
                    genericLoading = false;
                    finishCatalogBlocking(gen);
                } catch (Throwable ignored) {}
            });
            return false;
        }
    }

    /** Catalogue séries complet borné, même principe que les films. */
    private void maybeLoadSeries(String categoryId) {
        maybeLoadSeries(categoryId, false, -1, null);
    }

    /** Même contrat bloquant que maybeLoadVod. */
    private void maybeLoadSeries(String categoryId, boolean background,
                                 int generation, Runnable onDone) {
        if (active == null || !"xtream".equals(active.type)) {
            if (onDone != null) onDone.run();
            return;
        }
        if ((seriesCatalogComplete && !forceSectionRefresh)
                || seriesCatalogLoading) {
            if (onDone != null) onDone.run();
            return;
        }
        if (!background && (loadGate.isBlocking()
                || loadGate.isBackground())) return;
        final Source source = active;
        final int gen = background ? generation
                : loadGate.begin(true);
        if (!background) {
            stopPreview();
            renderBlockingOverlay("");
        }
        seriesCatalogLoading = true;
        if (!background) {
            catalogProgress.restartOverall();
            armLoadWatchdog(gen, LoadWatchdog.SECTION_MS,
                    () -> maybeLoadSeries(categoryId));
        }
        catalogSectionBegin(CatalogLoadProgress.SERIES);
        setLoading(true, "Chargement Séries…");
        if (GLOBAL_LOAD.isBusy()) {
            abandonCurrentLoad("reprise-forcee");
        }
        final LoadCoordinator.Handle loadHandle =
                GLOBAL_LOAD.tryAcquire("series",
                        System.currentTimeMillis(), this);
        if (loadHandle == null) {
            seriesCatalogLoading = false;
            return;
        }
        currentLoadHandle = loadHandle;
        networkLoadsInFlight.incrementAndGet();
        startLoadThread(loadHandle, "donbonbon-series", () -> {
          try {
            if (!background && !authenticateBeforeCatalog(source,
                    gen, () -> maybeLoadSeries(categoryId))) {
                return;
            }
            try {
                List<Channel> loaded = XtreamClient.loadSeries(
                        source, seriesCategories, "",
                        catalogLive[CatalogLoadProgress.SERIES],
                        () -> !loadGate.isCurrent(gen),
                        catalogFetchListener);
                runOnUiThread(() -> {
                    if (!loadGate.isCurrent(gen)) return;
                    seriesCatalogLoading = false;
                    seriesSectionFailureMs = 0;
                    if (active != null && source.id.equals(active.id)) {
                        series = loaded;
                        loadedSeriesCategory = "";
                        seriesCatalogComplete = true;
                        catalogProgress.done(
                                CatalogLoadProgress.SERIES, loaded.size());
                        catalogErrorDetail[CatalogLoadProgress.SERIES] = "";
                        if (background) {
                            renderBlockingOverlay("");
                            renderLoadProgress();
                        } else {
                            rebuildChannelIndex();
                            genericLoading = false;
                            statusView.setText(loaded.size()
                                    + " série(s) dans le catalogue");
                            finishCatalogBlocking(gen);
                            maybeWriteCatalogCacheSection(source,
                                    CatalogCacheCodec
                                            .SECTION_SERIES);
                            maybeWriteCatalogCacheSection(source,
                                    CatalogCacheCodec
                                            .SECTION_EPISODES);
                        }
                    }
                    if (onDone != null) onDone.run();
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (!loadGate.isCurrent(gen)) return;
                    seriesCatalogLoading = false;
                    seriesSectionFailureMs =
                            System.currentTimeMillis();
                    catalogProgress.error(CatalogLoadProgress.SERIES);
                    if (background) {
                        renderBlockingOverlay("");
                        if (onDone != null) onDone.run();
                        return;
                    }
                    genericLoading = false;
                    statusView.setText("");
                    finishCatalogBlocking(gen);
                    showErrorDialog("Séries non chargées",
                            catalogErrorText(e,
                                    "Le fournisseur n'a pas renvoyé le "
                                            + "catalogue séries complet "
                                            + "(ou il est trop "
                                            + "volumineux).")
                                    + " Le direct reste utilisable ; "
                                    + "réessaie avec Actualiser ou "
                                    + "Connexion directe (secours) "
                                    + "dans Mes sources.");
                    if (onDone != null) onDone.run();
                });
            }
          } finally {
            // Fin comptabilisée par startLoadThread (1.6.35).
          }
        });
    }

    /**
     * Fichiers jouables d'un item Internet Archive (épisodes d'une
     * série classique ou parties d'un film), résolus via les
     * métadonnées publiques archive.org, puis mis en cache mémoire.
     * Réponse bornée ; échec = message français, jamais fatal.
     */
    private void loadArchiveFiles(Channel container,
                                  java.util.function.Consumer<List<Channel>> onOk) {
        loadArchiveFiles(container, onOk, null);
    }

    private void loadArchiveFiles(Channel container,
                                  java.util.function.Consumer<List<Channel>> onOk,
                                  Runnable onError) {
        List<Channel> cached = iaFilesCache.get(container.archiveId);
        if (cached != null) {
            onOk.accept(cached);
            return;
        }
        final Source source = active;
        final int generation = iaGeneration;
        setLoading(true, "Ouverture " + InternetArchive.LABEL + "…");
        executeIo(() -> {
            try {
                String json = Net.getText(
                        InternetArchive.metadataUrl(container.archiveId),
                        16_000_000, CatalogFetch.CONNECT_TIMEOUT_MS,
                        30_000, null);
                List<Channel> files =
                        InternetArchive.playableFiles(json, container);
                runOnUiThread(() -> {
                    setLoading(false, "");
                    if (active == null || source == null
                            || !source.id.equals(active.id)
                            || generation != iaGeneration) return;
                    iaFilesCache.put(container.archiveId, files);
                    for (Channel f : files) {
                        channelByKey.put(f.key(), f);
                    }
                    onOk.accept(files);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    setLoading(false, "");
                    if (onError != null) {
                        onError.run();
                        return;
                    }
                    showErrorDialog("Internet Archive indisponible",
                            "Impossible de charger « " + container.name
                                    + " » depuis Internet Archive pour "
                                    + "le moment. Réessaie plus tard ; "
                                    + "le reste de la source gratuite "
                                    + "reste utilisable.");
                });
            }
        });
    }

    /** Film Internet Archive : meilleur fichier, ou choix des parties. */
    private void playArchiveFilm(Channel film) {
        Toast.makeText(this, "Ouverture de " + film.name + "…",
                Toast.LENGTH_SHORT).show();
        loadArchiveFiles(film, files -> {
            if (files.isEmpty()) {
                showErrorDialog("Aucun fichier jouable",
                        "« " + film.name + " » n'a pas de fichier vidéo "
                                + "jouable sur Internet Archive. Essaie "
                                + "un autre film du catalogue.");
                return;
            }
            if (files.size() > 1) {
                // Film en plusieurs parties : même écran que les
                // épisodes, zapping limité aux parties.
                showEpisodePicker(film, files);
                return;
            }
            Channel playable = files.get(0);
            long offer = resumeOfferPosition(playable);
            if (offer > 0) {
                showResumeChoiceDialog(film.name,
                        ResumeChoice.filmResumeLabel(offer),
                        ResumeChoice.filmBeginningLabel(),
                        () -> launchArchiveFilm(playable),
                        () -> {
                            store.clearProgress(playable);
                            launchArchiveFilm(playable);
                        });
                return;
            }
            launchArchiveFilm(playable);
        });
    }

    private void launchArchiveFilm(Channel playable) {
        PlaylistHolder.parentChannel = null;
        PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(
                java.util.Collections.singletonList(playable));
        PlaylistHolder.index = 0;
        store.addRecent(playable);
        cancelCatalogLoadForPlayback();
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    /**
     * Série Internet Archive regroupée : les items « pack » (sans
     * marqueur d'épisode, pouvant contenir plusieurs fichiers) sont
     * résolus paresseusement à l'ouverture, bornés à 5 items, puis
     * fusionnés avec les épisodes déjà connus. Les autres épisodes
     * restent des placeholders résolus au clic : aucune rafale de
     * requêtes métadonnées dans la liste.
     */
    private void openGroupedArchiveSeries(
            Channel container, List<Channel> episodes,
            java.util.function.Consumer<List<Channel>> onEpisodes) {
        List<Channel> packs = new ArrayList<>();
        for (Channel ep : episodes) if (ep.archivePack) packs.add(ep);
        if (packs.isEmpty()) {
            onEpisodes.accept(episodes);
            return;
        }
        Toast.makeText(this, "Ouverture de " + container.name + "…",
                Toast.LENGTH_SHORT).show();
        resolveArchivePacks(container, new ArrayList<>(episodes),
                packs.subList(0, Math.min(5, packs.size())), 0,
                onEpisodes);
    }

    private void resolveArchivePacks(
            Channel container, List<Channel> episodes,
            List<Channel> packs, int index,
            java.util.function.Consumer<List<Channel>> onEpisodes) {
        if (index >= packs.size()) {
            // Compteurs à jour après expansion des packs.
            container.groupedEpisodeCount = episodes.size();
            Set<Integer> seasons = new HashSet<>();
            for (Channel ep : episodes) {
                int season = SeriesSeasons.seasonOf(ep);
                if (season >= 0) seasons.add(season);
            }
            container.groupedSeasonCount = seasons.size();
            m3uEpisodes.put(container.key(), episodes);
            rebuildChannelIndex();
            onEpisodes.accept(episodes);
            return;
        }
        Channel pack = packs.get(index);
        loadArchiveFiles(pack, files -> {
            if (!files.isEmpty()) {
                episodes.remove(pack);
                Set<String> present = new HashSet<>();
                for (Channel ep : episodes) {
                    present.add(ep.archiveId + "|" + ep.streamId
                            + "|" + ep.url);
                }
                for (Channel file : files) {
                    String identity = file.archiveId + "|" + file.streamId
                            + "|" + file.url;
                    if (present.add(identity)) episodes.add(file);
                }
            }
            resolveArchivePacks(container, episodes, packs,
                    index + 1, onEpisodes);
        }, () -> resolveArchivePacks(container, episodes, packs,
                index + 1, onEpisodes));
    }

    /** Choix de lecture du dialogue série commencée. */
    private enum SeriesResumeAction {
        /** Reprendre l'épisode en cours à mm:ss. */
        RESUME,
        /** Reprendre l'épisode en cours depuis son début. */
        RESTART_EPISODE,
        /** Depuis le début de la série (S1E1). */
        RESTART_SERIES
    }

    // ------------------- Fiche film/série + acteurs (1.6.24)

    /** Cache fiches par source/id, mémoire seule, borné :
     *  aucun ralentissement du catalogue, aucune écriture. */
    private final Map<String, TitleInfo> titleInfoCache =
            new java.util.LinkedHashMap<String, TitleInfo>(
                    64, 0.75f, true) {
                protected boolean removeEldestEntry(
                        Map.Entry<String, TitleInfo> eldest) {
                    return size() > 200;
                }
            };

    private String titleInfoKey(Channel channel) {
        return titleInfoKey(channel, activeSourceId());
    }

    private String titleInfoKey(Channel channel, String sourceId) {
        String id = Library.isSeriesContainer(channel)
                && !channel.seriesId.isEmpty()
                ? "series:" + channel.seriesId
                : !channel.streamId.isEmpty()
                        ? "vod:" + channel.streamId
                        : channel.key();
        return sourceId + "|" + id;
    }

    private TitleInfo cachedTitleInfo(Channel channel) {
        return titleInfoCache.get(titleInfoKey(channel));
    }

    /** Infos effectives : catalogue + fiche fournisseur en
     *  cache (la fiche complète les champs vides). */
    private TitleInfo effectiveTitleInfo(Channel channel) {
        TitleInfo info = TitleInfo.fromChannel(channel);
        TitleInfo fetched = cachedTitleInfo(channel);
        if (fetched != null) mergeTitleInfo(info, fetched);
        return info;
    }

    private void mergeTitleInfo(TitleInfo into, TitleInfo from) {
        if (!from.cast.isEmpty()) {
            into.cast.clear();
            into.cast.addAll(from.cast);
        }
        if (!from.director.isEmpty()) into.director = from.director;
        if (!from.plot.isEmpty()) into.plot = from.plot;
        if (!from.genre.isEmpty()) into.genre = from.genre;
        if (!from.country.isEmpty()) into.country = from.country;
        if (!from.releaseDate.isEmpty()) {
            into.releaseDate = from.releaseDate;
        }
        if (from.rating >= 0) into.rating = from.rating;
        if (from.durationSeconds > 0) {
            into.durationSeconds = from.durationSeconds;
        }
    }

    private boolean canFetchTitleInfo(Channel channel) {
        return active != null && "xtream".equals(active.type)
                && ((Library.isSeriesContainer(channel)
                        && !channel.seriesId.isEmpty())
                        || (channel.vod
                                && !channel.streamId.isEmpty()));
    }

    private Button ficheButton(String label, boolean primary,
                               List<Button> focusables,
                               ScrollView scroll,
                               Runnable action) {
        Button b = makeButton(label);
        b.setId(View.generateViewId());
        b.setTextSize(16);
        b.setMinHeight(dp(52));
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setContentDescription(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        b.setLayoutParams(lp);
        installTopBarFocus(b, () -> styleTopBarButton(b, primary));
        b.setOnFocusChangeListener((v, hasFocus) -> {
            styleTopBarButton(b, primary);
            // 1.6.26 : amener le bouton focalisé dans la zone
            // visible (offset réel dans le ScrollView, pas
            // getTop() relatif au parent direct, qui empêchait
            // d'atteindre acteurs/infos sous un long résumé).
            if (hasFocus && scroll != null) {
                scrollFicheIntoView(scroll, b);
            }
        });
        styleTopBarButton(b, primary);
        b.setOnClickListener(v -> action.run());
        focusables.add(b);
        return b;
    }

    /** Bouton de la barre d'actions FIXE en bas de fiche
     *  (1.6.26) : Lire/Saisons/Favori/Fermer toujours visibles,
     *  quel que soit le défilement du résumé/des acteurs. */
    private Button ficheBarButton(String label, boolean primary,
                                  List<Button> barButtons,
                                  Runnable action) {
        Button b = makeButton(label);
        b.setId(View.generateViewId());
        android.content.res.Configuration ficheCfg =
                getResources().getConfiguration();
        b.setTextSize(MobileLayoutPolicy.ficheBarTextSp(
                ficheCfg.screenWidthDp, ficheCfg.fontScale));
        b.setMinHeight(dp(56));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(4), dp(8), dp(4), dp(8));
        b.setMaxLines(2);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setContentDescription(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        installTopBarFocus(b, () -> styleTopBarButton(b, primary));
        b.setOnFocusChangeListener((v, hasFocus) ->
                styleTopBarButton(b, primary));
        styleTopBarButton(b, primary);
        b.setOnClickListener(v -> action.run());
        barButtons.add(b);
        return b;
    }

    /** Fait défiler la fiche pour rendre {@code view} entièrement
     *  visible ; ne bouge pas si elle l'est déjà. */
    private void scrollFicheIntoView(ScrollView scroll, View view) {
        view.post(() -> {
            if (scroll.getHeight() <= 0) return;
            int top = 0;
            View cur = view;
            while (cur != null && cur != scroll) {
                top += cur.getTop();
                android.view.ViewParent parent = cur.getParent();
                cur = parent instanceof View ? (View) parent : null;
            }
            int bottom = top + view.getHeight();
            int visibleTop = scroll.getScrollY();
            int visibleBottom = visibleTop + scroll.getHeight();
            if (top >= visibleTop + dp(4)
                    && bottom <= visibleBottom - dp(4)) return;
            int target = top < visibleTop
                    ? top - dp(12)
                    : bottom - scroll.getHeight() + dp(12);
            View child = scroll.getChildCount() > 0
                    ? scroll.getChildAt(0) : null;
            int max = child == null ? 0 : Math.max(0,
                    child.getHeight() - scroll.getHeight());
            scroll.smoothScrollTo(0,
                    Math.max(0, Math.min(max, target)));
        });
    }

    /** Indicateur de défilement de la fiche (1.6.26) : toujours
     *  dire s'il reste du contenu dessous/dessus. */
    private void updateFicheScrollHint(ScrollView scroll,
                                       TextView hint) {
        scroll.post(() -> {
            boolean below = scroll.canScrollVertically(1);
            boolean above = scroll.canScrollVertically(-1);
            if (below) {
                hint.setText("▼ Faire défiler : résumé, acteurs"
                        + " et infos (flèche bas / toucher / molette)");
                hint.setVisibility(View.VISIBLE);
            } else if (above) {
                hint.setText("▲ Haut de la fiche : flèche haut");
                hint.setVisibility(View.VISIBLE);
            } else {
                hint.setVisibility(View.GONE);
            }
        });
    }

    /** Navigation D-pad fiche (1.6.26) : barre fixe gauche/droite,
     *  bas -> premier élément défilant (résumé/acteur) ou la zone
     *  défilante elle-même ; chaîne haut/bas dans la zone
     *  défilante, haut du premier -> barre fixe. Bornée. */
    private void wireFicheFocus(List<Button> barButtons,
                                List<Button> scrollButtons,
                                ScrollView scroll) {
        for (int i = 0; i < barButtons.size(); i++) {
            Button b = barButtons.get(i);
            b.setNextFocusLeftId(barButtons.get(
                    Math.max(0, i - 1)).getId());
            b.setNextFocusRightId(barButtons.get(Math.min(
                    barButtons.size() - 1, i + 1)).getId());
            b.setNextFocusUpId(b.getId());
            b.setNextFocusDownId(!scrollButtons.isEmpty()
                    ? scrollButtons.get(0).getId()
                    : scroll.getId());
        }
        for (int i = 0; i < scrollButtons.size(); i++) {
            Button b = scrollButtons.get(i);
            b.setNextFocusUpId(i > 0
                    ? scrollButtons.get(i - 1).getId()
                    : barButtons.isEmpty() ? b.getId()
                            : barButtons.get(0).getId());
            b.setNextFocusDownId(scrollButtons.get(Math.min(
                    scrollButtons.size() - 1, i + 1)).getId());
            b.setNextFocusLeftId(b.getId());
            b.setNextFocusRightId(b.getId());
        }
    }

    /**
     * Fiche film/série au clic (1.6.24, défilement 1.6.26) :
     * affiche, métadonnées, résumé replié/dépliable,
     * réalisateur et acteurs cliquables (-> films ET séries du
     * catalogue avec cette personne), lecture/reprise,
     * saisons/épisodes (série), favori.
     * 1.6.26 : zone centrale défilante bornée (D-pad, tactile,
     * molette) avec indicateur, barre d'actions fixe en bas
     * (Lire/Saisons/Favori/Fermer toujours accessibles), focus
     * acteurs atteint en descendant, retour restaure le focus.
     * Infos Xtream chargées en arrière-plan à l'ouverture
     * seulement (get_vod_info/get_series_info), en cache par
     * source/id ; M3U : infos présentes seulement. Acteurs
     * absents = « indisponibles », jamais inventés.
     */
    private void showTitleDetail(Channel channel) {
        if (!checkParental(channel,
                () -> showTitleDetail(channel))) return;
        if (channel == null || loadGate.isBlocking()) return;
        captureCatalogPosition();
        stopPreview();
        boolean seriesItem = Library.isSeriesContainer(channel);
        View previousFocus = getCurrentFocus();
        boolean[] openedAction = {false};

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(this);
        scroll.setId(View.generateViewId());
        // Focalisable seulement comme repli D-pad quand aucun
        // bouton défilant n'existe (voir wireFicheFocus) ;
        // le focus initial reste sur Lire/Saisons.
        scroll.setFocusable(true);
        scroll.setFocusableInTouchMode(true);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setScrollBarSize(dp(6));
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(18));
        scroll.addView(box);
        root.addView(scroll);

        TextView hint = makeLabel("", 13, ACCENT);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12), dp(6), dp(12), dp(6));
        hint.setTypeface(FONT_MEDIUM);
        hint.setBackground(panelBackground(
                PANEL_HI, PANEL, GOLD_LINE, 1, 999));
        root.addView(hint);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) ->
                updateFicheScrollHint(scroll, hint));

        LinearLayout actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setBackground(panelBackground(
                PANEL_HI, 0xFF0E0A06, GOLD_LINE, 1, 18));
        actionBar.setElevation(dp(6));
        actionBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        root.addView(actionBar);

        // En-tête : affiche + métadonnées seulement. Le résumé
        // est dessous, pleine largeur, replié si long : il ne
        // repousse plus actions/acteurs hors d'atteinte.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        ImageView poster = new ImageView(this);
        int posterW = isPhoneLayout() ? 104 : 132;
        poster.setLayoutParams(new LinearLayout.LayoutParams(
                dp(posterW), dp(posterW * 3 / 2)));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(posterPlaceholder());
        clipRounded(poster, 14);
        poster.setElevation(dp(6));
        poster.setFocusable(false);
        poster.setContentDescription("Affiche : " + channel.name);
        head.addView(poster);
        if (PosterPolicy.isLoadableImageUrl(channel.logo)) {
            loadPoster(channel.logo, poster, null);
        }
        LinearLayout headTexts = new LinearLayout(this);
        headTexts.setOrientation(LinearLayout.VERTICAL);
        headTexts.setPadding(dp(12), 0, 0, 0);
        headTexts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView meta = makeLabel("", 16, MUTED);
        meta.setLineSpacing(0, 1.3f);
        headTexts.addView(meta);
        head.addView(headTexts);
        box.addView(head);

        box.addView(sectionLabel("Résumé", 13));
        TextView plot = makeLabel("", 16, TEXT);
        plot.setLineSpacing(0, 1.3f);
        box.addView(plot);
        LinearLayout plotToggleBox = new LinearLayout(this);
        plotToggleBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(plotToggleBox);
        LinearLayout people = new LinearLayout(this);
        people.setOrientation(LinearLayout.VERTICAL);
        box.addView(people);

        List<Button> barButtons = new ArrayList<>();
        List<Button> scrollButtons = new ArrayList<>();
        boolean[] plotExpanded = {false};

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(channel.name)
                .setView(root)
                .setCancelable(true)
                .create();
        catalogDialogOpen++;
        dialog.setOnDismissListener(d -> {
            catalogDialogOpen =
                    Math.max(0, catalogDialogOpen - 1);
            if (!openedAction[0]) {
                // Retour fiche (favori basculé dedans ou non) :
                // position exacte, même si les rangées ont été
                // reconstruites derrière le dialogue et que
                // previousFocus a été détruit (1.6.37).
                if (!restoreCatalogFocus()
                        && previousFocus != null
                        && previousFocus.isShown()) {
                    previousFocus.requestFocus();
                }
            }
        });
        // Repli D-pad sur la zone défilante (aucun bouton
        // défilant) : bas/haut défilent, haut en butée revient
        // à la barre fixe. Tactile/molette : ScrollView natif.
        scroll.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) {
                return false;
            }
            int page = Math.max(dp(120),
                    scroll.getHeight() * 3 / 4);
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_PAGE_DOWN) {
                scroll.smoothScrollBy(0, page);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_PAGE_UP) {
                if (scroll.getScrollY() <= 0
                        && !barButtons.isEmpty()) {
                    barButtons.get(0).requestFocus();
                } else {
                    scroll.smoothScrollBy(0, -page);
                }
                return true;
            }
            return false;
        });

        // Actions principales : barre fixe, toujours visibles.
        if (seriesItem) {
            Store.Entry offerEntry = seriesResumeOffer(channel);
            if (offerEntry != null) {
                long offer = ResumeChoice.offerPositionMs(
                        offerEntry.positionMs, offerEntry.durationMs);
                actionBar.addView(ficheBarButton(
                        ResumeChoice.seriesResumeLabel(
                                offerEntry.season, offerEntry.episode,
                                offer),
                        true, barButtons, () -> {
                            openedAction[0] = true;
                            dialog.dismiss();
                            playSeriesFromChoice(channel, offerEntry,
                                    SeriesResumeAction.RESUME);
                        }));
            }
            actionBar.addView(ficheBarButton(
                    "📺 Saisons et épisodes",
                    offerEntry == null, barButtons, () -> {
                        openedAction[0] = true;
                        dialog.dismiss();
                        openSeriesEpisodes(channel);
                    }));
        } else {
            long offer = resumeOfferPosition(channel);
            actionBar.addView(ficheBarButton(
                    offer > 0
                            ? ResumeChoice.filmResumeLabel(offer)
                            : "▶ Lire",
                    true, barButtons, () -> {
                        openedAction[0] = true;
                        dialog.dismiss();
                        playFilmFromDetail(channel, false);
                    }));
            if (offer > 0) {
                actionBar.addView(ficheBarButton(
                        ResumeChoice.filmBeginningLabel(),
                        false, barButtons, () -> {
                            openedAction[0] = true;
                            dialog.dismiss();
                            playFilmFromDetail(channel, true);
                        }));
            }
        }
        if (channel.isFavoriteable()) {
            Button[] favRef = {null};
            Button fav = ficheBarButton(
                    store.isFavorite(channel)
                            ? "★ Favori" : "☆ Favori",
                    false, barButtons, () -> {
                        toggleFavoriteUi(channel, null);
                        if (favRef[0] != null) {
                            favRef[0].setText(store.isFavorite(channel)
                                    ? "★ Favori" : "☆ Favori");
                            favRef[0].setContentDescription(
                                    favoriteButtonLabel(channel));
                        }
                    });
            fav.setContentDescription(favoriteButtonLabel(channel));
            favRef[0] = fav;
            actionBar.addView(fav);
        }
        actionBar.addView(ficheBarButton("Fermer", false,
                barButtons, dialog::dismiss));

        // Résumé + réalisateur/acteurs : reconstruits quand la
        // fiche fournisseur arrive ; chaque personne cliquable.
        Runnable[] renderPeople = {null};
        renderPeople[0] = () -> {
            TitleInfo info = effectiveTitleInfo(channel);
            meta.setText(titleDetailMeta(channel, info));
            String plotText = info.plot.isEmpty()
                    ? "Synopsis indisponible dans ta source."
                    : info.plot;
            plot.setText(plotText);
            scrollButtons.clear();
            plotToggleBox.removeAllViews();
            if (TitleInfo.plotNeedsToggle(plotText)) {
                Button[] toggleRef = {null};
                Runnable applyPlot = () -> {
                    plot.setMaxLines(plotExpanded[0]
                            ? Integer.MAX_VALUE : 6);
                    plot.setEllipsize(plotExpanded[0] ? null
                            : TextUtils.TruncateAt.END);
                    if (toggleRef[0] != null) {
                        toggleRef[0].setText(plotExpanded[0]
                                ? "▲ Réduire le résumé"
                                : "▼ Lire tout le résumé");
                    }
                };
                Button toggle = ficheButton(
                        "▼ Lire tout le résumé", false,
                        scrollButtons, scroll, () -> {
                            plotExpanded[0] = !plotExpanded[0];
                            applyPlot.run();
                            updateFicheScrollHint(scroll, hint);
                        });
                toggleRef[0] = toggle;
                plotToggleBox.addView(toggle);
                applyPlot.run();
            } else {
                plot.setMaxLines(Integer.MAX_VALUE);
                plot.setEllipsize(null);
            }
            people.removeAllViews();
            if (!info.director.isEmpty()) {
                people.addView(sectionLabel("Réalisateur", 13));
                for (String person
                        : TitleInfo.parseCast(info.director)) {
                    people.addView(ficheButton("🎬 " + person,
                            false, scrollButtons, scroll,
                            () -> showActorResults(person, channel)));
                }
            }
            people.addView(sectionLabel("Acteurs", 13));
            if (info.hasCast()) {
                for (String actor : info.cast) {
                    people.addView(ficheButton("👤 " + actor,
                            false, scrollButtons, scroll,
                            () -> showActorResults(actor, channel)));
                }
            } else if (canFetchTitleInfo(channel)
                    && cachedTitleInfo(channel) == null) {
                people.addView(makeLabel(
                        "Chargement des acteurs depuis la source…",
                        14, MUTED));
            } else {
                people.addView(makeLabel(
                        "Acteurs indisponibles dans ta source.",
                        14, MUTED));
            }
            wireFicheFocus(barButtons, scrollButtons, scroll);
            updateFicheScrollHint(scroll, hint);
        };
        renderPeople[0].run();

        dialog.show();
        // Fiche bornée à l'écran : la zone centrale défile,
        // la barre du bas reste toujours visible.
        if (dialog.getWindow() != null) {
            android.util.DisplayMetrics dm =
                    getResources().getDisplayMetrics();
            dialog.getWindow().setLayout(
                    Math.min(dm.widthPixels * 96 / 100, dp(980)),
                    dm.heightPixels * 92 / 100);
            dialog.getWindow().setBackgroundDrawable(
                    panelBackground(0xFF241A10, 0xFF0B0805,
                            GOLD_LINE, 1, 22));
        }
        if (!barButtons.isEmpty()) {
            Button first = barButtons.get(0);
            first.requestFocus();
            first.post(first::requestFocus);
        }
        updateFicheScrollHint(scroll, hint);

        // Chargement async de la fiche fournisseur, une fois,
        // en cache ; erreur propre sans fermer la fiche.
        if (canFetchTitleInfo(channel)
                && cachedTitleInfo(channel) == null) {
            final Source source = active;
            executeIo(() -> {
                try {
                    TitleInfo fetched = XtreamClient.loadTitleInfo(
                            source, channel);
                    runOnUiThread(() -> {
                        titleInfoCache.put(
                                titleInfoKey(channel), fetched);
                        // Compléter l'élément du catalogue : la
                        // recherche par acteur en profite.
                        if (!fetched.cast.isEmpty()
                                && channel.cast.isEmpty()) {
                            channel.cast = String.join(
                                    ", ", fetched.cast);
                        }
                        if (!fetched.director.isEmpty()
                                && channel.director.isEmpty()) {
                            channel.director = fetched.director;
                        }
                        if (dialog.isShowing()) {
                            renderPeople[0].run();
                        }
                    });
                } catch (Throwable e) {
                    runOnUiThread(() -> {
                        if (!dialog.isShowing()) return;
                        people.addView(makeLabel(
                                "Acteurs indisponibles : échec du "
                                        + "chargement depuis la source.",
                                14, MUTED));
                        Button retry = ficheButton("↻ Réessayer",
                                false, scrollButtons, scroll, () -> {
                                    dialog.dismiss();
                                    showTitleDetail(channel);
                                });
                        people.addView(retry);
                        wireFicheFocus(barButtons, scrollButtons,
                                scroll);
                        updateFicheScrollHint(scroll, hint);
                    });
                }
            });
        }
    }

    private String titleDetailMeta(Channel channel, TitleInfo info) {
        StringBuilder sb = new StringBuilder();
        sb.append(Library.isSeriesContainer(channel)
                ? "Série" : "Film");
        String grouped = SeriesGrouping.containerMeta(channel);
        if (!grouped.isEmpty()) sb.append("  •  ").append(grouped);
        // 1.6.26 : année complète parsée (jamais « 20 A »
        // depuis « 20 April 2024 »), omise si inconnue ;
        // pas de doublon si le méta série groupée la donne.
        String year = TitleInfo.yearLabel(info.releaseDate,
                channel.releaseYear);
        if (grouped.isEmpty() && !year.isEmpty()) {
            sb.append("  •  ").append(year);
        }
        if (info.rating >= 0) {
            sb.append("  •  Note ").append(String.format(
                    java.util.Locale.FRANCE, "%.1f/10", info.rating));
        }
        String duration = TitleInfo.durationLabel(
                info.durationSeconds);
        if (!duration.isEmpty()) {
            sb.append("  •  ").append(duration);
        }
        if (!info.genre.isEmpty()) {
            sb.append("\n").append(info.genre);
        }
        if (channel.group != null && !channel.group.isEmpty()) {
            sb.append("\n").append(channel.group);
        }
        if (!info.country.isEmpty()) {
            sb.append("  •  ").append(info.country);
        }
        String resume = Library.isSeriesContainer(channel)
                ? seriesResumeLabel(channel) : resumeLabel(channel);
        if (!resume.isEmpty()) sb.append("\n").append(resume);
        return sb.toString();
    }

    /** Lecture film depuis la fiche (reprise ou début). */
    private void playFilmFromDetail(Channel channel,
                                    boolean restart) {
        if (stalkerUnresolved(channel)) {
            resolveStalkerThen(channel,
                    () -> playFilmFromDetail(channel, restart));
            return;
        }
        if (!channel.archiveId.isEmpty() && channel.url.isEmpty()) {
            if (restart) store.clearProgress(channel);
            playArchiveFilm(channel);
            return;
        }
        if (!playableUrl(channel.url)) {
            showErrorDialog("Flux indisponible",
                    "« " + channel.name + " » n'a pas de lien de "
                            + "lecture utilisable dans ta source.");
            return;
        }
        if (restart) store.clearProgress(channel);
        launchAt(displayed.indexOf(channel), channel, false);
    }

    /**
     * Films ET séries du catalogue de la source active avec
     * cette personne, d'après les métadonnées disponibles
     * (cast/director du catalogue + fiches en cache).
     *
     * 1.6.25 (ANR clic acteur) : AUCUN balayage synchrone
     * sur le fil principal. Dialogue affiché immédiatement
     * (Retour/Fermer annule), balayage borné sur listIo
     * (délai 15 s, plafond 200 résultats, annulable par
     * génération), résultats progressifs, cache mémoire
     * par personne/source/catalogue. Jamais d'appel
     * get_vod_info/get_series_info en masse : seules les
     * métadonnées déjà présentes sont lues. Aucun titre
     * inventé ; métadonnées limitées = dit dans le dialogue.
     */
    private void showActorResults(String person, Channel origin) {
        final int generation = actorGeneration.incrementAndGet();
        final String sourceId = activeSourceId();
        final List<Channel> candidates = new ArrayList<>(
                vod.size() + series.size() + 1);
        candidates.addAll(vod);
        candidates.addAll(series);
        if (origin != null && !candidates.contains(origin)) {
            candidates.add(origin);
        }
        final Map<String, TitleInfo> infoSnapshot =
                new HashMap<>(titleInfoCache);
        final boolean limited = !vodCatalogComplete
                || !seriesCatalogComplete;
        final String cacheKey = TitleInfo.normalizeName(person)
                + "|" + sourceId
                + "|" + System.identityHashCode(vod) + ":" + vod.size()
                + "|" + System.identityHashCode(series)
                + ":" + series.size()
                + "|" + infoSnapshot.size();
        final View actorFocus = getCurrentFocus();

        // Dialogue immédiat : l'utilisateur peut toujours
        // revenir en arrière pendant la recherche.
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView status = makeLabel(
                "Recherche dans le catalogue…", 14, MUTED);
        box.addView(status);
        ListView resultsList = new ListView(this);
        resultsList.setBackgroundColor(0x00000000);
        resultsList.setDivider(new ColorDrawable(LINE));
        resultsList.setDividerHeight(1);
        resultsList.setSelector(listSelector());
        resultsList.setDrawSelectorOnTop(true);
        resultsList.setFocusable(true);
        resultsList.setFocusableInTouchMode(true);
        resultsList.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(MobileLayoutPolicy.actorListHeightDp(
                        getResources().getConfiguration()
                                .screenHeightDp))));
        box.addView(resultsList);
        Button close = makeButton("Fermer");
        close.setMinHeight(dp(52));
        box.addView(close);
        final List<Channel> shown = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1,
                new ArrayList<>());
        resultsList.setAdapter(adapter);
        boolean[] opened = {false};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Avec " + person)
                .setView(box)
                .setCancelable(true)
                .create();
        Runnable renderResults = () -> {
            List<String> labels = new ArrayList<>(shown.size());
            for (Channel c : shown) {
                labels.add((Library.isSeriesContainer(c)
                        ? "📺 " : "🎬 ") + c.name
                        + (c.releaseYear > 0
                                ? " (" + c.releaseYear + ")" : "")
                        + (origin != null
                                && c.key().equals(origin.key())
                                ? "  •  titre actuel" : ""));
            }
            adapter.clear();
            adapter.addAll(labels);
            adapter.notifyDataSetChanged();
        };
        resultsList.setOnItemClickListener((parent, view, pos, id) -> {
            if (pos < 0 || pos >= shown.size()) return;
            opened[0] = true;
            Channel chosen = shown.get(pos);
            dialog.dismiss();
            showTitleDetail(chosen);
        });
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            // Retour/Fermer pendant la recherche = annulation
            // immédiate du balayage (génération périmée).
            if (!opened[0]) {
                actorGeneration.incrementAndGet();
                if (actorFocus != null && actorFocus.isShown()) {
                    actorFocus.requestFocus();
                }
            }
        });
        dialog.show();
        close.requestFocus();

        // Cache mémoire : même personne, même catalogue.
        if (cacheKey.equals(actorCacheKey)
                && actorCacheResults != null) {
            shown.addAll(actorCacheResults);
            renderResults.run();
            status.setText(actorResultNote(shown.size(), limited,
                    actorCacheComplete, false, false));
            if (!shown.isEmpty()) resultsList.requestFocus();
            return;
        }

        final long deadline = System.currentTimeMillis()
                + ACTOR_SEARCH_TIMEOUT_MS;
        executeListIo(() -> {
            TitleInfo.PersonSearchResult result;
            try {
                result = TitleInfo.searchPersonBounded(person,
                        candidates,
                        c -> {
                            TitleInfo cached = infoSnapshot.get(
                                    titleInfoKey(c, sourceId));
                            return cached != null && cached.hasCast()
                                    ? String.join(", ", cached.cast)
                                    : c.cast;
                        },
                        c -> {
                            TitleInfo cached = infoSnapshot.get(
                                    titleInfoKey(c, sourceId));
                            return cached != null
                                    && !cached.director.isEmpty()
                                    ? cached.director : c.director;
                        },
                        () -> generation != actorGeneration.get(),
                        deadline, TitleInfo.ACTOR_MAX_RESULTS,
                        partial -> runOnUiThread(() -> {
                            if (generation != actorGeneration.get()
                                    || !dialog.isShowing()) {
                                return;
                            }
                            shown.clear();
                            shown.addAll(partial);
                            renderResults.run();
                            status.setText("Recherche… "
                                    + shown.size()
                                    + " titre(s) trouvé(s) "
                                    + "(Retour pour annuler)");
                        }));
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (generation == actorGeneration.get()
                            && dialog.isShowing()) {
                        status.setText("Recherche acteur "
                                + "indisponible pour le moment — "
                                + "la fiche reste utilisable.");
                    }
                });
                return;
            }
            final TitleInfo.PersonSearchResult finalResult = result;
            runOnUiThread(() -> {
                if (generation != actorGeneration.get()
                        || !dialog.isShowing()) {
                    return;
                }
                shown.clear();
                shown.addAll(finalResult.results);
                renderResults.run();
                status.setText(actorResultNote(shown.size(),
                        limited, finalResult.complete,
                        finalResult.timedOut, finalResult.capped));
                if (finalResult.complete || finalResult.capped) {
                    actorCacheKey = cacheKey;
                    actorCacheResults =
                            new ArrayList<>(finalResult.results);
                    actorCacheComplete = finalResult.complete;
                }
                if (!shown.isEmpty()) resultsList.requestFocus();
            });
        });
    }

    private String actorResultNote(int count, boolean limited,
                                   boolean complete,
                                   boolean timedOut, boolean capped) {
        if (count == 0) {
            return "Aucun titre trouvé dans le catalogue de ta "
                    + "source, d'après les métadonnées acteurs "
                    + "disponibles"
                    + (limited ? " (catalogue pas entièrement "
                            + "chargé : résultats possiblement "
                            + "partiels)." : ".");
        }
        return count + " titre" + (count > 1 ? "s" : "")
                + " dans le catalogue de ta source, d'après les "
                + "métadonnées acteurs disponibles"
                + (capped ? " (plafond de "
                        + TitleInfo.ACTOR_MAX_RESULTS
                        + " résultats atteint)."
                        : timedOut ? " (recherche interrompue "
                                + "après le délai, résultats "
                                + "partiels)."
                        : limited ? " (catalogue pas entièrement "
                                + "chargé : résultats "
                                + "possiblement partiels)."
                                : ".");
    }

    /**
     * Clic sur une série : si le dernier épisode regardé
     * (source active) est en cours, dialogue (1.6.23) :
     * « Reprendre S..E.. à mm:ss » / « Reprendre l'épisode
     * en cours depuis le début (S..E.., à 00:00) » / « Depuis
     * le début de la série (S1E1) » / « Choisir
     * saison/épisode » (fiche, sans lecture) / « Annuler ».
     * Focus initial sur Reprendre, tactile et D-pad. Sinon
     * (jamais commencée, tout début ou quasi terminée) écran
     * des saisons/épisodes comme avant.
     */
    private void showSeriesDialog(Channel seriesChannel) {
        stopPreview();
        Store.Entry offerEntry = seriesResumeOffer(seriesChannel);
        if (offerEntry == null) {
            openSeriesEpisodes(seriesChannel);
            return;
        }
        long offer = ResumeChoice.offerPositionMs(
                offerEntry.positionMs, offerEntry.durationMs);
        showResumeChoiceDialog(seriesChannel.name,
                java.util.Arrays.asList(
                        resumeOption(
                                ResumeChoice.seriesResumeLabel(
                                        offerEntry.season,
                                        offerEntry.episode, offer),
                                true,
                                () -> playSeriesFromChoice(
                                        seriesChannel, offerEntry,
                                        SeriesResumeAction.RESUME)),
                        resumeOption(
                                ResumeChoice
                                        .seriesEpisodeBeginningLabel(
                                                offerEntry.season,
                                                offerEntry.episode),
                                false,
                                () -> playSeriesFromChoice(
                                        seriesChannel, offerEntry,
                                        SeriesResumeAction
                                                .RESTART_EPISODE)),
                        resumeOption(
                                ResumeChoice.seriesBeginningLabel(),
                                false,
                                () -> playSeriesFromChoice(
                                        seriesChannel, offerEntry,
                                        SeriesResumeAction
                                                .RESTART_SERIES)),
                        resumeOption(
                                ResumeChoice
                                        .chooseSeasonEpisodeLabel(),
                                false,
                                // Fiche saisons/épisodes,
                                // aucune lecture lancée.
                                () -> openSeriesEpisodes(
                                        seriesChannel)),
                        resumeOption(ResumeChoice.cancelLabel(),
                                false, null)));
    }

    private void openSeriesEpisodes(Channel seriesChannel) {
        captureCatalogPosition();
        loadSeriesEpisodes(seriesChannel,
                episodes -> showEpisodePicker(seriesChannel, episodes));
    }

    /** Choix du dialogue série : charge les épisodes puis lit
     *  l'épisode en cours (reprise à mm:ss, ou depuis son
     *  début avec sa reprise effacée) ou le premier (S1E1,
     *  début, sa propre reprise effacée). Introuvable :
     *  repli sur l'écran des épisodes plutôt qu'une lecture
     *  fausse. */
    private void playSeriesFromChoice(Channel seriesChannel,
                                      Store.Entry offerEntry,
                                      SeriesResumeAction action) {
        boolean restartSeries =
                action == SeriesResumeAction.RESTART_SERIES;
        boolean restart = action != SeriesResumeAction.RESUME;
        loadSeriesEpisodes(seriesChannel, episodes -> {
            Channel target = restartSeries
                    ? ResumeChoice.firstEpisode(episodes)
                    : ResumeChoice.findEpisode(episodes,
                            offerEntry.key, offerEntry.sourceId,
                            offerEntry.streamId, offerEntry.seriesId,
                            offerEntry.archiveId, offerEntry.season,
                            offerEntry.episode);
            if (target == null && !restartSeries) {
                // Épisode absent de la liste chargée mais
                // reconstructible depuis son id fournisseur.
                target = resolveEntry(offerEntry);
            }
            if (target == null) {
                showEpisodePicker(seriesChannel, episodes);
                return;
            }
            playEpisodeInSeason(seriesChannel, episodes, target,
                    restart);
        });
    }

    private void playEpisodeInSeason(Channel seriesChannel,
                                     List<Channel> episodes,
                                     Channel target,
                                     boolean restart) {
        for (SeriesSeasons.Season season
                : SeriesSeasons.group(episodes)) {
            for (int i = 0; i < season.episodes.size(); i++) {
                Channel ep = season.episodes.get(i);
                if (ep == target || ep.key().equals(target.key())) {
                    playEpisodeChoice(seriesChannel, season,
                            season.episodes, i, null, true,
                            restart);
                    return;
                }
            }
        }
        // Cible hors liste (reconstruction) : lecture seule.
        if (restart) store.clearProgress(target);
        Toast.makeText(this, "Ouverture de "
                + SeriesSeasons.episodeLabel(target, seriesChannel.name)
                + "…", Toast.LENGTH_SHORT).show();
        PlaylistHolder.parentChannel = seriesChannel;
        PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(
                java.util.Collections.singletonList(target));
        PlaylistHolder.index = 0;
        store.addRecent(target, seriesChannel);
        cancelCatalogLoadForPlayback();
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    /** Épisodes d'une série : regroupés localement, Xtream à la demande. */
    private void loadSeriesEpisodes(
            Channel seriesChannel,
            java.util.function.Consumer<List<Channel>> onEpisodes) {
        if (seriesChannel.groupedSeries) {
            List<Channel> grouped = m3uEpisodes.get(seriesChannel.key());
            if (grouped == null) grouped = new ArrayList<>();
            if (seriesChannel.groupedArchive) {
                openGroupedArchiveSeries(seriesChannel, grouped,
                        onEpisodes);
            } else {
                onEpisodes.accept(grouped);
            }
            return;
        }
        if (!seriesChannel.archiveId.isEmpty()) {
            // Série classique Internet Archive : épisodes = fichiers
            // vidéo de l'item, onglets Saison quand les noms les
            // indiquent, sinon « Sans saison ».
            Toast.makeText(this, "Ouverture de " + seriesChannel.name + "…",
                    Toast.LENGTH_SHORT).show();
            loadArchiveFiles(seriesChannel, episodes -> {
                if (episodes.isEmpty()) {
                    showErrorDialog("Aucun fichier jouable",
                            "« " + seriesChannel.name + " » n'a pas de "
                                    + "fichier vidéo jouable sur "
                                    + "Internet Archive. Essaie une "
                                    + "autre série du catalogue.");
                    return;
                }
                onEpisodes.accept(episodes);
            });
            return;
        }
        List<Channel> local = m3uEpisodes.get(seriesChannel.key());
        if (local == null) local = m3uEpisodes.get(seriesChannel.name);
        if (local != null && !local.isEmpty()) {
            onEpisodes.accept(local);
            return;
        }
        if (seriesChannel.stalkerCmd != null
                && !seriesChannel.stalkerCmd.isEmpty()) {
            // Série Stalker : épisodes = numéros du portail,
            // lecture create_link par épisode.
            List<Channel> episodes =
                    StalkerProtocol.episodesOf(seriesChannel);
            for (Channel ep : episodes) {
                channelByKey.put(ep.key(), ep);
            }
            onEpisodes.accept(episodes);
            return;
        }
        if (active == null || !"xtream".equals(active.type)
                || seriesChannel.seriesId.isEmpty()) {
            onEpisodes.accept(new ArrayList<>());
            return;
        }
        final Source source = active;
        setLoading(true, "Chargement des épisodes…");
        executeIo(() -> {
            try {
                List<Channel> episodes =
                        XtreamClient.loadSeriesEpisodes(source, seriesChannel);
                runOnUiThread(() -> {
                    setLoading(false, "");
                    for (Channel ep : episodes) {
                        channelByKey.put(ep.key(), ep);
                    }
                    onEpisodes.accept(episodes);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    setLoading(false, "");
                    showErrorDialog("Épisodes non chargés",
                            "Impossible de charger les épisodes de cette "
                                    + "série depuis le fournisseur.");
                });
            }
        });
    }

    /**
     * Écran séries 1.4.0 : sous-onglets horizontaux défilants
     * « Saison 1 », « Saison 2 », … (sélectionnée en évidence), en
     * dessous uniquement les épisodes de la saison choisie, triés par
     * numéro. Au-delà de 8 saisons, un sélecteur « Choisir une
     * saison » permet de sauter directement ; onglets et sélecteur
     * restent synchronisés. Saison par défaut : celle du dernier
     * épisode regardé (récents), sinon Saison 1. Le dialogue reste
     * ouvert sous le lecteur : au retour, même série, même saison,
     * même position de défilement.
     */
    private void showEpisodePicker(Channel seriesChannel,
                                   List<Channel> episodes) {
        List<SeriesSeasons.Season> seasons = SeriesSeasons.group(episodes);
        int total = SeriesSeasons.totalEpisodes(seasons);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));

        LinearLayout summaryRow = new LinearLayout(this);
        summaryRow.setOrientation(LinearLayout.HORIZONTAL);
        summaryRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView summary = makeLabel("", 14, MUTED);
        summary.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        summaryRow.addView(summary);
        // Indicateur « Épisode 11 / 12 » (1.6.24) : la position
        // dans la saison reste lisible même quand la liste
        // défile au D-pad sur boîtier.
        TextView episodePosition = makeLabel("", 14, ACCENT);
        episodePosition.setFocusable(false);
        summaryRow.addView(episodePosition);
        root.addView(summaryRow);
        // Favori de la série entière, visible tactile +
        // télécommande, dès l'écran des épisodes (1.6.20).
        Button seriesFav = null;
        if (seriesChannel.isFavoriteable()) {
            seriesFav = makeButton(
                    favoriteButtonLabel(seriesChannel));
            seriesFav.setId(View.generateViewId());
            seriesFav.setFocusableInTouchMode(true);
            seriesFav.setSingleLine(true);
            seriesFav.setMinHeight(dp(44));
            seriesFav.setContentDescription(
                    favoriteButtonLabel(seriesChannel)
                            + " : " + seriesChannel.name);
            final Button seriesFavRef = seriesFav;
            seriesFav.setOnClickListener(v -> {
                toggleFavoriteUi(seriesChannel, null);
                seriesFavRef.setText(favoriteButtonLabel(seriesChannel));
                seriesFavRef.setContentDescription(
                        favoriteButtonLabel(seriesChannel)
                                + " : " + seriesChannel.name);
            });
            root.addView(seriesFav);
        }

        if (seasons.isEmpty()) {
            summary.setText("Aucun épisode trouvé pour cette série "
                    + "dans la source.");
            showStyledDialog(new AlertDialog.Builder(this)
                    .setTitle(seriesChannel.name)
                    .setView(root)
                    .setNegativeButton("Fermer", null)
                    );
            return;
        }

        // Saison par défaut : dernier épisode regardé, sinon Saison 1.
        List<String> recentKeys = new ArrayList<>();
        for (Store.Entry e : store.recents()) recentKeys.add(e.key);
        Channel lastWatched =
                SeriesSeasons.lastWatchedEpisode(episodes, recentKeys);
        int preferred = lastWatched == null
                ? SeriesSeasons.UNKNOWN
                : SeriesSeasons.seasonOf(lastWatched);
        String seriesKey = seriesChannel.key();
        if (preferred == SeriesSeasons.UNKNOWN
                && seriesKey.equals(lastSeriesKey)) {
            preferred = lastSeasonNumber;
        }
        final int[] selected = {
                SeriesSeasons.defaultSeasonIndex(seasons, preferred)};
        final List<Channel> currentEpisodes = new ArrayList<>(
                seasons.get(selected[0]).episodes);
        final boolean[] syncingSelector = {false};
        final BaseAdapter[] episodeAdapterRef = {null};
        final ListView[] episodeListRef = {null};
        final int[] episodeSelection = {0};
        final Button[] closeButtonRef = {null};
        final Button seriesFavButton = seriesFav;

        // Sélecteur direct si beaucoup de saisons.
        Spinner seasonSpinner = null;
        if (SeriesSeasons.needsSelector(seasons)) {
            LinearLayout selectorRow = new LinearLayout(this);
            selectorRow.setOrientation(LinearLayout.HORIZONTAL);
            selectorRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView selectorLabel = makeLabel("Choisir une saison", 14, TEXT);
            selectorRow.addView(selectorLabel);
            seasonSpinner = new Spinner(this);
            seasonSpinner.setId(View.generateViewId());
            seasonSpinner.setBackground(topBarFieldBackground(false));
            seasonSpinner.setPopupBackgroundDrawable(panelBackground());
            seasonSpinner.setFocusableInTouchMode(true);
            seasonSpinner.setContentDescription("Choisir une saison");
            seasonSpinner.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            List<String> spinnerLabels = new ArrayList<>();
            for (SeriesSeasons.Season s : seasons) {
                spinnerLabels.add(s.labelWithCount());
            }
            seasonSpinner.setAdapter(makeSpinnerAdapter(spinnerLabels,
                    () -> selected[0]));
            selectorRow.addView(seasonSpinner);
            root.addView(selectorRow);
        }
        final Spinner seasonSpinnerRef = seasonSpinner;

        // Sous-onglets de saisons (un seul discret si une seule saison).
        HorizontalScrollView tabsScroll = new HorizontalScrollView(this);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsScroll.setFocusable(false);
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroll.addView(tabsRow);
        root.addView(tabsScroll);
        final List<Button> seasonTabs = new ArrayList<>();
        if (seasons.size() == 1) {
            TextView only = makeLabel(seasons.get(0).labelWithCount(),
                    15, ACCENT);
            only.setPadding(dp(6), dp(8), dp(6), dp(8));
            tabsRow.addView(only);
        } else {
            for (int i = 0; i < seasons.size(); i++) {
                SeriesSeasons.Season season = seasons.get(i);
                Button tabBtn = makeButton(season.label());
                tabBtn.setId(View.generateViewId());
                tabBtn.setFocusableInTouchMode(true);
                tabBtn.setMinHeight(dp(48));
                tabBtn.setContentDescription(season.labelWithCount());
                final int index = i;
                tabBtn.setOnClickListener(v -> selectSeason(index,
                        seasons, selected, currentEpisodes, seasonTabs,
                        seasonSpinnerRef, summary, syncingSelector,
                        seriesChannel, episodeAdapterRef[0], episodeListRef[0],
                        episodeSelection, episodePosition));
                tabBtn.setOnFocusChangeListener((v, hasFocus) ->
                        styleSeasonTabs(seasonTabs, selected[0]));
                seasonTabs.add(tabBtn);
                tabsRow.addView(tabBtn);
            }
        }

        // Épisodes de la saison sélectionnée uniquement.
        // 1.6.24 : hauteur bornée selon l'écran (avant : 400 dp
        // fixes, dialogue plus haut que l'écran boîtier, bas de
        // liste tronqué et E11/E12 inatteignables), sélecteur
        // visible, barre de défilement permanente, focus D-pad
        // explicite même après usage tactile/souris, lignes non
        // focusables (étoile tactile seule, D-pad sur la liste).
        ListView episodeList = new ListView(this);
        episodeList.setId(View.generateViewId());
        episodeList.setBackgroundColor(0x00000000);
        episodeList.setDivider(new ColorDrawable(LINE));
        episodeList.setDividerHeight(1);
        episodeList.setFocusable(true);
        episodeList.setFocusableInTouchMode(true);
        episodeList.setItemsCanFocus(false);
        episodeList.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        episodeList.setSelector(listSelector());
        episodeList.setDrawSelectorOnTop(true);
        episodeList.setVerticalScrollBarEnabled(true);
        episodeList.setScrollbarFadingEnabled(false);
        episodeList.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        int reservedDp = 150 + 32
                + (seriesFavButton != null ? 56 : 0)
                + (seasonSpinnerRef != null ? 56 : 0)
                + (seasons.size() > 1 ? 56 : 36);
        int screenHeightDp = (int) (getResources()
                .getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density);
        episodeList.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(EpisodePickerNav.listHeightDp(
                        screenHeightDp, reservedDp))));
        BaseAdapter episodeAdapter = new BaseAdapter() {
            public int getCount() { return currentEpisodes.size(); }
            public Object getItem(int pos) { return currentEpisodes.get(pos); }
            public long getItemId(int pos) { return pos; }

            public View getView(int pos, View convertView, ViewGroup parent) {
                Channel ep = currentEpisodes.get(pos);
                LinearLayout row;
                TextView name;
                TextView sub;
                TextView star;
                if (convertView instanceof LinearLayout
                        && ((LinearLayout) convertView).getChildCount() == 2
                        && ((LinearLayout) convertView).getChildAt(0)
                                instanceof LinearLayout
                        && ((LinearLayout) ((LinearLayout) convertView)
                                .getChildAt(0)).getChildCount() == 2
                        && ((LinearLayout) ((LinearLayout) convertView)
                                .getChildAt(0)).getChildAt(0)
                                instanceof TextView
                        && ((LinearLayout) ((LinearLayout) convertView)
                                .getChildAt(0)).getChildAt(1)
                                instanceof TextView
                        && ((LinearLayout) convertView).getChildAt(1)
                                instanceof TextView) {
                    row = (LinearLayout) convertView;
                    LinearLayout texts = (LinearLayout) row.getChildAt(0);
                    name = (TextView) texts.getChildAt(0);
                    sub = (TextView) texts.getChildAt(1);
                    star = (TextView) row.getChildAt(1);
                } else {
                    row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(12), dp(10), dp(12), dp(10));
                    LinearLayout texts = new LinearLayout(MainActivity.this);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    texts.setLayoutParams(new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    name = new TextView(MainActivity.this);
                    name.setTextSize(18);
                name.setTypeface(FONT_MEDIUM);
                    name.setTextColor(TEXT);
                    name.setMaxLines(2);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    texts.addView(name);
                    sub = new TextView(MainActivity.this);
                    sub.setTextSize(13);
                    sub.setTextColor(MUTED);
                    sub.setMaxLines(1);
                    texts.addView(sub);
                    row.addView(texts);
                    star = new TextView(MainActivity.this);
                    star.setTextSize(22);
                    star.setPadding(dp(8), dp(8), dp(8), dp(8));
                    row.addView(star);
                }
                name.setText(SeriesSeasons.episodeLabel(
                        ep, seriesChannel.name));
                String meta = SeriesSeasons.episodeMeta(ep);
                String resume = resumeLabel(ep);
                if (!resume.isEmpty()) {
                    meta = meta.isEmpty() ? resume
                            : meta + "  •  " + resume;
                }
                sub.setText(meta);
                sub.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);
                boolean fav = ep.isFavoriteable() && store.isFavorite(ep);
                star.setText(fav ? "★" : "☆");
                star.setTextColor(fav ? ACCENT : MUTED);
                star.setGravity(Gravity.CENTER);
                star.setMinWidth(dp(48));
                star.setMinHeight(dp(48));
                star.setContentDescription(favoriteButtonLabel(ep)
                        + " : " + ep.name);
                // Étoile tactile (1.6.20) mais jamais focusable :
                // le D-pad garde la ligne, le toucher sur l'étoile
                // bascule le favori sans lancer la lecture, le
                // toucher sur le reste de la ligne lit l'épisode.
                row.setDescendantFocusability(
                        ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                row.setFocusable(false);
                name.setFocusable(false);
                name.setClickable(false);
                sub.setFocusable(false);
                sub.setClickable(false);
                star.setFocusable(false);
                star.setFocusableInTouchMode(false);
                final int rowPos = pos;
                star.setClickable(ep.isFavoriteable());
                star.setOnClickListener(ep.isFavoriteable()
                        ? v -> {
                            if (rowPos < currentEpisodes.size()) {
                                toggleFavoriteUi(
                                        currentEpisodes.get(rowPos),
                                        seriesChannel);
                                notifyDataSetChanged();
                            }
                        } : null);
                row.setOnClickListener(v -> playEpisode(seriesChannel,
                        seasons.get(selected[0]), currentEpisodes,
                        rowPos, episodeList));
                row.setOnLongClickListener(v -> {
                    if (rowPos < currentEpisodes.size()) {
                        toggleFavoriteUi(currentEpisodes.get(rowPos),
                                seriesChannel);
                        notifyDataSetChanged();
                    }
                    return true;
                });
                return row;
            }
        };
        episodeAdapterRef[0] = episodeAdapter;
        episodeListRef[0] = episodeList;
        episodeList.setAdapter(episodeAdapter);
        episodeList.setOnItemClickListener((parent, view, pos, id) ->
                playEpisode(seriesChannel, seasons.get(selected[0]),
                        currentEpisodes, pos, episodeList));
        episodeList.setOnItemLongClickListener((parent, view, pos, id) -> {
            if (pos < currentEpisodes.size()) {
                toggleFavoriteUi(currentEpisodes.get(pos),
                        seriesChannel);
                episodeAdapter.notifyDataSetChanged();
            }
            return true;
        });
        episodeList.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    public void onItemSelected(AdapterView<?> parent,
                                               View view, int pos,
                                               long id) {
                        if (pos >= 0 && pos < currentEpisodes.size()) {
                            episodeSelection[0] = pos;
                            episodePosition.setText(
                                    EpisodePickerNav.positionLabel(
                                            pos, currentEpisodes.size()));
                        }
                    }
                    public void onNothingSelected(AdapterView<?> parent) {}
                });
        episodeList.setOnScrollListener(
                new AbsListView.OnScrollListener() {
                    public void onScrollStateChanged(AbsListView view,
                                                     int scrollState) {}
                    public void onScroll(AbsListView view,
                                         int firstVisibleItem,
                                         int visibleItemCount,
                                         int totalItemCount) {
                        // Défilement tactile (liste non focusée) :
                        // l'indicateur suit la première ligne
                        // visible ; au D-pad, il suit la sélection.
                        if (!episodeList.hasFocus()
                                && totalItemCount > 0) {
                            episodePosition.setText(
                                    EpisodePickerNav.positionLabel(
                                            firstVisibleItem,
                                            totalItemCount));
                        }
                    }
                });
        episodeList.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !currentEpisodes.isEmpty()) {
                // Entrée dans la liste (onglets, Fermer, tactile) :
                // sélection valide et visible, jamais perdue.
                int pos = EpisodePickerNav.clamp(
                        episodeSelection[0], currentEpisodes.size());
                episodeList.post(() -> {
                    if (episodeList.hasFocus()
                            && episodeList.getSelectedItemPosition()
                                    != pos) {
                        selectEpisodePosition(episodeList, pos,
                                episodeSelection, episodePosition, true);
                    }
                });
            }
        });
        root.addView(episodeList);

        // Navigation télécommande explicite (1.6.24) : favori
        // série → sélecteur → onglets → épisodes → Fermer, et
        // retour symétrique. Les bornes haut/bas de la liste
        // sont aussi interceptées dans le OnKeyListener du
        // dialogue (EpisodePickerNav), donc le focus ne fuit
        // jamais géométriquement en sautant des épisodes.
        int headerDownId = seasonSpinnerRef != null
                ? seasonSpinnerRef.getId()
                : !seasonTabs.isEmpty()
                        ? seasonTabs.get(selected[0]).getId()
                        : episodeList.getId();
        if (seriesFavButton != null) {
            seriesFavButton.setNextFocusDownId(headerDownId);
            seriesFavButton.setNextFocusUpId(seriesFavButton.getId());
        }
        if (seasonSpinnerRef != null) {
            seasonSpinnerRef.setNextFocusDownId(
                    !seasonTabs.isEmpty()
                            ? seasonTabs.get(selected[0]).getId()
                            : episodeList.getId());
            if (seriesFavButton != null) {
                seasonSpinnerRef.setNextFocusUpId(
                        seriesFavButton.getId());
            }
        }
        for (Button tabBtn : seasonTabs) {
            tabBtn.setNextFocusDownId(episodeList.getId());
            if (seasonSpinnerRef != null) {
                tabBtn.setNextFocusUpId(seasonSpinnerRef.getId());
            } else if (seriesFavButton != null) {
                tabBtn.setNextFocusUpId(seriesFavButton.getId());
            } else {
                tabBtn.setNextFocusUpId(tabBtn.getId());
            }
        }
        if (!seasonTabs.isEmpty()) {
            episodeList.setNextFocusUpId(
                    seasonTabs.get(selected[0]).getId());
        } else if (seasonSpinnerRef != null) {
            episodeList.setNextFocusUpId(seasonSpinnerRef.getId());
        } else if (seriesFavButton != null) {
            episodeList.setNextFocusUpId(seriesFavButton.getId());
        } else {
            episodeList.setNextFocusUpId(episodeList.getId());
        }

        if (seasonSpinnerRef != null) {
            seasonSpinnerRef.setOnItemSelectedListener(
                    new AdapterView.OnItemSelectedListener() {
                        public void onItemSelected(AdapterView<?> parent,
                                                   View view, int pos,
                                                   long id) {
                            if (syncingSelector[0]
                                    || pos == selected[0]) return;
                            selectSeason(pos, seasons, selected,
                                    currentEpisodes, seasonTabs,
                                    seasonSpinnerRef, summary,
                                    syncingSelector, seriesChannel,
                                    episodeAdapter, episodeList,
                                    episodeSelection, episodePosition);
                            scrollTabIntoView(tabsScroll, seasonTabs, pos);
                        }

                        public void onNothingSelected(AdapterView<?> parent) {}
                    });
        }

        // État initial synchronisé (onglets, sélecteur, résumé).
        styleSeasonTabs(seasonTabs, selected[0]);
        if (seasonSpinnerRef != null) {
            syncingSelector[0] = true;
            seasonSpinnerRef.setSelection(selected[0]);
            syncingSelector[0] = false;
        }
        updateSeasonSummary(summary, seasons, selected[0], total);
        episodePosition.setText(EpisodePickerNav.positionLabel(
                0, currentEpisodes.size()));
        lastSeriesKey = seriesKey;
        lastSeasonNumber = seasons.get(selected[0]).number;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(seriesChannel.name + " (" + total + " épisode"
                        + (total > 1 ? "s" : "") + ")")
                .setView(root)
                .setNegativeButton("Fermer", null)
                .create();
        // Touches du dialogue : Favoris/Jaune/F sur l'épisode
        // sélectionné, et D-pad haut/bas explicite (1.6.24,
        // répétitions acceptées pour défiler). Bas : épisode
        // suivant jusqu'au dernier, puis « Fermer ». Haut :
        // épisode précédent, depuis le premier retour à
        // l'en-tête (onglet saison / sélecteur / favori), et
        // depuis « Fermer » retour au dernier épisode. Aucun
        // épisode ne peut être sauté par la recherche
        // géométrique de focus (bug E11/E12 inatteignables).
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) {
                return false;
            }
            if (event.getRepeatCount() == 0
                    && isFavoriteKey(keyCode)) {
                int pos = episodeList.getSelectedItemPosition();
                if (pos < 0) pos = episodeSelection[0];
                if (pos >= 0 && pos < currentEpisodes.size()) {
                    toggleFavoriteUi(currentEpisodes.get(pos),
                            seriesChannel);
                    episodeAdapter.notifyDataSetChanged();
                    return true;
                }
                return false;
            }
            int count = currentEpisodes.size();
            if (count == 0) return false;
            boolean onClose = closeButtonRef[0] != null
                    && closeButtonRef[0].hasFocus();
            if (onClose) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    int last = EpisodePickerNav.upFromClose(count);
                    episodeSelection[0] = last;
                    episodeList.requestFocus();
                    selectEpisodePosition(episodeList, last,
                            episodeSelection, episodePosition, false);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    return true; // borné : rester sur Fermer
                }
                return false;
            }
            if (!episodeList.hasFocus()) return false;
            int current = episodeList.getSelectedItemPosition();
            if (current < 0) current = episodeSelection[0];
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_DOWN: {
                    int target = EpisodePickerNav.moveDown(
                            current, count);
                    if (target == EpisodePickerNav.CLOSE) {
                        if (closeButtonRef[0] != null) {
                            closeButtonRef[0].requestFocus();
                        }
                    } else {
                        selectEpisodePosition(episodeList, target,
                                episodeSelection, episodePosition, true);
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_UP: {
                    int target = EpisodePickerNav.moveUp(
                            current, count);
                    if (target == EpisodePickerNav.HEADER) {
                        if (!seasonTabs.isEmpty()) {
                            seasonTabs.get(selected[0]).requestFocus();
                        } else if (seasonSpinnerRef != null) {
                            seasonSpinnerRef.requestFocus();
                        } else if (seriesFavButton != null) {
                            seriesFavButton.requestFocus();
                        } // sinon : rester sur le premier épisode
                    } else {
                        selectEpisodePosition(episodeList, target,
                                episodeSelection, episodePosition,
                                false);
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_PAGE_DOWN:
                    selectEpisodePosition(episodeList,
                            EpisodePickerNav.page(current, count, 10),
                            episodeSelection, episodePosition, true);
                    return true;
                case KeyEvent.KEYCODE_PAGE_UP:
                    selectEpisodePosition(episodeList,
                            EpisodePickerNav.page(current, count, -10),
                            episodeSelection, episodePosition, false);
                    return true;
                case KeyEvent.KEYCODE_MOVE_HOME:
                    selectEpisodePosition(episodeList, 0,
                            episodeSelection, episodePosition, false);
                    return true;
                case KeyEvent.KEYCODE_MOVE_END:
                    selectEpisodePosition(episodeList, count - 1,
                            episodeSelection, episodePosition, true);
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true; // pas de fuite latérale du focus
                default:
                    return false;
            }
        });
        catalogDialogOpen++;
        dialog.setOnDismissListener(d -> {
            catalogDialogOpen =
                    Math.max(0, catalogDialogOpen - 1);
            if (!restoreCatalogFocus()) {
                catalogScroll.post(this::restoreCatalogFocus);
            }
        });
        dialog.setOnShowListener(d -> {
            // Bouton Fermer dans la chaîne D-pad (1.6.24) :
            // atteint par Bas depuis le dernier épisode, Haut
            // y ramène au dernier épisode (OnKeyListener).
            Button closeButton = dialog.getButton(
                    AlertDialog.BUTTON_NEGATIVE);
            if (closeButton != null) {
                closeButton.setId(View.generateViewId());
                closeButton.setFocusable(true);
                closeButton.setFocusableInTouchMode(true);
                closeButton.setNextFocusUpId(episodeList.getId());
                closeButton.setNextFocusDownId(closeButton.getId());
                closeButton.setNextFocusLeftId(closeButton.getId());
                closeButton.setNextFocusRightId(closeButton.getId());
                episodeList.setNextFocusDownId(closeButton.getId());
                closeButtonRef[0] = closeButton;
            }
            // Position initiale : dernier épisode regardé, sinon
            // position mémorisée, sinon premier épisode. La
            // sélection est toujours posée (sélecteur visible
            // dès l'entrée dans la liste, indicateur à jour).
            int scrollPos = 0;
            boolean fromTop = false;
            if (lastWatched != null
                    && SeriesSeasons.seasonOf(lastWatched)
                            == seasons.get(selected[0]).number
                    && currentEpisodes.indexOf(lastWatched) >= 0) {
                scrollPos = currentEpisodes.indexOf(lastWatched);
            } else if (seriesKey.equals(lastSeriesKey)
                    && lastSeasonNumber == seasons.get(selected[0]).number) {
                scrollPos = Math.min(lastEpisodeScrollPos,
                        Math.max(0, currentEpisodes.size() - 1));
                fromTop = true;
            }
            episodeSelection[0] = EpisodePickerNav.clamp(
                    scrollPos, currentEpisodes.size());
            episodePosition.setText(EpisodePickerNav.positionLabel(
                    episodeSelection[0], currentEpisodes.size()));
            if (fromTop) {
                episodeList.setSelectionFromTop(episodeSelection[0],
                        lastEpisodeScrollTop);
            } else {
                episodeList.setSelection(episodeSelection[0]);
            }
            // Focus initial : onglet de la saison ouverte (TV),
            // sinon la liste des épisodes ; demande différée
            // aussi, comme les dialogues à liste (1.6.23).
            Runnable initialFocus = () -> {
                if (!dialog.isShowing()) return;
                if (!seasonTabs.isEmpty()) {
                    Button tabBtn = seasonTabs.get(selected[0]);
                    tabBtn.requestFocus();
                    scrollTabIntoView(tabsScroll, seasonTabs,
                            selected[0]);
                } else {
                    episodeList.requestFocus();
                }
            };
            initialFocus.run();
            episodeList.post(initialFocus);
        });
        dialog.show();
    }

    /** Bascule de saison : onglets, sélecteur, résumé et épisodes. */
    private void selectSeason(int index, List<SeriesSeasons.Season> seasons,
                              int[] selected, List<Channel> currentEpisodes,
                              List<Button> seasonTabs, Spinner seasonSpinner,
                              TextView summary, boolean[] syncingSelector,
                              Channel seriesChannel,
                              BaseAdapter episodeAdapter,
                              ListView episodeList,
                              int[] episodeSelection,
                              TextView episodePosition) {
        if (index < 0 || index >= seasons.size()) return;
        selected[0] = index;
        currentEpisodes.clear();
        currentEpisodes.addAll(seasons.get(index).episodes);
        styleSeasonTabs(seasonTabs, index);
        if (seasonSpinner != null
                && seasonSpinner.getSelectedItemPosition() != index) {
            syncingSelector[0] = true;
            seasonSpinner.setSelection(index);
            syncingSelector[0] = false;
        }
        updateSeasonSummary(summary, seasons, index,
                SeriesSeasons.totalEpisodes(seasons));
        lastSeriesKey = seriesChannel.key();
        lastSeasonNumber = seasons.get(index).number;
        lastEpisodeScrollPos = 0;
        lastEpisodeScrollTop = 0;
        if (episodeAdapter != null) episodeAdapter.notifyDataSetChanged();
        // Nouvelle saison : repartir du premier épisode,
        // indicateur et retour D-pad vers l'onglet choisi.
        if (episodeSelection != null) episodeSelection[0] = 0;
        if (episodePosition != null) {
            episodePosition.setText(EpisodePickerNav.positionLabel(
                    0, currentEpisodes.size()));
        }
        if (episodeList != null) {
            episodeList.setSelection(0);
            if (index < seasonTabs.size()) {
                episodeList.setNextFocusUpId(
                        seasonTabs.get(index).getId());
            }
        }
    }

    /**
     * Sélection D-pad d'un épisode avec défilement garanti
     * (1.6.24) : si la ligne cible est entièrement visible,
     * elle garde sa place à l'écran ; sinon elle est amenée
     * en bas (descente, ex. E10 -> E11 -> E12) ou en haut
     * (montée) de la liste. Le sélecteur et l'indicateur
     * suivent toujours, même pour les saisons longues.
     */
    private void selectEpisodePosition(ListView episodeList, int pos,
                                       int[] episodeSelection,
                                       TextView episodePosition,
                                       boolean movingDown) {
        int count = episodeList.getAdapter() == null
                ? 0 : episodeList.getAdapter().getCount();
        if (count <= 0) return;
        int target = EpisodePickerNav.clamp(pos, count);
        episodeSelection[0] = target;
        episodePosition.setText(
                EpisodePickerNav.positionLabel(target, count));
        selectListPosition(episodeList, target, movingDown);
    }

    private void updateSeasonSummary(TextView summary,
                                     List<SeriesSeasons.Season> seasons,
                                     int selectedIndex, int total) {
        SeriesSeasons.Season season = seasons.get(selectedIndex);
        summary.setText(seasons.size() + " saison"
                + (seasons.size() > 1 ? "s" : "") + "  •  " + total
                + " épisode" + (total > 1 ? "s" : "") + "  •  "
                + season.labelWithCount());
    }

    /** Onglet sélectionné en évidence, focus télécommande visible. */
    private void styleSeasonTabs(List<Button> seasonTabs, int selectedIndex) {
        for (int i = 0; i < seasonTabs.size(); i++) {
            Button tabBtn = seasonTabs.get(i);
            boolean isSelected = i == selectedIndex;
            boolean focused = tabBtn.hasFocus();
            tabBtn.setBackground(isSelected
                    ? panelBackground(0xFFF2C14E, ACCENT,
                            focused ? TEXT : AMBER,
                            focused ? 3 : 1, 999)
                    : panelBackground(PANEL_HI, PANEL,
                            focused ? TEXT : LINE,
                            focused ? 3 : 1, 999));
            tabBtn.setTextColor(isSelected ? INK : TEXT);
            tabBtn.setTypeface(isSelected || focused
                    ? Typeface.DEFAULT_BOLD : FONT_MEDIUM);
        }
    }

    private void scrollTabIntoView(HorizontalScrollView tabsScroll,
                                   List<Button> seasonTabs, int index) {
        if (index < 0 || index >= seasonTabs.size()) return;
        Button tabBtn = seasonTabs.get(index);
        tabsScroll.post(() -> tabsScroll.smoothScrollTo(
                Math.max(0, tabBtn.getLeft() - dp(12)), 0));
    }

    /**
     * Lecture d'un épisode : le dialogue séries reste ouvert sous le
     * lecteur (pas de dismiss), donc le retour retrouve la même
     * série, la même saison et la même position. Zapping du lecteur
     * limité aux épisodes de la saison affichée.
     */
    private void playEpisode(Channel seriesChannel,
                             SeriesSeasons.Season season,
                             List<Channel> seasonEpisodes, int pos,
                             ListView episodeList) {
        playEpisodeChoice(seriesChannel, season, seasonEpisodes,
                pos, episodeList, false, false);
    }

    /**
     * choiceDone : le dialogue de reprise (série ou épisode) a
     * déjà tranché, ne pas le reproposer. restart : repartir du
     * début de cet épisode (reprise effacée, y compris après
     * résolution du fichier Internet Archive).
     */
    private void playEpisodeChoice(Channel seriesChannel,
                                   SeriesSeasons.Season season,
                                   List<Channel> seasonEpisodes,
                                   int pos, ListView episodeList,
                                   boolean choiceDone,
                                   boolean restart) {
        if (pos < 0 || pos >= seasonEpisodes.size()) return;
        Channel ep = seasonEpisodes.get(pos);
        if (alreadyOpening("episode:" + ep.key())) return;
        if (!ep.archiveId.isEmpty() && ep.url.isEmpty()) {
            // Épisode Internet Archive regroupé : fichier résolu au
            // clic seulement (métadonnées de cet item), puis lecture.
            Toast.makeText(this, "Ouverture de "
                    + SeriesSeasons.episodeLabel(ep, seriesChannel.name)
                    + "…", Toast.LENGTH_SHORT).show();
            loadArchiveFiles(ep, files -> {
                if (files.isEmpty()) {
                    showErrorDialog("Aucun fichier jouable",
                            "« " + ep.name + " » n'a pas de fichier "
                                    + "vidéo jouable sur Internet "
                                    + "Archive. Essaie un autre épisode.");
                    return;
                }
                Channel chosen = null;
                for (Channel file : files) {
                    if (SeriesSeasons.seasonOf(file)
                                    == SeriesSeasons.seasonOf(ep)
                            && SeriesSeasons.episodeOf(file)
                                    == SeriesSeasons.episodeOf(ep)
                            && SeriesSeasons.episodeOf(ep) > 0) {
                        chosen = file;
                        break;
                    }
                }
                if (chosen == null && files.size() == 1) {
                    chosen = files.get(0);
                }
                if (chosen == null) {
                    // Item multi-fichiers sans correspondance claire :
                    // choix des parties/épisodes de cet item.
                    showEpisodePicker(seriesChannel, files);
                    return;
                }
                // La progression est portée par le fichier
                // résolu, pas par le placeholder : dialogue ici.
                long offer = choiceDone ? 0
                        : resumeOfferPosition(chosen);
                final Channel resolved = chosen;
                if (offer > 0) {
                    showResumeChoiceDialog(
                            SeriesSeasons.episodeLabel(
                                    resolved, seriesChannel.name),
                            ResumeChoice.seriesResumeLabel(
                                    SeriesSeasons.seasonOf(resolved),
                                    SeriesSeasons.episodeOf(resolved),
                                    offer),
                            episodeBeginningLabel(seriesChannel),
                            () -> launchResolvedEpisode(
                                    seriesChannel, season, resolved),
                            () -> {
                                store.clearProgress(resolved);
                                launchResolvedEpisode(
                                        seriesChannel, season, resolved);
                            });
                    return;
                }
                if (restart) store.clearProgress(chosen);
                launchResolvedEpisode(seriesChannel, season, chosen);
            });
            return;
        }
        if (stalkerUnresolved(ep)) {
            resolveStalkerThen(ep, () -> playEpisodeChoice(
                    seriesChannel, season, seasonEpisodes, pos,
                    episodeList, true, restart));
            return;
        }
        if (!playableUrl(ep.url)) {
            showErrorDialog("Flux indisponible",
                    "Cet épisode n'a pas de lien de lecture "
                            + "utilisable dans ta source.");
            return;
        }
        long offer = choiceDone ? 0 : resumeOfferPosition(ep);
        if (offer > 0) {
            Store.Entry entry = store.recentEntry(ep);
            int epSeason = SeriesSeasons.seasonOf(ep);
            int epNumber = SeriesSeasons.episodeOf(ep);
            if (entry != null && epNumber <= 0) {
                epSeason = entry.season;
                epNumber = entry.episode;
            }
            showResumeChoiceDialog(
                    SeriesSeasons.episodeLabel(ep, seriesChannel.name),
                    ResumeChoice.seriesResumeLabel(
                            epSeason, epNumber, offer),
                    episodeBeginningLabel(seriesChannel),
                    () -> playEpisodeChoice(seriesChannel, season,
                            seasonEpisodes, pos, episodeList,
                            true, false),
                    () -> playEpisodeChoice(seriesChannel, season,
                            seasonEpisodes, pos, episodeList,
                            true, true));
            return;
        }
        if (restart) store.clearProgress(ep);
        lastSeriesKey = seriesChannel.key();
        lastSeasonNumber = season.number;
        if (episodeList != null) {
            lastEpisodeScrollPos = episodeList.getFirstVisiblePosition();
            View first = episodeList.getChildAt(0);
            lastEpisodeScrollTop = first == null ? 0 : first.getTop();
        }
        Toast.makeText(this, "Ouverture de "
                + SeriesSeasons.episodeLabel(ep, seriesChannel.name) + "…",
                Toast.LENGTH_SHORT).show();
        PlaylistHolder.parentChannel = seriesChannel;
        PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(seasonEpisodes);
        PlaylistHolder.index = pos;
        store.addRecent(ep, seriesChannel);
        cancelCatalogLoadForPlayback();
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    private String episodeBeginningLabel(Channel seriesChannel) {
        return Library.isSeriesContainer(seriesChannel)
                ? ResumeChoice.episodeBeginningLabel()
                : ResumeChoice.filmBeginningLabel();
    }

    private void launchResolvedEpisode(Channel seriesChannel,
                                       SeriesSeasons.Season season,
                                       Channel chosen) {
        lastSeriesKey = seriesChannel.key();
        lastSeasonNumber = season.number;
        PlaylistHolder.parentChannel = seriesChannel;
        PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(
                java.util.Collections.singletonList(chosen));
        PlaylistHolder.index = 0;
        store.addRecent(chosen, seriesChannel);
        cancelCatalogLoadForPlayback();
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    /**
     * Replay d'une chaîne : programmes passés du fournisseur Xtream
     * (get_simple_data_table), sinon EPG XMLTV déjà chargé, sinon
     * créneaux génériques pour le catchup M3U. Message clair si le
     * fournisseur ne propose rien.
     */
    private void showReplayDialog(Channel channel) {
        stopPreview();
        if (!channel.hasReplay()) {
            showErrorDialog("Replay",
                    "Le replay n'est pas proposé pour cette chaîne "
                            + "par ta source.");
            return;
        }
        if (active != null && "xtream".equals(active.type)
                && channel.archiveDays > 0) {
            final Source source = active;
            setLoading(true, "Chargement du replay…");
            executeIo(() -> {
                List<XtreamClient.ReplayItem> items = new ArrayList<>();
                try {
                    items = XtreamClient.loadReplayListings(source, channel);
                } catch (Throwable ignored) {
                    items = new ArrayList<>();
                }
                final List<XtreamClient.ReplayItem> loaded = items;
                runOnUiThread(() -> {
                    setLoading(false, "");
                    if (!loaded.isEmpty()) {
                        showReplayPickerXtream(source, channel, loaded);
                    } else {
                        showReplayFromEpgOrSlots(channel);
                    }
                });
            });
            return;
        }
        showReplayFromEpgOrSlots(channel);
    }

    private void showReplayPickerXtream(Source source, Channel channel,
                                        List<XtreamClient.ReplayItem> items) {
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                "EEE dd/MM HH:mm", java.util.Locale.FRENCH);
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            XtreamClient.ReplayItem item = items.get(i);
            labels[i] = fmt.format(new java.util.Date(item.startMs))
                    + " — " + item.title;
        }
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Replay — " + channel.name)
                .setItems(labels, (dialog, which) -> {
                    XtreamClient.ReplayItem item = items.get(which);
                    int durationMin = (int) Math.max(1,
                            (item.stopMs - item.startMs) / 60000);
                    Channel replay = copyForReplay(channel,
                            item.title + " (replay)");
                    replay.url = XtreamUrls.timeshiftUrl(source.server,
                            source.username, source.password,
                            durationMin, item.startMs, channel.streamId);
                    playSingle(replay);
                })
                .setNegativeButton("Fermer", null));
    }

    private void showReplayFromEpgOrSlots(Channel channel) {
        List<Epg.Programme> past = epg == null
                ? new ArrayList<>()
                : epg.pastProgrammes(channel.tvgId, channel.replayDays());
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(
                "EEE dd/MM HH:mm", java.util.Locale.FRENCH);
        if (!past.isEmpty()) {
            String[] labels = new String[past.size()];
            for (int i = 0; i < past.size(); i++) {
                labels[i] = fmt.format(new java.util.Date(past.get(i).start))
                        + " — " + past.get(i).title;
            }
            showItemsDialog(new AlertDialog.Builder(this)
                    .setTitle("Replay — " + channel.name)
                    .setItems(labels, (dialog, which) -> {
                        Epg.Programme p = past.get(which);
                        long duration = p.stop > p.start
                                ? p.stop - p.start : 3600000;
                        playCatchup(channel, p.title + " (replay)",
                                p.start, duration);
                    })
                    .setNegativeButton("Fermer", null));
            return;
        }
        // Pas d'EPG exploitable : créneaux génériques si gabarit M3U.
        if (channel.catchupSource != null && !channel.catchupSource.isEmpty()
                || channel.catchupDays > 0) {
            String[] labels = {"Il y a 1 heure (2 h de lecture)",
                    "Il y a 3 heures (2 h de lecture)",
                    "Il y a 6 heures (2 h de lecture)",
                    "Il y a 12 heures (2 h de lecture)",
                    "Il y a 24 heures (2 h de lecture)"};
            long[] offsetsH = {1, 3, 6, 12, 24};
            showItemsDialog(new AlertDialog.Builder(this)
                    .setTitle("Replay — " + channel.name)
                    .setItems(labels, (dialog, which) -> {
                        long start = System.currentTimeMillis()
                                - offsetsH[which] * 3600000L;
                        playCatchup(channel, channel.name + " (replay)",
                                start, 2L * 3600000);
                    })
                    .setNegativeButton("Fermer", null));
            return;
        }
        showErrorDialog("Replay",
                "Aucun programme passé n'est proposé pour cette chaîne "
                        + "par ta source (guide absent ou archive vide).");
    }

    private void playCatchup(Channel channel, String title,
                             long startMs, long durationMs) {
        String url = "";
        if (active != null && "xtream".equals(active.type)
                && channel.archiveDays > 0) {
            url = XtreamUrls.timeshiftUrl(active.server, active.username,
                    active.password,
                    (int) Math.max(1, durationMs / 60000),
                    startMs, channel.streamId);
        } else {
            url = Catchup.catchupUrl(channel, startMs, durationMs,
                    System.currentTimeMillis());
        }
        if (url == null || url.isEmpty()) {
            showErrorDialog("Replay",
                    "Le replay n'est pas disponible pour cette chaîne "
                            + "avec ta source.");
            return;
        }
        Channel replay = copyForReplay(channel, title);
        replay.url = url;
        playSingle(replay);
    }

    private Channel copyForReplay(Channel channel, String title) {
        Channel replay = new Channel();
        replay.name = title;
        replay.logo = channel.logo;
        replay.group = channel.group;
        replay.tvgId = channel.tvgId;
        replay.sourceId = channel.sourceId;
        replay.vod = true;
        // URL catchup unique : ni favori, ni récent, ni reprise.
        replay.transientPlayback = true;
        return replay;
    }

    private void playSingle(Channel channel) {
        if (!playableUrl(channel.url)) {
            showErrorDialog("Flux indisponible",
                    "Aucun lien de lecture utilisable pour « "
                            + channel.name + " » avec ta source.");
            return;
        }
        if (alreadyOpening("single:" + channel.name)) return;
        Toast.makeText(this, "Ouverture de " + channel.name + "…",
                Toast.LENGTH_SHORT).show();
        List<Channel> single = new ArrayList<>();
        single.add(channel);
        PlaylistHolder.parentChannel = null;
        PlaylistHolder.source = active;
            PlaylistHolder.channels = single;
        PlaylistHolder.index = 0;
        cancelCatalogLoadForPlayback();
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }


    // ---- EPG fiable (1.6.43) : planification bornée ----

    private void cancelScheduledEpg() {
        if (epgScheduledTask != null) {
            epgHandler.removeCallbacks(epgScheduledTask);
            epgScheduledTask = null;
        }
    }

    /** Réinitialise l'état EPG pour une source (bascule,
     *  nouveau catalogue réseau) : report annulé, aucun
     *  état hérité de l'ancienne source. */
    private void resetEpgState(String sourceId, String reason) {
        cancelScheduledEpg();
        epgState = EpgLoadPolicy.ABSENT;
        epgStateSourceId = sourceId == null ? "" : sourceId;
        epgDeferAttempts = 0;
        epgLoadInFlight = false;
        epgDiscoveredUrl = "";
        journalCatalog("epg etat=absent raison=" + reason);
    }

    private boolean epgLoadedForActive() {
        return epg != null && !epg.isEmpty() && active != null
                && active.id.equals(epgStateSourceId);
    }

    /** Libellé d'état guide pour titres/cellules vides. */
    private String epgStatusLabel() {
        if (epg != null && !epg.isEmpty()) return "";
        return EpgLoadPolicy.stateLabel(epgState);
    }

    private String epgEmptyChannelLabel() {
        String label = epgStatusLabel();
        return label.isEmpty()
                ? "Guide indisponible pour cette chaîne"
                : label;
    }

    /**
     * Planifie le chargement EPG si absent (ou échec sur
     * demande explicite). Dédoublonné : déjà chargé, en
     * cours ou planifié = rien. Appelé à la fin du
     * catalogue (réseau ET cache seul), catalogue en
     * mémoire, reprise premier plan, ouverture du guide.
     */
    private void ensureEpgLoaded(String reason,
                                 boolean explicitRetry,
                                 long delayMs) {
        if (active == null || live.isEmpty()) return;
        if (!active.id.equals(epgStateSourceId)) {
            resetEpgState(active.id, "source");
        }
        if (epgLoadedForActive()) {
            epgState = EpgLoadPolicy.LOADED;
            return;
        }
        if (epgLoadInFlight || epgScheduledTask != null) return;
        if (!EpgLoadPolicy.canSchedule(epgState, explicitRetry)) {
            return;
        }
        scheduleEpgLoad(reason, delayMs);
    }

    private void scheduleEpgLoad(String reason, long delayMs) {
        final Source source = active;
        if (source == null) return;
        cancelScheduledEpg();
        epgState = EpgLoadPolicy.SCHEDULED;
        epgStateSourceId = source.id;
        journalCatalog("epg planifie raison=" + reason
                + " delai_ms=" + Math.max(0L, delayMs)
                + " tentative=" + epgDeferAttempts);
        epgScheduledTask = () -> runScheduledEpg(source, reason);
        epgHandler.postDelayed(epgScheduledTask,
                Math.max(0L, delayMs));
    }

    /**
     * Échéance EPG : si les conditions bloquent (arrière-
     * plan, catalogue, réseau occupé, aperçu en lecture,
     * refroidissement), REPLANIFIER avec backoff borné au
     * lieu d'abandonner. Arrière-plan/pause ne consomme pas
     * les tentatives. Après MAX_AUTO_ATTEMPTS reports :
     * état échec visible, bouton Réessayer dans le guide.
     * Jamais de requête pendant lecture/aperçu (1
     * connexion) ni pendant le catalogue.
     */
    private void runScheduledEpg(Source source, String reason) {
        epgScheduledTask = null;
        if (active == null || !source.id.equals(active.id)) {
            journalCatalog("epg annule raison=source-changee");
            return;
        }
        if (epgLoadedForActive()) {
            epgState = EpgLoadPolicy.LOADED;
            return;
        }
        if (live.isEmpty()) {
            epgState = EpgLoadPolicy.ABSENT;
            return;
        }
        long cooldown = sessionCooldownRemainingMs(source);
        String defer = EpgLoadPolicy.deferReason(
                activityResumed, loadGate.isBlocking(),
                loadGate.isBackground(),
                networkLoadsInFlight.get() > 0,
                previewPlayer != null && previewPlayer.isPlaying(),
                cooldown);
        if (!defer.isEmpty()) {
            if ("arriere-plan".equals(defer)) {
                journalCatalog("epg differe raison=arriere-plan"
                        + " replanifie=oui");
                scheduleEpgLoad("reprise", 60_000L);
                return;
            }
            epgDeferAttempts++;
            if (!EpgLoadPolicy.canAutoRetry(epgDeferAttempts)) {
                epgState = EpgLoadPolicy.FAILED;
                journalCatalog("epg echec"
                        + " raison=reports-epuises derniere="
                        + defer + " tentatives="
                        + epgDeferAttempts);
                refreshOpenGuideDialog();
                return;
            }
            long delay = EpgLoadPolicy.deferDelayMs(
                    epgDeferAttempts);
            if ("refroidissement".equals(defer)) {
                delay = Math.max(delay,
                        Math.min(cooldown + 1_000L, 300_000L));
            }
            journalCatalog("epg differe raison=" + defer
                    + " tentative=" + epgDeferAttempts
                    + " prochain_ms=" + delay);
            scheduleEpgLoad("report", delay);
            return;
        }
        epgState = EpgLoadPolicy.LOADING;
        epgLoadInFlight = true;
        epgLastAttemptMs = System.currentTimeMillis();
        journalCatalog("epg chargement raison=" + reason
                + " direct=" + live.size());
        final java.util.List<Channel> liveSnapshot =
                new ArrayList<>(live);
        final String discovered = epgDiscoveredUrl;
        boolean started = executeEpgIo(() -> loadEpg(source,
                liveSnapshot, new ArrayList<>(), "", discovered));
        if (!started) {
            epgLoadInFlight = false;
            epgState = EpgLoadPolicy.FAILED;
            journalCatalog("epg echec raison=fil-refuse");
            refreshOpenGuideDialog();
        }
    }

    /**
     * Ouverture du guide : déclencher si absent, réessayer
     * après échec (throttlé). Si l'aperçu joue, le couper :
     * l'utilisateur demande le guide, le flux d'aperçu
     * derrière le dialogue bloquerait l'EPG indéfiniment
     * sur panneau à 1 connexion.
     */
    private void triggerEpgOnGuideOpen() {
        if (active == null || live.isEmpty()) return;
        if (!active.id.equals(epgStateSourceId)) {
            resetEpgState(active.id, "source");
        }
        if (!EpgLoadPolicy.triggerOnGuideOpen(epgState,
                epgLastAttemptMs, System.currentTimeMillis())) {
            return;
        }
        if (epgState == EpgLoadPolicy.FAILED) {
            epgDeferAttempts = 0;
        }
        if (previewPlayer != null && previewPlayer.isPlaying()) {
            stopPreview();
            journalCatalog("epg apercu-coupe raison=guide");
        }
        ensureEpgLoaded("ouverture-guide", true,
                EpgLoadPolicy.GUIDE_DELAY_MS);
    }

    /** Bouton Réessayer du guide : repart de zéro, borné. */
    private void retryEpgFromGuide() {
        epgDeferAttempts = 0;
        epgLastAttemptMs = 0L;
        if (epgState == EpgLoadPolicy.FAILED
                || epgState == EpgLoadPolicy.UNAVAILABLE) {
            epgState = EpgLoadPolicy.ABSENT;
        }
        if (previewPlayer != null && previewPlayer.isPlaying()) {
            stopPreview();
        }
        ensureEpgLoaded("guide-reessayer", true,
                EpgLoadPolicy.GUIDE_DELAY_MS);
        Toast.makeText(this, "Chargement du guide…",
                Toast.LENGTH_SHORT).show();
    }

    /** Dialogue guide ouvert : rafraîchir à l'arrivée EPG. */
    private void registerOpenGuideDialog(AlertDialog dialog,
                                         String kind,
                                         Channel channel) {
        openGuideDialog = dialog;
        openGuideKind = kind;
        openGuideChannel = channel;
        openGuideAwaitingEpg = epg == null || epg.isEmpty();
        if (dialog != null) {
            dialog.setOnDismissListener(d -> {
                if (openGuideDialog == dialog) {
                    openGuideDialog = null;
                    openGuideKind = "";
                    openGuideChannel = null;
                    openGuideAwaitingEpg = false;
                }
            });
        }
    }

    private void refreshOpenGuideDialog() {
        if (!openGuideAwaitingEpg) return;
        AlertDialog dialog = openGuideDialog;
        if (dialog == null || !dialog.isShowing()) {
            openGuideAwaitingEpg = false;
            return;
        }
        openGuideAwaitingEpg = false;
        String kind = openGuideKind;
        Channel channel = openGuideChannel;
        dialog.dismiss();
        if ("grille".equals(kind)) {
            showGuideGridDialog();
        } else if ("maintenant".equals(kind)) {
            showGuideNowNextDialog();
        } else if ("chaine".equals(kind) && channel != null) {
            showChannelGuide(channel);
        }
    }

    /**
     * Guide découvert dans l'en-tête M3U : le mémoriser
     * dans le champ EPG de la source (chiffré au repos,
     * comme les identifiants) s'il est vide, pour que la
     * réouverture sur cache seul retrouve le guide sans
     * re-télécharger la playlist. Jamais d'écrasement
     * d'une adresse saisie par l'utilisateur, jamais
     * journalisé.
     */
    private void rememberDiscoveredEpgUrl(Source source,
                                          String discovered) {
        if (source == null || store == null
                || discovered == null) {
            return;
        }
        String url = discovered.trim();
        if (url.isEmpty() || url.length() > 4096
                || !(url.startsWith("http://")
                        || url.startsWith("https://"))) {
            return;
        }
        if (source.epgUrl != null
                && !source.epgUrl.trim().isEmpty()) {
            return;
        }
        if ("xtream".equals(source.type)
                || StalkerProtocol.TYPE.equals(source.type)) {
            return;
        }
        source.epgUrl = url;
        try {
            store.saveSources(sources);
            journalCatalog("epg guide-decouvert memorise=oui");
        } catch (Throwable ignored) {
            // Mémoire seule suffira pour cette session.
        }
    }

    /**
     * EPG best-effort, asynchrone séparé et non fatal
     * (1.6.25) : fil dédié basse priorité (epgIo), après le
     * catalogue seulement — les chaînes sont utilisables
     * avant, pendant et après, la recherche n'est jamais
     * concurrencée. Délai total 60 s, volume décompressé
     * borné 256 Mio, lecture sans données 15 s, annulation
     * au changement de source (génération), instantanés
     * partiels appliqués au fil de l'eau (simple
     * notifyDataSetChanged, jamais refreshList complet),
     * arrêt dès couverture en-cours+suivant complète (hors
     * replay), cache mémoire 30 min par source/guide.
     * Échec = message discret, chaînes inchangées.
     * Avant : 180 s / 1 Gio sur le pool catalogue partagé,
     * aucun partiel, refresh complet à la fin.
     */
    private void loadEpg(Source source, List<Channel> loadedLive,
                         List<Channel> loadedVod, String loadWarning,
                         String discoveredEpgUrl) {
        // 1.6.33 : EPG sous le verrou fournisseur global.
        try {
            CatalogFetch.runExclusive(null, () -> {
                loadEpgInternal(source, loadedLive, loadedVod,
                        loadWarning, discoveredEpgUrl);
                return null;
            });
        } catch (Throwable t) {
            // EPG best-effort, jamais fatal, mais état échec
            // visible + Réessayer au lieu d'un silence.
            final int generation = epgGeneration.get();
            runOnUiThread(() -> applyEpg(generation, source,
                    null, "Guide en échec ("
                            + EpgLoadPolicy.errorType(t)
                            + ") — Réessayer dans le guide.",
                    EpgLoadPolicy.FAILED));
        }
    }

    private void loadEpgInternal(Source source,
                         List<Channel> loadedLive,
                         List<Channel> loadedVod, String loadWarning,
                         String discoveredEpgUrl) {
        if (loadGate.isBlocking()) {
            // Un réessai Films/Séries a commencé entre la
            // planification et l'exécution : replanifier
            // borné, ne jamais perdre la demande.
            runOnUiThread(() -> {
                epgLoadInFlight = false;
                if (active != null
                        && source.id.equals(active.id)) {
                    epgDeferAttempts++;
                    scheduleEpgLoad("catalogue",
                            EpgLoadPolicy.deferDelayMs(
                                    epgDeferAttempts));
                }
            });
            return;
        }
        final int generation = epgGeneration.incrementAndGet();
        if (StalkerProtocol.TYPE.equals(source.type)
                && source.xtreamEpg
                && !stalkerBlockedOnPhone()) {
            // EPG du portail (get_epg_info), best-effort.
            try {
                Epg loaded = StalkerClient.loadEpg(source);
                runOnUiThread(() -> applyEpg(generation, source,
                        loaded.isEmpty() ? null : loaded,
                        loaded.isEmpty()
                                ? "Guide non fourni par le "
                                        + "portail — les chaînes "
                                        + "restent utilisables."
                                : null,
                        loaded.isEmpty()
                                ? EpgLoadPolicy.UNAVAILABLE
                                : EpgLoadPolicy.LOADED));
            } catch (Throwable t) {
                journalCatalog("epg echec type="
                        + EpgLoadPolicy.errorType(t));
                runOnUiThread(() -> applyEpg(generation, source,
                        null, "Guide en échec ("
                                + EpgLoadPolicy.errorType(t)
                                + ") — Réessayer dans le guide.",
                        EpgLoadPolicy.FAILED));
            }
            return;
        }
        String epgUrl = null;
        String epgAuth = null;
        if ("xtream".equals(source.type) && source.xtreamEpg) {
            epgUrl = XtreamUrls.epgUrl(source.server, source.username, source.password);
        } else if (source.epgUrl != null && !source.epgUrl.trim().isEmpty()) {
            epgUrl = source.epgUrl.trim();
            // Identifiants M3U envoyés au guide seulement si c'est le
            // même hôte que la playlist saisie (jamais à un tiers).
            if (SourceCredentials.sameHost(epgUrl, source.m3uUrl)) {
                epgAuth = SourceCredentials.basicAuthHeaderFor(
                        epgUrl, source.useCredentials,
                        source.username, source.password);
            }
        } else if (discoveredEpgUrl != null
                && !discoveredEpgUrl.trim().isEmpty()) {
            // Guide déclaré dans l'en-tête M3U (#EXTM3U x-tvg-url),
            // notamment pour la source gratuite fusionnée.
            epgUrl = discoveredEpgUrl.trim();
        }
        if (epgUrl == null) {
            // Aucun guide déclaré (EPG désactivé, M3U sans
            // x-tvg-url ni adresse saisie) : état honnête
            // distinct de chargement/échec, pas de silence.
            journalCatalog("epg indisponible"
                    + " raison=aucun-guide-declare");
            runOnUiThread(() -> applyEpg(generation, source,
                    null, "Guide non fourni par la source — "
                            + "les chaînes restent utilisables.",
                    EpgLoadPolicy.UNAVAILABLE));
            return;
        }

        Set<String> wantedIds = new LinkedHashSet<>();
        // 1.6.41 guide TV : programmes passés + futurs bornés
        // (Epg plafonne), donc pas d'arrêt anticipé
        // en-cours/suivant. Même fil dédié basse priorité,
        // même délai total, instantanés partiels : les chaînes
        // restent utilisables pendant tout le parsing.
        boolean needPast = true;
        for (Channel c : loadedLive) {
            if (c.tvgId != null && !c.tvgId.trim().isEmpty()) {
                wantedIds.add(c.tvgId.trim());
            }
        }
        if (wantedIds.isEmpty()) {
            // Aucun tvg-id : le guide ne pourrait rien afficher,
            // inutile de télécharger un XMLTV potentiellement
            // énorme. Message discret, chaînes utilisables.
            journalCatalog("epg indisponible"
                    + " raison=aucun-identifiant-chaine");
            runOnUiThread(() -> applyEpg(generation, source,
                    null, "Guide non fourni par la source "
                            + "(aucun identifiant de chaîne) — "
                            + "les chaînes restent utilisables.",
                    EpgLoadPolicy.UNAVAILABLE));
            return;
        }
        // Cache mémoire : réouverture/actualisation même
        // source dans les 30 min sans re-télécharger le guide.
        final String cacheKey = epgCacheKeyFor(source.id, epgUrl);
        Epg cached = null;
        synchronized (this) {
            if (cacheKey.equals(epgCacheKey)
                    && epgCacheValue != null
                    && System.currentTimeMillis() - epgCacheAtMs
                            < EPG_CACHE_TTL_MS) {
                cached = epgCacheValue;
            }
        }
        if (cached != null && !cached.isEmpty()) {
            final Epg fromCache = cached;
            journalCatalog("epg charge source=cache-memoire"
                    + " chaines=" + fromCache.channelCount());
            runOnUiThread(() -> applyEpg(generation, source,
                    fromCache, null, EpgLoadPolicy.LOADED));
            return;
        }
        final long deadline = System.currentTimeMillis()
                + EPG_TIMEOUT_MS;
        final java.util.concurrent.atomic.AtomicReference<Epg>
                lastPartial =
                new java.util.concurrent.atomic.AtomicReference<>();
        try (Net.Response response = Net.open(epgUrl, epgAuth,
                CatalogFetch.CONNECT_TIMEOUT_MS, 15_000)) {
            Epg loadedEpg = Epg.parse(
                    new java.io.BufferedReader(
                            new java.io.InputStreamReader(
                                    Net.bounded(
                                            CatalogFetch.deadlineStream(
                                                    response.stream,
                                                    deadline),
                                            EPG_MAX_BYTES),
                                    java.nio.charset.StandardCharsets
                                            .UTF_8), 32768),
                    wantedIds, System.currentTimeMillis(), deadline,
                    () -> generation != epgGeneration.get(),
                    needPast,
                    snapshot -> {
                        lastPartial.set(snapshot);
                        if (!snapshot.isEmpty()) {
                            runOnUiThread(() -> applyEpg(
                                    generation, source, snapshot,
                                    null, EpgLoadPolicy.LOADING));
                        }
                    });
            if (loadedEpg.cancelled
                    || generation != epgGeneration.get()) {
                // Source quittée : rien à appliquer, mais ne
                // pas laisser un état chargement fantôme.
                runOnUiThread(() -> {
                    if (active != null
                            && source.id.equals(active.id)
                            && epgState
                                    == EpgLoadPolicy.LOADING) {
                        epgLoadInFlight = false;
                        epgState = EpgLoadPolicy.ABSENT;
                    }
                });
                return;
            }
            if (!loadedEpg.isEmpty()) {
                synchronized (this) {
                    epgCacheKey = cacheKey;
                    epgCacheValue = loadedEpg;
                    epgCacheAtMs = System.currentTimeMillis();
                }
            }
            String note = loadedEpg.isEmpty()
                    ? "Guide téléchargé mais aucun programme "
                            + "pour tes chaînes — les chaînes "
                            + "restent utilisables."
                    : loadedEpg.truncated
                            ? "Guide des programmes partiel "
                                    + "(très volumineux) — les "
                                    + "chaînes restent utilisables."
                            : null;
            journalCatalog("epg charge chaines="
                    + loadedEpg.channelCount()
                    + " programmes-scannes=" + loadedEpg.scanned
                    + " tronque=" + (loadedEpg.truncated
                            ? "oui" : "non"));
            runOnUiThread(() -> applyEpg(generation, source,
                    loadedEpg.isEmpty() ? null : loadedEpg, note,
                    loadedEpg.isEmpty()
                            ? EpgLoadPolicy.UNAVAILABLE
                            : EpgLoadPolicy.LOADED));
        } catch (Throwable t) {
            // Réseau, délai, volume, mémoire… : jamais fatal.
            // Un partiel déjà reçu reste affiché.
            Epg partial = lastPartial.get();
            if (partial != null && !partial.isEmpty()
                    && generation == epgGeneration.get()) {
                synchronized (this) {
                    epgCacheKey = cacheKey;
                    epgCacheValue = partial;
                    epgCacheAtMs = System.currentTimeMillis();
                }
                journalCatalog("epg partiel chaines="
                        + partial.channelCount() + " type="
                        + EpgLoadPolicy.errorType(t));
                runOnUiThread(() -> applyEpg(generation, source,
                        partial, "Guide des programmes partiel — "
                                + "les chaînes restent "
                                + "utilisables.",
                        EpgLoadPolicy.LOADED));
            } else {
                journalCatalog("epg echec type="
                        + EpgLoadPolicy.errorType(t));
                runOnUiThread(() -> applyEpg(generation, source,
                        null, "Guide en échec ("
                                + EpgLoadPolicy.errorType(t)
                                + ") — Réessayer dans le guide.",
                        EpgLoadPolicy.FAILED));
            }
        }
    }

    /** Clé cache EPG : source + empreinte du guide (jamais
     *  l'URL, qui peut contenir des identifiants). */
    private static String epgCacheKeyFor(String sourceId,
                                         String epgUrl) {
        try {
            byte[] hash = java.security.MessageDigest
                    .getInstance("SHA-256").digest(epgUrl.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(sourceId);
            sb.append('|');
            for (int i = 0; i < 8 && i < hash.length; i++) {
                sb.append(String.format(java.util.Locale.ROOT,
                        "%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return sourceId + "|" + epgUrl.hashCode();
        }
    }

    /**
     * Application EPG sur le fil principal : simple
     * rafraîchissement des lignes visibles + aperçu, aucun
     * re-filtrage/re-tri, aucun vol de focus/scroll.
     * {@code value} null = guide indisponible (message
     * discret seulement, liste inchangée).
     */
    private void applyEpg(int generation, Source source,
                          Epg value, String note, int state) {
        if (generation != epgGeneration.get() || active == null
                || !source.id.equals(active.id)) {
            return;
        }
        epgState = state;
        epgStateSourceId = source.id;
        epgLoadInFlight = state == EpgLoadPolicy.LOADING;
        if (state == EpgLoadPolicy.LOADED) {
            epgDeferAttempts = 0;
        }
        if (value != null) {
            epg = value;
            // Pendant un catalogue bloquant, garder la valeur
            // et l'état sans churn UI derrière l'overlay.
            if (!loadGate.isBlocking()) {
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
                if (previewChannel != null
                        && previewStatus != null) {
                    showPreviewInfo(previewChannel,
                            String.valueOf(
                                    previewStatus.getText()));
                }
            }
        }
        if (note != null && statusView != null) {
            statusView.setText(note);
            syncPhoneStatusVisibility();
        }
        // Guide ouvert en attente : le mettre à jour dès
        // l'arrivée (partiel compris) ou l'état terminal.
        if (value != null
                || state == EpgLoadPolicy.FAILED
                || state == EpgLoadPolicy.UNAVAILABLE) {
            refreshOpenGuideDialog();
        }
    }

    /** Détail d'échec catalogue sanitisé, ou texte de repli. */
    private String catalogErrorText(Throwable e, String fallback) {
        if (e instanceof CatalogFetch.FailureException
                || e instanceof CatalogFetch.NonRetryableException) {
            return e.getMessage();
        }
        return fallback;
    }

    /** Message d'erreur en français, sans jamais exposer d'URL ni d'identifiants. */
    private String friendlyError(Exception e) {
        if (e instanceof CatalogFetch.FailureException
                || e instanceof CatalogFetch.NonRetryableException) {
            // Message déjà sanitisé : section, étape, essais, durée.
            return e.getMessage();
        }
        if (e instanceof Net.HttpException) {
            return "Le serveur a répondu HTTP "
                    + ((Net.HttpException) e).code
                    + ". Vérifie l'adresse et tes identifiants.";
        }
        if (e instanceof UnknownHostException) {
            return "Serveur introuvable. Vérifie l'adresse du serveur et ta connexion internet.";
        }
        if (e instanceof SocketTimeoutException) {
            return "Le serveur ne répond pas (délai dépassé). Réessaie plus tard.";
        }
        if (e instanceof SSLException) {
            return "Problème de certificat HTTPS du serveur. "
                    + "Si ton fournisseur ne propose que du http, utilise l'adresse http qu'il t'a donnée.";
        }
        String msg = e.getMessage();
        if (msg != null && msg.startsWith("HTTP ")) {
            return "Le serveur a répondu " + msg + ". Vérifie l'adresse et tes identifiants.";
        }
        if (msg != null && (msg.contains("Xtream") || msg.contains("Identifiants")
                || msg.contains("Compte") || msg.contains("trop volumineu")
                || msg.contains("Source gratuite"))) {
            return msg;
        }
        return "Échec du chargement. Vérifie ta connexion, l'adresse de la source "
                + "et, pour Xtream, tes identifiants.";
    }

    private void showErrorDialog(String title, String message) {
        showStyledDialog(new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null));
    }

    /**
     * Bouton « Source gratuite Donbonbon » : ajoute (une seule fois) ou
     * réactive la source gratuite fusionnée, sans saisie ni compte.
     * Id stable : aucun doublon, favoris conservés après suppression
     * puis ré-ajout.
     */
    private void activateFreeSource() {
        Source free = null;
        for (Source s : sources) {
            if (FreeSource.isFreeType(s.type)
                    || FreeSource.SOURCE_ID.equals(s.id)) {
                free = s;
                break;
            }
        }
        if (free == null) {
            free = new Source();
            free.id = FreeSource.SOURCE_ID;
            free.name = FreeSource.SOURCE_NAME;
            free.type = FreeSource.TYPE;
            sources.add(free);
            store.saveSources(sources);
        }
        active = free;
        store.setActiveSourceId(free.id);
        clearCatalogForSourceSwitch();
        emptyLayout.setVisibility(View.GONE);
        mainLayout.setVisibility(View.VISIBLE);
        setHeaderSource(free.displayLabel());
        tab = "direct";
        category = "";
        updateTabStyles();
        Toast.makeText(this, FreeSource.HONESTY_TEXT,
                Toast.LENGTH_LONG).show();
        loadActiveSource();
    }

    /**
     * Charge les playlists publiques de la source gratuite, une par
     * une, en flux borné. Échec d'une partie non fatal : les autres
     * s'affichent, avec un message indiquant la partie indisponible.
     * Échec total = exception claire en français.
     */
    private FreeSource.MergeResult loadFreeSourceParts(
            int generation, int maxAttempts)
            throws Exception {
        List<FreeSource.Part> parts = new ArrayList<>();
        int index = 0;
        boolean connected = false;
        long started = System.currentTimeMillis();
        for (FreeSource.Spec spec : FreeSource.SPECS) {
            index++;
            setLoading(true, "Chargement de la source gratuite : "
                    + spec.label + "…");
            // Chaque playlist publique est bornée et réessayée une
            // fois (1.6.9) : avant, une seule playlist muette
            // bloquait l'écran 60 s, et les 8 en séquence pouvaient
            // cumuler plusieurs minutes à 0 %. L'étape affiche la
            // partie en cours (n/8), les octets et les entrées.
            String stage = "source gratuite : " + spec.label
                    + " (" + index + "/" + FreeSource.SPECS.length + ")";
            try {
                M3uParser.Result r = CatalogFetch.withRetry(
                        "Direct", stage,
                        Math.max(1, Math.min(
                                CatalogFetch.MAX_ATTEMPTS_OPTIONAL,
                                maxAttempts)),
                        catalogLive[CatalogLoadProgress.DIRECT],
                        () -> !loadGate.isCurrent(generation),
                        catalogFetchListener, (attempt, max) -> {
                            CatalogFetch.LiveProgress live =
                                    catalogLive[
                                            CatalogLoadProgress.DIRECT];
                            live.beginStage(stage, attempt, max);
                            try (Net.Response response = Net.open(
                                    spec.url, null,
                                    CatalogFetch.CONNECT_TIMEOUT_MS,
                                    CatalogFetch.READ_TIMEOUT_MS)) {
                                live.attachStream(
                                        response.contentLength,
                                        response::bytesRead);
                                return M3uParser.parse(
                                        Net.bounded(
                                                CatalogFetch
                                                        .deadlineStream(
                                                                response.stream,
                                                                System.currentTimeMillis()
                                                                        + CatalogFetch.DEADLINE_LARGE_MS),
                                                64L * 1024 * 1024),
                                        live::setItems);
                            }
                        });
                parts.add(new FreeSource.Part(
                        spec, r.channels, r.epgUrl, r.truncated, false));
                if (!connected) {
                    // Étape 1 réussie : première playlist publique
                    // accessible, contenu réutilisé tel quel.
                    connected = true;
                    endConnectionPhase(new SourceConnection.Info(
                            "playlists publiques accessibles", 0));
                }
            } catch (CatalogFetch.CancelledException e) {
                throw e;
            } catch (Throwable t) {
                // Réseau, HTTP, taille, mémoire : partie indisponible,
                // jamais fatal pour les autres playlists. L'échec
                // est déjà journalisé (sanitisé) par l'écouteur.
                parts.add(FreeSource.Part.failure(spec));
            }
        }
        FreeSource.MergeResult merged = FreeSource.merge(parts);
        if (merged.channels.isEmpty()) {
            throw new SourceConnection.Failure(
                    SourceConnection.Category.UNREACHABLE,
                    "Connexion à la source impossible : aucune des "
                            + "playlists publiques de la source "
                            + "gratuite n'a répondu. Vérifie ta "
                            + "connexion et réessaie plus tard.",
                    -1, System.currentTimeMillis() - started, 1);
        }
        return merged;
    }

    // ------------------------------------------------ Mise à jour (1.6.1)

    /** Version installée lue depuis le package (ex. "1.6.1"). */
    private String installedVersionName() {
        try {
            String name = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) return name;
        } catch (Exception ignored) {
        }
        return "0.0.0";
    }

    /**
     * Vérifie la dernière release GitHub. Automatique (au lancement) :
     * au plus une fois par jour, échec silencieux, version refusée non
     * reproposée. Manuelle (bouton dans « Mes sources ») : toujours
     * tentée, résultat toujours affiché.
     */
    private void checkForUpdate(final boolean manual) {
        if (updateChecking) return;
        if (!manual && (loadGate.isBlocking()
                || loadGate.isBackground())) {
            // Pas de dialogue pendant l'écran bloquant : après.
            pendingUpdateCheck = true;
            return;
        }
        long now = System.currentTimeMillis();
        if (!manual && !UpdateChecker.autoCheckDue(
                store.lastUpdateCheckMs(), now)) {
            return;
        }
        updateChecking = true;
        if (!manual) store.setLastUpdateCheckMs(now);
        if (manual) {
            Toast.makeText(this, "Vérification des mises à jour…",
                    Toast.LENGTH_SHORT).show();
        }
        final String installed = installedVersionName();
        executeIo(() -> {
            UpdateChecker.Release release = null;
            Exception failure = null;
            try {
                String json = Net.getText(
                        UpdateChecker.LATEST_RELEASE_API, 512 * 1024,
                        CatalogFetch.CONNECT_TIMEOUT_MS, 15_000, null);
                release = UpdateChecker.parseReleaseJson(json);
                if (release == null) {
                    failure = new java.io.IOException("Réponse illisible");
                }
            } catch (Throwable e) {
                failure = e instanceof Exception
                        ? (Exception) e
                        : new java.io.IOException(
                                "vérification impossible");
                journalStartup("verification-maj", e);
            }
            final UpdateChecker.Release found = release;
            final Exception error = failure;
            runOnUiThread(() -> {
                updateChecking = false;
                if (isFinishing() || isDestroyed()) return;
                if (error != null || found == null) {
                    if (manual) {
                        showErrorDialog("Mise à jour",
                                "Impossible de vérifier les mises à jour "
                                        + "pour le moment. Vérifie ta "
                                        + "connexion internet et réessaie "
                                        + "plus tard.");
                    }
                    return; // automatique : silencieux
                }
                if (UpdateChecker.shouldPrompt(found.version, installed,
                        store.dismissedUpdateVersion(), manual)) {
                    showUpdateAvailableDialog(found, installed);
                } else if (manual) {
                    showStyledDialog(new AlertDialog.Builder(this)
                            .setTitle("Mise à jour")
                            .setMessage("Donbonbon TV est à jour "
                                    + "(version " + installed + ").")
                            .setPositiveButton("OK", null)
                            );
                }
            });
        });
    }

    private void showUpdateAvailableDialog(UpdateChecker.Release release,
                                           String installed) {
        String sizeText = release.size > 0
                ? " (" + String.format(java.util.Locale.FRANCE,
                        "%.1f Mo", release.size / 1048576.0) + ")"
                : "";
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Nouvelle version " + release.version + " disponible")
                .setMessage("Tu utilises la version " + installed + ".\n\n"
                        + "« Mettre à jour » télécharge la nouvelle version"
                        + sizeText + " puis ouvre l'installeur Android : "
                        + "l'installation se fait par-dessus, tes sources "
                        + "et favoris sont conservés.")
                .setPositiveButton("Mettre à jour",
                        (d, w) -> downloadUpdate(release))
                .setNegativeButton("Plus tard", (d, w) ->
                        store.setDismissedUpdateVersion(release.version))
                .create();
        dialog.setOnCancelListener(d ->
                store.setDismissedUpdateVersion(release.version));
        dialog.show();
        prepareDialogButtons(dialog, null);
    }

    /** Télécharge l'APK de la release dans le cache interne, avec progression. */
    private void downloadUpdate(UpdateChecker.Release release) {
        updateDownloadCancelled = false;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        TextView label = makeLabel(
                "Téléchargement de la version " + release.version + "…",
                15, TEXT);
        ProgressBar bar = new ProgressBar(
                this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        box.addView(label);
        box.addView(bar);
        AlertDialog progressDialog = new AlertDialog.Builder(this)
                .setTitle("Mise à jour")
                .setView(box)
                .setNegativeButton("Annuler",
                        (d, w) -> updateDownloadCancelled = true)
                .setCancelable(false)
                .create();
        progressDialog.show();
        prepareDialogButtons(progressDialog, null);

        executeIo(() -> {
            File apk = null;
            Exception failure = null;
            try {
                apk = downloadUpdateApk(release, percent ->
                        runOnUiThread(() -> {
                            bar.setProgress(percent);
                            label.setText("Téléchargement de la version "
                                    + release.version + "… " + percent + " %");
                        }));
            } catch (Throwable e) {
                failure = e instanceof Exception ? (Exception) e
                        : new java.io.IOException(
                                "téléchargement impossible");
                journalStartup("telechargement-maj", e);
            }
            final File downloaded = apk;
            final Exception error = failure;
            runOnUiThread(() -> {
                progressDialog.dismiss();
                if (isFinishing() || isDestroyed()) return;
                if (updateDownloadCancelled) {
                    Toast.makeText(this, "Téléchargement annulé",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (error != null || downloaded == null) {
                    showErrorDialog("Mise à jour",
                            "Le téléchargement de la mise à jour a échoué. "
                                    + "Vérifie ta connexion internet et "
                                    + "réessaie plus tard.");
                    return;
                }
                installUpdate(downloaded);
            });
        });
    }

    private interface ProgressListener {
        void onPercent(int percent);
    }

    /**
     * Téléchargement borné (100 Mio max) vers cache/updates/, taille
     * vérifiée quand l'API la donne, signature ZIP (PK) contrôlée.
     */
    private File downloadUpdateApk(UpdateChecker.Release release,
                                   ProgressListener progress) throws Exception {
        File dir = new File(getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("Cache indisponible");
        }
        File target = new File(dir, UpdateChecker.ASSET_NAME);
        File partial = new File(dir, UpdateChecker.ASSET_NAME + ".part");
        long total = release.size;
        long done = 0;
        int lastPercent = -1;
        try (Net.Response response = Net.open(release.downloadUrl);
             FileOutputStream out = new FileOutputStream(partial)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = response.stream.read(buf)) != -1) {
                if (updateDownloadCancelled) {
                    throw new java.io.IOException("Annulé");
                }
                done += n;
                if (done > 100L * 1024 * 1024) {
                    throw new java.io.IOException("Fichier trop volumineux");
                }
                out.write(buf, 0, n);
                if (total > 0) {
                    int percent = (int) Math.min(100, done * 100 / total);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        progress.onPercent(percent);
                    }
                }
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            partial.delete();
            throw e;
        }
        if (total > 0 && done != total) {
            //noinspection ResultOfMethodCallIgnored
            partial.delete();
            throw new java.io.IOException("Téléchargement incomplet");
        }
        try (java.io.FileInputStream in = new java.io.FileInputStream(partial)) {
            if (in.read() != 'P' || in.read() != 'K') {
                //noinspection ResultOfMethodCallIgnored
                partial.delete();
                throw new java.io.IOException("Fichier illisible");
            }
        }
        if (target.exists() && !target.delete()) {
            throw new java.io.IOException("Cache indisponible");
        }
        if (!partial.renameTo(target)) {
            throw new java.io.IOException("Cache indisponible");
        }
        progress.onPercent(100);
        return target;
    }

    /** Autorisation « installer des apps inconnues » (Android 8+). */
    private boolean canInstallPackages() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || getPackageManager().canRequestPackageInstalls();
    }

    private void installUpdate(File apk) {
        if (!canInstallPackages()) {
            pendingUpdateApk = apk;
            showStyledDialog(new AlertDialog.Builder(this)
                    .setTitle("Autorisation nécessaire")
                    .setMessage("Android doit autoriser Donbonbon TV à "
                            + "installer la mise à jour. Dans les réglages "
                            + "qui vont s'ouvrir, active « Autoriser "
                            + "depuis cette source », puis reviens ici : "
                            + "l'installation démarrera.")
                    .setPositiveButton("Ouvrir les réglages", (d, w) -> {
                        try {
                            startActivity(new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            showErrorDialog("Mise à jour",
                                    "Impossible d'ouvrir les réglages. "
                                            + "Autorise l'installation depuis "
                                            + "Donbonbon TV dans les réglages "
                                            + "Android, puis réessaie.");
                        }
                    })
                    .setNegativeButton("Plus tard",
                            (d, w) -> pendingUpdateApk = null)
                    );
            return;
        }
        launchUpdateInstaller(apk);
    }

    /** Ouvre l'installeur Android (confirmation utilisateur requise). */
    private void launchUpdateInstaller(File apk) {
        try {
            Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, "be.donbonbon.tv.fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri,
                    "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            showErrorDialog("Mise à jour",
                    "Impossible d'ouvrir l'installeur Android pour "
                            + "cette mise à jour.");
        }
    }

    private void showSourcesDialog() {
        stopPreview();
        List<String> labels = new ArrayList<>();
        // Bouton source gratuite aussi dans la gestion des sources.
        labels.add("＋ " + FreeSource.BUTTON_LABEL);
        for (Source s : sources) {
            labels.add((active != null && s.id.equals(active.id) ? "● " : "○ ") + s.displayLabel());
        }
        labels.add("⤓ Importer depuis USB/fichier…");
        labels.add(previewEnabled()
                ? "◉ Aperçu des chaînes : activé (toucher pour désactiver)"
                : "○ Aperçu des chaînes : désactivé (toucher pour activer)");
        labels.add("🛟 Connexion directe (secours, sans cache)");
        labels.add("⚠ Journal de connexion");
        if (new java.io.File(getFilesDir(), "crash.txt").exists()) {
            labels.add("⚠ Journal de plantage");
        }
        labels.add("⟳ Vérifier les mises à jour (version "
                + installedVersionName() + ")");
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Mes sources")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        activateFreeSource();
                        return;
                    }
                    if (which == labels.size() - 1) {
                        checkForUpdate(true);
                        return;
                    }
                    String chosen = labels.get(which);
                    if (chosen.startsWith("⤓")) {
                        showImportSourcePicker();
                        return;
                    }
                    if (chosen.contains("Aperçu des chaînes")) {
                        store.setPreviewEnabled(!previewEnabled());
                        stopPreview();
                        lastWideLayout = null;
                        refreshList();
                        Toast.makeText(this, previewEnabled()
                                ? "Aperçu activé" : "Aperçu désactivé",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (chosen.contains("Connexion directe")) {
                        startRescueConnection();
                        return;
                    }
                    if (chosen.contains("Journal de plantage")) {
                        showCrashJournal();
                        return;
                    }
                    if (chosen.contains("Journal de connexion")) {
                        showDiagnosticJournal();
                        return;
                    }
                    showSourceActionsDialog(sources.get(which - 1));
                })
                .setPositiveButton("Ajouter une source", (d, w) -> showAddSourceDialog())
                .setNeutralButton("Supprimer…", (d, w) -> showDeleteSourceDialog())
                .setNegativeButton("Fermer", null));
    }


    /** Texte du journal de connexion, sanitisé et exportable
     *  (1.6.31) : version, type d'appareil/source, étapes,
     *  durées, erreurs — jamais identifiant, URL complète
     *  ni MAC (DiagnosticLog). */
    private String diagnosticJournalText() {
        String text = "";
        try {
            java.io.File f = new java.io.File(getFilesDir(),
                    "catalogue.txt");
            if (f.isFile()) {
                text = new String(java.nio.file.Files
                        .readAllBytes(f.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) {}
        String device = isPhoneLayout() ? "smartphone"
                : isSafeStartup() ? "boîtier/TV ou appareil faible"
                : "tablette/autre";
        String type = active == null ? "-"
                : FreeSource.isFreeType(active.type)
                        ? "gratuit" : active.type;
        return DiagnosticLog.exportText(installedVersionName(),
                device, type, text);
    }

    /** Journal visible et exportable : lecture à l'écran,
     *  partage (texte) ou copie. Accessible depuis l'écran
     *  connexion, Mes sources et le dialogue d'échec. */
    private void showDiagnosticJournal() {
        final String text = diagnosticJournalText();
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(true);
        scroll.setFocusableInTouchMode(true);
        TextView view = makeLabel(text, 13, TEXT);
        view.setTextIsSelectable(true);
        view.setPadding(dp(20), dp(16), dp(20), dp(16));
        scroll.addView(view);
        AlertDialog journalDialog = showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Journal de connexion")
                .setView(scroll)
                .setPositiveButton("Partager / exporter",
                        (d, w) -> {
                            Intent send = new Intent(
                                    Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_SUBJECT,
                                    "Donbonbon TV — journal "
                                            + "de connexion");
                            send.putExtra(Intent.EXTRA_TEXT,
                                    text);
                            try {
                                startActivity(Intent
                                        .createChooser(send,
                                                "Exporter le "
                                                        + "journal"));
                            } catch (Throwable e) {
                                Toast.makeText(this,
                                        "Aucune application "
                                                + "de partage "
                                                + "disponible.",
                                        Toast.LENGTH_LONG)
                                        .show();
                            }
                        })
                .setNeutralButton("Copier", (d, w) -> {
                    android.content.ClipboardManager clipboard =
                            (android.content.ClipboardManager)
                                    getSystemService(
                                            CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(
                                android.content.ClipData
                                        .newPlainText(
                                                "Journal Donbonbon",
                                                text));
                        Toast.makeText(this,
                                "Journal copié (sans "
                                        + "identifiant ni "
                                        + "adresse).",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Fermer", null)
                );
        prepareDialogButtons(journalDialog,
                journalDialog.getButton(
                        AlertDialog.BUTTON_NEGATIVE));
    }

    private void showCrashJournal() {
        String text = "Aucun journal.";
        try {
            java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
            text = new String(java.nio.file.Files.readAllBytes(
                    f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
        showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Journal de plantage")
                .setMessage(DiagnosticLog.sanitize(text))
                .setPositiveButton("Fermer", null)
                );
    }

    /** Actions sur une source : utiliser, modifier (personnelles
     *  uniquement, jamais la source gratuite intégrée), supprimer. */
    private void showSourceActionsDialog(Source source) {
        boolean free = FreeSource.isFreeType(source.type)
                || FreeSource.SOURCE_ID.equals(source.id);
        String[] actions = free
                ? new String[]{"Utiliser", "Supprimer"}
                : new String[]{"Utiliser", "Modifier", "Supprimer"};
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle(source.displayLabel())
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        active = source;
                        store.setActiveSourceId(active.id);
                        clearCatalogForSourceSwitch();
                        emptyLayout.setVisibility(View.GONE);
                        mainLayout.setVisibility(View.VISIBLE);
                        setHeaderSource(active.displayLabel());
                        tab = "direct";
                        category = "";
                        updateTabStyles();
                        loadActiveSource();
                    } else if (!free && which == 1) {
                        showEditSourceDialog(source);
                    } else {
                        confirmDeleteSource(source);
                    }
                })
                .setNegativeButton("Annuler", null));
    }

    private void confirmDeleteSource(Source victim) {
        AlertDialog deleteDialog = showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Supprimer la source")
                .setMessage("Supprimer « " + victim.displayLabel() + " » de cet appareil ?")
                .setPositiveButton("Supprimer", (d2, w2) -> {
                    sources.remove(victim);
                    store.saveSources(sources);
                    if (catalogCache != null) {
                        catalogCache.remove(victim.id);
                    }
                    store.clearSessionState(victim.id);
                    if (active != null && active.id.equals(victim.id)) {
                        store.setActiveSourceId("");
                        live = new ArrayList<>();
                        vod = new ArrayList<>();
                    }
                    reloadSourcesAndLoad();
                })
                .setNegativeButton("Annuler", null)
                );
        prepareDialogButtons(deleteDialog,
                deleteDialog.getButton(
                        AlertDialog.BUTTON_NEGATIVE));
    }

    private void showDeleteSourceDialog() {
        List<String> labels = new ArrayList<>();
        for (Source s : sources) labels.add(s.displayLabel());
        showItemsDialog(new AlertDialog.Builder(this)
                .setTitle("Supprimer quelle source ?")
                .setItems(labels.toArray(new String[0]),
                        (dialog, which) -> confirmDeleteSource(sources.get(which)))
                .setNegativeButton("Annuler", null));
    }

    private void showAddSourceDialog() {
        showSourceDialog(null);
    }

    /** Modification d'une source personnelle existante : formulaire
     *  pré-rempli, sauvegarde en place (même id, favoris/récents
     *  conservés). La source gratuite intégrée n'est pas modifiable. */
    private void showEditSourceDialog(Source existing) {
        if (existing == null || FreeSource.isFreeType(existing.type)
                || FreeSource.SOURCE_ID.equals(existing.id)) return;
        showSourceDialog(existing);
    }

    private void showSourceDialog(Source existing) {
        boolean editing = existing != null;
        pendingM3uContent = editing && existing.m3uContent != null
                ? existing.m3uContent : "";
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), dp(12));
        scroll.addView(form);

        // Import USB/fichier en haut du formulaire d'ajout, quel
        // que soit le type choisi ensuite (M3U ou Xtream) : le
        // fichier pré-enregistré évite la saisie à la télécommande.
        final AlertDialog[] sourceDialogHolder = new AlertDialog[1];
        if (!editing) {
            Button importBtn = makeButton(
                    "Importer depuis USB/fichier "
                            + "(M3U, Xtream ou Stalker)");
            importBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            importBtn.setOnClickListener(v -> {
                if (sourceDialogHolder[0] != null) {
                    sourceDialogHolder[0].dismiss();
                }
                showImportSourcePicker();
            });
            form.addView(importBtn);
            form.addView(makeLabel(
                    "Ou remplis le formulaire ci-dessous à la main.",
                    13, MUTED));
        }

        form.addView(makeLabel("Type de source", 15, TEXT));
        RadioGroup typeGroup = new RadioGroup(this);
        typeGroup.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton radioM3u = new RadioButton(this);
        radioM3u.setText("Playlist M3U");
        radioM3u.setTextColor(TEXT);
        RadioButton radioXtream = new RadioButton(this);
        radioXtream.setText("Xtream Codes");
        radioXtream.setTextColor(TEXT);
        RadioButton radioStalker = new RadioButton(this);
        boolean stalkerPhoneBlocked = stalkerBlockedOnPhone();
        radioStalker.setText(stalkerPhoneBlocked
                ? "Stalker MAC (boîtier Android uniquement)"
                : "Stalker MAC");
        if (stalkerPhoneBlocked) {
            radioStalker.setEnabled(false);
            radioStalker.setAlpha(0.45f);
        }
        radioStalker.setTextColor(TEXT);
        for (RadioButton radio
                : new RadioButton[]{radioM3u, radioXtream,
                        radioStalker}) {
            radio.setPadding(dp(8), dp(10), dp(8), dp(10));
            installTopBarFocus(radio, () -> {
                radio.setBackground(topBarFieldBackground(
                        radio.isChecked()));
                radio.setTypeface(radio.hasFocus() || radio.isChecked()
                        ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            });
            radio.setBackground(topBarFieldBackground(false));
        }
        typeGroup.addView(radioM3u);
        typeGroup.addView(radioXtream);
        typeGroup.addView(radioStalker);
        if (editing && "xtream".equals(existing.type)) {
            radioXtream.setChecked(true);
        } else if (editing
                && StalkerProtocol.TYPE.equals(existing.type)) {
            radioStalker.setChecked(true);
        } else {
            radioM3u.setChecked(true);
        }
        form.addView(typeGroup);
        if (stalkerPhoneBlocked) {
            form.addView(makeLabel(
                    PhoneLayout.STALKER_PHONE_MESSAGE,
                    13, 0xFFF6D27A));
        }

        // Nom + URL toujours présents, quel que soit le type et
        // l'état de la case identifiants (ajout David, 2026-12-21).
        EditText nameField = makeField("Nom de la source (ex. Maison)", false);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT);
        if (editing) nameField.setText(existing.name);
        form.addView(nameField);

        EditText urlField = makeField(
                "Adresse (URL) — playlist M3U, serveur Xtream "
                        + "ou portail Stalker (…/c/)", false);
        if (editing) {
            urlField.setText("xtream".equals(existing.type)
                    || StalkerProtocol.TYPE.equals(existing.type)
                    ? existing.server : existing.m3uUrl);
        }
        form.addView(urlField);
        form.addView(makeLabel(
                "Sans identifiants, l'adresse est utilisée telle quelle : "
                        + "playlist M3U directe, adresse complète déjà "
                        + "fournie, ou serveur Xtream qui accepte l'accès "
                        + "sans connexion.",
                13, MUTED));

        // Case « Utiliser des identifiants » : décochée par défaut en
        // création ; en modification elle reflète l'état enregistré
        // (anciennes sources avec identifiants = cochée). Décochée :
        // champs masqués, désactivés et non requis. Cochée : requis.
        CheckBox credentialsCheck = new CheckBox(this);
        credentialsCheck.setText("Utiliser des identifiants");
        credentialsCheck.setTextColor(TEXT);
        credentialsCheck.setPadding(dp(8), dp(10), dp(8), dp(10));
        installTopBarFocus(credentialsCheck, () -> {
            credentialsCheck.setBackground(topBarFieldBackground(
                    credentialsCheck.isChecked()));
            credentialsCheck.setTypeface(
                    credentialsCheck.hasFocus()
                            || credentialsCheck.isChecked()
                            ? Typeface.DEFAULT_BOLD
                            : Typeface.DEFAULT);
        });
        credentialsCheck.setBackground(topBarFieldBackground(false));
        credentialsCheck.setChecked(editing && existing.useCredentials);
        form.addView(credentialsCheck);
        EditText userField = makeField("Nom d'utilisateur", false);
        userField.setInputType(InputType.TYPE_CLASS_TEXT);
        if (editing) userField.setText(existing.username);
        form.addView(userField);
        EditText passField = makeField("Mot de passe", true);
        if (editing) passField.setText(existing.password);
        form.addView(passField);
        Runnable updateCredentialsFields = () -> {
            boolean use = credentialsCheck.isChecked();
            userField.setVisibility(use ? View.VISIBLE : View.GONE);
            passField.setVisibility(use ? View.VISIBLE : View.GONE);
            userField.setEnabled(use);
            passField.setEnabled(use);
        };
        credentialsCheck.setOnCheckedChangeListener(
                (button, checked) -> updateCredentialsFields.run());
        updateCredentialsFields.run();

        // --- Section M3U ---
        LinearLayout m3uSection = new LinearLayout(this);
        m3uSection.setOrientation(LinearLayout.VERTICAL);
        EditText m3uEpgField = makeField("Adresse du guide EPG XMLTV (optionnel)", false);
        if (editing) m3uEpgField.setText(existing.epgUrl);
        m3uSection.addView(m3uEpgField);
        pendingM3uLabel = makeLabel(editing && !pendingM3uContent.isEmpty()
                ? "Contenu collé / fichier local actuel : "
                        + pendingM3uContent.length() + " caractères"
                : "Ou bien : contenu collé / fichier local", 13, MUTED);
        m3uSection.addView(pendingM3uLabel);
        LinearLayout m3uButtons = new LinearLayout(this);
        Button pasteBtn = makeButton("Coller le contenu");
        pasteBtn.setOnClickListener(v -> showPasteDialog());
        m3uButtons.addView(pasteBtn);
        Button fileBtn = makeButton("Fichier local…");
        fileBtn.setOnClickListener(v -> showM3uFilePicker());
        m3uButtons.addView(fileBtn);
        m3uSection.addView(m3uButtons);
        form.addView(m3uSection);

        // --- Section Xtream ---
        LinearLayout xtreamSection = new LinearLayout(this);
        xtreamSection.setOrientation(LinearLayout.VERTICAL);
        xtreamSection.setVisibility(editing && "xtream".equals(existing.type)
                ? View.VISIBLE : View.GONE);
        if (editing && "xtream".equals(existing.type)) {
            m3uSection.setVisibility(View.GONE);
        }
        CheckBox epgCheck = new CheckBox(this);
        epgCheck.setText("Guide des programmes du fournisseur (EPG)");
        epgCheck.setTextColor(TEXT);
        epgCheck.setPadding(dp(8), dp(10), dp(8), dp(10));
        installTopBarFocus(epgCheck, () -> {
            epgCheck.setBackground(topBarFieldBackground(
                    epgCheck.isChecked()));
            epgCheck.setTypeface(epgCheck.hasFocus()
                    || epgCheck.isChecked()
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        });
        epgCheck.setBackground(topBarFieldBackground(false));
        epgCheck.setChecked(!editing || existing.xtreamEpg);
        xtreamSection.addView(epgCheck);
        TextView httpWarning = makeLabel(
                "⚠ Si ton serveur est en http (sans « s »), les échanges "
                        + "avec ce serveur ne sont pas chiffrés. "
                        + "Préfère l'adresse https si ton fournisseur la propose.",
                13, 0xFFF6D27A);
        xtreamSection.addView(httpWarning);
        form.addView(xtreamSection);

        // --- Section Stalker/Ministra (portail MAC) ---
        LinearLayout stalkerSection = new LinearLayout(this);
        stalkerSection.setOrientation(LinearLayout.VERTICAL);
        String deviceMac = deviceMacAddress();
        EditText macField = makeField(
                "Adresse MAC activée (ex. 00:1A:79:12:34:56)",
                false);
        macField.setInputType(InputType.TYPE_CLASS_TEXT);
        if (editing && StalkerProtocol.TYPE.equals(existing.type)) {
            macField.setText(existing.mac);
        }
        // 1.6.46 : JAMAIS de préremplissage avec la MAC
        // physique (Ethernet/Wi-Fi) : sur Formuler, le
        // fournisseur active l'ID virtuel MyTVOnline
        // (00:1A:79:…), différent. Préremplir la physique
        // faisait échouer la connexion sans le dire.
        stalkerSection.addView(macField);
        stalkerSection.addView(makeLabel(
                "Portail Stalker/Ministra, sans identifiant ni "
                        + "mot de passe. Adresse du portail "
                        + "ci-dessus, exactement comme fournie "
                        + "(souvent http://serveur:port/c/).\n"
                        + "MAC à saisir = ID affiché dans "
                        + "MyTVOnline : Menu > Connexions > "
                        + "Ajouter un portail (ID en haut de "
                        + "l'écran, souvent 00:1A:79:…). Ce "
                        + "n'est PAS la MAC physique Ethernet/"
                        + "Wi-Fi du boîtier ni celle des "
                        + "réglages Android. Formats acceptés : "
                        + "00:1A:79:12:34:56, avec - ou sans "
                        + "séparateurs. Ferme MyTVOnline avant "
                        + "d'essayer ici (1 seule connexion : "
                        + "les deux apps ensemble se refusent).",
                13, MUTED));
        LinearLayout macButtons = new LinearLayout(this);
        Button pasteMacBtn = makeButton("Coller la MAC");
        pasteMacBtn.setOnClickListener(v -> {
            try {
                android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager)
                                getSystemService(
                                        CLIPBOARD_SERVICE);
                android.content.ClipData clip = clipboard == null
                        ? null : clipboard.getPrimaryClip();
                CharSequence pasted = clip != null
                        && clip.getItemCount() > 0
                        ? clip.getItemAt(0).coerceToText(this)
                        : null;
                String normalized = StalkerProtocol.normalizeMac(
                        pasted == null ? ""
                                : pasted.toString());
                if (normalized.isEmpty()) {
                    Toast.makeText(this,
                            "Presse-papiers sans MAC valide "
                                    + "(12 chiffres/lettres).",
                            Toast.LENGTH_LONG).show();
                } else {
                    macField.setText(normalized);
                }
            } catch (Throwable ignored) {}
        });
        macButtons.addView(pasteMacBtn);
        if (!deviceMac.isEmpty()) {
            Button physicalMacBtn = makeButton(
                    "MAC physique de cet appareil (rarement "
                            + "celle activée)");
            physicalMacBtn.setOnClickListener(v -> {
                macField.setText(deviceMac);
                Toast.makeText(this,
                        "MAC physique remplie : seulement si "
                                + "ton fournisseur a activé "
                                + "celle-ci, pas l'ID "
                                + "MyTVOnline.",
                        Toast.LENGTH_LONG).show();
            });
            macButtons.addView(physicalMacBtn);
        }
        stalkerSection.addView(macButtons);
        CheckBox stalkerEpgCheck = new CheckBox(this);
        stalkerEpgCheck.setText(
                "Guide des programmes du portail (EPG)");
        stalkerEpgCheck.setTextColor(TEXT);
        stalkerEpgCheck.setPadding(dp(8), dp(10), dp(8), dp(10));
        installTopBarFocus(stalkerEpgCheck, () -> {
            stalkerEpgCheck.setBackground(topBarFieldBackground(
                    stalkerEpgCheck.isChecked()));
            stalkerEpgCheck.setTypeface(
                    stalkerEpgCheck.hasFocus()
                            || stalkerEpgCheck.isChecked()
                            ? Typeface.DEFAULT_BOLD
                            : Typeface.DEFAULT);
        });
        stalkerEpgCheck.setBackground(topBarFieldBackground(false));
        stalkerEpgCheck.setChecked(!editing || existing.xtreamEpg);
        stalkerSection.addView(stalkerEpgCheck);
        stalkerSection.setVisibility(editing
                && StalkerProtocol.TYPE.equals(existing.type)
                ? View.VISIBLE : View.GONE);
        if (editing && StalkerProtocol.TYPE.equals(existing.type)) {
            m3uSection.setVisibility(View.GONE);
            credentialsCheck.setVisibility(View.GONE);
            userField.setVisibility(View.GONE);
            passField.setVisibility(View.GONE);
        }
        form.addView(stalkerSection);

        typeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            for (RadioButton radio
                    : new RadioButton[]{radioM3u, radioXtream,
                            radioStalker}) {
                radio.setBackground(topBarFieldBackground(
                        radio.isChecked()));
                radio.setTypeface(radio.hasFocus() || radio.isChecked()
                        ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            }
            boolean xtream = checkedId == radioXtream.getId();
            boolean stalker = checkedId == radioStalker.getId();
            m3uSection.setVisibility(
                    xtream || stalker ? View.GONE : View.VISIBLE);
            xtreamSection.setVisibility(
                    xtream ? View.VISIBLE : View.GONE);
            stalkerSection.setVisibility(
                    stalker ? View.VISIBLE : View.GONE);
            // Stalker = MAC seule, jamais d'identifiants.
            credentialsCheck.setVisibility(
                    stalker ? View.GONE : View.VISIBLE);
            if (stalker) {
                userField.setVisibility(View.GONE);
                passField.setVisibility(View.GONE);
            } else {
                updateCredentialsFields.run();
            }
        });

        form.addView(makeLabel(
                "Tes données restent sur cet appareil, chiffrées. "
                        + "Elles ne sont envoyées qu'au serveur que tu indiques ici.",
                13, MUTED));

        AlertDialog sourceDialog = new AlertDialog.Builder(this)
                .setTitle(editing ? "Modifier la source" : "Ajouter une source")
                .setView(scroll)
                .setPositiveButton(editing ? "Enregistrer" : "Ajouter", (dialog, which) -> {
                  try {
                    // Validation d'abord, sans toucher à la source
                    // existante : un échec ne corrompt rien.
                    String name = nameField.getText().toString().trim();
                    if (name.isEmpty()) name = "Ma source";
                    boolean xtream = radioXtream.isChecked();
                    boolean stalker = radioStalker.isChecked();
                    String url = urlField.getText().toString().trim();
                    String mac = StalkerProtocol.normalizeMac(
                            macField.getText().toString());
                    boolean useCredentials = !stalker
                            && credentialsCheck.isChecked();
                    // Décochée : identifiants effacés à l'enregistrement,
                    // même s'ils existaient avant la modification.
                    String username = SourceCredentials.effectiveUsername(
                            useCredentials,
                            userField.getText().toString());
                    String password = SourceCredentials.effectivePassword(
                            useCredentials,
                            passField.getText().toString());
                    String epgUrl = m3uEpgField.getText().toString().trim();
                    if ((xtream || stalker) && url.isEmpty()) {
                        Toast.makeText(this,
                                stalker
                                        ? "L'adresse du portail "
                                                + "Stalker est requise."
                                        : "L'adresse (URL) du "
                                                + "serveur est requise.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (stalker && stalkerBlockedOnPhone()) {
                        Toast.makeText(this,
                                PhoneLayout.STALKER_PHONE_MESSAGE,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (stalker && mac.isEmpty()) {
                        Toast.makeText(this,
                                "Adresse MAC manquante ou invalide "
                                        + "(format 00:1A:79:12:34:56, "
                                        + "celle activée par ton "
                                        + "fournisseur).",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!xtream && !stalker && url.isEmpty()
                            && pendingM3uContent.trim().isEmpty()) {
                        Toast.makeText(this,
                                "Indique l'adresse de la playlist, ou colle son contenu, ou choisis un fichier.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!SourceCredentials.credentialsValid(
                            useCredentials, username, password)) {
                        Toast.makeText(this,
                                "Identifiant et mot de passe sont requis "
                                        + "quand « Utiliser des identifiants » "
                                        + "est coché.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    // Sauvegarde en place si modification : même objet,
                    // même id, aucun doublon, favoris/récents intacts.
                    Source s = editing ? existing : new Source();
                    s.name = name;
                    s.useCredentials = useCredentials;
                    s.username = username;
                    s.password = password;
                    if (stalker) {
                        s.type = StalkerProtocol.TYPE;
                        s.server = url;
                        s.mac = mac;
                        s.xtreamEpg = stalkerEpgCheck.isChecked();
                        s.m3uUrl = "";
                        s.m3uContent = "";
                        s.epgUrl = "";
                        s.username = "";
                        s.password = "";
                    } else if (xtream) {
                        s.type = "xtream";
                        s.server = url;
                        s.mac = "";
                        s.xtreamEpg = epgCheck.isChecked();
                        s.m3uUrl = "";
                        s.m3uContent = "";
                        s.epgUrl = "";
                    } else {
                        s.type = "m3u";
                        s.m3uUrl = url;
                        s.epgUrl = epgUrl;
                        s.m3uContent = pendingM3uContent;
                        s.server = "";
                        s.mac = "";
                    }
                    if (s.isCleartext()) {
                        Toast.makeText(this, xtream && useCredentials
                                ? "Attention : serveur en http, identifiants non chiffrés en transit."
                                : "Attention : adresse en http (non chiffrée).",
                                Toast.LENGTH_LONG).show();
                    }
                    if (!editing) sources.add(s);
                    store.saveSources(sources);
                    boolean wasActive = active != null && s.id.equals(active.id);
                    if (editing && !wasActive) {
                        Toast.makeText(this, "Source modifiée.",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    store.setActiveSourceId(s.id);
                    active = s;
                    loadingSourceId = null; // forcer le rechargement
                    if (editing) {
                        // Adresse/identifiants changés : ancien
                        // cache et refroidissement ne valent plus.
                        if (catalogCache != null) {
                            catalogCache.remove(s.id);
                        }
                        store.clearSessionState(s.id);
                    }
                    clearCatalogForSourceSwitch();
                    emptyLayout.setVisibility(View.GONE);
                    mainLayout.setVisibility(View.VISIBLE);
                    setHeaderSource(s.displayLabel());
                    tab = "direct";
                    category = "";
                    updateTabStyles();
                    loadActiveSourceExplicit();
                  } catch (Throwable e) {
                    journalStartup("ajout-source", e);
                    Toast.makeText(this,
                            "Ajout de la source impossible, réessaie.",
                            Toast.LENGTH_LONG).show();
                  }
                })
                .setNegativeButton("Annuler", null)
                .create();
        sourceDialogHolder[0] = sourceDialog;
        sourceDialog.show();
        // D-pad : premier champ au focus, boutons préparés ;
        // bas/haut parcourent champs, cases et boutons.
        prepareDialogButtons(sourceDialog, nameField);
    }

    private void showPasteDialog() {
        EditText paste = new EditText(this);
        paste.setHint("#EXTM3U\n#EXTINF:-1,Ma chaîne\nhttps://…");
        paste.setHintTextColor(MUTED);
        paste.setTextColor(TEXT);
        paste.setBackground(topBarFieldBackground(false));
        paste.setMinLines(8);
        paste.setGravity(Gravity.TOP);
        showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Coller le contenu de la playlist M3U")
                .setView(paste)
                .setPositiveButton("Utiliser ce contenu", (d, w) -> {
                    String content = paste.getText().toString();
                    if (content.length() > 20_000_000) {
                        Toast.makeText(this,
                                "Contenu trop volumineux à coller (plus de "
                                        + "20 millions de caractères). "
                                        + "Utilise plutôt l'adresse (URL) "
                                        + "de la playlist.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    pendingM3uContent = content;
                    if (pendingM3uLabel != null) {
                        pendingM3uLabel.setText("Contenu collé : "
                                + pendingM3uContent.length() + " caractères");
                    }
                })
                .setNegativeButton("Annuler", null)
                , paste);
    }

    /** Import d'une source pré-enregistrée depuis un fichier
     *  séparé (clé USB…) : donbonbon-source.txt (modèle clé=valeur)
     *  ou .json. Sélecteur interne d'abord : scan des volumes
     *  USB/stockage et liste navigable à la télécommande, car le
     *  sélecteur système ACTION_OPEN_DOCUMENT est absent ou
     *  inutilisable sur certains boîtiers (Formuler). Repli sur le
     *  sélecteur système si rien n'est détecté. Le fichier rempli
     *  peut contenir des identifiants : jamais inclus dans l'APK,
     *  ni journalisé ; les sources importées rejoignent le
     *  stockage chiffré de l'appareil, puis connexion. */
    private void showImportSourcePicker() {
        stopPreview();
        executeIo(() -> {
            List<File> files = scanStorageFiles(
                    new String[]{"donbonbon-source.txt",
                            "donbonbon-source.json"},
                    new String[]{".txt", ".json"});
            runOnUiThread(() -> showStorageFilePicker(
                    "Importer depuis USB/fichier",
                    "Fichier de source introuvable : aucune clé USB "
                            + "détectée, ou aucun "
                            + "donbonbon-source.txt/.json à sa racine. "
                            + "Branche la clé avec le fichier à la "
                            + "racine, puis « Réessayer », ou choisis "
                            + "le fichier manuellement. S'il contient "
                            + "tes identifiants, garde-le privé.",
                    files, REQ_IMPORT,
                    this::showImportSourcePicker,
                    this::readImportFile));
        });
    }

    /** Playlist M3U locale : même sélecteur interne (scan USB/
     *  stockage, télécommande), même repli système. */
    private void showM3uFilePicker() {
        executeIo(() -> {
            List<File> files = scanStorageFiles(new String[0],
                    new String[]{".m3u", ".m3u8"});
            runOnUiThread(() -> showStorageFilePicker(
                    "Playlist M3U locale",
                    "Aucune playlist .m3u/.m3u8 détectée sur la clé "
                            + "USB ou le stockage. Branche la clé, "
                            + "puis « Réessayer », ou choisis le "
                            + "fichier manuellement.",
                    files, REQ_FILE,
                    this::showM3uFilePicker,
                    this::readM3uFile));
        });
    }

    /** Liste de fichiers navigable au D-pad (ListView du dialogue,
     *  focus demandé) + repli sélecteur système. */
    private void showStorageFilePicker(
            String title, String emptyMessage, List<File> files,
            int requestCode, Runnable retry,
            java.util.function.Consumer<File> onPick) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(title)
                .setPositiveButton("Choisir un fichier…",
                        (d, w) -> launchDocumentPicker(requestCode))
                .setNeutralButton("Réessayer", (d, w) -> retry.run())
                .setNegativeButton("Annuler", null);
        if (files.isEmpty()) {
            builder.setMessage(emptyMessage);
        } else {
            String[] labels = new String[files.size()];
            for (int i = 0; i < files.size(); i++) {
                File f = files.get(i);
                String parent = f.getParent();
                labels[i] = (f.getName().toLowerCase(java.util.Locale.ROOT)
                        .startsWith("donbonbon-source") ? "★ " : "")
                        + f.getName()
                        + (parent == null ? "" : "\n" + parent);
            }
            builder.setItems(labels,
                    (dialog, which) -> onPick.accept(files.get(which)));
        }
        showItemsDialog(builder);
    }

    /** Repli sélecteur système ; absent sur certains boîtiers :
     *  erreur claire plutôt qu'un plantage ou un écran vide. */
    private void launchDocumentPicker(int requestCode) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            showErrorDialog("Sélecteur de fichiers indisponible",
                    "Le sélecteur de fichiers système est absent ou "
                            + "inutilisable sur cet appareil. Branche "
                            + "la clé USB avec donbonbon-source.txt "
                            + "(ou la playlist .m3u) à la racine : "
                            + "l'application la détecte elle-même "
                            + "avec « Réessayer ».");
        }
    }

    /** Scan borné des volumes montés : /storage/*, /mnt/media_rw/*,
     *  stockage externe principal et répertoires externes de l'app
     *  (dont on remonte à la racine du volume, ex. clé USB).
     *  Racine + un niveau de sous-dossiers, fichiers préférés
     *  d'abord. Aucune permission de stockage large demandée :
     *  un volume illisible est simplement ignoré ici, puis le
     *  repli système prend le relais. */
    private List<File> scanStorageFiles(String[] preferredNames,
                                        String[] extensions) {
        java.util.LinkedHashSet<String> rootPaths =
                new java.util.LinkedHashSet<>();
        addVolumeChildren(rootPaths, new File("/storage"));
        addVolumeChildren(rootPaths, new File("/mnt/media_rw"));
        addRootPath(rootPaths, new File("/mnt/usb"));
        try {
            addRootPath(rootPaths,
                    android.os.Environment.getExternalStorageDirectory());
        } catch (Exception ignored) {}
        try {
            File[] externalDirs = getExternalFilesDirs(null);
            if (externalDirs != null) {
                for (File dir : externalDirs) {
                    if (dir == null) continue;
                    addRootPath(rootPaths, dir);
                    // …/Android/data/<paquet>/files -> racine volume
                    File volume = dir;
                    for (int i = 0; i < 4 && volume != null; i++) {
                        volume = volume.getParentFile();
                    }
                    addRootPath(rootPaths, volume);
                }
            }
        } catch (Exception ignored) {}

        java.util.LinkedHashMap<String, File> found =
                new java.util.LinkedHashMap<>();
        for (String rootPath : rootPaths) {
            collectStorageFiles(new File(rootPath), 0,
                    extensions, found);
        }
        List<File> files = new ArrayList<>(found.values());
        files.sort((a, b) -> {
            int pa = preferredRank(a, preferredNames);
            int pb = preferredRank(b, preferredNames);
            if (pa != pb) return Integer.compare(pa, pb);
            int byName = a.getName().compareToIgnoreCase(b.getName());
            return byName != 0 ? byName
                    : a.getAbsolutePath().compareTo(b.getAbsolutePath());
        });
        if (files.size() > 50) {
            files = new ArrayList<>(files.subList(0, 50));
        }
        return files;
    }

    private void addRootPath(java.util.Set<String> roots, File dir) {
        if (dir != null) roots.add(dir.getAbsolutePath());
    }

    private void addVolumeChildren(java.util.Set<String> roots,
                                   File parent) {
        try {
            File[] children = parent.listFiles();
            if (children == null) return;
            for (File child : children) {
                if (child.isDirectory()) {
                    roots.add(child.getAbsolutePath());
                }
            }
        } catch (Exception ignored) {}
    }

    private void collectStorageFiles(
            File dir, int depth, String[] extensions,
            java.util.Map<String, File> found) {
        File[] children;
        try {
            children = dir.listFiles();
        } catch (Exception e) {
            return;
        }
        if (children == null) return;
        for (File child : children) {
            try {
                if (child.isDirectory()) {
                    if (depth == 0
                            && !"Android".equals(child.getName())
                            && !child.getName().startsWith(".")) {
                        collectStorageFiles(child, depth + 1,
                                extensions, found);
                    }
                } else if (child.isFile()) {
                    String name = child.getName()
                            .toLowerCase(java.util.Locale.ROOT);
                    for (String ext : extensions) {
                        if (name.endsWith(ext)) {
                            found.put(child.getAbsolutePath(), child);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    private int preferredRank(File file, String[] preferredNames) {
        for (int i = 0; i < preferredNames.length; i++) {
            if (file.getName().equalsIgnoreCase(preferredNames[i])) {
                return i;
            }
        }
        return preferredNames.length;
    }

    /** Lecture directe bornée d'un fichier détecté (clé USB). */
    private String readStorageFile(File file, int maxBytes)
            throws java.io.IOException {
        if (file.length() > maxBytes) {
            throw new java.io.IOException("trop volumineux");
        }
        try (java.io.FileInputStream in =
                     new java.io.FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > maxBytes) {
                    throw new java.io.IOException("trop volumineux");
                }
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private void readImportFile(File file) {
        executeIo(() -> {
            try {
                String content = readStorageFile(
                        file, SourceImport.MAX_BYTES);
                runOnUiThread(() -> importSourcesFrom(content));
            } catch (java.io.IOException e) {
                boolean tooBig = "trop volumineux".equals(e.getMessage());
                runOnUiThread(() -> showStorageReadError(
                        tooBig ? "Fichier de configuration trop "
                                + "volumineux."
                                : "Clé/fichier détecté mais illisible "
                                + "(accès refusé par Android ou fichier "
                                + "endommagé). Essaie « Choisir un "
                                + "fichier… », ou remets "
                                + "donbonbon-source.txt à la racine "
                                + "de la clé puis réessaie.",
                        REQ_IMPORT));
            }
        });
    }

    private void readM3uFile(File file) {
        executeIo(() -> {
            try {
                String content = readStorageFile(file, 20_000_000);
                runOnUiThread(() -> {
                    pendingM3uContent = content;
                    if (pendingM3uLabel != null) {
                        pendingM3uLabel.setText("Fichier local chargé : "
                                + content.length() + " caractères");
                    }
                    Toast.makeText(this, "Fichier de playlist chargé",
                            Toast.LENGTH_SHORT).show();
                });
            } catch (java.io.IOException e) {
                boolean tooBig = "trop volumineux".equals(e.getMessage());
                runOnUiThread(() -> showStorageReadError(
                        tooBig ? "Fichier trop volumineux (plus de "
                                + "20 Mio). Utilise plutôt l'adresse "
                                + "(URL) de la playlist."
                                : "Playlist détectée mais illisible "
                                + "(accès refusé par Android ou fichier "
                                + "endommagé). Essaie « Choisir un "
                                + "fichier… ».",
                        REQ_FILE));
            }
        });
    }

    private void showStorageReadError(String message, int requestCode) {
        showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Lecture impossible")
                .setMessage(message)
                .setPositiveButton("Choisir un fichier…",
                        (d, w) -> launchDocumentPicker(requestCode))
                .setNegativeButton("Fermer", null)
                );
    }

    private void importSourcesFrom(String content) {
        List<SourceImport.Imported> imported;
        try {
            imported = SourceImport.parse(content);
        } catch (IllegalArgumentException e) {
            showErrorDialog("Import impossible", e.getMessage());
            return;
        }
        java.util.Set<String> existing = new java.util.HashSet<>();
        for (Source s : sources) {
            String url = "xtream".equals(s.type)
                    || StalkerProtocol.TYPE.equals(s.type)
                    ? s.server : s.m3uUrl;
            String identity = StalkerProtocol.TYPE.equals(s.type)
                    ? s.mac : s.username;
            existing.add(s.type + "|" + (url == null ? ""
                    : url.trim().toLowerCase(java.util.Locale.ROOT))
                    + "|" + (identity == null ? ""
                    : identity.trim().toLowerCase(
                            java.util.Locale.ROOT)));
        }
        Source firstAdded = null;
        int added = 0;
        int skipped = 0;
        for (SourceImport.Imported imp : imported) {
            if (StalkerProtocol.TYPE.equals(imp.type)
                    && stalkerBlockedOnPhone()) {
                skipped++;
                continue;
            }
            if (existing.contains(imp.dedupeKey())) {
                skipped++;
                continue;
            }
            Source s = new Source();
            s.name = imp.name;
            s.type = imp.type;
            s.useCredentials = imp.useCredentials;
            s.username = imp.username;
            s.password = imp.password;
            if ("xtream".equals(imp.type)
                    || StalkerProtocol.TYPE.equals(imp.type)) {
                s.server = imp.url;
                s.mac = imp.mac;
                s.xtreamEpg = imp.xtreamEpg;
            } else {
                s.m3uUrl = imp.url;
                s.epgUrl = imp.epgUrl;
            }
            sources.add(s);
            existing.add(imp.dedupeKey());
            if (firstAdded == null) firstAdded = s;
            added++;
        }
        if (added > 0) store.saveSources(sources);
        Toast.makeText(this, added + " source(s) importée(s)"
                        + (skipped > 0
                                ? ", " + skipped + " déjà présente(s)" : "")
                        + ".",
                Toast.LENGTH_LONG).show();
        if (firstAdded != null) {
            active = firstAdded;
            store.setActiveSourceId(active.id);
            loadingSourceId = null;
            clearCatalogForSourceSwitch();
            emptyLayout.setVisibility(View.GONE);
            mainLayout.setVisibility(View.VISIBLE);
            setHeaderSource(active.displayLabel());
            tab = "direct";
            category = "";
            updateTabStyles();
            loadActiveSourceExplicit();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT && resultCode == RESULT_OK
                && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            executeIo(() -> {
                try (InputStream in = getContentResolver()
                        .openInputStream(uri)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    boolean tooBig = false;
                    while (in != null && (n = in.read(buf)) != -1) {
                        if (out.size() + n > SourceImport.MAX_BYTES) {
                            tooBig = true;
                            break;
                        }
                        out.write(buf, 0, n);
                    }
                    if (tooBig) {
                        runOnUiThread(() -> showErrorDialog(
                                "Import impossible",
                                "Fichier de configuration trop volumineux."));
                        return;
                    }
                    String json = out.toString("UTF-8");
                    runOnUiThread(() -> importSourcesFrom(json));
                } catch (Exception e) {
                    runOnUiThread(() -> showErrorDialog("Import impossible",
                            "Impossible de lire ce fichier."));
                }
            });
            return;
        }
        if (requestCode == REQ_BACKUP_SAVE
                && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            executeIo(() -> {
                try (java.io.OutputStream out = getContentResolver()
                        .openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException();
                    out.write(pendingBackupEncrypted.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                    runOnUiThread(() -> Toast.makeText(this,
                            "Sauvegarde chiffrée enregistrée",
                            Toast.LENGTH_LONG).show());
                } catch (Exception e) {
                    runOnUiThread(this::writeBackupToAppStorage);
                }
            });
            return;
        }
        if (requestCode == REQ_BACKUP_OPEN
                && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            executeIo(() -> {
                try (InputStream in = getContentResolver()
                        .openInputStream(uri)) {
                    ByteArrayOutputStream out =
                            new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while (in != null && (n = in.read(buf)) != -1) {
                        if (out.size() + n > 20_000_000) {
                            throw new java.io.IOException("trop gros");
                        }
                        out.write(buf, 0, n);
                    }
                    String content = out.toString("UTF-8");
                    runOnUiThread(() ->
                            promptRestorePassword(content));
                } catch (Exception e) {
                    runOnUiThread(() -> showErrorDialog(
                            "Restauration impossible",
                            "Impossible de lire ce fichier."));
                }
            });
            return;
        }
        if (requestCode == REQ_FILE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            executeIo(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    boolean tooBig = false;
                    while (in != null && (n = in.read(buf)) != -1) {
                        if (out.size() + n > 20_000_000) {
                            tooBig = true;
                            break;
                        }
                        out.write(buf, 0, n);
                    }
                    if (tooBig) {
                        runOnUiThread(() -> Toast.makeText(this,
                                "Fichier trop volumineux (plus de 20 Mio). "
                                        + "Utilise plutôt l'adresse (URL) "
                                        + "de la playlist.",
                                Toast.LENGTH_LONG).show());
                        return;
                    }
                    String content = out.toString("UTF-8");
                    runOnUiThread(() -> {
                        pendingM3uContent = content;
                        if (pendingM3uLabel != null) {
                            pendingM3uLabel.setText("Fichier local chargé : "
                                    + content.length() + " caractères");
                        }
                        Toast.makeText(this, "Fichier de playlist chargé",
                                Toast.LENGTH_SHORT).show();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "Impossible de lire ce fichier.", Toast.LENGTH_LONG).show());
                }
            });
        }
    }

    private void showPrivacyDialog() {
        String message =
                "Personne d'autre n'a accès à l'application ni aux données saisies.\n\n"
                + "• Aucun compte, aucun serveur à nous, aucune publicité, "
                + "aucun outil de mesure ou de tracking.\n"
                + "• Tes sources, identifiants Xtream, favoris, récents et "
                + "positions de reprise des films/épisodes restent "
                + "uniquement sur cet appareil, dans un stockage chiffré "
                + "(clé Android Keystore). Ils ne sont jamais affichés après saisie "
                + "et ne sont pas inclus dans les sauvegardes Android. "
                + "Le catalogue de ta source est aussi gardé en cache local "
                + "chiffré sur l'appareil (réouverture rapide, actualisé en "
                + "arrière-plan) et effacé si tu supprimes la source.\n"
                + "• Le réseau ne va que vers les serveurs que TU choisis : "
                + "playlist M3U, serveur Xtream, guide EPG, logos et flux vidéo. "
                + "Si tu touches « Source gratuite Donbonbon », l'application "
                + "lit les playlists publiques iptv-org (dont les chaînes "
                + "Films/Séries), Free-TV et domaine public, le catalogue "
                + "public Internet Archive (archive.org, recherche "
                + "Films/Séries classiques), puis les flux que tu ouvres. "
                + "Ce fournisseur voit forcément ton adresse IP et, pour Xtream, "
                + "les identifiants envoyés à son propre serveur pour te connecter. "
                + "Aucun autre destinataire, sauf la vérification de "
                + "mise à jour : un simple GET public vers GitHub "
                + "(api.github.com), au plus une fois par jour ou sur "
                + "demande, sans compte et sans aucune donnée envoyée ; "
                + "GitHub voit alors ton adresse IP, comme tout site "
                + "contacté.\n"
                + "• Si ton serveur est en http (sans « s »), les identifiants "
                + "transitent sans chiffrement vers ce serveur : préfère https "
                + "quand ton fournisseur le propose.\n"
                + "• Permissions : internet et état du réseau pour "
                + "joindre tes serveurs et lire les flux, plus "
                + "l'installation de la mise à jour téléchargée "
                + "(Android te demandera toujours confirmation).\n\n"
                + "Si tu transmets l'application à quelqu'un, envoie seulement "
                + "le fichier APK : chacun saisit sa propre source légale. "
                + "Ne partage jamais tes identifiants Xtream ni ta playlist personnelle.";
        showStyledDialog(new AlertDialog.Builder(this)
                .setTitle("Confidentialité")
                .setMessage(message)
                .setPositiveButton("Compris", null)
                );
    }

    // --------------------------------------------------------------- Listes

    private List<Channel> baseList() {
        switch (tab) {
            case "films":
                return vod;
            case "series":
                return series;
            case "replay": {
                List<Channel> out = new ArrayList<>();
                for (Channel c : live) {
                    if (c.hasReplay()
                            && !AdultChannels.isAdult(c)) {
                        out.add(c);
                    }
                }
                return out;
            }
            case AdultChannels.TAB:
                // Source propre uniquement, déjà chargée :
                // aucune source adulte ajoutée par l'app.
                return AdultChannels.filterAdult(live);
            case "favoris":
                return resolve(store.favoritesForSource(
                        activeSourceId()), true);
            case "recents":
                return resolve(store.recentsForSource(
                        activeSourceId()));
            default:
                // Direct libre : chaînes adultes retirées,
                // elles vivent dans l'onglet verrouillé.
                return AdultChannels.filterNonAdult(live);
        }
    }

    /** Résout favoris/récents de la source active, dédoublonnés.
     *  Un élément absent du catalogue chargé (épisode Xtream,
     *  catalogue pas encore complet) est reconstruit depuis son
     *  id fournisseur — jamais depuis une URL stockée.
     *  keepUnresolved (favoris seulement) : une entrée non
     *  reconstructible (M3U/Stalker hors catalogue/index,
     *  rechargement/cache partiel) reste VISIBLE et retirable
     *  avec sa clé d'origine au lieu de disparaître de
     *  l'onglet Favoris d'un coup (correctif post-1.6.43) ;
     *  son ouverture dit honnêtement « flux indisponible »
     *  tant que le catalogue ne l'a pas retrouvée. */
    private List<Channel> resolve(List<Store.Entry> entries) {
        return resolve(entries, false);
    }

    private List<Channel> resolve(List<Store.Entry> entries,
                                  boolean keepUnresolved) {
        return resolve(entries, active, channelByKey,
                keepUnresolved);
    }

    /** Variante instantané (arrière-plan, 1.6.25). */
    private List<Channel> resolve(List<Store.Entry> entries,
                                  Source source,
                                  Map<String, Channel> index) {
        return resolve(entries, source, index, false);
    }

    private List<Channel> resolve(List<Store.Entry> entries,
                                  Source source,
                                  Map<String, Channel> index,
                                  boolean keepUnresolved) {
        List<Channel> out = new ArrayList<>();
        if (entries == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Store.Entry e : entries) {
            Channel c = resolveEntry(e, source, index,
                    keepUnresolved);
            if (c != null && seen.add(c.key())) out.add(c);
        }
        return out;
    }

    private Channel resolveEntry(Store.Entry e) {
        return resolveEntry(e, active, channelByKey);
    }

    private Channel resolveEntry(Store.Entry e, Source source,
                                 Map<String, Channel> index) {
        return resolveEntry(e, source, index, false);
    }

    private Channel resolveEntry(Store.Entry e, Source source,
                                 Map<String, Channel> index,
                                 boolean keepUnresolved) {
        if (e == null || source == null
                || !source.id.equals(e.sourceId)) {
            return null;
        }
        Channel c = index == null ? null : index.get(e.key);
        if (c != null) return c;
        return reconstructEntry(e, source, keepUnresolved);
    }

    /** Reconstruction sans URL stockée : id Xtream + extension,
     *  commande Stalker, ou identifiant Internet Archive. La
     *  clé reconstruite doit égaler la clé enregistrée
     *  (identité stable) ; sinon, favoris seulement
     *  (keepUnresolved), entrée d'affichage à clé d'origine
     *  plutôt que disparition silencieuse. */
    private Channel reconstructEntry(Store.Entry e, Source source,
                                     boolean keepUnresolved) {
        Channel c = new Channel();
        c.name = e.name;
        c.logo = e.logo;
        c.group = e.group;
        c.sourceId = e.sourceId;
        c.streamId = e.streamId;
        c.seriesId = e.seriesId;
        c.archiveId = e.archiveId;
        c.groupKey = e.groupKey;
        c.stalkerCmd = e.stalkerCmd;
        c.stalkerType = e.stalkerType;
        c.stalkerEpisodes = e.stalkerEpisodes;
        c.seasonNumber = e.season;
        c.episodeNumber = e.episode;
        if (e.durationMs > 0) {
            c.durationSeconds = (int) (e.durationMs / 1000L);
        }
        String ext = e.ext == null || e.ext.isEmpty() ? "mp4" : e.ext;
        if (!e.stalkerCmd.isEmpty()) {
            // Stalker : identité = commande portail (déjà
            // copiée), lien résolu à la lecture par
            // create_link. Avant : source non-Xtream = entrée
            // écartée dès l'absence d'index catalogue.
            c.vod = Library.KIND_FILM.equals(e.kind);
            c.series = Library.KIND_SERIES.equals(e.kind)
                    || Library.KIND_EPISODE.equals(e.kind);
        } else if (!e.archiveId.isEmpty()) {
            if (Library.KIND_SERIES.equals(e.kind)) {
                c.series = true;
            } else if (Library.KIND_EPISODE.equals(e.kind)) {
                c.series = true;
                c.url = InternetArchive.downloadUrl(
                        e.archiveId, e.streamId);
            } else {
                c.vod = true;
                if (!e.streamId.isEmpty()) {
                    c.url = InternetArchive.downloadUrl(
                            e.archiveId, e.streamId);
                }
            }
        } else if ("xtream".equals(source.type)) {
            switch (e.kind == null ? "" : e.kind) {
                case Library.KIND_SERIES:
                    if (e.seriesId.isEmpty()) return unresolvedFavorite(e, c, keepUnresolved);
                    c.series = true;
                    break;
                case Library.KIND_EPISODE:
                    if (e.streamId.isEmpty()) return unresolvedFavorite(e, c, keepUnresolved);
                    c.series = true;
                    c.url = XtreamUrls.seriesEpisodeUrl(source.server,
                            source.username, source.password,
                            e.streamId, ext);
                    break;
                case Library.KIND_FILM:
                    if (e.streamId.isEmpty()) return unresolvedFavorite(e, c, keepUnresolved);
                    c.vod = true;
                    c.url = XtreamUrls.vodStreamUrl(source.server,
                            source.username, source.password,
                            e.streamId, ext);
                    break;
                default:
                    if (e.streamId.isEmpty()) return unresolvedFavorite(e, c, keepUnresolved);
                    c.url = XtreamUrls.liveStreamUrl(source.server,
                            source.username, source.password,
                            e.streamId);
                    c.altUrl = XtreamUrls.liveStreamAltUrl(
                            source.server, source.username,
                            source.password, e.streamId);
                    break;
            }
        } else {
            return unresolvedFavorite(e, c, keepUnresolved);
        }
        return c.key().equals(e.key) ? c
                : unresolvedFavorite(e, c, keepUnresolved);
    }

    /** Entrée favori non reconstructible : visible/retirable
     *  à clé d'origine (keepUnresolved), sinon écartée
     *  (récents/reprise : comportement inchangé). */
    private Channel unresolvedFavorite(Store.Entry e, Channel c,
                                       boolean keepUnresolved) {
        if (!keepUnresolved) return null;
        c.vod = Library.KIND_FILM.equals(e.kind);
        c.series = Library.KIND_SERIES.equals(e.kind)
                || Library.KIND_EPISODE.equals(e.kind);
        c.storedFavoriteKey = e.key;
        return c;
    }

    private void refreshCategories() {
        try {
            refreshCategoriesInternal();
        } catch (Throwable e) {
            journalStartup("refreshCategories", e);
        }
    }

    private void refreshCategoriesInternal() {
        if (loadGate.isBlocking()) return;
        // Cache par identité de catalogue (1.6.25) : le
        // balayage des groupes + tri par langue ne se refait
        // qu'au changement de catalogue/onglet, pas à chaque
        // retour d'écran ou page Internet Archive.
        Object sourceKey;
        int sourceSize;
        if ("films".equals(tab) && !vodCategories.isEmpty()) {
            sourceKey = vodCategories;
            sourceSize = vodCategories.size();
        } else if ("series".equals(tab)
                && !seriesCategories.isEmpty()) {
            sourceKey = seriesCategories;
            sourceSize = seriesCategories.size();
        } else if ("direct".equals(tab) || "replay".equals(tab)
                || AdultChannels.TAB.equals(tab)) {
            sourceKey = live;
            // 1.6.41 bug Z10 : les catégories Direct arrivent
            // APRÈS les chaînes (1.6.36) et assignent group en
            // place, même liste/même taille : le cache restait
            // bloqué sur « Toutes les catégories ». La taille
            // inclut donc la carte catégories + groupes
            // épinglés/masqués, qui invalident le cache.
            sourceSize = live.size() * 100000
                    + liveCategories.size() * 100
                    + System.identityHashCode(liveCategories) % 97
                    + pinnedGroups().hashCode() % 89
                    + hiddenGroups().hashCode() % 83;
        } else {
            sourceKey = null; // favoris/récents : petit, pas de cache
            sourceSize = -1;
        }
        List<String> items;
        if (sourceKey != null && sourceKey == cachedCategorySource
                && tab.equals(cachedCategoryTab)
                && sourceSize == cachedCategorySize
                && cachedCategoryItems != null) {
            items = cachedCategoryItems;
        } else {
            Set<String> groups = new LinkedHashSet<>();
            if (sourceKey == vodCategories) {
                groups.addAll(vodCategories.values());
            } else if (sourceKey == seriesCategories) {
                groups.addAll(seriesCategories.values());
            } else if ("direct".equals(tab)
                    || "replay".equals(tab)
                    || AdultChannels.TAB.equals(tab)) {
                // Direct/Replay 1.6.41 : toutes les catégories
                // séparées et sélectionnables individuellement
                // (groupes des chaînes + carte fournisseur,
                // épinglées d'abord, masquées exclues).
                // Adultes : catégories des seules chaînes
                // adultes ; Direct/Replay : carte fournisseur
                // filtrée des catégories adultes.
                java.util.Collection<String> providerCats =
                        AdultChannels.TAB.equals(tab)
                                ? java.util.Collections
                                        .emptyList()
                                : liveCategories.values().stream()
                                        .filter(g -> {
                                            Channel probe =
                                                    new Channel();
                                            probe.group = g;
                                            return !AdultChannels
                                                    .isAdult(probe);
                                        })
                                        .collect(java.util.stream
                                                .Collectors
                                                .toList());
                items = TvFeatures.categoryItems(baseList(),
                        providerCats, pinnedGroups(),
                        hiddenGroups());
                if (sourceKey != null) {
                    cachedCategorySource = sourceKey;
                    cachedCategoryTab = tab;
                    cachedCategorySize = sourceSize;
                    cachedCategoryItems = items;
                }
                applyCategoryItems(items);
                return;
            } else {
                for (Channel c : baseList()) {
                    if (c.group != null
                            && !c.group.trim().isEmpty()) {
                        groups.add(c.group.trim());
                    }
                }
            }
            items = new ArrayList<>();
            items.add("Toutes les catégories");
            // Films/Séries (1.6.24) : catégories triées par
            // langue (français d'abord, italien, arabe,
            // autres regroupées) ; Direct inchangé.
            items.addAll(isCatalogTab()
                    ? CategoryLanguageSort.sorted(
                            new ArrayList<>(groups))
                    : groups);
            if (sourceKey != null) {
                cachedCategorySource = sourceKey;
                cachedCategoryTab = tab;
                cachedCategorySize = sourceSize;
                cachedCategoryItems = items;
            }
        }
        applyCategoryItems(items);
    }

    private void applyCategoryItems(List<String> items) {
        appliedCategoryItems = items;
        // Catégorie courante préservée (ex. arrivée d'une
        // page Internet Archive) ; bascule d'onglet/source
        // = category "" déjà remise à zéro par l'appelant.
        // Catégorie masquée/disparue : retour à Toutes.
        if (!category.isEmpty() && !items.contains(category)) {
            category = "";
        }
        updateCatalogButtonLabels();
    }

    private void refreshList() {
        try {
            refreshListInternal();
        } catch (Throwable e) {
            journalStartup("refresh-list", e);
        }
    }

    /**
     * Demande de liste (1.6.25) : instantané immuable pris
     * sur le fil principal (copies de listes, paramètres,
     * entrées favoris/récents), filtrage/tri/dédoublonnage/
     * rangées calculés sur listIo, application du seul
     * résultat de la dernière génération sur le fil
     * principal. Avant : tout se faisait sur le fil
     * principal à chaque frappe débouncée — blocage dès
     * 1 lettre sur gros catalogue (ANR boîtier faible).
     * L'ancienne liste reste affichée pendant le calcul :
     * l'interface ne gèle jamais, le résultat remplace
     * d'un coup, rendu initial borné inchangé (PAGE_SIZE,
     * rangées par tranches PosterPolicy).
     */
    private static final class ListRequest {
        int generation;
        String tab;
        String category;
        String query;
        String sort;
        int year;
        int displayLimit;
        boolean catalog;
        boolean freeActive;
        boolean m3u;
        boolean favoritesOnly;
        java.util.List<String> pinnedGroups;
        java.util.Set<String> hiddenGroups;
        java.util.Set<String> favoriteKeys;
        List<Channel> base;               // copie immuable, ou null
        List<Store.Entry> baseEntries;    // favoris/récents, ou null
        List<Store.Entry> favoriteEntries;
        List<Store.Entry> recentEntries;
        List<Channel> seriesSnapshot;
        Map<String, Channel> channelIndex;
        Source source;
        String singleTitle;
        int maxSpecial;
        int maxCategory;
        int maxSingle;
        boolean vodEmpty;
        boolean seriesEmpty;
        boolean catalogComplete;
        boolean catalogLoading;
        int iaTotal;
        boolean iaLoading;
        int iaSeriesLoaded;
    }

    private static final class ListResult {
        List<Channel> displayed;
        int total;
        List<CatalogRows.Row> rows;
        boolean moreVisible;
        String moreText = "";
        String resultText = "";
        String emptyStatus;
    }

    private void refreshListInternal() {
        // Aucun filtrage/tri/rendu de liste pendant le chargement
        // bloquant : un seul rendu à la fin (finishCatalogBlocking).
        if (adapter == null || loadGate.isBlocking()) return;
        final ListRequest req = new ListRequest();
        req.generation = listGeneration.incrementAndGet();
        req.tab = tab;
        req.category = category;
        req.query = query;
        req.sort = currentSort();
        req.year = currentYear();
        req.displayLimit = displayLimit;
        req.catalog = isCatalogTab();
        req.freeActive = isFreeActive();
        req.m3u = active != null && !"xtream".equals(active.type)
                && !StalkerProtocol.TYPE.equals(active.type);
        req.favoritesOnly = favoritesOnlyCurrent();
        req.pinnedGroups = pinnedGroups();
        req.hiddenGroups = hiddenGroups();
        if (req.favoritesOnly) {
            req.favoriteKeys = "series".equals(tab)
                    ? seriesFavoriteContainerKeys()
                    : store.favoriteKeysForSource(activeSourceId());
        }
        req.source = active;
        req.channelIndex = channelByKey;
        req.vodEmpty = vod.isEmpty();
        req.seriesEmpty = series.isEmpty();
        switch (tab) {
            case "films":
                req.base = immutableCopy(vod);
                break;
            case "series":
                req.base = immutableCopy(series);
                req.seriesSnapshot = req.base;
                break;
            case "favoris":
                req.baseEntries = new ArrayList<>(
                        store.favoritesForSource(activeSourceId()));
                break;
            case "recents":
                req.baseEntries = new ArrayList<>(
                        store.recentsForSource(activeSourceId()));
                break;
            default: // direct + replay (filtré en arrière-plan)
                req.base = immutableCopy(live);
                break;
        }
        if (req.catalog) {
            req.favoriteEntries = new ArrayList<>(
                    store.favoritesForSource(activeSourceId()));
            req.recentEntries = new ArrayList<>(
                    store.recentsForSource(activeSourceId()));
            if (req.seriesSnapshot == null
                    && "series".equals(tab)) {
                req.seriesSnapshot = immutableCopy(series);
            }
            req.singleTitle = !query.isEmpty()
                    ? "Résultats pour « " + query + " »"
                    : !category.isEmpty() ? category : null;
            req.maxSpecial = posterPolicy.maxSpecial;
            req.maxCategory = posterPolicy.maxCategory;
            req.maxSingle = posterPolicy.maxSingle;
            boolean seriesTab = "series".equals(tab);
            req.catalogComplete = seriesTab
                    ? seriesCatalogComplete : vodCatalogComplete;
            req.catalogLoading = seriesTab
                    ? seriesCatalogLoading : vodCatalogLoading;
            req.iaTotal = seriesTab ? iaSeriesTotal : iaFilmsTotal;
            req.iaLoading = seriesTab
                    ? iaSeriesLoading : iaFilmsLoading;
            req.iaSeriesLoaded = iaSeriesItems.size();
        }
        // Cache résultat (1.6.36) : même catalogue, mêmes
        // paramètres, mêmes favoris/récents/catégories =
        // application immédiate, aucun recalcul.
        final String listCacheKey = req.catalog
                ? FluidityPolicy.listCacheKey(req.tab,
                        req.category, req.query, req.sort,
                        req.year, req.favoritesOnly,
                        req.displayLimit,
                        System.identityHashCode(
                                "series".equals(req.tab)
                                        ? series : vod),
                        req.base == null ? 0 : req.base.size(),
                        entriesStamp(req.favoriteEntries),
                        entriesStamp(req.recentEntries))
                        + '|' + System.identityHashCode(
                                "series".equals(req.tab)
                                        ? seriesCategories
                                        : vodCategories)
                        + '|' + req.catalogComplete
                        + '|' + req.catalogLoading
                        + '|' + req.iaTotal + '|' + req.iaLoading
                        + '|' + req.iaSeriesLoaded
                        + '|' + (req.favoriteKeys == null ? 0
                                : req.favoriteKeys.hashCode())
                : null;
        if (listCacheKey != null) {
            ListResult cachedResult;
            synchronized (listResultCache) {
                cachedResult = listResultCache.get(listCacheKey);
            }
            if (cachedResult != null) {
                skeletonOnNextCatalogList = false;
                applyListResult(req, cachedResult);
                return;
            }
        }
        if (skeletonOnNextCatalogList && req.catalog) {
            skeletonOnNextCatalogList = false;
            showCatalogSkeleton(req.tab);
        }
        scheduleListWatchdog(req, listCacheKey);
        executeListIo(() -> {
            ListResult result;
            try {
                result = computeList(req);
            } catch (Throwable e) {
                runOnUiThread(() -> journalStartup(
                        "refresh-list-fond", e));
                return;
            }
            if (result == null) return; // périmé : jeté
            if (listCacheKey != null) {
                synchronized (listResultCache) {
                    listResultCache.put(listCacheKey, result);
                    while (listResultCache.size() > 6) {
                        java.util.Iterator<String> it =
                                listResultCache.keySet().iterator();
                        it.next();
                        it.remove();
                    }
                }
            }
            runOnUiThread(() -> {
                // Seule la dernière génération s'applique.
                if (req.generation != listGeneration.get()
                        || loadGate.isBlocking()) {
                    return;
                }
                try {
                    applyListResult(req, result);
                } catch (Throwable e) {
                    journalStartup("refresh-list-apply", e);
                }
            });
        });
    }

    /** Watchdog calcul de liste (anti-blocage 1.6.42) :
     *  filtre/tri/rangées figés > 15 s = génération abandonnée
     *  (les calculs vérifient l'annulation par tranches, le
     *  fil de liste se libère), écran déjà construit conservé
     *  tel quel, un seul réessai borné par clé/minute. Jamais
     *  de reconnexion ni de rescan catalogue. */
    private void scheduleListWatchdog(ListRequest req,
                                      String cacheKey) {
        final int generation = req.generation;
        final String key = cacheKey == null
                ? req.tab + "|" + req.category + "|" + req.query
                : cacheKey;
        loadWatchdogHandler.postDelayed(() -> {
            if (generation != listGeneration.get()
                    || generation == lastAppliedListGeneration
                    || loadGate.isBlocking()
                    || !activityResumed) {
                return;
            }
            journalCatalog("liste-watchdog abandon generation="
                    + generation + " onglet=" + req.tab);
            listGeneration.incrementAndGet();
            long now = System.currentTimeMillis();
            if (key.equals(listWatchdogRetriedKey)
                    && now - listWatchdogRetriedAtMs < 60_000L) {
                return;
            }
            listWatchdogRetriedKey = key;
            listWatchdogRetriedAtMs = now;
            // Réessai unique différé : l'ancien calcul annulé
            // libère le fil, le nouveau repart du cache liste
            // ou recalcule borné, position conservée.
            loadWatchdogHandler.postDelayed(() -> {
                if (activityResumed
                        && !loadGate.isBlocking()) {
                    refreshList();
                }
            }, 500L);
        }, IdleCatalogPolicy.LIST_WATCHDOG_MS);
    }

    /** Empreinte favoris/récents pour la clé de cache liste :
     *  taille + dates d'ajout (tout ajout/retrait la change). */
    private static long entriesStamp(
            List<Store.Entry> entries) {
        if (entries == null) return 0L;
        long stamp = entries.size();
        for (Store.Entry e : entries) {
            stamp = stamp * 31L + e.when;
            stamp = stamp * 31L + e.key.hashCode();
        }
        return stamp;
    }

    /** Squelette Films/Séries immédiat (1.6.36) : titre de
     *  section + barres placeholder, remplacé par les vraies
     *  rangées dès le calcul terminé. Aucun focus volé. */
    private void showCatalogSkeleton(String forTab) {
        catalogUiBuilt = false;
        if (catalogRowsLayout == null) return;
        try {
            catalogRowsLayout.removeAllViews();
            posterSlots.clear();
            catalogCardByKey.clear();
            catalogRowStates.clear();
            pendingCatalogRows = new ArrayList<>();
            builtCatalogCards = 0;
            catalogFocusedRow = -1;
            TextView label = makeLabel(
                    ("series".equals(forTab)
                            ? "Séries" : "Films")
                            + " — chargement…", 18, TEXT);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setPadding(dp(8), dp(14), dp(8), dp(8));
            catalogRowsLayout.addView(label);
            int barHeight = dp(estimatedCatalogRowHeightPx()
                    / Math.max(1, (int) getResources()
                            .getDisplayMetrics().density));
            for (int i = 0; i < 2; i++) {
                View bar = new View(this);
                bar.setBackground(posterPlaceholder());
                bar.setFocusable(false);
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                Math.max(dp(80), barHeight));
                lp.setMargins(dp(8), dp(6), dp(8), dp(6));
                bar.setLayoutParams(lp);
                catalogRowsLayout.addView(bar);
            }
            if (resultCountView != null) {
                resultCountView.setText(
                        ("series".equals(forTab)
                                ? "Séries" : "Films")
                                + " — chargement…");
            }
        } catch (Throwable e) {
            journalStartup("squelette-catalogue", e);
        }
    }

    private static List<Channel> immutableCopy(List<Channel> list) {
        return java.util.Collections.unmodifiableList(
                new ArrayList<>(list));
    }

    /** Calcul complet hors fil principal ; null si périmé. */
    private ListResult computeList(ListRequest req) {
        java.util.function.BooleanSupplier cancelled =
                () -> req.generation != listGeneration.get();
        if (cancelled.getAsBoolean()) return null;
        List<Channel> base = req.baseEntries != null
                ? resolve(req.baseEntries, req.source,
                        req.channelIndex,
                        "favoris".equals(req.tab))
                : req.base;
        // Onglet Adultes / Direct libre (1.6.45) : filtrage
        // hors fil principal, sur la copie immuable.
        if (req.baseEntries == null && base != null) {
            if (AdultChannels.TAB.equals(req.tab)) {
                base = AdultChannels.filterAdult(base);
            } else if ("direct".equals(req.tab)
                    || "replay".equals(req.tab)) {
                base = AdultChannels.filterNonAdult(base);
            }
        }
        List<Channel> filtered;
        if (req.catalog) {
            if ("series".equals(req.tab) && req.freeActive) {
                // Séries gratuites regroupées : recherche/tri/année
                // sur les séries ; les séries Internet Archive ont
                // déjà été cherchées par titre côté API, le filtre
                // local ne doit pas les écarter si le mot cherché
                // était dans un titre d'épisode.
                filtered = CatalogFilter.filterAndSort(base,
                        req.category, "", req.year, req.sort,
                        req.m3u, cancelled);
                if (filtered == null) return null;
                String[] tokens = CatalogFilter.queryTokens(req.query);
                if (tokens.length > 0) {
                    List<Channel> kept = new ArrayList<>();
                    for (Channel c : filtered) {
                        if (c.groupedArchive
                                || CatalogFilter.matchesTokens(
                                        c, tokens)) {
                            kept.add(c);
                        }
                    }
                    filtered = kept;
                }
            } else {
                filtered = CatalogFilter.filterAndSort(base,
                        req.category, req.query, req.year,
                        req.sort, req.m3u, cancelled);
                if (filtered == null) return null;
            }
        } else {
            filtered = CatalogFilter.filterPlain(base, req.category,
                    req.query, "replay".equals(req.tab), cancelled);
            if (filtered == null) return null;
        }
        // Groupes masqués/épinglés Direct (1.6.41) : masqués
        // exclus sauf catégorie explicitement choisie (alors
        // déjà filtrée), épinglés d'abord en tri stable.
        if (!req.catalog && ("direct".equals(req.tab)
                || "replay".equals(req.tab)
                || AdultChannels.TAB.equals(req.tab))) {
            if (req.category.isEmpty() && req.hiddenGroups != null
                    && !req.hiddenGroups.isEmpty()) {
                List<Channel> kept = new ArrayList<>();
                for (Channel c : filtered) {
                    if (!TvFeatures.isHidden(c.group,
                            req.hiddenGroups)) kept.add(c);
                }
                filtered = kept;
            }
            TvFeatures.sortPinnedFirst(filtered, req.pinnedGroups);
        }
        // Dédoublonnage (même flux répété par le fournisseur) puis
        // filtre « Favoris seulement » de la section (1.6.20).
        filtered = Library.dedupe(filtered);
        if (req.favoritesOnly) {
            filtered = Library.filterFavorites(
                    filtered, req.favoriteKeys);
        }
        if (cancelled.getAsBoolean()) return null;
        ListResult result = new ListResult();
        result.total = filtered.size();
        // Films/Séries : aucun plafond dur (1.6.27) — tout le
        // catalogue filtré est accessible, les vues cartes sont
        // fenêtrées/recyclées. Direct garde sa pagination liste.
        result.displayed = !req.catalog
                && result.total > req.displayLimit
                ? new ArrayList<>(filtered.subList(
                        0, req.displayLimit))
                : filtered;
        if (req.catalog) {
            // Rangées aussi en arrière-plan (résolution
            // favoris/récents incluse) : l'UI ne construit
            // que les cartes de la première tranche.
            result.rows = CatalogRows.build(result.displayed,
                    catalogTypeOnly(resolve(req.favoriteEntries,
                            req.source, req.channelIndex, true),
                            req.tab),
                    catalogTypeOnly(catalogRecents(
                            req.recentEntries, req.tab,
                            req.channelIndex, req.seriesSnapshot,
                            req.source), req.tab),
                    req.singleTitle, req.maxSpecial,
                    req.maxCategory, req.maxSingle, req.sort,
                    cancelled);
            if (result.rows == null
                    || cancelled.getAsBoolean()) return null;
        }
        // Libellés calculés ici (comptages Internet Archive
        // inclus : plus de balayage catalogue sur l'UI).
        boolean seriesTab = "series".equals(req.tab);
        int archiveLoaded = 0;
        int iaGrouped = 0;
        if (req.catalog && req.freeActive) {
            if (seriesTab) {
                archiveLoaded = req.iaSeriesLoaded;
                if (req.seriesSnapshot != null) {
                    for (Channel c : req.seriesSnapshot) {
                        if (c.groupedArchive) iaGrouped++;
                    }
                }
            } else if (req.base != null) {
                for (Channel c : req.base) {
                    if (!c.archiveId.isEmpty()) archiveLoaded++;
                }
            }
        }
        String iaGroup = seriesTab
                ? InternetArchive.SERIES_GROUP
                : InternetArchive.FILMS_GROUP;
        boolean iaMore = req.freeActive && req.catalog
                && (req.category.isEmpty()
                        || iaGroup.equals(req.category))
                && req.iaTotal > archiveLoaded && !req.iaLoading;
        if (!req.catalog && result.total > req.displayLimit) {
            result.moreVisible = true;
            result.moreText = "Afficher plus ("
                    + result.displayed.size() + " / "
                    + result.total + ")";
        } else if (iaMore) {
            result.moreVisible = true;
            result.moreText = "Charger plus Internet Archive ("
                    + archiveLoaded + " / " + req.iaTotal + ")";
        }
        String label = "films".equals(req.tab) ? "film(s)"
                : "series".equals(req.tab) ? "série(s)"
                : "élément(s)";
        String scope = "";
        if (req.catalog && req.freeActive) {
            if (req.iaLoading) {
                scope = " — Internet Archive en chargement…";
            } else if (req.iaTotal >= 0) {
                scope = " — Internet Archive : " + archiveLoaded
                        + " / " + req.iaTotal + " chargé(s)"
                        + (seriesTab ? ", regroupés en " + iaGrouped
                                + " série(s)" : "");
            }
        } else if (req.catalog && req.source != null
                && ("xtream".equals(req.source.type)
                        || StalkerProtocol.TYPE.equals(
                                req.source.type))) {
            scope = req.catalogLoading
                    ? " — catalogue complet en chargement…"
                    : req.catalogComplete
                            ? " — catalogue complet"
                            : " — catalogue pas encore chargé";
        }
        result.resultText = result.total + " résultat(s) " + label
                + (req.catalog
                        ? " — tout accessible au défilement"
                        : result.displayed.size() < result.total
                                ? ", " + result.displayed.size()
                                        + " affiché(s)" : "")
                + scope;
        if (req.source != null && result.displayed.isEmpty()) {
            if ("films".equals(req.tab)) {
                result.emptyStatus = req.vodEmpty
                        ? "Aucun film chargé pour l'instant (catalogue en chargement, ou source sans films)."
                        : "Aucun film ne correspond à la recherche ou aux filtres.";
            } else if ("series".equals(req.tab)) {
                result.emptyStatus = req.seriesEmpty
                        ? "Aucune série chargée pour l'instant (catalogue en chargement, ou source sans séries)."
                        : "Aucune série ne correspond à la recherche ou aux filtres.";
            } else if (AdultChannels.TAB.equals(req.tab)) {
                result.emptyStatus = "Aucune chaîne adulte "
                        + "détectée dans ta source (nom ou "
                        + "catégorie XXX / 18+ / Adult…). "
                        + "Donbonbon TV n'ajoute aucune source "
                        + "adulte : seules tes propres sources "
                        + "sont affichées.";
            } else if ("replay".equals(req.tab)) {
                result.emptyStatus =
                        "Aucune chaîne avec replay dans cette source.";
            } else if (req.favoritesOnly) {
                result.emptyStatus = "Aucun favori dans cette section "
                        + "pour cette source. Touche ☆ sur un élément "
                        + "pour l'ajouter, ou désactive le filtre "
                        + "« Favoris ».";
            } else if ("favoris".equals(req.tab)) {
                result.emptyStatus = "Aucun favori pour cette source. "
                        + "Touche ☆ sur une chaîne, un film ou une "
                        + "série pour l'ajouter.";
            } else if ("recents".equals(req.tab)) {
                result.emptyStatus = "Aucun élément récent pour cette "
                        + "source. Les films et épisodes commencés "
                        + "apparaîtront ici avec leur reprise.";
            }
        }
        return cancelled.getAsBoolean() ? null : result;
    }

    /** Application UI du résultat (dernière génération). */
    private void applyListResult(ListRequest req, ListResult result) {
        lastAppliedListGeneration = req.generation;
        displayed = result.displayed;
        lastFilteredTotal = result.total;
        updateFavoritesFilterButton();
        if (moreButton != null) {
            moreButton.setVisibility(result.moreVisible
                    ? View.VISIBLE : View.GONE);
            if (result.moreVisible) {
                moreButton.setText(result.moreText);
            }
        }
        if (resultCountView != null) {
            resultCountView.setText(result.resultText);
        }
        adapter.notifyDataSetChanged();
        updateContentLayout();
        if (req.catalog) {
            stopPreview();
            buildCatalogRows(result.rows);
        } else if ("direct".equals(req.tab)) {
            schedulePreviewForSelection();
        } else {
            stopPreview();
        }
        if (result.emptyStatus != null
                && (loadProgressLayout == null
                        || loadProgressLayout.getVisibility()
                                != View.VISIBLE)) {
            statusView.setText(result.emptyStatus);
        }
        syncPhoneStatusVisibility();
    }

    // Anti-double-déclenchement : le clic tactile peut arriver par
    // l'écouteur explicite de la ligne, le D-pad par onItemClick ;
    // un même élément ne doit s'ouvrir qu'une fois.
    private long lastOpenMs;
    private String lastOpenKey = "";

    private boolean alreadyOpening(String key) {
        long now = System.currentTimeMillis();
        if (key.equals(lastOpenKey) && now - lastOpenMs < 900) return true;
        lastOpenKey = key;
        lastOpenMs = now;
        return false;
    }

    private boolean playableUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
        return u.startsWith("http://") || u.startsWith("https://")
                || u.startsWith("rtsp://");
    }

    /** Chaîne/film/épisode Stalker pas encore résolu :
     *  le cmd portail doit passer par create_link. */
    private boolean stalkerUnresolved(Channel channel) {
        return channel != null
                && channel.stalkerCmd != null
                && !channel.stalkerCmd.isEmpty()
                && !playableUrl(channel.url);
    }

    private Source sourceForChannel(Channel channel) {
        if (active != null
                && active.id.equals(channel.sourceId)) {
            return active;
        }
        for (Source src : sources) {
            if (src.id.equals(channel.sourceId)) return src;
        }
        return active;
    }

    /** Résout le lien de lecture Stalker (create_link) en
     *  arrière-plan, puis relance l'action de lecture.
     *  Échec = message clair du portail, jamais de crash. */
    private void resolveStalkerThen(Channel channel,
                                    Runnable proceed) {
        if (stalkerBlockedOnPhone()) {
            showErrorDialog("Lecture MAC impossible",
                    PhoneLayout.STALKER_PHONE_MESSAGE);
            return;
        }
        Source source = sourceForChannel(channel);
        if (source == null) {
            showErrorDialog("Flux indisponible",
                    "Source Stalker introuvable pour « "
                            + channel.name + " ».");
            return;
        }
        Toast.makeText(this, "Ouverture de " + channel.name
                + " (portail MAC)…", Toast.LENGTH_SHORT).show();
        executeIo(() -> {
            try {
                String link = StalkerClient.createLink(
                        source, channel);
                channel.url = link;
                runOnUiThread(proceed);
            } catch (Throwable e) {
                runOnUiThread(() -> showErrorDialog(
                        "Lecture refusée par le portail",
                        e.getMessage() == null
                                ? "Le portail Stalker n'a pas "
                                        + "fourni le lien de "
                                        + "lecture."
                                : e.getMessage()));
            }
        });
    }

    /** MAC de cet appareil si lisible (Ethernet boîtier
     *  souvent, Wi-Fi bloqué par Android = placeholder
     *  rejeté) ; "" sinon, saisie manuelle alors requise. */
    private String deviceMacAddress() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs =
                    java.net.NetworkInterface
                            .getNetworkInterfaces();
            String fallback = "";
            while (ifs != null && ifs.hasMoreElements()) {
                java.net.NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String mac = StalkerProtocol.formatMacBytes(
                        ni.getHardwareAddress());
                if (mac.isEmpty()) continue;
                String name = ni.getName().toLowerCase(
                        java.util.Locale.ROOT);
                if (name.startsWith("eth") || name.startsWith("en")) {
                    return mac;
                }
                if (fallback.isEmpty()) fallback = mac;
            }
            return fallback;
        } catch (Throwable e) {
            return "";
        }
    }

    /** Lecture demandée pendant une actualisation catalogue :
     *  l'actualisation est annulée (sockets fermés, catalogue
     *  conservé) avant d'ouvrir le flux. Depuis 1.6.27/1.6.32,
     *  le catalogue utilisable pendant le refresh arrière-plan
     *  permettait lecture + catalogue en parallèle vers un
     *  panneau à 1 connexion : refus en cascade. */
    private void cancelCatalogLoadForPlayback() {
        if ((loadGate.isBlocking() || loadGate.isBackground())
                && networkLoadsInFlight.get() > 0) {
            journalCatalog("session evenement="
                    + "lecture-prioritaire-annule-catalogue");
            cancelCatalogLoading();
        }
    }

    /** Interaction : un écart >= 5 min marque la session
     *  possiblement périmée pour la prochaine ouverture
     *  chaîne (aperçu/socket fournisseur), sans rien lancer. */
    private void noteUserInteraction() {
        long now = System.currentTimeMillis();
        if (IdleCatalogPolicy.longIdleBeforeOpen(
                lastInteractionMs, 0, now)) {
            longIdlePending = true;
        }
        lastInteractionMs = now;
    }

    /** Prépare une ouverture chaîne propre après longue
     *  inactivité : aperçu fermé et libéré (socket/session
     *  périmés), images en file annulées, catalogue/EPG en
     *  cours annulés, sockets HTTP restants fermés. Ensuite
     *  un seul essai borné côté lecteur, 1 connexion. */
    private boolean prepareFreshChannelOpen(Channel channel) {
        boolean fresh = longIdlePending && channel != null
                && !channel.vod && !channel.series;
        PlaylistHolder.freshSingleAttempt = fresh;
        if (!fresh) return false;
        longIdlePending = false;
        stopPreview();
        if (previewPlayer != null) {
            try {
                previewPlayer.release();
            } catch (Throwable ignored) {
            }
            previewPlayer = null;
            previewListener = null;
            if (previewView != null) previewView.setPlayer(null);
        }
        cancelQueuedPosterRequests();
        cancelCatalogLoadForPlayback();
        int closed = Net.closeAllOpen();
        journalCatalog("ouverture-chaine-apres-inactivite"
                + " sockets_fermes=" + closed);
        return true;
    }

    private void playAt(int pos) {
        try {
            playAtInternal(pos);
        } catch (Throwable e) {
            journalStartup("ouverture-lecture", e);
        }
    }

    private void playAtInternal(int pos) {
        if (loadGate.isBlocking()) return;
        if (pos < 0 || pos >= displayed.size()) return;
        Channel chosen = displayed.get(pos);
        if (!checkParental(chosen,
                () -> playAtInternal(pos))) return;
        if (alreadyOpening(tab + ":" + pos + ":" + chosen.name)) return;
        // Plein écran sur la chaîne en aperçu : le lecteur d'aperçu
        // est transmis tel quel au lecteur plein écran (même flux,
        // pas de reconnexion). Sinon l'aperçu s'arrête d'abord :
        // une seule connexion flux à la fois.
        boolean handoff = "direct".equals(tab) && previewPlayer != null
                && !longIdlePending
                && chosen.key().equals(previewStartedKey);
        if (!handoff) stopPreview();
        if (Library.isSeriesContainer(chosen) || chosen.vod) {
            // Clic film/série = fiche (affiche, acteurs
            // cliquables, lecture/reprise, saisons, favori).
            showTitleDetail(chosen);
            return;
        }
        if ("replay".equals(tab)) {
            Toast.makeText(this, "Replay — " + chosen.name + "…",
                    Toast.LENGTH_SHORT).show();
            showReplayDialog(chosen);
            return;
        }
        if (!chosen.archiveId.isEmpty() && chosen.url.isEmpty()) {
            playArchiveFilm(chosen);
            return;
        }
        if (stalkerUnresolved(chosen)) {
            resolveStalkerThen(chosen,
                    () -> launchAt(pos, chosen, handoff));
            return;
        }
        if (!playableUrl(chosen.url)) {
            showErrorDialog("Flux indisponible",
                    "« " + chosen.name + " » n'a pas de lien de lecture "
                            + "utilisable dans ta source. Essaie un autre "
                            + "élément, ou resynchronise la source.");
            return;
        }
        long offer = handoff ? 0 : resumeOfferPosition(chosen);
        if (offer > 0) {
            boolean episode = Library.KIND_EPISODE.equals(
                    Library.kindOf(chosen));
            String resume = ResumeChoice.filmResumeLabel(offer);
            if (episode) {
                Store.Entry entry = store.recentEntry(chosen);
                int epSeason = SeriesSeasons.seasonOf(chosen);
                int epNumber = SeriesSeasons.episodeOf(chosen);
                if (entry != null && epNumber <= 0) {
                    epSeason = entry.season;
                    epNumber = entry.episode;
                }
                resume = ResumeChoice.seriesResumeLabel(
                        epSeason, epNumber, offer);
            }
            showResumeChoiceDialog(chosen.name, resume,
                    episode ? ResumeChoice.episodeBeginningLabel()
                            : ResumeChoice.filmBeginningLabel(),
                    () -> launchAt(pos, chosen, false),
                    () -> {
                        store.clearProgress(chosen);
                        launchAt(pos, chosen, false);
                    });
            return;
        }
        launchAt(pos, chosen, handoff);
    }

    private void launchAt(int pos, Channel chosen, boolean handoff) {
        // Aucun empilement d'ouvertures (double OK, zap
        // pendant transition) : une seule à la fois.
        if (playerLaunchInFlight) return;
        playerLaunchInFlight = true;
        if (longIdlePending) handoff = false;
        // Pas de Toast « Ouverture de … » (1.6.43) : pastille
        // système restée bloquée à l'écran sur boîtier alors
        // que image+son jouaient ; l'overlay du lecteur
        // affiche déjà le nom de la chaîne.
        PlaylistHolder.parentChannel = null;
        if (pos >= 0 && pos < displayed.size()
                && displayed.get(pos).key().equals(chosen.key())) {
            PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(displayed);
            PlaylistHolder.index = pos;
        } else {
            // Liste rafraîchie pendant le dialogue : lire
            // l'élément choisi, pas son ancien index.
            PlaylistHolder.source = active;
            PlaylistHolder.channels = new ArrayList<>(
                    java.util.Collections.singletonList(chosen));
            PlaylistHolder.index = 0;
        }
        // Écritures récents/historique différées après le
        // lancement : aucune écriture chiffrée synchrone sur
        // le fil principal pendant l'ouverture (1.6.43).
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (store != null) {
                store.addRecent(chosen);
                recordZap(chosen);
            }
        }, 800L);
        if (handoff) {
            cancelPendingPreview();
            if (previewListener != null) {
                previewPlayer.removeListener(previewListener);
            }
            previewView.setPlayer(null);
            PlaylistHolder.handoffPlayer = previewPlayer;
            PlaylistHolder.handoffKey = chosen.key();
            previewPlayer = null;
            previewChannel = null;
            previewStartedKey = "";
        }
        if (!prepareFreshChannelOpen(chosen)) {
            cancelCatalogLoadForPlayback();
        }
        playerReturnPending = true;
            startActivity(new Intent(this, PlayerActivity.class));
    }

    // ------------------------------------- Aperçu Direct (refonte)

    private boolean isWideLayout() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    private boolean previewEnabled() {
        return PreviewPolicy.enabled(store.previewEnabled(),
                getResources().getConfiguration().screenWidthDp);
    }

    private CatalogLayout catalogMetrics() {
        android.content.res.Configuration c =
                getResources().getConfiguration();
        return CatalogLayout.forScreen(c.screenWidthDp, c.screenHeightDp);
    }

    /** Bascule liste+aperçu / rangées catalogue et orientation
     *  selon la largeur : côte à côte si large (TV, paysage),
     *  aperçu en haut + liste dessous si étroit (téléphone). */
    private void updateContentLayout() {
        if (directLayout == null || catalogLayout == null) return;
        boolean catalog = isCatalogTab();
        // Anti-relayout (1.6.25) : même état = rien à refaire
        // (avant : LayoutParams recréés à chaque refresh).
        android.content.res.Configuration cfg =
                getResources().getConfiguration();
        String layoutKey = tab + "|" + catalog + "|"
                + cfg.screenWidthDp + "x" + cfg.screenHeightDp
                + "|" + previewEnabled() + "|" + isPhoneLayout();
        if (layoutKey.equals(lastContentLayoutKey)) {
            applyPhoneChrome();
            return;
        }
        lastContentLayoutKey = layoutKey;
        catalogLayout.setVisibility(catalog ? View.VISIBLE : View.GONE);
        directLayout.setVisibility(catalog ? View.GONE : View.VISIBLE);
        // Boîtier TV (720p/1080p densité 2.0 = 360/540 dp de haut) :
        // en Films/Séries, en-tête masqué et contrôles resserrés,
        // sinon les rangées d'affiches sont écrasées hors écran.
        CatalogLayout metrics = catalogMetrics();
        // Smartphone : en-tête compact toujours visible (pas le
        // masquage boîtier), barre basse, pas de hero fixe.
        boolean compactCatalog = catalog && metrics.compact
                && !isPhoneLayout();
        if (tabsLayout != null) {
            // Boîtier/TV : menu latéral télécommande, onglets
            // masqués. Smartphone (1.6.42) : barre basse seule
            // — avant, ce code réaffichait les onglets haut
            // sur téléphone portrait (doublon haut/bas), et
            // applyPhoneChrome ne corrigeait pas (chromeKey
            // inchangée = retour anticipé).
            tabsLayout.setVisibility(PhoneLayout.showTopTabs(
                    isPhoneLayout(), isWideLayout())
                    ? View.VISIBLE : View.GONE);
        }
        if (headerLayout != null) {
            headerLayout.setVisibility(compactCatalog
                    ? View.GONE : View.VISIBLE);
        }
        boolean phoneLandCatalog = MobileLayoutPolicy
                .phoneLandscapeCatalog(isPhoneLayout(),
                        cfg.screenWidthDp, cfg.screenHeightDp,
                        catalog);
        if (statusView != null) {
            statusView.setVisibility(compactCatalog
                    || phoneLandCatalog
                    ? View.GONE : View.VISIBLE);
        }
        if (resultCountView != null) {
            resultCountView.setVisibility(compactCatalog
                    || phoneLandCatalog
                    ? View.GONE : View.VISIBLE);
        }
        int controlH = compactCatalog ? dp(38)
                : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (searchField != null) {
            searchField.setPadding(dp(18), compactCatalog ? dp(4) : dp(10),
                    dp(18), compactCatalog ? dp(4) : dp(10));
            searchField.setLayoutParams(new LinearLayout.LayoutParams(
                    0, controlH, 1f));
        }
        for (Button b : tabButtons) {
            b.setMinHeight(compactCatalog ? dp(36) : dp(48));
            b.setPadding(dp(6), compactCatalog ? dp(2) : dp(8),
                    dp(6), compactCatalog ? dp(2) : dp(8));
        }
        if (categoryButton != null) {
            categoryButton.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, controlH));
        }
        if (heroLayout != null) {
            heroLayout.setPadding(dp(6), compactCatalog ? dp(2) : dp(6),
                    dp(6), compactCatalog ? dp(2) : dp(6));
        }
        if (heroTitle != null) {
            heroTitle.setTextSize(metrics.compact ? 20 : 26);
            heroTitle.setMaxLines(metrics.compact ? 1 : 2);
        }
        if (heroMeta != null) {
            heroMeta.setMaxLines(metrics.compact ? 2 : 5);
        }
        heroPoster.setLayoutParams(new LinearLayout.LayoutParams(
                dp(metrics.heroPosterWidthDp),
                dp(metrics.heroPosterHeightDp)));
        boolean wide = isWideLayout();
        if (lastWideLayout == null || lastWideLayout != wide) {
            lastWideLayout = wide;
            directLayout.removeAllViews();
            if (wide) {
                directLayout.setOrientation(LinearLayout.HORIZONTAL);
                listView.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f));
                previewPanel.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                previewView.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(MobileLayoutPolicy.previewHeightDp(
                                isPhoneLayout(), cfg.screenWidthDp,
                                cfg.screenHeightDp, true))));
                directLayout.addView(listView);
                directLayout.addView(previewPanel);
            } else {
                directLayout.setOrientation(LinearLayout.VERTICAL);
                previewPanel.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                previewView.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(MobileLayoutPolicy.previewHeightDp(
                                isPhoneLayout(), cfg.screenWidthDp,
                                cfg.screenHeightDp, false))));
                listView.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                directLayout.addView(previewPanel);
                directLayout.addView(listView);
            }
        }
        previewPanel.setVisibility("direct".equals(tab)
                && previewEnabled() ? View.VISIBLE : View.GONE);
        if (!previewEnabled()) {
            // Smartphone par défaut : liste pleine largeur.
            listView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        applyPhoneChrome();
    }

    /** Clic tactile sur une ligne : en Direct, premier toucher =
     *  sélection + aperçu, toucher à nouveau la même chaîne (ou
     *  l'aperçu) = plein écran. Autres onglets : ouverture directe.
     *  Le D-pad passe par onItemClick (OK = plein écran). */
    private void onRowTap(int pos) {
        if (loadGate.isBlocking()) return;
        if (!"direct".equals(tab) || !previewEnabled()) {
            playAt(pos);
            return;
        }
        if (pos < 0 || pos >= displayed.size()) return;
        Channel chosen = displayed.get(pos);
        boolean already = previewChannel != null
                && previewChannel.key().equals(chosen.key());
        directSelectedPos = pos;
        listView.setSelection(pos);
        if (already) {
            playAt(pos);
        } else {
            // Toucher délibéré : délai plus court que le D-pad.
            schedulePreview(chosen, 250);
        }
    }

    private void schedulePreviewForSelection() {
        if (!"direct".equals(tab) || displayed.isEmpty()) {
            stopPreview();
            showPreviewInfo(null, displayed.isEmpty()
                    ? "Aucune chaîne à afficher." : "");
            return;
        }
        // Pendant une recherche au clavier, pas d'aperçu surprise.
        if (searchField != null && searchField.hasFocus()) {
            stopPreview();
            return;
        }
        int pos = listView.getSelectedItemPosition();
        if (pos < 0 || pos >= displayed.size()) pos = directSelectedPos;
        if (pos < 0 || pos >= displayed.size()) {
            // Écran large/TV : aperçu de la première chaîne d'office.
            // Téléphone étroit : on attend un toucher (données).
            if (!isWideLayout()) {
                showPreviewInfo(null, "Touche une chaîne pour l'aperçu, "
                        + "touche-la à nouveau pour le plein écran.");
                return;
            }
            pos = 0;
        }
        directSelectedPos = pos;
        schedulePreview(displayed.get(pos), PREVIEW_DELAY_MS);
    }

    /** Programme l'aperçu après un délai anti-rebond : en zappant
     *  vite dans la liste, aucun flux intermédiaire ne démarre.
     *  L'aperçu précédent est arrêté dès le changement. */
    private void schedulePreview(Channel channel, long delayMs) {
        if (!loadGate.previewAllowed()) return;
        if (channel == null || !previewEnabled()) return;
        if (isChannelLocked(channel)) {
            // Chaîne verrouillée : aucun aperçu automatique,
            // OK demandera le PIN.
            cancelPendingPreview();
            stopPreviewPlayer();
            previewChannel = channel;
            previewStartedKey = "";
            showPreviewInfo(channel,
                    "🔒 Chaîne verrouillée — OK pour saisir le PIN");
            return;
        }
        if (stalkerUnresolved(channel)) {
            if (previewChannel != null
                    && previewChannel.key().equals(channel.key())) {
                return; // résolution déjà en cours
            }
            cancelPendingPreview();
            stopPreviewPlayer();
            previewChannel = channel;
            previewStartedKey = "";
            previewFailedKey = "";
            showPreviewInfo(channel, "Aperçu…");
            Source source = sourceForChannel(channel);
            executeIo(() -> {
                try {
                    channel.url = StalkerClient.createLink(
                            source, channel);
                    runOnUiThread(() -> {
                        if (previewChannel == channel
                                && "direct".equals(tab)) {
                            startPreview(channel);
                        }
                    });
                } catch (Throwable e) {
                    runOnUiThread(() -> {
                        if (previewChannel == channel) {
                            previewFailedKey = channel.key();
                            showPreviewInfo(channel,
                                    "Aperçu indisponible — le "
                                            + "portail a refusé le "
                                            + "lien (MAC ?).");
                        }
                    });
                }
            });
            return;
        }
        if (!playableUrl(channel.url)) {
            stopPreview();
            showPreviewInfo(channel,
                    "Aperçu indisponible pour cette chaîne.");
            return;
        }
        if (previewChannel != null
                && previewChannel.key().equals(channel.key())
                && (pendingPreview != null
                        || channel.key().equals(previewStartedKey)
                        || channel.key().equals(previewFailedKey))) {
            return; // déjà programmé, en cours, ou en échec connu
        }
        cancelPendingPreview();
        stopPreviewPlayer();
        previewChannel = channel;
        previewStartedKey = "";
        previewFailedKey = "";
        previewTriedAlt = false;
        showPreviewInfo(channel, "Aperçu…");
        pendingPreview = () -> {
            pendingPreview = null;
            startPreview(channel);
        };
        previewHandler.postDelayed(pendingPreview, delayMs);
    }

    private void startPreview(Channel channel) {
        // Lecture seulement (jamais connexion/catalogue) et
        // filet Throwable : un échec lecteur/FFmpeg natif ne
        // doit jamais fermer l'app, l'aperçu devient
        // simplement indisponible.
        if (!loadGate.previewAllowed()) return;
        try {
            startPreviewInternal(channel);
        } catch (Throwable e) {
            journalStartup("apercu-lecture", e);
            try {
                if (previewPlayer != null) {
                    previewPlayer.release();
                    previewPlayer = null;
                    previewListener = null;
                }
                if (previewView != null) {
                    previewView.setPlayer(null);
                }
                previewStartedKey = "";
                if (channel != null) {
                    previewFailedKey = channel.key();
                }
                if (previewStatus != null) {
                    previewStatus.setText("Aperçu indisponible — "
                            + "OK/clic pour essayer en plein écran");
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void startPreviewInternal(Channel channel) {
        if (!loadGate.previewAllowed()) return;
        if (!activityResumed || !"direct".equals(tab)
                || previewChannel != channel) {
            return;
        }
        if (previewPlayer != null
                && PlayerAudio.mode(this) != PlayerAudio.modeOf(previewPlayer)) {
            previewPlayer.release();
            previewPlayer = null;
            previewListener = null;
        }
        if (previewPlayer == null) {
            previewPlayer = PlayerAudio.newPlayer(this);
            previewListener = new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY
                            && previewChannel != null) {
                        // Aperçu frais prouvé : session non périmée.
                        longIdlePending = false;
                        previewStatus.setText("Aperçu — OK/clic sur "
                                + "l'aperçu pour le plein écran");
                    }
                }

                @Override
                public void onRenderedFirstFrame() {
                    previewSurface.onFirstFrame();
                }

                @Override
                public void onTracksChanged(
                        androidx.media3.common.Tracks tracks) {
                    updatePreviewVideoState(tracks);
                    try {
                        PlayerAudio.onTracksChanged(
                                MainActivity.this,
                                previewPlayer, tracks, "apercu");
                    } catch (Throwable e) {
                        journalStartup("apercu-pistes-audio", e);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    Channel current = previewChannel;
                    if (current == null) return;
                    String previewFallback =
                            FluidityPolicy.fallbackUrl(current);
                    if (!previewTriedAlt
                            && playableUrl(previewFallback)) {
                        previewTriedAlt = true;
                        previewCurrentUrl = previewFallback;
                        PlayerAudio.configure(MainActivity.this, previewPlayer);
                        previewPlayer.stop();
                        previewPlayer.clearMediaItems();
                        previewPlayer.setMediaItem(
                                MediaItem.fromUri(previewFallback));
                        previewPlayer.prepare();
                        PlayerAudio.ensureAudible(previewPlayer);
                        previewPlayer.setPlayWhenReady(true);
                        return;
                    }
                    previewStartedKey = "";
                    previewFailedKey = current.key();
                    previewStatus.setText("Aperçu indisponible — "
                            + "OK/clic pour essayer en plein écran");
                }
            };
            previewPlayer.addListener(previewListener);
        }
        if (previewKeepSurfacePhase) {
            previewKeepSurfacePhase = false;
        } else {
            previewSurface.resetForNewStream(
                    System.currentTimeMillis());
            previewVideoState =
                    VideoSurfacePolicy.VideoState.UNKNOWN;
        }
        previewView.setPlayer(previewPlayer);
        // Ancien flux fermé avant le nouveau (1 connexion).
        previewPlayer.stop();
        previewPlayer.clearMediaItems();
        PlayerAudio.configure(this, previewPlayer);
        // Direct .ts préféré au .m3u8 (1.6.36), repli auto.
        // Relance gel : même URL que celle qui jouait.
        String url = previewRelaunchUrl != null
                && !previewRelaunchUrl.isEmpty()
                ? previewRelaunchUrl
                : FluidityPolicy.preferredUrl(channel);
        previewRelaunchUrl = "";
        previewCurrentUrl = url;
        previewPlayer.setMediaItem(MediaItem.fromUri(url));
        previewPlayer.prepare();
        PlayerAudio.ensureAudible(previewPlayer);
        previewPlayer.setPlayWhenReady(true);
        previewStartedKey = channel.key();
        previewHandler.removeCallbacks(previewWatchdogTick);
        previewHandler.postDelayed(previewWatchdogTick,
                PlayerWatchdog.TICK_MS);
    }

    private String previewRelaunchUrl = "";

    /** État piste vidéo aperçu (présente/supportée/absente). */
    private void updatePreviewVideoState(
            androidx.media3.common.Tracks tracks) {
        try {
            boolean present = false;
            boolean supported = false;
            if (tracks != null) {
                for (androidx.media3.common.Tracks.Group group
                        : tracks.getGroups()) {
                    if (group.getType()
                            != androidx.media3.common.C
                                    .TRACK_TYPE_VIDEO) {
                        continue;
                    }
                    for (int i = 0; i < group.length; i++) {
                        present = true;
                        if (group.isTrackSupported(i)) {
                            supported = true;
                        }
                    }
                }
            }
            previewVideoState = !present
                    ? VideoSurfacePolicy.VideoState.ABSENT
                    : supported
                    ? VideoSurfacePolicy.VideoState
                            .PRESENT_SUPPORTED
                    : VideoSurfacePolicy.VideoState
                            .PRESENT_UNSUPPORTED;
        } catch (Throwable ignored) {
            previewVideoState =
                    VideoSurfacePolicy.VideoState.UNKNOWN;
        }
    }

    /**
     * Watchdog image aperçu Direct : retourne true si le
     * tick doit continuer. Même récupération bornée que le
     * plein écran ; au bout, aperçu arrêté et liste propre
     * (jamais de redémarrage boîtier, 1 connexion : l'ancien
     * flux est fermé avant la relance, aucun voisin préchargé).
     */
    private boolean observePreviewSurface() {
        try {
            if (previewPlayer == null || previewChannel == null
                    || previewStartedKey.isEmpty()
                    || !activityResumed
                    || !"direct".equals(tab)) {
                return false;
            }
            long frames = -1L;
            try {
                androidx.media3.exoplayer.DecoderCounters c =
                        previewPlayer.getVideoDecoderCounters();
                if (c != null) {
                    c.ensureUpdated();
                    frames = c.renderedOutputBufferCount;
                }
            } catch (Throwable ignored) {
            }
            VideoSurfacePolicy.Action action =
                    previewSurface.observe(
                            System.currentTimeMillis(),
                            previewPlayer.isPlaying(),
                            Math.max(0, previewPlayer
                                    .getCurrentPosition()),
                            previewVideoState, frames);
            Channel channel = previewChannel;
            switch (action) {
                case HIDE_OVERLAY_REATTACH:
                    Log.w("DonbonbonPreview",
                            "image apercu absente/figee"
                                    + " (audio actif): reattache");
                    if (previewView != null) {
                        previewView.setPlayer(null);
                        previewView.post(() -> {
                            if (previewPlayer != null
                                    && previewChannel == channel
                                    && previewView != null) {
                                previewView.setPlayer(
                                        previewPlayer);
                            }
                        });
                    }
                    return true;
                case RELAUNCH_SAME:
                    Log.w("DonbonbonPreview",
                            "image apercu figee: relance"
                                    + " meme flux bornee");
                    previewSurface.noteRelaunched(
                            System.currentTimeMillis());
                    previewKeepSurfacePhase = true;
                    previewRelaunchUrl = previewCurrentUrl;
                    if (previewStatus != null) {
                        previewStatus.setText(
                                "Image figée : relance de"
                                        + " l'aperçu…");
                    }
                    // startPreviewInternal ferme l'ancien
                    // flux (stop + clear) avant le nouveau
                    // et réarme ce tick.
                    startPreviewInternal(channel);
                    return false;
                case HIDE_OVERLAY_AUDIO_ONLY:
                    if (previewStatus != null) {
                        previewStatus.setText(
                                "Aperçu audio seul : pas de"
                                        + " piste vidéo");
                    }
                    return true;
                case SHOW_VIDEO_ERROR:
                    Log.w("DonbonbonPreview",
                            "image apercu figee persistante:"
                                    + " arret apercu, liste propre");
                    stopPreviewPlayer();
                    previewFailedKey = channel.key();
                    if (previewStatus != null) {
                        previewStatus.setText(previewVideoState
                                == VideoSurfacePolicy.VideoState
                                        .PRESENT_UNSUPPORTED
                                ? "Image non décodable sur ce"
                                        + " boîtier — OK pour"
                                        + " essayer en plein écran"
                                : "Image figée malgré la"
                                        + " relance — OK pour le"
                                        + " plein écran ou change"
                                        + " de chaîne");
                    }
                    return false;
                default:
                    return true;
            }
        } catch (Throwable ignored) {
            // Le watchdog aperçu ne doit jamais fermer l'app.
            return false;
        }
    }

    private void cancelPendingPreview() {
        if (pendingPreview != null) {
            previewHandler.removeCallbacks(pendingPreview);
            pendingPreview = null;
        }
    }

    private void stopPreviewPlayer() {
        previewHandler.removeCallbacks(previewWatchdogTick);
        if (previewPlayer != null) {
            previewPlayer.stop();
            previewPlayer.clearMediaItems();
        }
        previewStartedKey = "";
    }

    /** Arrêt complet de l'aperçu (changement d'onglet/source,
     *  dialogue, plein écran sans passation, arrière-plan). */
    private void stopPreview() {
        cancelPendingPreview();
        stopPreviewPlayer();
        previewChannel = null;
        previewFailedKey = "";
    }

    private void showPreviewInfo(Channel channel, String status) {
        if (previewTitle == null) return;
        if (channel == null) {
            previewTitle.setText("Aperçu");
            previewMeta.setText("");
            previewLogo.setImageBitmap(null);
        } else {
            previewTitle.setText(channel.name);
            StringBuilder sb = new StringBuilder();
            if (channel.group != null && !channel.group.isEmpty()) {
                sb.append(channel.group);
            }
            if (epg != null) {
                String nowNext = epg.nowNext(channel.tvgId);
                if (!nowNext.isEmpty()) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append(nowNext);
                }
            }
            if (channel.isFavoriteable() && store.isFavorite(channel)) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append("★ Favori");
            }
            previewMeta.setText(sb.toString());
            previewLogo.setImageBitmap(null);
            previewLogo.setBackground(posterPlaceholder());
            if (PosterPolicy.isLoadableImageUrl(channel.logo)) {
                loadLogo(channel.logo, previewLogo);
            }
        }
        previewStatus.setText(status == null ? "" : status);
        updatePreviewFavoriteButton(channel);
    }

    // --------------------------------- Rangées Films/Séries (refonte)

    private List<Channel> catalogTypeOnly(List<Channel> channels) {
        return catalogTypeOnly(channels, tab);
    }

    private List<Channel> catalogTypeOnly(List<Channel> channels,
                                          String tabSnapshot) {
        List<Channel> out = new ArrayList<>();
        if (channels == null) return out;
        for (Channel c : channels) {
            boolean keep = "films".equals(tabSnapshot) ? c.vod
                    : c.groupedSeries
                            || (c.series && c.url.isEmpty());
            if (keep) out.add(c);
        }
        return out;
    }


    // ---- Position exacte Films/Séries (1.6.37 / 1.7.34) ----

    /** Snapshot courant de l'onglet, créé/réinitialisé si
     *  les paramètres d'affichage ont changé. */
    private CatalogPosition catalogPositionSnapshot() {
        CatalogPosition snap = catalogPositions.get(tab);
        if (snap == null || !snap.matches(tab, category, query,
                currentSort(), currentYear(),
                favoritesOnlyCurrent())) {
            snap = new CatalogPosition();
            snap.tab = tab;
            snap.category = category;
            snap.query = query;
            snap.sort = currentSort();
            snap.year = currentYear();
            snap.favoritesOnly = favoritesOnlyCurrent();
            catalogPositions.put(tab, snap);
        }
        return snap;
    }

    /** Capture complète : item/rangée au focus + scrolls.
     *  Appelée au focus, au clic, avant fiche/favori/lecture
     *  (onPause) — jamais pendant une reconstruction, qui
     *  remet les scrolls à 0 temporairement. */
    private void captureCatalogPosition() {
        if (!isCatalogTab() || buildingCatalogRows
                || catalogDialogOpen > 0
                || frozenCatalogPosition != null) return;
        CatalogPosition snap = catalogPositionSnapshot();
        snap.rowIndex = catalogFocusedRow;
        snap.rowTitle = catalogFocusedRowTitle;
        snap.itemIndex = catalogFocusedItem;
        snap.itemKey = catalogFocusedKey;
        if (catalogScroll != null) {
            snap.scrollY = catalogScroll.getScrollY();
        }
        for (CatalogRowState st : catalogRowStates) {
            int sx = st.scroller != null
                    ? st.scroller.getScrollX() : st.scrollX;
            if (sx > 0 || snap.rowScrollX.containsKey(
                    st.row.title)) {
                snap.rowScrollX.put(st.row.title, sx);
            }
        }
    }

    /** Capture scroll seul (défilement tactile sans focus) :
     *  ne réinitialise jamais un snapshot d'autres paramètres. */
    private void captureCatalogScroll() {
        if (!isCatalogTab() || buildingCatalogRows) return;
        CatalogPosition snap = catalogPositions.get(tab);
        if (snap == null || !snap.matches(tab, category, query,
                currentSort(), currentYear(),
                favoritesOnlyCurrent())) return;
        if (catalogScroll != null) {
            snap.scrollY = catalogScroll.getScrollY();
        }
    }

    /** Capture allégée au focus carte (1.6.40) : item,
     *  scroll vertical et scroll de la rangée focalisée
     *  seulement — pas la boucle sur toutes les rangées à
     *  chaque appui D-pad. La capture complète reste faite
     *  au clic et en onPause (position exacte préservée). */
    private void captureCatalogFocusPosition(
            CatalogRowState rowState) {
        if (!isCatalogTab() || buildingCatalogRows
                || catalogDialogOpen > 0
                || frozenCatalogPosition != null) return;
        CatalogPosition snap = catalogPositionSnapshot();
        snap.rowIndex = catalogFocusedRow;
        snap.rowTitle = catalogFocusedRowTitle;
        snap.itemIndex = catalogFocusedItem;
        snap.itemKey = catalogFocusedKey;
        if (catalogScroll != null) {
            snap.scrollY = catalogScroll.getScrollY();
        }
        if (rowState != null && rowState.scroller != null) {
            int sx = rowState.scroller.getScrollX();
            if (sx > 0 || snap.rowScrollX.containsKey(
                    rowState.row.title)) {
                snap.rowScrollX.put(rowState.row.title, sx);
            }
        }
    }

    /** Item visé par une carte (focus/clic/étoile). */
    private void noteCatalogItem(Channel channel,
                                 CatalogRowState rowState,
                                 int itemIndex) {
        catalogFocusedKey = channel == null ? "" : channel.key();
        catalogFocusedRow = rowState == null ? -1 : rowState.index;
        catalogFocusedRowTitle = rowState == null
                ? "" : rowState.row.title;
        catalogFocusedItem = itemIndex;
        captureCatalogPosition();
    }

    /** Snapshot restaurable pour la vue courante, ou null. */
    private CatalogPosition restorableCatalogPosition() {
        if (!isCatalogTab() || focusCatalogOnNextBuild) return null;
        CatalogPosition snap = frozenCatalogPosition != null
                ? frozenCatalogPosition
                : catalogPositions.get(tab);
        if (snap == null) return null;
        if (!snap.matches(tab, category, query, currentSort(),
                currentYear(), favoritesOnlyCurrent())) {
            // Recherche/catégorie/tri/année/filtre changés :
            // nouvelle vue, repartir en haut.
            catalogPositions.remove(tab);
            return null;
        }
        return snap.hasItem() || snap.scrollY > 0 ? snap : null;
    }

    /** Focus exact après fermeture fiche/dialogue : rangée
     *  et item du snapshot, scrolls exacts, sans le
     *  recentrage automatique du listener de focus. */
    private boolean restoreCatalogFocus() {
        if (!isCatalogTab() || catalogRowStates.isEmpty()) {
            return false;
        }
        CatalogPosition snap = restorableCatalogPosition();
        if (snap == null) return false;
        int rowIndex = snap.resolveRow(pendingCatalogRows);
        if (rowIndex < 0
                || rowIndex >= catalogRowStates.size()) {
            return false;
        }
        CatalogRowState st = catalogRowStates.get(rowIndex);
        int itemIndex = snap.resolveItem(st.row);
        if (itemIndex < 0) return false;
        View card = catalogCardAt(st, itemIndex);
        if (card == null) return false;
        restoringCatalogPosition = true;
        try {
            if (catalogScroll != null) {
                catalogScroll.scrollTo(0, snap.scrollY);
            }
            if (st.scroller != null) {
                st.scroller.scrollTo(
                        snap.scrollXFor(st.row.title), 0);
            }
            card.requestFocus();
        } finally {
            restoringCatalogPosition = false;
        }
        frozenCatalogPosition = null;
        schedulePosterScan();
        return true;
    }

    /** Reconstruit les rangées d'affiches depuis la liste filtrée
     *  (recherche/tri/année/catégorie déjà appliqués). Le focus
     *  D-pad est restauré sur la même affiche après reconstruction.
     *  Mode léger boîtier (1.6.7) : seules les premières rangées
     *  sont construites, la suite s'ajoute au défilement/focus
     *  (maybeAppendCatalogRows) ; les affiches ne se téléchargent
     *  que visibles + petite marge (requestVisiblePosters), plus
     *  les 180 d'un coup qui faisaient ramer le Formuler. */
    private void buildCatalogRows() {
        buildCatalogRows(null);
    }

    /** Rangées pré-calculées en arrière-plan (1.6.25) ;
     *  null = calcul local de repli (anciens appels). */
    private void buildCatalogRows(
            List<CatalogRows.Row> prebuiltRows) {
        if (catalogRowsLayout == null
                || loadGate.isBlocking()) return;
        boolean hadFocus = false;
        View focused = getCurrentFocus();
        for (View v = focused; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == catalogRowsLayout) { hadFocus = true; break; }
            if (!(v.getParent() instanceof View)) break;
        }
        final int savedScrollY = preserveCatalogScrollOnce
                && catalogScroll != null
                ? catalogScroll.getScrollY() : 0;
        preserveCatalogScrollOnce = false;
        // Position exacte à restaurer (retour fiche/favori/
        // lecture, reconstruction à paramètres inchangés).
        final CatalogPosition restoreSnap =
                restorableCatalogPosition();
        buildingCatalogRows = true;
        catalogRowsLayout.removeAllViews();
        posterSlots.clear();
        catalogCardByKey.clear();
        catalogRowStates.clear();
        catalogFocusedRow = -1;
        String singleTitle = !query.isEmpty()
                ? "Résultats pour « " + query + " »"
                : !category.isEmpty() ? category : null;
        pendingCatalogRows = prebuiltRows != null ? prebuiltRows
                : CatalogRows.build(displayed,
                catalogTypeOnly(resolve(store.favoritesForSource(
                        activeSourceId()), true)),
                catalogTypeOnly(catalogRecents()),
                singleTitle, posterPolicy.maxSpecial,
                posterPolicy.maxCategory, posterPolicy.maxSingle,
                currentSort());
        builtCatalogCards = 0;
        catalogRowHeightPx = estimatedCatalogRowHeightPx();
        lastCatalogWindowFirst = -1;
        // 1.6.29 : un emplacement (espaceur) pour CHAQUE
        // catégorie dès le départ, dans l'ordre des rangées.
        // Avant, seules les rangées construites existaient
        // dans le défilement : les catégories suivantes
        // n'avaient ni hauteur ni cible de focus et pouvaient
        // rester inatteignables au bas construit (catalogue
        // perçu incomplet). Hauteur totale = toutes les
        // catégories ; construction paresseuse bornée
        // (syncCatalogRowWindow).
        int restoreRow = restoreSnap == null ? -1
                : restoreSnap.resolveRow(pendingCatalogRows);
        int restoreItem = restoreRow < 0 ? -1
                : restoreSnap.resolveItem(
                        pendingCatalogRows.get(restoreRow));
        for (int i = 0; i < pendingCatalogRows.size(); i++) {
            CatalogRowState st = new CatalogRowState(
                    pendingCatalogRows.get(i), i);
            st.heightPx = catalogRowHeightPx;
            st.spacer = makeRowSpacer(catalogRowHeightPx);
            if (restoreSnap != null) {
                // Scroll horizontal exact de chaque rangée
                // visitée + fenêtre de cartes autour de lui
                // (rangée cible : autour de l'item exact).
                st.scrollX = restoreSnap.scrollXFor(st.row.title);
                if (i == restoreRow && restoreItem >= 0) {
                    int[] window = CatalogRowWindow
                            .horizontalWindow(st.row.items.size(),
                                    posterPolicy.cardsPerChunk,
                                    posterPolicy.maxBuiltCardsPerRow,
                                    restoreItem, 0, 0);
                    st.start = window[0];
                    st.end = window[1];
                } else if (st.scrollX > 0
                        && !st.row.items.isEmpty()) {
                    int first = Math.min(st.scrollX
                            / Math.max(1, cardPitchPx()),
                            st.row.items.size() - 1);
                    int[] window = CatalogRowWindow
                            .horizontalWindow(st.row.items.size(),
                                    posterPolicy.cardsPerChunk,
                                    posterPolicy.maxBuiltCardsPerRow,
                                    first, 0, 0);
                    st.start = window[0];
                    st.end = window[1];
                }
            }
            catalogRowStates.add(st);
            catalogRowsLayout.addView(st.spacer);
        }
        appendCatalogRows(posterPolicy.initialRows);
        if (restoreRow >= 0) {
            // Rangée cible + voisines construites d'emblée,
            // même loin dans le catalogue (pas seulement les
            // premières rangées).
            catalogFocusedRow = restoreRow;
            catalogFocusedItem = restoreItem;
            catalogFocusedRowTitle =
                    pendingCatalogRows.get(restoreRow).title;
            if (restoreItem >= 0) {
                catalogFocusedKey = pendingCatalogRows
                        .get(restoreRow).items.get(restoreItem)
                        .key();
            }
            for (int i = restoreRow - 1; i <= restoreRow + 1; i++) {
                if (i >= 0 && i < catalogRowStates.size()) {
                    ensureCatalogRowBuilt(catalogRowStates.get(i));
                }
            }
            recycleCatalogRows();
        }
        // Détail par défaut : item restauré, sinon l'affiche
        // au focus si elle existe encore, sinon la première.
        Channel heroChannel = restoreRow >= 0 && restoreItem >= 0
                ? pendingCatalogRows.get(restoreRow).items
                        .get(restoreItem) : null;
        if (heroChannel == null) {
            for (Channel c : displayed) {
                if (c.key().equals(catalogFocusedKey)) {
                    heroChannel = c;
                    break;
                }
            }
        }
        if (heroChannel == null && !pendingCatalogRows.isEmpty()
                && !pendingCatalogRows.get(0).items.isEmpty()) {
            heroChannel = pendingCatalogRows.get(0).items.get(0);
        }
        updateHero(heroChannel);
        View firstCard = pendingCatalogRows.isEmpty()
                || pendingCatalogRows.get(0).items.isEmpty() ? null
                : catalogCardByKey.get(
                        pendingCatalogRows.get(0).items.get(0).key());
        buildingCatalogRows = false;
        if (focusCatalogOnNextBuild && firstCard != null) {
            focusCatalogOnNextBuild = false;
            firstCard.requestFocus();
        } else if (restoreRow >= 0 && catalogDialogOpen == 0) {
            // Focus exact différé après layout ; derrière un
            // dialogue (favori depuis la fiche), le focus est
            // rendu à la fermeture (restoreCatalogFocus).
            catalogScroll.post(this::restoreCatalogFocus);
        } else if (restoreRow < 0 && hadFocus
                && catalogCardByKey.containsKey(catalogFocusedKey)) {
            catalogCardByKey.get(catalogFocusedKey).requestFocus();
        }
        catalogUiBuilt = true;
        catalogUiKey = currentCatalogUiKey();
        // Premier affichage : uniquement les affiches visibles.
        if (catalogScroll != null) {
            catalogScroll.post(this::syncCatalogRowWindow);
            catalogScroll.post(this::requestVisiblePosters);
            if (restoreSnap != null) {
                final int y = restoreSnap.scrollY;
                catalogScroll.post(() -> {
                    restoringCatalogPosition = true;
                    try {
                        catalogScroll.scrollTo(0, y);
                    } finally {
                        restoringCatalogPosition = false;
                    }
                    syncCatalogRowWindow();
                    requestVisiblePosters();
                });
            } else if (savedScrollY > 0) {
                catalogScroll.post(() -> catalogScroll.scrollTo(
                        0, savedScrollY));
            }
        }
    }

    // ------- Fenêtre recyclée Films/Séries (1.6.27) -------
    // Tout le catalogue filtré est accessible (aucun plafond
    // 500/120) ; seules les VUES sont fenêtrées : rangées
    // construites par tranches au défilement vertical/focus,
    // cartes par tranches au défilement horizontal/focus,
    // rangées/cartes éloignées recyclées (espaceurs de même
    // taille, affiches libérées, requêtes annulées) puis
    // reconstruites au retour. Mémoire bornée par
    // PosterPolicy (maxBuiltRows x maxBuiltCardsPerRow),
    // aucun travail catalogue sur le fil UI hors construction
    // d'une tranche bornée.

    private static final class CatalogRowState {
        final CatalogRows.Row row;
        final int index;
        TextView title;
        HorizontalScrollView scroller;
        LinearLayout strip;
        View leftSpacer;
        View rightSpacer;
        View spacer;
        int start;
        int end;
        int scrollX;
        int heightPx;
        boolean built;
        CatalogRowState(CatalogRows.Row row, int index) {
            this.row = row;
            this.index = index;
        }
    }

    private final List<CatalogRowState> catalogRowStates =
            new ArrayList<>();
    private int catalogFocusedRow = -1;
    /** Hauteur de rangée estimée (espaceurs catégories). */
    private int catalogRowHeightPx;
    /** Première rangée visible au dernier sync fenêtre
     *  (évite un sync à chaque pixel de défilement). */
    private int lastCatalogWindowFirst = -1;

    private int estimatedCatalogRowHeightPx() {
        CatalogLayout metrics = catalogMetrics();
        return dp(CatalogRowWindow.estimatedRowHeightDp(
                metrics.compact, metrics.posterHeightDp));
    }

    private View makeRowSpacer(int heightPx) {
        View spacer = new View(this);
        spacer.setFocusable(false);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, heightPx)));
        return spacer;
    }

    private int cardPitchPx() {
        return dp(catalogMetrics().cardWidthDp) + dp(6);
    }

    private void updateRowTitle(CatalogRowState st) {
        if (st.title == null) return;
        // Compteur = total réel de la catégorie (1.6.29),
        // plus la tranche construite « (12 / N) » qui
        // donnait l'impression d'une catégorie tronquée.
        st.title.setText(CatalogRowWindow.rowTitle(
                st.row.title, st.row.items.size()));
    }

    private void updateCatalogCounter() {
        if (resultCountView == null || !isCatalogTab()) return;
        resultCountView.setText(lastFilteredTotal + " "
                + ("films".equals(tab) ? "film(s)" : "série(s)")
                + " — tout accessible au défilement ("
                + builtCatalogCards
                + " affiches construites, fenêtre recyclée)");
    }

    private void buildCatalogRow(CatalogRowState st, int childIndex) {
        CatalogLayout metrics = catalogMetrics();
        TextView rowTitle = makeLabel(st.row.title,
                metrics.compact ? 17 : 20, AMBER);
        rowTitle.setTypeface(Typeface.DEFAULT_BOLD);
        rowTitle.setLetterSpacing(0.03f);
        rowTitle.setPadding(dp(8), metrics.compact ? dp(8) : dp(14),
                dp(8), dp(4));
        st.title = rowTitle;
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setFocusable(false);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            st.scrollX = x;
            if (!restoringCatalogPosition
                    && !buildingCatalogRows
                    && isCatalogTab()) {
                CatalogPosition snap =
                        catalogPositions.get(tab);
                if (snap != null && snap.matches(tab, category,
                        query, currentSort(), currentYear(),
                        favoritesOnlyCurrent())) {
                    snap.rowScrollX.put(st.row.title, x);
                }
            }
            schedulePosterScan();
            maybeAppendRowCards(st);
            maybePrependRowCards(st);
        });
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(2), dp(6), dp(2), dp(6));
        strip.setClipChildren(false);
        scroller.setClipChildren(false);
        st.scroller = scroller;
        st.strip = strip;
        st.leftSpacer = new View(this);
        st.leftSpacer.setLayoutParams(new LinearLayout.LayoutParams(
                st.start * cardPitchPx(),
                ViewGroup.LayoutParams.MATCH_PARENT));
        strip.addView(st.leftSpacer);
        if (st.end <= st.start) {
            st.end = Math.min(st.row.items.size(),
                    st.start + posterPolicy.cardsPerChunk);
        }
        for (int i = st.start; i < st.end; i++) {
            strip.addView(makePosterCard(
                    st.row.items.get(i), st, i));
            builtCatalogCards++;
        }
        // Espaceur droit : la largeur défilable = toute la
        // catégorie (pagination horizontale complète au
        // tactile comme au D-pad), cartes par tranches.
        st.rightSpacer = new View(this);
        st.rightSpacer.setFocusable(false);
        st.rightSpacer.setLayoutParams(
                new LinearLayout.LayoutParams(
                        Math.max(0, st.row.items.size() - st.end)
                                * cardPitchPx(),
                        ViewGroup.LayoutParams.MATCH_PARENT));
        strip.addView(st.rightSpacer);
        scroller.addView(strip);
        if (childIndex >= 0) {
            catalogRowsLayout.addView(rowTitle, childIndex);
            catalogRowsLayout.addView(scroller, childIndex + 1);
        } else {
            catalogRowsLayout.addView(rowTitle);
            catalogRowsLayout.addView(scroller);
        }
        st.built = true;
        updateRowTitle(st);
        if (st.scrollX > 0) {
            final int sx = st.scrollX;
            scroller.post(() -> scroller.scrollTo(sx, 0));
        }
    }

    private void releaseCardView(View card) {
        for (int i = posterSlots.size() - 1; i >= 0; i--) {
            PosterSlot slot = posterSlots.get(i);
            if (slot.card == card) {
                if (slot.requested && !slot.loaded) {
                    cancelPosterRequest(slot);
                }
                slot.poster.setImageBitmap(null);
                posterSlots.remove(i);
            }
        }
        catalogCardByKey.values().removeIf(v -> v == card);
        builtCatalogCards = Math.max(0, builtCatalogCards - 1);
    }

    /** Recycle une rangée éloignée : espaceur de même hauteur,
     *  vues/affiches libérées, fenêtre horizontale mémorisée. */
    private void unbuildCatalogRow(CatalogRowState st) {
        if (!st.built) return;
        int h = (st.title == null ? 0 : st.title.getHeight())
                + (st.scroller == null ? 0 : st.scroller.getHeight());
        if (h <= 0) h = st.heightPx > 0 ? st.heightPx : dp(260);
        st.heightPx = h;
        if (st.scroller != null) st.scrollX = st.scroller.getScrollX();
        int childIndex = st.title == null ? -1
                : catalogRowsLayout.indexOfChild(st.title);
        if (st.strip != null) {
            for (int i = st.strip.getChildCount() - 1; i >= 0; i--) {
                View child = st.strip.getChildAt(i);
                if (child != st.leftSpacer
                        && child != st.rightSpacer) {
                    releaseCardView(child);
                }
            }
        }
        if (st.title != null) catalogRowsLayout.removeView(st.title);
        if (st.scroller != null) {
            catalogRowsLayout.removeView(st.scroller);
        }
        st.title = null;
        st.scroller = null;
        st.strip = null;
        st.leftSpacer = null;
        st.rightSpacer = null;
        st.spacer = makeRowSpacer(h);
        catalogRowsLayout.addView(st.spacer,
                Math.max(0, Math.min(childIndex,
                        catalogRowsLayout.getChildCount())));
        st.built = false;
    }

    private int builtRowCount() {
        int n = 0;
        for (CatalogRowState st : catalogRowStates) {
            if (st.built) n++;
        }
        return n;
    }

    /** Construit une rangée à son emplacement (remplace son
     *  espaceur, ordre des catégories inchangé). */
    private void ensureCatalogRowBuilt(CatalogRowState st) {
        if (st.built) return;
        if (st.spacer != null) {
            int childIndex =
                    catalogRowsLayout.indexOfChild(st.spacer);
            catalogRowsLayout.removeView(st.spacer);
            st.spacer = null;
            buildCatalogRow(st, Math.max(0, childIndex));
        } else {
            buildCatalogRow(st, -1);
        }
    }

    /** Fenêtre verticale bornée (1.6.29) : construit les
     *  rangées visibles + préchargement borné (1 rangée
     *  boîtier faible, 2 sinon) et focus ± 1, recycle les
     *  rangées construites hors zone élargie en espaceurs
     *  de même hauteur. Toutes les catégories gardent un
     *  emplacement : aucune n'est tronquée, le travail par
     *  sync est borné par PosterPolicy.maxBuiltRows. */
    private void syncCatalogRowWindow() {
        if (catalogScroll == null || catalogRowStates.isEmpty()) {
            return;
        }
        int viewport = catalogScroll.getHeight();
        if (viewport <= 0) return;
        int rowH = catalogRowHeightPx > 0 ? catalogRowHeightPx
                : estimatedCatalogRowHeightPx();
        int scrollY = catalogScroll.getScrollY();
        int preload = posterPolicy.light ? 1 : 2;
        int[] build = CatalogRowWindow.buildRange(
                catalogRowStates.size(), rowH, scrollY, viewport,
                preload, posterPolicy.maxBuiltRows,
                catalogFocusedRow);
        boolean changed = false;
        for (int i = build[0]; i < build[1]; i++) {
            CatalogRowState st = catalogRowStates.get(i);
            if (!st.built) {
                ensureCatalogRowBuilt(st);
                changed = true;
            }
        }
        int[] keep = CatalogRowWindow.keepRange(
                catalogRowStates.size(), rowH, scrollY, viewport,
                preload, catalogFocusedRow);
        for (CatalogRowState st : catalogRowStates) {
            if (st.built && (st.index < keep[0]
                    || st.index >= keep[1])) {
                unbuildCatalogRow(st);
                changed = true;
            }
        }
        recycleCatalogRows();
        if (changed) {
            schedulePosterScan();
            updateCatalogCounter();
        }
    }

    /** Plafond dur de rangées construites : recycle les
     *  plus éloignées du focus / de la zone visible. */
    private void recycleCatalogRows() {
        if (catalogScroll == null) return;
        int guard = 0;
        while (builtRowCount() > posterPolicy.maxBuiltRows
                && guard++ < 64) {
            int scrollY = catalogScroll.getScrollY();
            int viewport = Math.max(1, catalogScroll.getHeight());
            CatalogRowState victim = null;
            int bestDistance = -1;
            for (CatalogRowState st : catalogRowStates) {
                if (!st.built || st.index == catalogFocusedRow) {
                    continue;
                }
                View anchor = st.title != null ? st.title : st.scroller;
                if (anchor == null) continue;
                int top = anchor.getTop();
                int bottom = top + Math.max(st.heightPx,
                        catalogRowHeightPx);
                int distance = bottom < scrollY
                        ? scrollY - bottom
                        : top > scrollY + viewport
                                ? top - (scrollY + viewport) : -1;
                if (distance > bestDistance) {
                    bestDistance = distance;
                    victim = st;
                }
            }
            if (victim == null || bestDistance < 0) break;
            unbuildCatalogRow(victim);
        }
        updateCatalogCounter();
    }

    /** Premières rangées (premier affichage, avant mesure
     *  du viewport) : construction bornée immédiate. */
    private void appendCatalogRows(int maxRows) {
        int added = 0;
        for (CatalogRowState st : catalogRowStates) {
            if (added >= maxRows) break;
            if (st.built) continue;
            ensureCatalogRowBuilt(st);
            added++;
        }
        updateCatalogCounter();
    }

    /** Défilement vertical : sync fenêtre seulement quand
     *  la première rangée visible change (pas à chaque
     *  pixel, fluidité boîtier faible). */
    private void maybeAppendCatalogRows() {
        if (catalogScroll == null || catalogRowStates.isEmpty()) {
            return;
        }
        int rowH = catalogRowHeightPx > 0 ? catalogRowHeightPx
                : estimatedCatalogRowHeightPx();
        int first = CatalogRowWindow.firstVisible(
                catalogRowStates.size(), rowH,
                catalogScroll.getScrollY());
        if (first == lastCatalogWindowFirst) return;
        lastCatalogWindowFirst = first;
        syncCatalogRowWindow();
    }

    /** Focus D-pad sur une rangée : voisines construites
     *  d'avance (haut/bas immédiats, sans lag), recyclage
     *  borné des rangées éloignées. */
    private void maybeAppendForFocusRow(int rowIndex) {
        catalogFocusedRow = rowIndex;
        for (int i = rowIndex - 1; i <= rowIndex + 1; i++) {
            if (i >= 0 && i < catalogRowStates.size()) {
                ensureCatalogRowBuilt(catalogRowStates.get(i));
            }
        }
        recycleCatalogRows();
        schedulePosterScan();
    }

    /** Carte construite d'une rangée à un index donné,
     *  fenêtre horizontale reconstruite par tranche bornée
     *  si l'index est hors fenêtre (D-pad haut/bas). */
    private View catalogCardAt(CatalogRowState st, int itemIndex) {
        ensureCatalogRowBuilt(st);
        int total = st.row.items.size();
        if (total == 0) return null;
        int target = Math.max(0, Math.min(itemIndex, total - 1));
        if (target < st.start || target >= st.end) {
            int[] window = CatalogRowWindow.horizontalWindow(
                    total, posterPolicy.cardsPerChunk,
                    posterPolicy.maxBuiltCardsPerRow, target,
                    st.start, st.end);
            for (int i = st.strip.getChildCount() - 1; i >= 0; i--) {
                View child = st.strip.getChildAt(i);
                if (child != st.leftSpacer
                        && child != st.rightSpacer) {
                    st.strip.removeViewAt(i);
                    releaseCardView(child);
                }
            }
            st.start = window[0];
            st.end = window[1];
            int insertAt = 1;
            for (int i = st.start; i < st.end; i++) {
                st.strip.addView(makePosterCard(
                        st.row.items.get(i), st, i), insertAt++);
                builtCatalogCards++;
            }
            updateRowSpacers(st);
            updateRowTitle(st);
            updateCatalogCounter();
            schedulePosterScan();
        }
        int childIndex = 1 + (target - st.start);
        return childIndex < st.strip.getChildCount()
                ? st.strip.getChildAt(childIndex) : null;
    }

    /** D-pad haut/bas explicite entre rangées (1.6.29) :
     *  même index (borné à la catégorie cible), rangée
     *  cible et fenêtre horizontale construites par
     *  tranches bornées avant le focus — plus de dépendance
     *  à la recherche géométrique de focus, qui butait sur
     *  les rangées non construites. Retourne faux seulement
     *  en haut de la première rangée (focus vers l'en-tête
     *  par le comportement par défaut). */
    private boolean moveCatalogFocusRow(CatalogRowState st,
                                        int itemIndex, int delta) {
        int targetRow = st.index + delta;
        if (targetRow < 0) return false;
        if (targetRow >= catalogRowStates.size()) return true;
        View card = catalogCardAt(
                catalogRowStates.get(targetRow), itemIndex);
        if (card != null) card.requestFocus();
        return true;
    }

    /** D-pad gauche/droite explicite dans la rangée :
     *  pagination horizontale complète, tranche suivante
     *  construite avant le focus, bords = rester sur place
     *  (jamais de saut dans une autre rangée). */
    private boolean moveCatalogFocusCard(CatalogRowState st,
                                         int itemIndex, int delta) {
        int target = itemIndex + delta;
        if (target < 0 || target >= st.row.items.size()) {
            return true;
        }
        View card = catalogCardAt(st, target);
        if (card != null) card.requestFocus();
        return true;
    }

    private void updateRowSpacers(CatalogRowState st) {
        int pitch = cardPitchPx();
        if (st.leftSpacer != null) {
            st.leftSpacer.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            st.start * pitch,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (st.rightSpacer != null) {
            st.rightSpacer.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            Math.max(0,
                                    st.row.items.size() - st.end)
                                    * pitch,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /** Tranche horizontale suivante (scroll tactile ou focus
     *  approchant la dernière carte construite), recyclage des
     *  cartes très à gauche (espaceur, position inchangée). */
    private void maybeAppendRowCards(CatalogRowState st) {
        if (!st.built || st.strip == null) return;
        int total = st.row.items.size();
        if (st.end >= total) return;
        int viewport = st.scroller.getWidth();
        if (viewport <= 0) return;
        int right = st.scroller.getScrollX() + viewport;
        // Bord de la fenêtre CONSTRUITE (la largeur totale
        // inclut l'espaceur droit = toute la catégorie) :
        // tranche suivante seulement en approchant ce bord.
        if (right < st.end * cardPitchPx() - 2 * cardPitchPx()) {
            return;
        }
        appendRowChunk(st);
    }

    private void appendRowChunk(CatalogRowState st) {
        int total = st.row.items.size();
        int from = st.end;
        int to = Math.min(total, from + posterPolicy.cardsPerChunk);
        for (int i = from; i < to; i++) {
            st.strip.addView(makePosterCard(st.row.items.get(i), st, i),
                    st.strip.getChildCount() - 1);
            builtCatalogCards++;
        }
        st.end = to;
        trimRowLeft(st);
        updateRowSpacers(st);
        updateRowTitle(st);
        updateCatalogCounter();
        schedulePosterScan();
    }

    private void trimRowLeft(CatalogRowState st) {
        int pitch = cardPitchPx();
        int viewport = st.scroller == null ? 0 : st.scroller.getWidth();
        while (st.end - st.start > posterPolicy.maxBuiltCardsPerRow
                && st.strip.getChildCount() > 1) {
            int firstCardLeft = st.start * pitch;
            int scrollX = st.scroller.getScrollX();
            // Ne recycler que très à gauche de la zone visible
            // et du focus.
            if (firstCardLeft + pitch
                    > scrollX - Math.max(viewport, pitch * 4)) break;
            View card = st.strip.getChildAt(1);
            st.strip.removeViewAt(1);
            releaseCardView(card);
            st.start++;
            updateRowSpacers(st);
        }
    }

    /** Retour vers la gauche : reconstruire la tranche
     *  précédente, recycler l'extrême droite éloignée. */
    private void maybePrependRowCards(CatalogRowState st) {
        if (!st.built || st.strip == null || st.start <= 0) return;
        int pitch = cardPitchPx();
        int viewport = st.scroller.getWidth();
        if (viewport <= 0) return;
        if (st.scroller.getScrollX()
                > st.start * pitch + viewport) return;
        prependRowChunk(st);
    }

    private void prependRowChunk(CatalogRowState st) {
        int pitch = cardPitchPx();
        int to = st.start;
        int from = Math.max(0, to - posterPolicy.cardsPerChunk);
        for (int i = to - 1; i >= from; i--) {
            st.strip.addView(
                    makePosterCard(st.row.items.get(i), st, i), 1);
            builtCatalogCards++;
        }
        st.start = from;
        updateRowSpacers(st);
        // Recycler l'extrême droite si fenêtre dépassée et loin
        // de la zone visible.
        while (st.end - st.start > posterPolicy.maxBuiltCardsPerRow
                && st.strip.getChildCount() > 1) {
            int lastLeft = (st.end - 1) * pitch;
            int right = st.scroller.getScrollX()
                    + st.scroller.getWidth();
            if (lastLeft < right + pitch * 4) break;
            // Dernière carte construite (avant l'espaceur droit).
            int lastIndex = st.strip.getChildCount() - 2;
            if (lastIndex < 1) break;
            View card = st.strip.getChildAt(lastIndex);
            st.strip.removeViewAt(lastIndex);
            releaseCardView(card);
            st.end--;
        }
        updateRowSpacers(st);
        updateRowTitle(st);
        updateCatalogCounter();
        schedulePosterScan();
    }

    /** Focus D-pad approchant un bord construit : tranche
     *  suivante/précédente avant de buter. */
    private void maybeExtendRowForFocus(CatalogRowState st,
                                       int itemIndex) {
        if (itemIndex >= st.end - 3 && st.end < st.row.items.size()) {
            appendRowChunk(st);
        }
        if (itemIndex <= st.start + 2 && st.start > 0) {
            prependRowChunk(st);
        }
    }

    /** Une carte Films/Séries et son affiche, pour le chargement
     *  paresseux : rien n'est téléchargé tant que la carte n'est
     *  pas visible (ou presque). */
    private static final class PosterSlot {
        final Channel channel;
        final View card;
        final ImageView poster;
        final HorizontalScrollView scroller;
        final int rowIndex;
        boolean requested;
        boolean loaded;
        TextView star;
        TextView meta;
        String normalizedUrl;

        PosterSlot(Channel channel, View card, ImageView poster,
                   HorizontalScrollView scroller, int rowIndex) {
            this.channel = channel;
            this.card = card;
            this.poster = poster;
            this.scroller = scroller;
            this.rowIndex = rowIndex;
        }
    }

    private void schedulePosterScan() {
        // Anti-blocage (1.6.42) : aucun scan hors premier plan.
        if (!activityResumed || posterScanScheduled) return;
        posterScanScheduled = true;
        posterHandler.postDelayed(() -> {
            posterScanScheduled = false;
            requestVisiblePosters();
        }, 60);
    }

    /** Lance les affiches visibles + marge, annule (avant départ)
     *  celles redevenues hors écran. Appelé au premier affichage,
     *  au défilement vertical/horizontal et après ajout de rangées ;
     *  le focus D-pad demande en plus sa propre carte directement. */
    /** Re-scan différé coalescé (réessais affiches) :
     *  un seul en attente, le plus tôt gagne. */
    private void schedulePosterRetry(long delayMs) {
        if (!activityResumed) return;
        long at = System.currentTimeMillis()
                + Math.max(250L, delayMs);
        if (posterRetryScheduledAt > 0
                && posterRetryScheduledAt <= at) return;
        posterRetryScheduledAt = at;
        posterHandler.postDelayed(() -> {
            posterRetryScheduledAt = 0;
            requestVisiblePosters();
        }, Math.max(250L, delayMs));
    }

    private void requestVisiblePosters() {
        if (!activityResumed || loadGate.isBlocking()) return;
        pruneStaleImageRequests();
        if (catalogScroll == null || catalogLayout == null
                || catalogLayout.getVisibility() != View.VISIBLE) return;
        int viewportW = catalogScroll.getWidth();
        int viewportH = catalogScroll.getHeight();
        if (viewportW <= 0 || viewportH <= 0) {
            schedulePosterRetry(300L);
            return;
        }
        int scrollY = catalogScroll.getScrollY();
        int marginY = dp(posterPolicy.verticalMarginDp);
        // Anti-blocage (1.6.42) : géométrie calculée seulement
        // pour les rangées visibles ± 1 (et focus ± 1) ; les
        // cartes construites plus loin ne coûtent rien au scan.
        int[] scanRows = IdleCatalogPolicy.posterScanRowRange(
                catalogRowStates.size(),
                catalogRowHeightPx > 0 ? catalogRowHeightPx
                        : estimatedCatalogRowHeightPx(),
                scrollY, viewportH, catalogFocusedRow);
        // Annulation hors écran : demandes encore en file seulement
        // (un téléchargement commencé finit dans le cache).
        for (PosterSlot slot : posterSlots) {
            if (!slot.requested || slot.loaded) continue;
            if (slot.rowIndex < scanRows[0]
                    || slot.rowIndex > scanRows[1]
                    || !slotNearViewport(slot, viewportW,
                            viewportH, scrollY, marginY)) {
                cancelPosterRequest(slot);
            }
        }
        // Priorité absolue (1.6.38), une seule passe :
        // visibles/focus d'abord, marge ensuite seulement
        // s'il ne reste aucune visible en attente.
        java.util.List<PosterSlot> marginSlots =
                new java.util.ArrayList<>();
        for (PosterSlot slot : posterSlots) {
            if (slot.rowIndex < scanRows[0]
                    || slot.rowIndex > scanRows[1]) continue;
            if (slot.requested || slot.loaded) continue;
            if (slot.normalizedUrl == null) {
                slot.normalizedUrl = normalizeImageUrl(
                        slot.channel.logo,
                        posterPolicy.posterWidth);
            }
            if (slot.normalizedUrl.isEmpty()) {
                slot.loaded = true;
                continue;
            }
            if (slotNearViewport(slot, viewportW, viewportH,
                    scrollY, 0)) {
                requestPoster(slot,
                        PosterPolicy.PRIORITY_VISIBLE);
            } else if (slotNearViewport(slot, viewportW,
                    viewportH, scrollY, marginY)) {
                marginSlots.add(slot);
            }
        }
        if (!hasVisiblePosterPending()) {
            for (PosterSlot slot : marginSlots) {
                requestPoster(slot,
                        PosterPolicy.PRIORITY_MARGIN);
            }
        } else if (!marginSlots.isEmpty()) {
            // Filet de sécurité borné (1.6.42) : la fin d'une
            // visible relance le scan immédiatement, pas de
            // boucle de re-scan à 400 ms écran inactif.
            schedulePosterRetry(IdleCatalogPolicy
                    .marginRetryDelayMs(
                            oldestVisiblePosterAgeMs()));
        }
    }

    /** Âge de la plus ancienne affiche visible/focus en cours. */
    private long oldestVisiblePosterAgeMs() {
        long now = System.currentTimeMillis();
        long oldest = 0;
        for (ImageRequest r : imageInFlight.values()) {
            if (r.priority < PosterPolicy.PRIORITY_MARGIN
                    && r.startedAtMs > 0) {
                oldest = Math.max(oldest, now - r.startedAtMs);
            }
        }
        return oldest;
    }

    /** Watchdog images (1.6.42) : requête commencée zombie
     *  (> 35 s, délais réseau dépassés) abandonnée, cartes
     *  réarmées ; sa fin tardive sera ignorée (identité). */
    private void pruneStaleImageRequests() {
        long now = System.currentTimeMillis();
        for (ImageRequest request
                : new ArrayList<>(imageInFlight.values())) {
            if (!IdleCatalogPolicy.imageRequestStale(
                    request.started, request.startedAtMs, now)) {
                continue;
            }
            request.cancelled = true;
            imageInFlight.remove(request.cacheKey);
            for (PosterSlot slot : request.slots) {
                slot.requested = false;
                slot.loaded = false;
            }
            journalCatalog("affiche-watchdog abandon");
        }
    }

    private boolean hasVisiblePosterPending() {
        for (ImageRequest r : imageInFlight.values()) {
            if (r.priority < PosterPolicy.PRIORITY_MARGIN) {
                return true;
            }
        }
        return false;
    }

    private final android.graphics.Rect posterCardRect =
            new android.graphics.Rect();
    private final android.graphics.Rect posterViewRect =
            new android.graphics.Rect();

    private boolean slotNearViewport(PosterSlot slot, int viewportW,
                                     int viewportH, int scrollY,
                                     int marginY) {
        // 1.6.38 : rectangle réellement visible à l'écran
        // (coordonnées locales trompeuses avec espaceurs/
        // recyclage). Strict = intersecte le catalogue ;
        // marge = une carte à droite / rangée suivante.
        if (slot.card == null || !slot.card.isShown()
                || catalogScroll == null) return false;
        android.graphics.Rect cardRect = posterCardRect;
        android.graphics.Rect viewRect = posterViewRect;
        if (!slot.card.getGlobalVisibleRect(cardRect)) {
            // Hors écran : marge seulement si proche du bord.
            int[] cardLoc = posterCardLoc;
            int[] viewLoc = posterViewLoc;
            slot.card.getLocationOnScreen(cardLoc);
            catalogScroll.getLocationOnScreen(viewLoc);
            int marginX = posterPolicy.horizontalMarginCards
                    * Math.max(1, slot.card.getWidth());
            int left = cardLoc[0], top = cardLoc[1];
            int right = left + slot.card.getWidth();
            int bottom = top + slot.card.getHeight();
            return marginY > 0
                    && right >= viewLoc[0] - marginX
                    && left <= viewLoc[0] + viewportW + marginX
                    && bottom >= viewLoc[1] - marginY
                    && top <= viewLoc[1] + viewportH + marginY;
        }
        if (!catalogScroll.getGlobalVisibleRect(viewRect)) {
            return false;
        }
        if (marginY <= 0) {
            return android.graphics.Rect.intersects(
                    cardRect, viewRect);
        }
        int marginX = posterPolicy.horizontalMarginCards
                * Math.max(1, slot.card.getWidth());
        viewRect.inset(-marginX, -marginY);
        return android.graphics.Rect.intersects(
                cardRect, viewRect);
    }

    private void requestPoster(PosterSlot slot) {
        requestPoster(slot, PosterPolicy.PRIORITY_VISIBLE);
    }

    private void requestPoster(PosterSlot slot, int priority) {
        slot.requested = true;
        loadPoster(slot.channel.logo, slot.poster, slot,
                priority);
    }

    /** Retire de la file une demande pas encore commencée et
     *  réarme ses cartes : elles redemanderont si elles reviennent
     *  à l'écran. */
    private void cancelPosterRequest(PosterSlot slot) {
        String key = posterCacheKey(normalizeImageUrl(
                slot.channel.logo, posterPolicy.posterWidth));
        ImageRequest request = imageInFlight.get(key);
        if (request == null) return;
        if (request.started) { request.cancelled = true; return; }
        request.slots.remove(slot);
        request.targets.remove(slot.poster);
        slot.requested = false;
        if (request.slots.isEmpty() && request.targets.isEmpty()
                && logoIo != null && logoIo.remove(request)) {
            imageInFlight.remove(key);
        }
    }

    private String posterCacheKey(String url) {
        return url + "|" + posterPolicy.posterWidth;
    }

    private View makePosterCard(Channel channel,
                                CatalogRowState rowState,
                                int itemIndex) {
        HorizontalScrollView scroller = rowState.scroller;
        int rowIndex = rowState.index;
        CatalogLayout metrics = catalogMetrics();
        int cardWidth = dp(metrics.cardWidthDp);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(6), dp(6), dp(6), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        card.setLayoutParams(lp);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        card.setContentDescription(channel.name);
        // États créés une fois par carte et réutilisés à chaque
        // focus (avant : un GradientDrawable neuf par focus).
        // Repos : carte dégradée liseré fin, aucune ombre.
        // Focus : fond éclairci chaud + contour orange 3 dp +
        // ombre légère (une seule carte à la fois).
        // Boîtier faible : fonds unis (aucun shader dégradé par
        // carte, fluidité prioritaire) ; dégradé léger sinon.
        final GradientDrawable cardBg = posterPolicy.light
                ? solidCard(0xFF1B140D, 0xFF4A3A26, 1)
                : panelBackground(0xFF241A10, 0xFF0D0A07, LINE, 1, 14);
        final GradientDrawable cardBgFocus = posterPolicy.light
                ? solidCard(0xFF3D2C17, ACCENT, 3)
                : panelBackground(0xFF4A3517, 0xFF2A1E0F, ACCENT, 3, 14);
        card.setBackground(cardBg);
        ImageView poster = new ImageView(this);
        poster.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(metrics.posterHeightDp)));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(posterPlaceholder());
        poster.setFocusable(false);
        poster.setClickable(false);
        // Placeholder léger (fond uni) : l'affiche ne se charge
        // que lorsque la carte devient visible ou prend le focus.
        PosterSlot slot = new PosterSlot(channel, card, poster,
                scroller, rowIndex);
        slot.normalizedUrl = normalizeImageUrl(channel.logo,
                posterPolicy.posterWidth);
        posterSlots.add(slot);
        // Étoile favori visible sur l'affiche (1.6.20) : tactile
        // 48 dp, jamais focusable (le D-pad garde la carte ;
        // télécommande = bouton hero, appui long OK, ou touche
        // Favoris/Jaune/F).
        FrameLayout posterWrap = new FrameLayout(this);
        posterWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(metrics.posterHeightDp)));
        // Placeholder titre immédiat (1.6.36) : initiales
        // derrière l'affiche, visibles dès la construction
        // de la carte, recouvertes par le bitmap à l'arrivée.
        posterWrap.setBackground(posterPlaceholder());
        TextView initials = new TextView(this);
        initials.setText(PosterPolicy.initials(channel.name));
        initials.setTextColor(AMBER);
        initials.setTextSize(30);
        initials.setTypeface(Typeface.DEFAULT_BOLD);
        initials.setGravity(Gravity.CENTER);
        initials.setFocusable(false);
        initials.setClickable(false);
        posterWrap.addView(initials, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        poster.setBackground(null);
        posterWrap.addView(poster);
        if (channel.isFavoriteable()) {
            boolean fav = store.isFavorite(channel);
            TextView star = new TextView(this);
            star.setText(fav ? "★" : "☆");
            star.setTextSize(24);
            star.setTextColor(fav ? ACCENT : TEXT);
            star.setGravity(Gravity.CENTER);
            star.setBackground(solidCard(0xCC050505, LINE, 1));
            star.setMinWidth(dp(48));
            star.setMinHeight(dp(48));
            star.setFocusable(false);
            star.setFocusableInTouchMode(false);
            star.setClickable(true);
            star.setContentDescription(favoriteButtonLabel(channel)
                    + " : " + channel.name);
            FrameLayout.LayoutParams starLp =
                    new FrameLayout.LayoutParams(dp(48), dp(48));
            starLp.gravity = Gravity.TOP | Gravity.END;
            star.setLayoutParams(starLp);
            star.setOnClickListener(v -> {
                noteCatalogItem(channel, rowState, itemIndex);
                toggleFavoriteUi(channel, null);
            });
            slot.star = star;
            posterWrap.addView(star);
        }
        card.addView(posterWrap);
        TextView name = makeLabel(channel.name,
                metrics.compact ? 13 : 15, TEXT);
        name.setTypeface(FONT_MEDIUM);
        name.setPadding(0, dp(6), 0, 0);
        // Boîtier : une ligne (titre complet dans le hero réduit),
        // rangée plus basse, titre de catégorie visible.
        name.setMaxLines(metrics.compact ? 1 : 2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setFocusable(false);
        name.setClickable(false);
        card.addView(name);
        TextView meta = makeLabel(posterMeta(channel), 12, MUTED);
        meta.setMaxLines(1);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setFocusable(false);
        meta.setClickable(false);
        slot.meta = meta;
        card.addView(meta);
        card.setOnFocusChangeListener((v, hasFocus) -> {
            card.setBackground(hasFocus ? cardBgFocus : cardBg);
            // Boîtier faible : pas d'ombre elevation au focus
            // (rendu d'ombre coûteux, contour+échelle suffisent).
            card.setElevation(hasFocus && !posterPolicy.light
                    ? dp(8) : 0);
            // Échelle visuelle instantanée (transform seul :
            // aucune animation, aucune remesure/relayout).
            float focusScale = hasFocus ? 1.035f : 1f;
            card.setScaleX(focusScale);
            card.setScaleY(focusScale);
            if (hasFocus) {
                catalogFocusedKey = channel.key();
                catalogFocusedRow = rowIndex;
                catalogFocusedRowTitle = rowState.row.title;
                catalogFocusedItem = itemIndex;
                if (!restoringCatalogPosition) {
                    captureCatalogFocusPosition(rowState);
                }
                if (!slot.requested && !slot.loaded
                        && PosterPolicy.isLoadableImageUrl(
                                channel.logo)) {
                    requestPoster(slot,
                            PosterPolicy.PRIORITY_FOCUS);
                }
                maybeAppendForFocusRow(rowIndex);
                maybeExtendRowForFocus(rowState, itemIndex);
                updateHeroForFocus(channel);
                // Boîtier/TV : garder le titre de la rangée
                // (catégorie) visible quand le focus D-pad descend
                // dans les rangées, pas seulement les affiches.
                // Navigation rapide : scroll instantané (une
                // animation smooth relancée à chaque appui
                // chasse le focus et saccade sur boîtier).
                long nowMs = System.currentTimeMillis();
                boolean instantScroll = FluidityPolicy
                        .focusScrollInstant(lastCardFocusMs, nowMs);
                lastCardFocusMs = nowMs;
                if (!restoringCatalogPosition
                        && metrics.compact && catalogScroll != null
                        && scroller != null) {
                    catalogScroll.post(() -> {
                        int y = Math.max(0, scroller.getTop() - dp(30));
                        if (Math.abs(catalogScroll.getScrollY() - y)
                                > dp(8)) {
                            if (instantScroll) {
                                catalogScroll.scrollTo(0, y);
                            } else {
                                catalogScroll.smoothScrollTo(0, y);
                            }
                        }
                    });
                }
                // D-pad : faire défiler la rangée pour garder
                // l'affiche au focus entièrement visible
                // (jamais pendant une restauration exacte).
                if (!restoringCatalogPosition
                        && scroller != null) {
                    scroller.post(() -> {
                        int x = Math.max(0, card.getLeft() - dp(12));
                        if (instantScroll) scroller.scrollTo(x, 0);
                        else scroller.smoothScrollTo(x, 0);
                    });
                }
            }
        });
        // D-pad explicite (1.6.29) : haut/bas entre rangées,
        // gauche/droite pagination horizontale complète.
        card.setOnKeyListener((v, keyCode, event) -> {
            boolean isDpad = keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (!isDpad) return false;
            if (event.getAction() != KeyEvent.ACTION_DOWN) {
                return true;
            }
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    return moveCatalogFocusRow(rowState, itemIndex, -1);
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    return moveCatalogFocusRow(rowState, itemIndex, 1);
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    return moveCatalogFocusCard(rowState, itemIndex, -1);
                default:
                    return moveCatalogFocusCard(rowState, itemIndex, 1);
            }
        });
        card.setOnClickListener(v -> {
            noteCatalogItem(channel, rowState, itemIndex);
            int pos = displayed.indexOf(channel);
            if (pos >= 0) playAt(pos);
            else showTitleDetail(channel);
        });
        card.setOnLongClickListener(v -> {
            noteCatalogItem(channel, rowState, itemIndex);
            toggleFavoriteUi(channel, null);
            return true;
        });
        if (!catalogCardByKey.containsKey(channel.key())) {
            catalogCardByKey.put(channel.key(), card);
        }
        return card;
    }

    /** Fond de carte uni arrondi (boîtier faible, zéro shader). */
    private GradientDrawable solidCard(int fill, int stroke,
                                       int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(14));
        d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private String posterMeta(Channel c) {
        StringBuilder sb = new StringBuilder();
        if (c.releaseYear > 0 && !c.groupedSeries) sb.append(c.releaseYear);
        if (c.rating >= 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(String.format(java.util.Locale.FRANCE,
                    "%.1f/10", c.rating));
        }
        if (c.isFavoriteable() && store.isFavorite(c)) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("★");
        }
        String resume = Library.isSeriesContainer(c)
                ? seriesResumeLabel(c) : resumeLabel(c);
        if (!resume.isEmpty()) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(resume);
        }
        return sb.toString();
    }

    /** Grande affiche + détail de l'élément au focus/sélectionné.
     *  Résumé : les sources actuelles (M3U, Xtream get_vod_streams /
     *  get_series) ne fournissent pas de synopsis dans les données
     *  chargées ; on affiche les métadonnées disponibles. */
    /** Hero au focus carte : en mode léger boîtier, rendu
     *  coalescé (120 ms) — navigation D-pad rapide = seul
     *  l'élément final est rendu. heroChannel et le bouton
     *  favori restent immédiats et exacts. */
    private void updateHeroForFocus(Channel channel) {
        if (!posterPolicy.light || isPhoneLayout()) {
            updateHero(channel);
            return;
        }
        heroChannel = channel;
        updateHeroFavoriteButton();
        if (pendingHeroRender != null) {
            posterHandler.removeCallbacks(pendingHeroRender);
        }
        pendingHeroRender = () -> {
            pendingHeroRender = null;
            if (heroChannel == channel) updateHero(channel);
        };
        posterHandler.postDelayed(pendingHeroRender,
                FluidityPolicy.HERO_DEBOUNCE_MS);
    }

    private void updateHero(Channel channel) {
        heroChannel = channel;
        updateHeroFavoriteButton();
        if (heroTitle == null || isPhoneLayout()) return;
        if (channel == null) {
            heroTitle.setText("");
            heroMeta.setText("");
            heroPoster.setImageBitmap(null);
            heroPosterUrl = "";
            return;
        }
        heroTitle.setText(channel.name);
        StringBuilder sb = new StringBuilder();
        if (channel.group != null && !channel.group.isEmpty()) {
            sb.append(channel.group);
        }
        String groupedMeta = SeriesGrouping.containerMeta(channel);
        if (!groupedMeta.isEmpty()) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(groupedMeta);
        } else if (channel.releaseYear > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append(channel.releaseYear);
        }
        if (channel.rating >= 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Note ").append(String.format(
                    java.util.Locale.FRANCE, "%.1f/10", channel.rating));
        }
        if (channel.addedAtMs > 0) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Ajouté le ").append(new java.text.SimpleDateFormat(
                    "dd/MM/yyyy", java.util.Locale.FRANCE)
                    .format(new java.util.Date(channel.addedAtMs)));
        }
        if (channel.isFavoriteable() && store.isFavorite(channel)) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("★ Favori");
        }
        String resume = Library.isSeriesContainer(channel)
                ? seriesResumeLabel(channel) : resumeLabel(channel);
        if (!resume.isEmpty()) {
            sb.append("\n").append(resume);
        }
        sb.append("\n").append(
                "OK/clic : fiche (acteurs, lecture, saisons)")
                .append("  •  Étoile/bouton/touche Favoris : favori");
        heroMeta.setText(sb.toString());
        heroPoster.setBackground(posterPlaceholder());
        heroPosterUrl = channel.logo == null ? "" : channel.logo;
        if (PosterPolicy.isLoadableImageUrl(channel.logo)) {
            if (posterPolicy.heroReuseOnly) {
                // Boîtier faible : pas de grande affiche séparée,
                // on réutilise le bitmap de la carte (cache ou
                // téléchargement déjà en cours pour la carte).
                // Sinon placeholder : la carte visible/focalisée
                // déclenchera le seul téléchargement, et son
                // arrivée remplira aussi cette grande affiche.
                String key = posterCacheKey(normalizeImageUrl(
                        channel.logo, posterPolicy.posterWidth));
                Bitmap cached = logoCache == null ? null
                        : logoCache.get(key);
                if (cached != null) {
                    heroPoster.setTag(key);
                    heroPoster.setImageBitmap(cached);
                } else {
                    heroPoster.setImageBitmap(null);
                    ImageRequest pending = imageInFlight.get(key);
                    if (pending != null
                            && !pending.targets.contains(heroPoster)) {
                        heroPoster.setTag(key);
                        pending.targets.add(heroPoster);
                    }
                }
            } else {
                // Même clé que les cartes : cache/déduplication,
                // jamais un second téléchargement simultané.
                loadPoster(channel.logo, heroPoster, null);
            }
        } else {
            heroPoster.setImageBitmap(null);
        }
    }

    // -------------------------------------------------------------- Adapter

    private class ChannelAdapter extends BaseAdapter {
        // Fonds de ligne Direct pré-créés une fois (alternance
        // chaude), simplement réassignés au recyclage.
        private final GradientDrawable rowBgEven =
                panelBackground(0xFF201812, 0xFF120D08, LINE, 1, 14);
        private final GradientDrawable rowBgOdd =
                panelBackground(0xFF120D08, 0xFF0A0705, LINE, 1, 14);
        public int getCount() { return displayed.size(); }
        public Object getItem(int pos) { return displayed.get(pos); }
        public long getItemId(int pos) { return pos; }

        public View getView(int pos, View convertView, ViewGroup parent) {
            Channel c = displayed.get(pos);
            LinearLayout row;
            ImageView logo;
            TextView name;
            TextView sub;
            TextView star;
            if (convertView instanceof LinearLayout
                    && ((LinearLayout) convertView).getChildCount() == 3
                    && ((LinearLayout) convertView).getChildAt(0)
                            instanceof ImageView
                    && ((LinearLayout) convertView).getChildAt(1)
                            instanceof LinearLayout
                    && ((LinearLayout) ((LinearLayout) convertView)
                            .getChildAt(1)).getChildCount() == 2
                    && ((LinearLayout) ((LinearLayout) convertView)
                            .getChildAt(1)).getChildAt(0)
                            instanceof TextView
                    && ((LinearLayout) ((LinearLayout) convertView)
                            .getChildAt(1)).getChildAt(1)
                            instanceof TextView
                    && ((LinearLayout) convertView).getChildAt(2)
                            instanceof TextView) {
                row = (LinearLayout) convertView;
                logo = (ImageView) row.getChildAt(0);
                LinearLayout texts = (LinearLayout) row.getChildAt(1);
                name = (TextView) texts.getChildAt(0);
                sub = (TextView) texts.getChildAt(1);
                star = (TextView) row.getChildAt(2);
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                logo = new ImageView(MainActivity.this);
                logo.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(40)));
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(logo);
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                texts.setPadding(dp(10), 0, dp(6), 0);
                name = new TextView(MainActivity.this);
                name.setTextSize(17);
                name.setTypeface(FONT_MEDIUM);
                name.setTextColor(TEXT);
                name.setMaxLines(1);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                sub = new TextView(MainActivity.this);
                sub.setTextSize(13);
                sub.setTextColor(MUTED);
                sub.setMaxLines(2);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(sub);
                row.addView(texts);
                star = new TextView(MainActivity.this);
                star.setTextSize(22);
                star.setPadding(dp(8), dp(8), dp(8), dp(8));
                row.addView(star);
            }
            row.setBackground(pos % 2 == 0 ? rowBgEven : rowBgOdd);
            name.setText(c.name);
            StringBuilder sb = new StringBuilder();
            if (c.group != null && !c.group.isEmpty()) sb.append(c.group);
            if (isCatalogTab()) {
                if (c.releaseYear > 0 && !c.groupedSeries) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append(c.releaseYear);
                }
                if (c.addedAtMs > 0) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append("Ajouté le ").append(new java.text.SimpleDateFormat(
                            "dd/MM/yyyy", java.util.Locale.FRANCE)
                            .format(new java.util.Date(c.addedAtMs)));
                }
                if (c.rating >= 0) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append("Note ").append(String.format(
                            java.util.Locale.FRANCE, "%.1f/10", c.rating));
                }
            }
            if (epg != null && !isCatalogTab()) {
                String nowNext = epg.nowNext(c.tvgId);
                if (!nowNext.isEmpty()) {
                    if (sb.length() > 0) sb.append("  •  ");
                    sb.append(nowNext);
                }
            }
            sub.setText(sb.toString());
            sub.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);

            String resume = Library.isSeriesContainer(c)
                    ? seriesResumeLabel(c) : resumeLabel(c);
            if (!resume.isEmpty()) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append(resume);
                sub.setText(sb.toString());
                sub.setVisibility(View.VISIBLE);
            }
            if ("replay".equals(tab) && c.hasReplay()) {
                if (sb.length() > 0) sb.append("  •  ");
                sb.append("Replay ").append(c.replayDays()).append(" j");
                sub.setText(sb.toString());
                sub.setVisibility(View.VISIBLE);
            } else if ("series".equals(tab)) {
                if (sb.length() > 0) sb.append("  •  ");
                String groupedMeta = SeriesGrouping.containerMeta(c);
                sb.append(groupedMeta.isEmpty()
                        ? "Série — toucher pour les épisodes"
                        : groupedMeta);
                sub.setText(sb.toString());
                sub.setVisibility(View.VISIBLE);
            }
            boolean fav = c.isFavoriteable() && store.isFavorite(c);
            // 1.6.42 : étoile au focus D-pad explicite
            // (Droite depuis la liste) : fond accent + contour
            // blanc, OK bascule sans lancer la lecture. La
            // ligne garde son clic (correctif 1.1.1 respecté :
            // aucun descendant focusable dans la ListView).
            boolean starFocused = pos == directStarFocusPos
                    && "direct".equals(tab);
            star.setBackground(starFocused
                    ? panelBackground(ACCENT, ACCENT, TEXT, 3, 999)
                    : null);
            star.setText(fav ? "★" : "☆");
            star.setVisibility(c.isFavoriteable()
                    ? View.VISIBLE : View.INVISIBLE);
            star.setTextColor(starFocused ? INK
                    : fav ? ACCENT : MUTED);
            star.setTypeface(starFocused
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            star.setGravity(Gravity.CENTER);
            star.setMinWidth(dp(48));
            star.setMinHeight(dp(48));
            star.setContentDescription(favoriteButtonLabel(c)
                    + " : " + c.name);

            // Étoile tactile visible (1.6.20), mais jamais
            // focusable : le correctif 1.1.1 (étoile focusable =
            // clic mort) reste respecté pour le D-pad, la ligne
            // garde son clic explicite tactile + onItemClick
            // télécommande, et le toucher sur l'étoile seule
            // bascule le favori sans lancer la lecture.
            row.setDescendantFocusability(
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            row.setFocusable(false);
            logo.setFocusable(false);
            logo.setClickable(false);
            name.setFocusable(false);
            name.setClickable(false);
            sub.setFocusable(false);
            sub.setClickable(false);
            star.setFocusable(false);
            star.setFocusableInTouchMode(false);
            final int rowPos = pos;
            star.setClickable(c.isFavoriteable());
            star.setOnClickListener(c.isFavoriteable()
                    ? v -> {
                        if (rowPos < displayed.size()) {
                            toggleFavoriteUi(displayed.get(rowPos),
                                    null);
                        }
                    } : null);
            row.setOnClickListener(v -> onRowTap(rowPos));
            row.setOnLongClickListener(v -> {
                if (rowPos < displayed.size()) {
                    toggleFavoriteUi(displayed.get(rowPos), null);
                }
                return true;
            });

            logo.setImageBitmap(null);
            logo.setBackground(posterPlaceholder());
            if (PosterPolicy.isLoadableImageUrl(c.logo)) {
                loadLogo(c.logo, logo);
            }
            return row;
        }
    }

    /**
     * Logo Direct borné et réduit : téléchargement plafonné
     * (256 Kio mode léger, 1 Mio sinon), décodage échantillonné à
     * la taille d'affichage, caches mémoire/disque bornés, échecs
     * mémorisés pour ne pas re-télécharger en boucle.
     */
    private void loadLogo(String url, ImageView target) {
        loadImage(url, target, posterPolicy.logoWidth,
                posterPolicy.logoHeight, posterPolicy.logoMaxBytes,
                null, PosterPolicy.PRIORITY_VISIBLE);
    }

    /** Affiche Films/Séries : 120x180 RGB_565 en mode léger
     *  boîtier (43 200 octets décodés), 260x390 sinon. */
    private void loadPoster(String url, ImageView target,
                            PosterSlot slot) {
        loadPoster(url, target, slot,
                PosterPolicy.PRIORITY_VISIBLE);
    }

    private void loadPoster(String url, ImageView target,
                            PosterSlot slot, int priority) {
        loadImage(url, target, posterPolicy.posterWidth,
                posterPolicy.posterHeight,
                priority < PosterPolicy.PRIORITY_MARGIN
                        ? posterPolicy.posterMaxBytes * 3
                        : posterPolicy.posterMaxBytes,
                slot, priority);
    }

    /** Demande d'image dédupliquée (une par URL+taille). */
    private final class ImageRequest implements Runnable,
            Comparable<ImageRequest> {
        final String url;
        final String cacheKey;
        final int maxWidth;
        final int maxHeight;
        final int maxBytes;
        volatile int priority;
        final long sequence;
        final List<ImageView> targets = new ArrayList<>();
        final List<PosterSlot> slots = new ArrayList<>();
        volatile boolean started;
        volatile long startedAtMs;
        volatile boolean cancelled;
        /** Différée (pause réseau marge) : pas un échec. */
        volatile boolean deferred;
        /** Diagnostic sanitisé (jamais d'URL). */
        volatile String failureReason = "";
        volatile int httpCode;
        volatile long retryAfterMs;
        volatile boolean fromDisk;
        volatile boolean tooLarge;

        ImageRequest(String url, String cacheKey, int maxWidth,
                     int maxHeight, int maxBytes, int priority) {
            this.url = url;
            this.cacheKey = cacheKey;
            this.maxWidth = maxWidth;
            this.maxHeight = maxHeight;
            this.maxBytes = maxBytes;
            this.priority = priority;
            this.sequence = imageSequence.incrementAndGet();
        }

        @Override
        public int compareTo(ImageRequest other) {
            int byPriority = Integer.compare(priority,
                    other.priority);
            return byPriority != 0 ? byPriority
                    : Long.compare(sequence, other.sequence);
        }

        @Override
        public void run() {
            started = true;
            startedAtMs = System.currentTimeMillis();
            Bitmap bmp = null;
            try {
                bmp = fetchAndDecode(this);
            } catch (Throwable ignored) {
                // Image inaccessible : on garde le fond neutre.
            }
            final Bitmap result = bmp;
            runOnUiThread(() -> finishImageRequest(this, result));
        }
    }

    /** URL affiche normalisée (1.6.37) : TMDB taille utile,
     *  sans schéma, espaces ; chemin relatif résolu sur le
     *  serveur de la source active si possible. */
    private String normalizeImageUrl(String raw, int maxWidth) {
        String normalized = PosterPolicy.imageUrlFor(raw, maxWidth);
        if (!normalized.isEmpty()) return normalized;
        if (raw == null) return "";
        String u = raw.trim().replace(" ", "%20");
        if (!u.startsWith("/") || u.startsWith("//")
                || active == null) return "";
        String base = "";
        if (active.server != null
                && (active.server.startsWith("http://")
                        || active.server.startsWith("https://"))) {
            base = active.server.trim();
        } else if (active.m3uUrl != null
                && (active.m3uUrl.startsWith("http://")
                        || active.m3uUrl.startsWith("https://"))) {
            base = active.m3uUrl.trim();
            int slash = base.lastIndexOf('/');
            if (slash > "https://".length()) {
                base = base.substring(0, slash);
            }
        }
        if (base.isEmpty()) return "";
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return PosterPolicy.imageUrlFor(base + u, maxWidth);
    }

    private void loadImage(String rawUrl, ImageView target,
                           int maxWidth, int maxHeight, int maxBytes,
                           PosterSlot slot, int priority) {
        String url = normalizeImageUrl(rawUrl, maxWidth);
        if (url.isEmpty()) {
            if (slot != null) slot.loaded = true;
            return;
        }
        if (loadGate.isBlocking()
                || (slot != null && !activityResumed)) {
            // Aucune affiche/logo pendant le chargement ni
            // hors premier plan : la carte redemandera les
            // visibles au retour (anti-blocage 1.6.42).
            if (slot != null) slot.requested = false;
            return;
        }
        posterRequested.incrementAndGet();
        String cacheKey = url + "|" + maxWidth;
        target.setTag(cacheKey);
        Bitmap cached = logoCache == null ? null
                : logoCache.get(cacheKey);
        if (cached != null) {
            posterMemoryHits.incrementAndGet();
            target.setImageBitmap(cached);
            if (slot != null) slot.loaded = true;
            return;
        }
        PosterFailure failure = logoFailures.get(cacheKey);
        long now = System.currentTimeMillis();
        if (failure != null && now < failure.nextRetryMs) {
            // Réessai programmé, jamais définitif : re-scan
            // à l'échéance si la carte est encore visible.
            if (slot != null) slot.requested = false;
            long delay = Math.min(
                    failure.nextRetryMs - now, 30_000L);
            schedulePosterRetry(delay);
            return;
        }
        ImageRequest pending = imageInFlight.get(cacheKey);
        if (pending != null) {
            if (!pending.targets.contains(target)) {
                pending.targets.add(target);
            }
            if (slot != null && !pending.slots.contains(slot)) {
                pending.slots.add(slot);
            }
            // Promotion de priorité (1.6.37) : une affiche
            // demandée en marge puis devenue visible/focus
            // ne reste pas derrière toute la file marge.
            if (!pending.started && priority < pending.priority
                    && logoIo != null && logoIo.remove(pending)) {
                pending.priority = priority;
                try {
                    logoIo.execute(pending);
                } catch (java.util.concurrent
                        .RejectedExecutionException e) {
                    imageInFlight.remove(cacheKey);
                    for (PosterSlot ps : pending.slots) {
                        ps.requested = false;
                    }
                }
            }
            return;
        }
        if (logoIo == null) {
            if (slot != null) slot.requested = false;
            return;
        }
        // File bornée : marge refusée si pleine (elle
        // redemandera au défilement), visible/focus admis
        // jusqu'à 3x la capacité (jamais bloqués par la marge).
        int queueSize = logoIo.getQueue().size();
        if ((priority >= PosterPolicy.PRIORITY_MARGIN
                && queueSize >= posterPolicy.queueCapacity)
                || queueSize >= posterPolicy.queueCapacity * 3) {
            if (slot != null) slot.requested = false;
            schedulePosterRetry(1_000L);
            return;
        }
        ImageRequest request = new ImageRequest(url, cacheKey,
                maxWidth, maxHeight, maxBytes, priority);
        request.targets.add(target);
        if (slot != null) request.slots.add(slot);
        imageInFlight.put(cacheKey, request);
        try {
            logoIo.execute(request);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            imageInFlight.remove(cacheKey);
            if (slot != null) slot.requested = false;
        }
    }

    private void finishImageRequest(ImageRequest request, Bitmap bmp) {
        // Fin tardive d'un zombie abandonné par le watchdog :
        // ignorée, elle ne touche ni cartes ni file.
        if (imageInFlight.get(request.cacheKey) != request) {
            return;
        }
        imageInFlight.remove(request.cacheKey);
        long finished = posterFinished.incrementAndGet();
        if (bmp == null && request.deferred) {
            // Pause réseau marge seulement : réarmer et
            // re-scanner, aucun échec mémorisé. Les visibles
            // ne sont jamais différées (posterNetworkPaused).
            posterDeferred.incrementAndGet();
            for (PosterSlot slot : request.slots) {
                slot.requested = false;
            }
            schedulePosterRetry(1_500L);
            return;
        }
        if (bmp == null) {
            String reason = request.failureReason == null
                    || request.failureReason.isEmpty()
                    ? "reseau" : request.failureReason;
            PosterFailure failure = logoFailures.get(
                    request.cacheKey);
            if (failure == null) {
                if (logoFailures.size() >= 2000) {
                    logoFailures.clear();
                }
                failure = new PosterFailure();
                logoFailures.put(request.cacheKey, failure);
            }
            failure.attempts++;
            failure.reason = reason;
            long delay = PosterPolicy.retryDelayMs(reason,
                    failure.attempts, request.retryAfterMs);
            failure.nextRetryMs =
                    System.currentTimeMillis() + delay;
            posterRetries.incrementAndGet();
            synchronized (posterFailuresByReason) {
                posterFailuresByReason.merge(reason, 1L,
                        Long::sum);
            }
            // Pas définitif : cartes réarmées, réessai visible
            // à l'échéance (re-scan), placeholder en attendant.
            for (PosterSlot slot : request.slots) {
                slot.requested = false;
                slot.loaded = false;
            }
            schedulePosterRetry(Math.min(delay, 30_000L));
            if (finished % 10 == 0) journalPosterStats();
            return;
        }
        logoFailures.remove(request.cacheKey);
        if (request.fromDisk) posterDiskHits.incrementAndGet();
        else posterNetworkOk.incrementAndGet();
        if (logoCache != null) logoCache.put(request.cacheKey, bmp);
        for (ImageView target : request.targets) {
            if (request.cacheKey.equals(target.getTag())) {
                target.setImageBitmap(bmp);
            }
        }
        for (PosterSlot slot : request.slots) slot.loaded = true;
        // Grande affiche en mode léger : remplie par l'arrivée du
        // bitmap de carte, sans téléchargement propre.
        if (posterPolicy.heroReuseOnly && heroPoster != null
                && request.url.equals(normalizeImageUrl(
                        heroPosterUrl, posterPolicy.posterWidth))
                && request.maxWidth == posterPolicy.posterWidth) {
            heroPoster.setTag(request.cacheKey);
            heroPoster.setImageBitmap(bmp);
        }
        if (finished % 25 == 0) journalPosterStats();
        // Une visible vient de finir : les affiches de marge
        // en attente partent tout de suite (scan coalescé),
        // sans boucle de re-scan périodique (1.6.42).
        schedulePosterScan();
    }

    /** Journal affiches sanitisé : compteurs/raisons, file,
     *  en cours — jamais d'URL, d'hôte ni de titre. */
    private void journalPosterStats() {
        if (posterRequested.get() == 0) return;
        Map<String, Long> failures;
        synchronized (posterFailuresByReason) {
            failures = new HashMap<>(posterFailuresByReason);
        }
        journalCatalog(PosterPolicy.statsLogLine(
                posterRequested.get(), posterMemoryHits.get(),
                posterDiskHits.get(), posterNetworkOk.get(),
                posterDeferred.get(), posterRetries.get(),
                failures,
                logoIo == null ? 0 : logoIo.getQueue().size(),
                imageInFlight.size()));
    }

    /** Cache disque borné (interne, effaçable par Android) puis
     *  réseau borné, décodage échantillonné + réduction exacte.
     *  Échec : raison sanitisée dans la requête (journal
     *  compteurs), jamais d'URL. */
    private Bitmap fetchAndDecode(ImageRequest request) {
        File diskFile = posterDiskFile(request.cacheKey);
        byte[] data = readDiskCache(diskFile, request.maxBytes);
        if (data == null) {
            File legacy = new File(new File(getCacheDir(),
                    "posters"), diskFile.getName());
            data = readDiskCache(legacy, request.maxBytes);
            if (data != null) {
                // Migration douce vers le cache persistant.
                writeDiskCache(diskFile, data);
            }
        }
        if (data != null) {
            Bitmap bmp = decodeBounded(data, request);
            if (bmp != null) {
                request.fromDisk = true;
                return bmp;
            }
            // Fichier corrompu/tronqué : le jeter et retenter réseau.
            //noinspection ResultOfMethodCallIgnored
            diskFile.delete();
        }
        // 1.6.37 : pause réseau seulement pour la marge de
        // préchargement pendant catalogue/aperçu/lecture.
        // Focus et visibles ne sont JAMAIS bloqués par la
        // lecture ou le catalogue (photos boîtier : initiales
        // partout) ; concurrence bornée PosterPolicy, image
        // petite, pas le flux fournisseur.
        if (request.priority >= PosterPolicy.PRIORITY_MARGIN
                && posterNetworkPaused()) {
            request.deferred = true;
            return null;
        }
        java.util.Map<String, String> imgHeaders =
                new java.util.HashMap<>();
        imgHeaders.put("User-Agent",
                "Mozilla/5.0 (Linux; Android 10; TV) "
                + "AppleWebKit/537.36 Chrome/120 Safari/537.36");
        imgHeaders.put("Accept",
                "image/avif,image/webp,image/jpeg,image/png,*/*");
        for (String variant : PosterPolicy.imageVariants(
                request.url, request.maxWidth)) {
          if (request.cancelled) return null;
          data = null;
        try (Net.Response response = Net.open(variant, null,
                posterPolicy.connectTimeoutMs,
                posterPolicy.readTimeoutMs, imgHeaders)) {
            request.httpCode = response.statusCode;
            if (response.contentLength > request.maxBytes) {
                request.tooLarge = true;
                request.failureReason = PosterPolicy
                        .failureReason(null, response.statusCode,
                                true, false);
                data = null;
                continue;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            InputStream in = Net.bounded(response.stream,
                    request.maxBytes);
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) >= 0) {
                buffer.write(chunk, 0, n);
            }
            data = buffer.toByteArray();
        } catch (Throwable e) {
            int http = e instanceof Net.HttpException
                    ? ((Net.HttpException) e).code : 0;
            request.httpCode = http;
            if (e instanceof Net.HttpException) {
                request.retryAfterMs =
                        ((Net.HttpException) e).retryAfterMs;
            }
            boolean tooLarge = e instanceof java.io.IOException
                    && e.getMessage() != null
                    && e.getMessage().contains("trop volumineux");
            request.tooLarge = tooLarge;
            request.failureReason = PosterPolicy.failureReason(
                    e, http, tooLarge, false);
            continue;
        }
          if (data != null && data.length > 0) {
              Bitmap early = decodeBounded(data, request);
              if (early != null) {
                  byte[] cachedEarly =
                          encodeForDiskCache(early, request);
                  writeDiskCache(diskFile, cachedEarly != null
                          ? cachedEarly : data);
                  return early;
              }
              request.failureReason = "decodage";
          }
        }
        if (data == null || data.length == 0) {
            request.failureReason = "vide";
            return null;
        }
        Bitmap bmp = decodeBounded(data, request);
        if (bmp == null) {
            request.failureReason = PosterPolicy.failureReason(
                    null, request.httpCode, false, true);
            return null;
        }
        // Cache disque persistant réduit (1.6.37) : JPEG de
        // l'affiche décodée à la taille utile (~15-30 Kio)
        // au lieu de l'original (souvent > 384 Kio) — le
        // plafond 32 Mio garde ~1 000 affiches au lieu de
        // ~100, réouverture immédiate. Logos : PNG (alpha).
        byte[] cached = encodeForDiskCache(bmp, request);
        writeDiskCache(diskFile, cached != null ? cached : data);
        return bmp;
    }

    private byte[] encodeForDiskCache(Bitmap bmp,
                                      ImageRequest request) {
        try {
            boolean poster = request.maxWidth
                    == posterPolicy.posterWidth;
            ByteArrayOutputStream out =
                    new ByteArrayOutputStream();
            boolean ok = bmp.compress(poster
                    ? Bitmap.CompressFormat.JPEG
                    : Bitmap.CompressFormat.PNG,
                    poster ? 82 : 100, out);
            byte[] bytes = out.toByteArray();
            return ok && bytes.length > 0
                    && bytes.length <= request.maxBytes
                    ? bytes : null;
        } catch (Throwable e) {
            return null;
        }
    }

    private Bitmap decodeBounded(byte[] data, ImageRequest request) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = PosterPolicy.sampleSize(bounds.outWidth,
                bounds.outHeight, request.maxWidth, request.maxHeight);
        if (posterPolicy.rgb565) {
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            opts.inDither = true;
        }
        Bitmap bmp = BitmapFactory.decodeByteArray(
                data, 0, data.length, opts);
        if (bmp == null) return null;
        // Réduction exacte à la cible si l'échantillonnage laisse
        // encore trop grand : borne dure des octets décodés.
        float scale = Math.min(
                request.maxWidth / (float) bmp.getWidth(),
                request.maxHeight / (float) bmp.getHeight());
        if (scale < 0.92f) {
            int w = Math.max(1, Math.round(bmp.getWidth() * scale));
            int h = Math.max(1, Math.round(bmp.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, w, h, true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        return bmp;
    }

    /** Pause préchargement marge seulement (1.6.37) :
     *  catalogue, requête fournisseur, aperçu en lecture
     *  ou lecteur plein écran. Focus/visibles jamais
     *  différés par cette pause. */
    private boolean posterNetworkPaused() {
        return networkLoadsInFlight.get() > 0
                || CatalogFetch.providerRequestInFlight()
                || !activityResumed
                || (previewPlayer != null
                        && previewPlayer.isPlaying());
    }

    private File posterDiskFile(String cacheKey) {
        // 1.6.36 : cache persistant (filesDir, borné par
        // pruneDiskCache) au lieu de cacheDir purgeable par
        // Android ; lecture de l'ancien emplacement en repli
        // (fetchAndDecode).
        File dir = new File(getFilesDir(), "posters");
        String name;
        try {
            byte[] hash = java.security.MessageDigest
                    .getInstance("SHA-256").digest(cacheKey
                            .getBytes(java.nio.charset
                                    .StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format(
                    java.util.Locale.ROOT, "%02x", b));
            name = sb.toString();
        } catch (Exception e) {
            name = String.valueOf(cacheKey.hashCode());
        }
        return new File(dir, name + ".img");
    }

    private byte[] readDiskCache(File file, int maxBytes) {
        try {
            if (!file.isFile() || file.length() <= 0
                    || file.length() > maxBytes) return null;
            byte[] data = new byte[(int) file.length()];
            try (java.io.FileInputStream in =
                         new java.io.FileInputStream(file)) {
                int off = 0;
                int n;
                while (off < data.length
                        && (n = in.read(data, off,
                                data.length - off)) >= 0) {
                    off += n;
                }
                if (off != data.length) return null;
            }
            // Toucher au plus une fois par jour (LRU approx.) :
            // pas d'écriture disque à chaque affiche relue.
            if (System.currentTimeMillis() - file.lastModified()
                    > 24L * 3600_000L) {
                //noinspection ResultOfMethodCallIgnored
                file.setLastModified(System.currentTimeMillis());
            }
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    private void writeDiskCache(File file, byte[] data) {
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            File tmp = new File(dir, file.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
            }
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
            // Élagage amorti : listFiles+tri toutes les 16
            // écritures, pas à chaque affiche (1.6.25). Le
            // dépassement temporaire reste borné (~16 images).
            if ((++posterPruneCounter & 15) == 0) {
                pruneDiskCache(dir);
            }
        } catch (Exception ignored) {
            // Cache disque best-effort : l'affiche est déjà en mémoire.
        }
    }

    /** Borne le cache disque : supprime les plus anciennes images
     *  au-delà du plafond (8 Mio léger, 16 Mio sinon). */
    private void pruneDiskCache(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= posterPolicy.diskCacheBytes) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(
                a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= posterPolicy.diskCacheBytes) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

}
