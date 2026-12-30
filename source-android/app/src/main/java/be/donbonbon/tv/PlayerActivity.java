package be.donbonbon.tv;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import java.util.ArrayList;
import java.util.List;

/**
 * Lecteur intégré (Media3/ExoPlayer) : HLS, MPEG-TS, MP4.
 * Aucune redirection externe pour regarder. Les URL de flux, qui peuvent
 * contenir des identifiants, ne sont jamais affichées ni journalisées.
 */
public class PlayerActivity extends Activity {

    private ExoPlayer player;
    private PlayerView playerView;
    private TextView titleView;
    private LinearLayout errorLayout;
    private TextView errorText;
    private LinearLayout loadingLayout;
    private TextView loadingText;
    private List<Channel> channels;
    private int index;
    private boolean triedAlt;
    // Fluidité zapping (1.6.36) : génération anti-zap rapide
    // (seule la dernière chaîne ouvre un flux), URL en cours
    // (préférée .ts direct / repli .m3u8), écritures
    // récents/progression différées après le démarrage du
    // flux (jamais avant : chiffrement Keystore sur l'UI).
    private int zapGeneration;
    // Chaîne précédente (1.6.41) : pile d'index bornée.
    private final java.util.List<Integer> zapStack =
            new java.util.ArrayList<>();
    private long lastStreamStartMs;
    private String currentPlayUrl = "";
    private final Handler zapHandler =
            new Handler(Looper.getMainLooper());
    private Runnable pendingZap;
    private Runnable deferredStoreWrite;
    private boolean audioWarned;
    private Tracks lastTracks;
    // Sous-titres Films/Séries (1.6.39) : bouton dédié, choix
    // manuel exact de la session (prioritaire sur la préférence
    // de langue persistée, réappliquée à chaque film/épisode).
    private Button subtitleButton;
    private TrackSelectionOverride manualSubtitleOverride;
    // Favoris / récents / reprise (1.6.20 / 1.7.17).
    private Store store;
    // Barre supérieure auto-masquée (1.6.21 / 1.7.18) : visible
    // au lancement, s'estompe après ~6 s de lecture, réapparaît
    // au toucher / clic / touche télécommande / focus.
    private FrameLayout rootLayout;
    private LinearLayout topBar;
    private Button backButton;
    private boolean topBarVisible = true;
    private boolean dialogOpen = false;
    private final Handler topBarHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable hideTopBarRunnable =
            this::hideTopBarIfIdle;
    private Button favoriteButton;
    private Button restartButton;
    // Avance/recul film/épisode/replay (1.6.40) : flèches
    // gauche/droite + boutons ±10 s de la barre, indicateur
    // central éphémère (jamais de barre rouverte au seek).
    private Button seekBackButton;
    private Button seekForwardButton;
    private Button errorRetryButton;
    private Button errorBackButton;
    // Ouverture après longue inactivité (1.6.42) : 1 essai.
    private boolean freshSingleAttempt;
    private LinearLayout errorButtonsLayout;
    private Button menuButton;
    // Menu principal en surimpression (1.6.45, touche Menu)
    // + pastille RAM activable (même réglage que l'écran
    // principal, Paramètres > Suivi RAM).
    private LinearLayout mainMenuLayout;
    private View mainMenuScrim;
    private final java.util.List<Button> mainMenuButtons =
            new ArrayList<>();
    private TextView ramOverlay;
    private final Handler ramHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable ramTicker = new Runnable() {
        @Override
        public void run() {
            updateRamOverlay();
            if (ramOverlayEnabled()) {
                ramHandler.postDelayed(this, 1000L);
            }
        }
    };
    // Anti-blocage zap/lecture (1.6.42) : watchdog borné,
    // récupération sans redémarrer le boîtier.
    private final PlayerWatchdog.Tracker watchdog =
            new PlayerWatchdog.Tracker();
    private final Handler watchdogHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable watchdogTick = new Runnable() {
        @Override
        public void run() {
            lastUiHeartbeatMs = System.currentTimeMillis();
            if (player != null && (player.isPlaying()
                    || surfaceTracker.hasFirstFrame())) {
                uiWatchdogArmed = true;
            }
            observeWatchdog();
            watchdogHandler.postDelayed(this,
                    PlayerWatchdog.TICK_MS);
        }
    };
    // Surface/overlay (1.6.43) : first-frame suivi, état
    // piste vidéo, récupération bornée sans 2e connexion.
    private final VideoSurfacePolicy.Tracker surfaceTracker =
            new VideoSurfacePolicy.Tracker();
    private VideoSurfacePolicy.VideoState videoState =
            VideoSurfacePolicy.VideoState.UNKNOWN;
    private String videoCodecLabel = "";
    private boolean keepSurfacePhaseOnNextPlay;
    // Watchdog UI (1.6.43) : heartbeat fil principal
    // surveillé depuis un fil séparé (un Handler principal
    // ne détecte pas son propre blocage).
    private volatile long lastUiHeartbeatMs;
    private volatile boolean uiWatchdogArmed;
    private volatile boolean uiWatchdogStopped;
    private volatile boolean uiWatchdogRecovered;
    // Appui long alimentation (post-1.6.43) : minuteur +
    // ACTION_UP, voir RemoteKeys.PowerLongPress (l'ancien
    // code attendait des répétitions ACTION_DOWN qui ne
    // viennent pas sur Z8 Pro/Z+ Neo : rien ne se passait).
    private final RemoteKeys.PowerLongPress powerLongPress =
            new RemoteKeys.PowerLongPress();
    private final Handler powerHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable powerTimer = () -> {
        if (powerLongPress.onTimer(System.currentTimeMillis())
                == RemoteKeys.PowerAction.OPEN_MENU) {
            showPowerMenuDialog();
        }
    };
    private TextView seekIndicator;
    private final Handler seekHandler =
            new Handler(Looper.getMainLooper());
    private Runnable hideSeekIndicator;
    private Runnable deferredSeekSave;
    private long pendingSeekMs = 0;
    private long playStartedAtMs = 0;
    private String lastRecentKey = "";
    private final Handler progressHandler =
            new Handler(Looper.getMainLooper());
    private final Runnable progressSaver = new Runnable() {
        @Override
        public void run() {
            saveCurrentProgress();
            updateRestartButton();
            progressHandler.postDelayed(this, 5000);
        }
    };

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            store = new Store(this);
        } catch (Throwable ignored) {
            store = null;
        }
        channels = PlaylistHolder.channels;
        index = PlaylistHolder.index;
        freshSingleAttempt =
                PlaylistHolder.freshSingleAttempt;
        PlaylistHolder.freshSingleAttempt = false;
        if (channels == null || channels.isEmpty()) {
            finish();
            return;
        }
        if (index < 0) index = 0;
        if (index >= channels.size()) index = channels.size() - 1;
        if (channels.get(index).vod
                || channels.get(index).series) {
            freshSingleAttempt = false;
        }
        if (freshSingleAttempt) triedAlt = true;

        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(0xFF000000);
        // Cible de focus quand la barre est masquée (télécommande /
        // lecteur d'écran) : toute touche réaffiche la barre.
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.setContentDescription("Lecteur Donbonbon TV. "
                + "Touche l'écran ou appuie sur une touche de la "
                + "télécommande pour afficher les contrôles.");

        playerView = new PlayerView(this);
        playerView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        playerView.setShowNextButton(false);
        playerView.setShowPreviousButton(false);
        // Cadrage FIT explicite (VideoLayout) : image entière,
        // aucun zoom/recadrage, sous-titres incrustés du bas
        // jamais rognés. Sous-titres de piste remontés et
        // contrôles masqués vite pour libérer le bas.
        playerView.setResizeMode(
                AspectRatioFrameLayout.RESIZE_MODE_FIT);
        try {
            SubtitleView subtitleView = playerView.getSubtitleView();
            if (subtitleView != null) {
                subtitleView.setBottomPaddingFraction(
                        VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION);
                // Blanc, contour noir, aucun rectangle (1.6.40).
                PlayerSubtitles.applyStyle(subtitleView);
            }
            playerView.setControllerShowTimeoutMs(
                    VideoLayout.CONTROLLER_SHOW_TIMEOUT_MS);
        } catch (Throwable ignored) {
            // FIT reste appliqué ; sous-titres/contrôles par
            // défaut plutôt qu'un plantage plein écran.
        }
        playerView.setControllerHideOnTouch(true);
        root.addView(playerView);

        // Barre supérieure : retour, titre, zapping (auto-masquée)
        LinearLayout top = new LinearLayout(this);
        topBar = top;
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(8), dp(8));
        // Voile dégradé haut (statique) : lisible sur image
        // claire, fondu vers la vidéo, aucun flou.
        top.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD90A0603, 0x000A0603}));
        top.setPadding(dp(10), dp(10), dp(10), dp(18));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        top.setLayoutParams(topLp);

        Button back = overlayButton("‹ Retour");
        backButton = back;
        back.setOnClickListener(v -> finish());
        top.addView(back);

        titleView = new TextView(this);
        titleView.setTextColor(0xFFFFF8EC);
        titleView.setTextSize(20);
        titleView.setLetterSpacing(0.02f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setShadowLayer(dp(2), 0, dp(1), 0xAA000000);
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleView.setPadding(dp(10), 0, dp(10), 0);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(titleView);

        // Actions défilantes (1.6.48) : Retour + titre toujours
        // visibles, les autres boutons défilent au tactile et
        // au D-pad (focus = défilement automatique). Avant :
        // rangée fixe, boutons de droite coupés en paysage
        // smartphone.
        HorizontalScrollView topScroll =
                new HorizontalScrollView(this);
        topScroll.setFocusable(false);
        topScroll.setHorizontalScrollBarEnabled(false);
        topScroll.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        LinearLayout topActions = new LinearLayout(this);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.CENTER_VERTICAL);
        topScroll.addView(topActions);
        top.addView(topScroll);

        favoriteButton = overlayButton("☆ Favori");
        favoriteButton.setOnClickListener(v -> toggleFavorite());
        topActions.addView(favoriteButton);

        restartButton = overlayButton("↺ Début");
        restartButton.setContentDescription(
                "Repartir du début et effacer la reprise");
        restartButton.setVisibility(View.GONE);
        restartButton.setOnClickListener(v -> restartFromBeginning());
        topActions.addView(restartButton);

        seekBackButton = overlayButton("⏪ 10 s");
        seekBackButton.setContentDescription(
                "Reculer de 10 secondes");
        seekBackButton.setOnClickListener(v -> seekBy(
                -PlayerSeekPolicy.SEEK_STEP_MS));
        topActions.addView(seekBackButton);

        seekForwardButton = overlayButton("10 s ⏩");
        seekForwardButton.setContentDescription(
                "Avancer de 10 secondes");
        seekForwardButton.setOnClickListener(v -> seekBy(
                PlayerSeekPolicy.SEEK_STEP_MS));
        topActions.addView(seekForwardButton);

        Button audio = overlayButton("Audio");
        audio.setContentDescription("Piste et sortie audio");
        audio.setOnClickListener(v -> showAudioDialog());
        topActions.addView(audio);

        subtitleButton = overlayButton("Sous-titres");
        subtitleButton.setContentDescription(
                "Choisir les sous-titres intégrés");
        subtitleButton.setOnClickListener(
                v -> showSubtitlesDialog());
        topActions.addView(subtitleButton);

        Button prev = overlayButton("⏮");
        prev.setContentDescription("Chaîne précédente");
        prev.setOnClickListener(v -> zap(-1));
        topActions.addView(prev);
        Button next = overlayButton("⏭");
        next.setContentDescription("Chaîne suivante");
        next.setOnClickListener(v -> zap(1));
        topActions.addView(next);

        // Menu lecteur (1.6.42) : liste, favori, arrêt
        // lecture, redémarrage/arrêt forcé de l'app.
        android.content.res.Configuration menuCfg =
                getResources().getConfiguration();
        menuButton = overlayButton(MobileLayoutPolicy
                .playerCompact(menuCfg.screenWidthDp,
                        menuCfg.screenHeightDp)
                ? "⋮" : "⋮ Menu");
        menuButton.setContentDescription(
                "Menu principal : Direct, Films, Séries,"
                + " Favoris, Paramètres (Retour ferme et"
                + " reprend la lecture)");
        menuButton.setOnClickListener(
                v -> showMainMenuOverlay());
        topActions.addView(menuButton);

        // Indicateur de chargement : un clic donne toujours un
        // retour visible (spinner + titre) jusqu'à lecture ou erreur.
        loadingLayout = new LinearLayout(this);
        loadingLayout.setOrientation(LinearLayout.VERTICAL);
        loadingLayout.setGravity(Gravity.CENTER);
        loadingLayout.setBackgroundColor(0x990A0603);
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(
                android.content.res.ColorStateList
                        .valueOf(0xFFE9B949));
        loadingLayout.addView(spinner);
        loadingText = new TextView(this);
        loadingText.setTextColor(0xFFFFF8EC);
        loadingText.setTextSize(17);
        loadingText.setTypeface(Typeface.create(
                "sans-serif-medium", Typeface.NORMAL));
        loadingText.setGravity(Gravity.CENTER);
        loadingText.setPadding(dp(16), dp(12), dp(16), dp(16));
        loadingLayout.addView(loadingText);
        FrameLayout.LayoutParams loadLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        loadingLayout.setLayoutParams(loadLp);
        root.addView(loadingLayout);

        // Écran d'erreur
        errorLayout = new LinearLayout(this);
        errorLayout.setOrientation(LinearLayout.VERTICAL);
        errorLayout.setGravity(Gravity.CENTER);
        errorLayout.setPadding(dp(24), dp(24), dp(24), dp(24));
        errorLayout.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF201409, 0xFF050505, 0xFF000000}));
        errorLayout.setVisibility(View.GONE);
        errorText = new TextView(this);
        errorText.setTextColor(0xFFFFF8EC);
        errorText.setTextSize(18);
        errorText.setLineSpacing(0, 1.3f);
        errorText.setPadding(0, 0, 0, dp(16));
        errorText.setGravity(Gravity.CENTER);
        errorLayout.addView(errorText);
        LinearLayout errorButtons = new LinearLayout(this);
        errorButtonsLayout = errorButtons;
        // Vertical (1.6.42, 4 actions) : tient sur
        // smartphone comme boîtier, D-pad haut/bas et
        // gauche/droite (navigation écran) y circulent.
        errorButtons.setOrientation(LinearLayout.VERTICAL);
        errorButtons.setGravity(Gravity.CENTER);
        Button retry = overlayButton("Réessayer");
        errorRetryButton = retry;
        retry.setOnClickListener(v -> {
            // Réessai manuel = nouvel essai unique borné,
            // jamais d'empilement automatique.
            if (freshSingleAttempt) triedAlt = true;
            playCurrent(false);
            if (freshSingleAttempt) triedAlt = true;
        });
        errorButtons.addView(retry);
        Button nextChannel = overlayButton("Chaîne suivante");
        nextChannel.setOnClickListener(v -> zap(1));
        errorButtons.addView(nextChannel);
        Button backToList = overlayButton("Retour à la liste");
        errorBackButton = backToList;
        backToList.setOnClickListener(v -> finish());
        errorButtons.addView(backToList);
        Button restartApp = overlayButton("Redémarrer l'app");
        restartApp.setContentDescription(
                "Redémarrer Donbonbon TV sans redémarrer"
                + " le boîtier");
        restartApp.setOnClickListener(v -> restartApp1642());
        errorButtons.addView(restartApp);
        errorLayout.addView(errorButtons);
        root.addView(errorLayout);

        // Indicateur d'avance/recul : pilule centrale, fondu
        // court, jamais focusable (le D-pad reste au lecteur).
        seekIndicator = new TextView(this);
        seekIndicator.setTextColor(0xFFFFF8EC);
        seekIndicator.setTextSize(20);
        seekIndicator.setTypeface(Typeface.DEFAULT_BOLD);
        seekIndicator.setGravity(Gravity.CENTER);
        seekIndicator.setPadding(dp(22), dp(12), dp(22), dp(12));
        GradientDrawable seekBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE62A2015, 0xE6171310});
        seekBg.setCornerRadius(dp(999));
        seekBg.setStroke(dp(1), 0xFF4A3A26);
        seekIndicator.setBackground(seekBg);
        seekIndicator.setFocusable(false);
        seekIndicator.setClickable(false);
        seekIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams seekLp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.gravity = Gravity.CENTER;
        seekIndicator.setLayoutParams(seekLp);
        root.addView(seekIndicator);

        // Barre au-dessus des écrans chargement/erreur : Retour
        // reste utilisable pendant un chargement ou une erreur.
        root.addView(top);
        buildMainMenuOverlay(root);
        buildRamOverlay(root);

        installPlayerInsets(root, top);
        setContentView(root);
        showTopBar(true);
        hideSystemUi();
        updateFavoriteButton();
        updateSubtitleButton();
        updateSeekButtons();
        progressHandler.postDelayed(progressSaver, 5000);
        startRamOverlayIfEnabled();
        watchdog.reset();
        watchdogHandler.postDelayed(watchdogTick,
                PlayerWatchdog.TICK_MS);
        lastUiHeartbeatMs = System.currentTimeMillis();
        Thread uiWatchdog = new Thread(() -> {
            while (!uiWatchdogStopped) {
                try {
                    Thread.sleep(2_000L);
                } catch (InterruptedException e) {
                    return;
                }
                if (UiWatchdogPolicy.shouldRecover(
                        System.currentTimeMillis(),
                        lastUiHeartbeatMs, uiWatchdogArmed,
                        uiWatchdogRecovered)) {
                    uiWatchdogRecovered = true;
                    android.util.Log.w("DonbonbonPlayer",
                            "fil principal fige en lecture:"
                                    + " retour liste watchdog UI");
                    // Rendre la main sans redémarrer le
                    // boîtier : fermeture du lecteur depuis
                    // le fil watchdog (le fil principal ne
                    // répond plus, poster dessus ne sert à
                    // rien). Retour à la liste propre.
                    try {
                        finish();
                    } catch (Throwable ignored) {
                    }
                    return;
                }
            }
        }, "donbonbon-ui-watchdog");
        uiWatchdog.setDaemon(true);
        uiWatchdog.start();
        try {
            if (!adoptPreviewPlayer()) {
                initPlayer();
                playCurrent(false);
            }
        } catch (Throwable e) {
            // Échec lecteur/FFmpeg à la lecture : message
            // clair + retour liste, jamais de fermeture.
            android.util.Log.w("DonbonbonPlayer",
                    "demarrage lecture impossible ("
                            + e.getClass().getSimpleName() + ")");
            showError("Lecture impossible sur cet appareil. "
                    + "Retourne à la liste et réessaie, ou "
                    + "vérifie les mises à jour.");
        }
    }

    private Button overlayButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        android.content.res.Configuration btnCfg =
                getResources().getConfiguration();
        boolean compact = MobileLayoutPolicy.playerCompact(
                btnCfg.screenWidthDp, btnCfg.screenHeightDp);
        b.setTextSize(MobileLayoutPolicy.playerButtonTextSp(
                compact, btnCfg.fontScale));
        b.setMinHeight(dp(48));
        int btnPad = dp(MobileLayoutPolicy
                .playerButtonPaddingDp(compact));
        b.setPadding(btnPad, dp(10), btnPad, dp(10));
        b.setLetterSpacing(0.01f);
        b.setTypeface(Typeface.create(
                "sans-serif-medium", Typeface.NORMAL));
        // Focus D-pad orange + contour blanc (même langage que
        // l'écran principal), pressé ambre, repos translucide.
        StateListDrawable states = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF6D27A, 0xFFE8B33D});
        pressed.setCornerRadius(dp(999));
        pressed.setStroke(dp(3), 0xFFFFF8EC);
        states.addState(new int[]{android.R.attr.state_pressed},
                pressed);
        GradientDrawable focused = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF2C14E, 0xFFE9B949});
        focused.setCornerRadius(dp(999));
        focused.setStroke(dp(3), 0xFFFFF8EC);
        states.addState(new int[]{android.R.attr.state_focused},
                focused);
        GradientDrawable rest = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE62A2015, 0xE6171310});
        rest.setCornerRadius(dp(999));
        rest.setStroke(dp(1), 0xFF4A3A26);
        states.addState(new int[]{}, rest);
        b.setBackground(states);
        int[][] textStates = {
                {android.R.attr.state_pressed},
                {android.R.attr.state_focused}, {}};
        b.setTextColor(new android.content.res.ColorStateList(
                textStates, new int[]{0xFF1A1206, 0xFF1A1206,
                        0xFFFFF8EC}));
        b.setFocusable(true);
        // Souris utilisée avant la télécommande (Formuler) :
        // sans ceci requestFocus() échoue en mode tactile et
        // le D-pad ne voit aucun focus dans la barre.
        b.setFocusableInTouchMode(true);
        b.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showTopBar(false);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    /** Insets encoche/barres système (1.6.48) : barre du
     *  haut et contrôles Media3 du bas hors des zones
     *  encoche/caméra poinçon/gestes, en paysage smartphone
     *  comme sur boîtier (insets nuls = inchangé). La vidéo
     *  FIT reste dans la zone sûre. */
    private void installPlayerInsets(final FrameLayout root,
                                     final LinearLayout top) {
        try {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                try {
                    int left, topInset, right, bottom;
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars =
                                insets.getInsets(
                                        android.view.WindowInsets
                                                .Type.systemBars()
                                        | android.view.WindowInsets
                                                .Type.displayCutout());
                        left = bars.left;
                        topInset = bars.top;
                        right = bars.right;
                        bottom = bars.bottom;
                    } else {
                        left = insets.getSystemWindowInsetLeft();
                        topInset = insets
                                .getSystemWindowInsetTop();
                        right = insets
                                .getSystemWindowInsetRight();
                        bottom = insets
                                .getSystemWindowInsetBottom();
                        if (android.os.Build.VERSION.SDK_INT >= 28
                                && insets.getDisplayCutout()
                                        != null) {
                            android.view.DisplayCutout cut =
                                    insets.getDisplayCutout();
                            left = Math.max(left,
                                    cut.getSafeInsetLeft());
                            topInset = Math.max(topInset,
                                    cut.getSafeInsetTop());
                            right = Math.max(right,
                                    cut.getSafeInsetRight());
                            bottom = Math.max(bottom,
                                    cut.getSafeInsetBottom());
                        }
                    }
                    top.setPadding(dp(10) + left,
                            dp(10) + topInset,
                            dp(10) + right, dp(18));
                    if (playerView != null) {
                        playerView.setPadding(left, 0, right,
                                bottom);
                    }
                    if (mainMenuLayout != null) {
                        mainMenuLayout.setPadding(
                                dp(18) + left, dp(20),
                                dp(18), dp(18));
                    }
                } catch (Throwable ignored) {
                }
                return insets;
            });
            root.requestApplyInsets();
        } catch (Throwable ignored) {
        }
    }

    private void hideSystemUi() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.view.WindowManager.LayoutParams attrs =
                        getWindow().getAttributes();
                attrs.layoutInDisplayCutoutMode =
                        android.view.WindowManager.LayoutParams
                                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                getWindow().setAttributes(attrs);
            }
        } catch (Throwable ignored) {
        }
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    /** Reprend le lecteur d'aperçu Direct si le flux correspond à
     *  la chaîne demandée et n'est pas en erreur : le plein écran
     *  continue le même flux sans reconnexion. Retourne false si
     *  un lecteur neuf doit être créé (cas normal hors aperçu). */
    private boolean adoptPreviewPlayer() {
        ExoPlayer handoff = PlaylistHolder.handoffPlayer;
        String handoffKey = PlaylistHolder.handoffKey;
        PlaylistHolder.handoffPlayer = null;
        PlaylistHolder.handoffKey = "";
        if (handoff == null) return false;
        Channel current = channels.get(index);
        boolean usable = current.key().equals(handoffKey)
                && PlayerAudio.mode(this) == PlayerAudio.modeOf(handoff)
                && handoff.getPlaybackState() != Player.STATE_IDLE
                && handoff.getPlaybackState() != Player.STATE_ENDED
                && handoff.getPlayerError() == null;
        if (!usable) {
            handoff.release();
            return false;
        }
        player = handoff;
        surfaceTracker.resetForNewStream(
                System.currentTimeMillis());
        // Aperçu déjà en lecture avec une taille vidéo :
        // l'image était rendue, onRenderedFirstFrame peut
        // ne pas être refait après le changement de surface.
        // Le watchdog frames figées prend le relais si la
        // nouvelle surface ne rend plus rien.
        try {
            VideoSize size = player.getVideoSize();
            if (player.getPlaybackState() == Player.STATE_READY
                    && size != null && size.width > 0
                    && size.height > 0) {
                surfaceTracker.onFirstFrame();
            }
        } catch (Throwable ignored) {
        }
        videoState = VideoSurfacePolicy.VideoState.UNKNOWN;
        titleView.setText(current.name);
        updateSubtitleButton();
        updateSeekButtons();
        currentPlayUrl = FluidityPolicy.preferredUrl(current);
        lastStreamStartMs = System.currentTimeMillis();
        deferNoteRecent(current);
        updateFavoriteButton();
        loadingText.setText("Chargement de " + current.name + "…");
        loadingLayout.setVisibility(
                player.getPlaybackState() == Player.STATE_READY
                        ? View.GONE : View.VISIBLE);
        playerView.setPlayer(player);
        addPlayerListener();
        // Passation aperçu Direct : jamais muet en plein écran,
        // préférence piste FR/principale (PlayerAudio).
        PlayerAudio.configure(this, player);
        PlayerAudio.ensureAudible(player);
        player.setPlayWhenReady(true);
        return true;
    }

    private void initPlayer() {
        player = PlayerAudio.newPlayer(this);
        playerView.setPlayer(player);
        addPlayerListener();
    }

    private void addPlayerListener() {
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    loadingLayout.setVisibility(View.GONE);
                    // Lecture démarrée : estompage dans ~6 s.
                    showTopBar(false);
                } else if (state == Player.STATE_BUFFERING) {
                    // 1.6.43 : jamais d'overlay plein écran
                    // par-dessus une image déjà rendue, ni
                    // quand audio/position avancent encore
                    // (rebuffering) : c'était l'écran
                    // d'ouverture bloqué avec le son.
                    if (!surfaceTracker.hasFirstFrame()
                            && !surfaceTracker.advancingRecently(
                                    System.currentTimeMillis())) {
                        loadingLayout.setVisibility(View.VISIBLE);
                    } else {
                        loadingLayout.setVisibility(View.GONE);
                    }
                    showTopBar(false);
                } else if (state == Player.STATE_ENDED) {
                    showTopBar(false);
                    // Terminé : pas de reprise au prochain lancement.
                    Channel c = channels.get(index);
                    if (store != null) store.clearProgress(c);
                    updateRestartButton();
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                surfaceTracker.onFirstFrame();
                loadingLayout.setVisibility(View.GONE);
            }

            @Override
            public void onVideoSizeChanged(VideoSize videoSize) {
                if (videoSize != null && videoSize.width > 0
                        && videoSize.height > 0
                        && videoState
                                == VideoSurfacePolicy.VideoState.UNKNOWN) {
                    videoState = VideoSurfacePolicy.VideoState
                            .PRESENT_SUPPORTED;
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    // Audio présent = flux actif : l'overlay
                    // d'ouverture ne doit pas rester.
                    loadingLayout.setVisibility(View.GONE);
                }
                // Pause : barre visible ; reprise : re-masquage ~6 s.
                showTopBar(false);
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                updateVideoTrackState(tracks);
                // Sélection piste audio FR/principale, pas commentaire ;
                // journal sanitisé codec/piste (PlayerAudio).
                lastTracks = tracks;
                // Sous-titres Films/Séries : préférence persistée
                // (français d'abord par défaut) ou choix manuel
                // exact, appliqués sans redémarrer la lecture.
                // Direct : sélection texte par défaut restaurée.
                try {
                    if (isSubtitleContent()) {
                        PlayerSubtitles.applyPreference(player, tracks,
                                PlayerSubtitles.preference(
                                        PlayerActivity.this),
                                manualSubtitleOverride);
                    } else {
                        PlayerSubtitles.clearForLive(player);
                    }
                } catch (Throwable ignored) {
                }
                PlayerAudio.Status status;
                try {
                    status = PlayerAudio.onTracksChanged(
                            PlayerActivity.this, player, tracks,
                            "plein-ecran");
                } catch (Throwable e) {
                    status = PlayerAudio.Status.OK;
                }
                if (!audioWarned
                        && status != PlayerAudio.Status.OK) {
                    audioWarned = true;
                    Toast.makeText(PlayerActivity.this,
                            status == PlayerAudio.Status.NO_AUDIO_TRACK
                                    ? "Ce flux ne contient pas de piste audio."
                                    : "Son non décodable sur ce boîtier ("
                                            + PlayerAudio.unsupportedCodecs(tracks)
                                            + "). Touche « Audio » pour choisir "
                                            + "une autre piste (AAC/MP3) ou "
                                            + "changer la sortie audio.",
                            Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                Channel c = channels.get(index);
                String fallback = FluidityPolicy.fallbackUrl(c);
                if (!triedAlt && !fallback.isEmpty()
                        && !fallback.equals(currentPlayUrl)) {
                    // Repli automatique une fois : direct .ts
                    // -> .m3u8 (1.6.36), ou .m3u8 -> .ts comme
                    // avant, à la même position film/épisode.
                    // L'ancien flux est fermé avant le nouveau
                    // (playUrl : stop + clearMediaItems).
                    triedAlt = true;
                    if (Library.isResumable(c) && player != null) {
                        pendingSeekMs = Math.max(0,
                                player.getCurrentPosition());
                    }
                    playUrl(fallback);
                    return;
                }
                // Code technique seul (jamais d'URL ni d'identifiant)
                // pour faciliter le diagnostic.
                if (freshSingleAttempt) {
                    zapGeneration++;
                    stopCurrentStream();
                    showError("La chaîne n'a pas répondu après "
                            + "la longue inactivité (session "
                            + "périmée fermée, un seul essai). "
                            + "Reviens à la liste puis rouvre-la, "
                            + "ou réessaie une fois.\n\n"
                            + "Code technique : "
                            + error.errorCode + " ("
                            + error.getErrorCodeName() + ")",
                            true);
                    return;
                }
                showError(friendlyPlaybackError(error)
                        + "\n\nCode technique : " + error.errorCode
                        + " (" + error.getErrorCodeName() + ")");
            }
        });
    }

    /** État piste vidéo (présente/supportée/absente) pour
     *  la politique surface ; codec sanitisé (mime seul). */
    private void updateVideoTrackState(Tracks tracks) {
        try {
            boolean present = false;
            boolean supported = false;
            String codec = "";
            if (tracks != null) {
                for (Tracks.Group group : tracks.getGroups()) {
                    if (group.getType() != C.TRACK_TYPE_VIDEO) {
                        continue;
                    }
                    for (int i = 0; i < group.length; i++) {
                        present = true;
                        if (group.isTrackSupported(i)) {
                            supported = true;
                        }
                        Format f = group.getTrackFormat(i);
                        if (f != null && f.sampleMimeType != null) {
                            codec = f.sampleMimeType;
                        }
                    }
                }
            }
            videoCodecLabel = codec;
            videoState = !present
                    ? VideoSurfacePolicy.VideoState.ABSENT
                    : supported
                    ? VideoSurfacePolicy.VideoState.PRESENT_SUPPORTED
                    : VideoSurfacePolicy.VideoState.PRESENT_UNSUPPORTED;
        } catch (Throwable ignored) {
            videoState = VideoSurfacePolicy.VideoState.UNKNOWN;
        }
    }

    /** Réattache la surface sans recharger le flux :
     *  aucune nouvelle connexion fournisseur. */
    private void reattachVideoSurface() {
        if (playerView == null || player == null) return;
        android.util.Log.w("DonbonbonPlayer",
                "surface reattachee (audio actif, pas d'image)");
        loadingLayout.setVisibility(View.GONE);
        try {
            playerView.setPlayer(null);
            playerView.post(() -> {
                if (player != null && playerView != null) {
                    playerView.setPlayer(player);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /** Frames vidéo rendues cumulées (-1 inconnu), lues au
     *  tick 2 s seulement : aucun coût par frame (Z8 Pro
     *  2 Go). */
    private long renderedVideoFrames() {
        try {
            if (player == null) return -1L;
            androidx.media3.exoplayer.DecoderCounters counters =
                    player.getVideoDecoderCounters();
            if (counters == null) return -1L;
            counters.ensureUpdated();
            return counters.renderedOutputBufferCount;
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    /** Politique surface observée au tick watchdog. */
    private boolean observeVideoSurface() {
        if (player == null || errorLayout == null
                || errorLayout.getVisibility() == View.VISIBLE) {
            return false;
        }
        VideoSurfacePolicy.Action action = surfaceTracker.observe(
                System.currentTimeMillis(), player.isPlaying(),
                Math.max(0, player.getCurrentPosition()),
                videoState, renderedVideoFrames());
        switch (action) {
            case HIDE_OVERLAY_REATTACH:
                android.util.Log.w("DonbonbonPlayer",
                        "image absente/figee (audio actif):"
                                + " reattache surface, gel n="
                                + surfaceTracker.frozenIncidents());
                reattachVideoSurface();
                return true;
            case HIDE_OVERLAY_AUDIO_ONLY:
                loadingLayout.setVisibility(View.GONE);
                Toast.makeText(this,
                        "Flux audio seul : pas de piste vidéo"
                                + " dans ce flux.",
                        Toast.LENGTH_LONG).show();
                return true;
            case RELAUNCH_SAME:
                android.util.Log.w("DonbonbonPlayer",
                        "surface: relance meme flux bornee");
                surfaceTracker.noteRelaunched(
                        System.currentTimeMillis());
                keepSurfacePhaseOnNextPlay = true;
                relaunchCurrentStream1642();
                return true;
            case SHOW_VIDEO_ERROR:
                loadingLayout.setVisibility(View.GONE);
                showError(videoState
                        == VideoSurfacePolicy.VideoState
                                .PRESENT_UNSUPPORTED
                        ? "Image non décodable sur ce boîtier"
                                + (videoCodecLabel.isEmpty() ? ""
                                        : " (codec vidéo "
                                                + videoCodecLabel
                                                + ")")
                                + " : le son joue mais la vidéo"
                                + " ne peut pas être affichée."
                                + " Réessaie, passe à la chaîne"
                                + " suivante ou reviens à la liste."
                        : "Le son joue mais l'image est"
                                + " absente ou figée sur ce"
                                + " boîtier, malgré la réattache"
                                + " de la surface et une relance"
                                + " du flux. Réessaie, passe à la"
                                + " chaîne suivante ou reviens à"
                                + " la liste (pas besoin de"
                                + " redémarrer le boîtier).");
                return true;
            default:
                return false;
        }
    }

    private String friendlyPlaybackError(PlaybackException error) {
        int code = error.errorCode;
        if (code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return "Connexion au serveur impossible. Vérifie ta connexion internet "
                    + "et que le serveur de ton fournisseur répond.";
        }
        if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            return "Le serveur refuse ce flux (erreur HTTP). "
                    + "La chaîne est peut-être hors ligne, ou ton abonnement ne l'autorise pas.";
        }
        if (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) {
            return "Format de flux non pris en charge par cet appareil "
                    + "(par exemple certains fichiers .mkv ou codecs). Essaie une autre chaîne.";
        }
        return "Lecture impossible pour cette chaîne. Réessaie, ou passe à la suivante.";
    }

    private void showError(String message) {
        showError(message, false);
    }

    private void showError(String message,
                           boolean focusBackToList) {
        // Erreur pertinente : barre maintenue visible.
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        showTopBar(false);
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        loadingLayout.setVisibility(View.GONE);
        errorText.setText(message);
        errorLayout.setVisibility(View.VISIBLE);
        // D-pad sans souris : focus d'emblée sur Réessayer,
        // ou Retour à la liste après inactivité/timeout.
        Button focusTarget = focusBackToList
                && errorBackButton != null
                ? errorBackButton : errorRetryButton;
        if (focusTarget != null) {
            focusTarget.requestFocus();
            focusTarget.post(focusTarget::requestFocus);
        }
    }

    private void playCurrent(boolean keepAlt) {
        playCurrent(keepAlt, ++zapGeneration);
    }

    private void playCurrent(boolean keepAlt, int generation) {
        if (generation != zapGeneration) return;
        showTopBar(false);
        if (!keepAlt) triedAlt = false;
        // 1 essai après inactivité : aucun repli automatique.
        if (freshSingleAttempt) triedAlt = true;
        Channel c = channels.get(index);
        // Retour immédiat (1.6.36) : nom + spinner dès la
        // touche, avant toute écriture/résolution réseau.
        titleView.setText(c.name);
        updateSubtitleButton();
        updateSeekButtons();
        errorLayout.setVisibility(View.GONE);
        loadingText.setText("Chargement de " + c.name + "…");
        loadingLayout.setVisibility(View.VISIBLE);
        updateFavoriteButton();
        // Reprise film/épisode à la position enregistrée.
        pendingSeekMs = store == null ? 0 : store.resumePositionMs(c);
        playStartedAtMs = System.currentTimeMillis();
        if (pendingSeekMs > 0) {
            Toast.makeText(this, "▶ Reprise à "
                    + Library.formatPosition(pendingSeekMs)
                    + " — « ↺ Début » pour repartir du début",
                    Toast.LENGTH_LONG).show();
        }
        updateRestartButton();
        // Chaîne Stalker non résolue (zap dans le lecteur) :
        // create_link en arrière-plan, un seul à la fois,
        // résultat jeté si un autre zap a suivi. L'ancien
        // flux est fermé d'abord (1 connexion).
        if ((c.url == null || c.url.isEmpty())
                && c.stalkerCmd != null && !c.stalkerCmd.isEmpty()) {
            stopCurrentStream();
            resolveStalkerAndPlay(c, generation);
            return;
        }
        String url = FluidityPolicy.preferredUrl(c);
        playUrl(url);
        deferNoteRecent(c);
    }

    /** Ferme proprement le flux en cours avant tout nouveau
     *  flux : le fournisseur 1 connexion libère la session
     *  au lieu d'attendre son expiration (~10 s constatées
     *  quand setMediaItem enchaînait sans stop). */
    private void stopCurrentStream() {
        if (player == null) return;
        try {
            player.stop();
            player.clearMediaItems();
        } catch (Throwable ignored) {
        }
    }

    private void resolveStalkerAndPlay(Channel c, int generation) {
        Source source = PlaylistHolder.source;
        if (source == null
                || (c.sourceId != null && !c.sourceId.isEmpty()
                        && !c.sourceId.equals(source.id))) {
            showError("Lien de lecture à résoudre depuis la "
                    + "liste pour cette chaîne (portail MAC). "
                    + "Retourne à la liste et rouvre-la.");
            return;
        }
        new Thread(() -> {
            try {
                String link = StalkerClient.createLink(source, c);
                c.url = link;
                runOnUiThread(() -> {
                    if (generation != zapGeneration
                            || channels.get(index) != c) return;
                    triedAlt = false;
                    playUrl(FluidityPolicy.preferredUrl(c));
                    deferNoteRecent(c);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (generation != zapGeneration) return;
                    showError("Lecture refusée par le portail "
                            + "pour cette chaîne. Réessaie, ou "
                            + "passe à la suivante.");
                });
            }
        }, "donbonbon-zap-stalker").start();
    }

    /** Récent écrit après le démarrage du flux (600 ms),
     *  fusionné en zap rapide : seule la chaîne finale est
     *  écrite, jamais de chiffrement avant l'image. */
    private void deferNoteRecent(Channel c) {
        if (deferredStoreWrite != null) {
            zapHandler.removeCallbacks(deferredStoreWrite);
        }
        deferredStoreWrite = () -> {
            deferredStoreWrite = null;
            noteRecent(c);
        };
        zapHandler.postDelayed(deferredStoreWrite, 600L);
    }

    private void playUrl(String url) {
        if (player == null) return;
        if (url == null || url.trim().isEmpty()) {
            showError("Aucun lien de lecture pour cet élément "
                    + "dans ta source.");
            return;
        }
        audioWarned = false;
        manualSubtitleOverride = null;
        if (keepSurfacePhaseOnNextPlay) {
            keepSurfacePhaseOnNextPlay = false;
        } else {
            surfaceTracker.resetForNewStream(
                    System.currentTimeMillis());
            videoState = VideoSurfacePolicy.VideoState.UNKNOWN;
            videoCodecLabel = "";
        }
        currentPlayUrl = url;
        lastStreamStartMs = System.currentTimeMillis();
        // Fermeture propre de l'ancien flux AVANT le nouveau
        // (1 connexion) : stop + clearMediaItems, comme
        // l'aperçu Direct le faisait déjà.
        stopCurrentStream();
        // Nouveau flux : volume plein, forçage de piste précédent effacé.
        PlayerAudio.configure(this, player);
        Channel c = channels.get(index);
        MediaItem.Builder item = new MediaItem.Builder()
                .setUri(url);
        if (!c.vod && !c.series) {
            // Direct HLS (repli) : bord du direct proche,
            // sans attendre un gros tampon de segments.
            item.setLiveConfiguration(
                    new MediaItem.LiveConfiguration.Builder()
                            .setTargetOffsetMs(FluidityPolicy
                                    .LIVE_TARGET_OFFSET_MS)
                            .build());
        }
        if (pendingSeekMs > 0) {
            player.setMediaItem(item.build(), pendingSeekMs);
            pendingSeekMs = 0;
        } else {
            player.setMediaItem(item.build());
        }
        player.prepare();
        PlayerAudio.ensureAudible(player);
        player.setPlayWhenReady(true);
    }

    // ------------------- Favoris / récents / reprise (1.6.20)

    private void noteRecent(Channel c) {
        if (store == null || c == null || c.transientPlayback) return;
        if (c.key().equals(lastRecentKey)) return;
        lastRecentKey = c.key();
        try {
            store.addRecent(c, PlaylistHolder.parentChannel);
        } catch (Throwable ignored) {
        }
    }

    private void updateFavoriteButton() {
        if (favoriteButton == null || channels == null
                || channels.isEmpty()) return;
        Channel c = channels.get(index);
        boolean show = store != null && c.isFavoriteable();
        favoriteButton.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            boolean fav = store.isFavorite(c);
            // Smartphone étroit : étoile seule pour ne pas
            // écraser la barre du lecteur ; libellé complet
            // sur boîtier/tablette (description toujours complète).
            android.content.res.Configuration favCfg =
                    getResources().getConfiguration();
            boolean narrow = MobileLayoutPolicy.playerCompact(
                    favCfg.screenWidthDp, favCfg.screenHeightDp);
            favoriteButton.setText(narrow
                    ? (fav ? "★" : "☆")
                    : (fav ? "★ Favori" : "☆ Favori"));
            favoriteButton.setContentDescription((fav
                    ? "Retirer des favoris : "
                    : "Ajouter aux favoris : ") + c.name);
        }
    }

    private void toggleFavorite() {
        if (store == null || channels == null || channels.isEmpty()) {
            return;
        }
        Channel c = channels.get(index);
        if (!c.isFavoriteable()) return;
        boolean now = store.toggleFavorite(
                c, PlaylistHolder.parentChannel);
        Toast.makeText(this, (now
                ? "★ Ajouté aux favoris : "
                : "☆ Retiré des favoris : ") + c.name,
                Toast.LENGTH_SHORT).show();
        updateFavoriteButton();
    }

    private void updateRestartButton() {
        if (restartButton == null || channels == null
                || channels.isEmpty()) return;
        Channel c = channels.get(index);
        long pos = player == null ? 0 : player.getCurrentPosition();
        boolean show = Library.isResumable(c)
                && (pos >= Library.RESUME_MIN_MS
                        || (store != null
                                && store.resumePositionMs(c) > 0));
        restartButton.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void restartFromBeginning() {
        if (channels == null || channels.isEmpty()) return;
        Channel c = channels.get(index);
        if (store != null) store.clearProgress(c);
        pendingSeekMs = 0;
        if (player != null) player.seekTo(0);
        Toast.makeText(this, "↺ Reparti du début",
                Toast.LENGTH_SHORT).show();
        updateRestartButton();
    }

    /** Sauvegarde la position film/épisode (périodique, pause,
     *  zapping, sortie). Jamais le direct ni un replay. */
    private void saveCurrentProgress() {
        if (store == null || player == null || channels == null
                || channels.isEmpty()) return;
        try {
            if (player.getPlayerError() != null) return;
            int state = player.getPlaybackState();
            if (state == Player.STATE_IDLE
                    || state == Player.STATE_ENDED) return;
            Channel c = channels.get(index);
            if (!Library.isResumable(c)) return;
            long pos = player.getCurrentPosition();
            // Juste après le lancement, une position encore à 0
            // ne doit pas effacer la reprise enregistrée.
            if (pos < Library.SAVE_MIN_MS
                    && System.currentTimeMillis() - playStartedAtMs
                            < 3000) {
                return;
            }
            long duration = player.getDuration();
            store.saveProgress(c, PlaylistHolder.parentChannel,
                    Math.max(0, pos), duration > 0 ? duration : 0);
        } catch (Throwable ignored) {
        }
    }

    /** Films et épisodes seulement (jamais le Direct). */
    private boolean isSubtitleContent() {
        if (channels == null || channels.isEmpty()) return false;
        Channel c = channels.get(index);
        return c.vod || c.series;
    }

    private void updateSubtitleButton() {
        if (subtitleButton == null) return;
        boolean show = isSubtitleContent();
        subtitleButton.setVisibility(
                show ? View.VISIBLE : View.GONE);
        if (show) {
            // Smartphone étroit : « ST » pour ne pas écraser la
            // barre ; description complète toujours.
            android.content.res.Configuration favCfg =
                    getResources().getConfiguration();
            boolean narrow = MobileLayoutPolicy.playerCompact(
                    favCfg.screenWidthDp, favCfg.screenHeightDp);
            subtitleButton.setText(narrow ? "ST" : "Sous-titres");
        }
    }


    /** Contenu à position (film, épisode, replay) : flèches
     *  gauche/droite = recul/avance, jamais zapping. */
    private boolean isSeekableContent() {
        if (channels == null || channels.isEmpty()) return false;
        Channel c = channels.get(index);
        return PlayerSeekPolicy.isSeekable(
                c.vod, c.series, c.transientPlayback);
    }

    private void updateSeekButtons() {
        boolean show = isSeekableContent();
        android.content.res.Configuration seekCfg =
                getResources().getConfiguration();
        boolean narrow = MobileLayoutPolicy.playerCompact(
                seekCfg.screenWidthDp, seekCfg.screenHeightDp);
        if (seekBackButton != null) {
            seekBackButton.setVisibility(
                    show ? View.VISIBLE : View.GONE);
            seekBackButton.setText(narrow ? "⏪" : "⏪ 10 s");
        }
        if (seekForwardButton != null) {
            seekForwardButton.setVisibility(
                    show ? View.VISIBLE : View.GONE);
            seekForwardButton.setText(narrow ? "⏩" : "10 s ⏩");
        }
    }

    /** Avance/recul borné, indicateur central, progression
     *  sauvegardée en différé (appuis répétés coalescés).
     *  Ne rouvre pas la barre : les flèches suivantes
     *  continuent le seek. */
    private void seekBy(long deltaMs) {
        if (player == null || !isSeekableContent()) return;
        long target = PlayerSeekPolicy.targetMs(
                player.getCurrentPosition(),
                player.getDuration(), deltaMs);
        player.seekTo(target);
        if (seekIndicator != null) {
            long duration = player.getDuration();
            seekIndicator.setText((deltaMs < 0
                    ? "⏪ −10 s" : "⏩ +10 s")
                    + "  ·  " + Library.formatPosition(target)
                    + (duration > 0
                            ? " / " + Library.formatPosition(duration)
                            : ""));
            seekIndicator.animate().cancel();
            seekIndicator.setAlpha(1f);
            seekIndicator.setVisibility(View.VISIBLE);
            if (hideSeekIndicator != null) {
                seekHandler.removeCallbacks(hideSeekIndicator);
            }
            hideSeekIndicator = () -> {
                if (seekIndicator == null) return;
                seekIndicator.animate().alpha(0f)
                        .setDuration(PlayerBarPolicy.FADE_MS)
                        .withEndAction(() -> {
                            seekIndicator.setVisibility(View.GONE);
                            seekIndicator.setAlpha(1f);
                        }).start();
            };
            seekHandler.postDelayed(hideSeekIndicator, 900L);
        }
        if (deferredSeekSave != null) {
            seekHandler.removeCallbacks(deferredSeekSave);
        }
        deferredSeekSave = () -> {
            deferredSeekSave = null;
            saveCurrentProgress();
            updateRestartButton();
        };
        seekHandler.postDelayed(deferredSeekSave, 800L);
    }

    private boolean focusInTopBar() {
        View focused = getCurrentFocus();
        for (View cur = focused; cur != null;
                cur = cur.getParent() instanceof View
                        ? (View) cur.getParent() : null) {
            if (cur == topBar) return true;
        }
        return false;
    }

    /**
     * Choix des sous-titres intégrés (Films/Séries) : automatique
     * (français d'abord), aucun, ou piste précise avec langue et
     * libellé du flux. Changement immédiat, lecture en cours non
     * redémarrée ; préférence persistée (langue choisie ou aucun)
     * réappliquée aux prochains films/épisodes. Liste AlertDialog
     * native : D-pad haut/bas + OK, tactile, ● = actif.
     */
    private void showSubtitlesDialog() {
        if (!isSubtitleContent()) return;
        java.util.List<PlayerSubtitles.TrackInfo> infos =
                PlayerSubtitles.trackInfos(lastTracks);
        String pref = PlayerSubtitles.preference(this);
        java.util.List<String> items = new java.util.ArrayList<>();
        items.add((SubtitleTrackChoice.isAuto(pref) ? "● " : "○ ")
                + "Automatique (français d'abord)");
        items.add((SubtitleTrackChoice.isOff(pref) ? "● " : "○ ")
                + "Aucun sous-titre");
        for (PlayerSubtitles.TrackInfo info : infos) {
            items.add(info.label);
        }
        if (infos.isEmpty()) {
            items.add("Aucune piste de sous-titres intégrée "
                    + "détectée dans ce flux");
        }
        dialogOpen = true;
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Sous-titres")
                .setItems(items.toArray(new String[0]), (dlg, which) -> {
                    if (which == 0) {
                        manualSubtitleOverride = null;
                        PlayerSubtitles.setPreference(this,
                                SubtitleTrackChoice.PREF_AUTO);
                        PlayerSubtitles.applyPreference(player,
                                lastTracks,
                                SubtitleTrackChoice.PREF_AUTO, null);
                        Toast.makeText(this,
                                "Sous-titres : automatique "
                                        + "(français d'abord)",
                                Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        manualSubtitleOverride = null;
                        PlayerSubtitles.setPreference(this,
                                SubtitleTrackChoice.PREF_OFF);
                        PlayerSubtitles.selectOff(player);
                        Toast.makeText(this,
                                "Sous-titres : aucun",
                                Toast.LENGTH_SHORT).show();
                    } else if (which - 2 < infos.size()) {
                        PlayerSubtitles.TrackInfo info =
                                infos.get(which - 2);
                        manualSubtitleOverride =
                                PlayerSubtitles.selectTrack(
                                        player, info);
                        PlayerSubtitles.setPreference(this,
                                SubtitleTrackChoice.preferenceFor(
                                        info.language,
                                        info.rawLabel));
                        Toast.makeText(this,
                                "Sous-titres : " + info.label,
                                Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this,
                                "Ce flux ne contient pas de piste "
                                        + "de sous-titres intégrée "
                                        + "(ou pas encore détectée).",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Fermer", null)
                .create();
        dialog.setOnDismissListener(d -> {
            dialogOpen = false;
            showTopBar(false);
        });
        dialog.show();
        preparePlayerDialog(dialog);
    }

    /** Dialogue lecteur D-pad sans souris (1.6.40) : liste
     *  focusable même après souris, sélection initiale,
     *  bouton Fermer focusable en mode tactile. */
    private void preparePlayerDialog(AlertDialog dialog) {
        try {
            android.widget.ListView list = dialog.getListView();
            if (list != null) {
                list.setFocusable(true);
                list.setFocusableInTouchMode(true);
                list.setChoiceMode(
                        android.widget.ListView.CHOICE_MODE_SINGLE);
                if (list.getAdapter() != null
                        && list.getAdapter().getCount() > 0) {
                    list.setSelection(0);
                }
                list.requestFocus();
                list.post(list::requestFocus);
            }
            Button close = dialog.getButton(
                    AlertDialog.BUTTON_NEGATIVE);
            if (close != null) {
                close.setFocusable(true);
                close.setFocusableInTouchMode(true);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Piste audio (choix manuel) et sortie décodage/stéréo ou
     *  passthrough HDMI. Changer de sortie recrée le lecteur
     *  (AudioSink figé à la création) à la même position. */
    private void showAudioDialog() {
        java.util.List<PlayerAudio.TrackInfo> infos =
                PlayerAudio.trackInfos(lastTracks);
        PlayerAudio.Selection current = PlayerAudio.selection(this);
        PlayerAudio.Selection[] selections = {
                PlayerAudio.Selection.AUTO,
                PlayerAudio.Selection.DECODE_STEREO,
                PlayerAudio.Selection.PASSTHROUGH};
        java.util.List<String> items = new java.util.ArrayList<>();
        for (PlayerAudio.Selection s : selections) {
            items.add((current == s ? "● " : "○ ") + "Sortie : "
                    + PlayerAudio.selectionLabel(this, s));
        }
        for (PlayerAudio.TrackInfo info : infos) items.add(info.label);
        if (infos.isEmpty()) {
            items.add("Aucune piste audio détectée pour l'instant");
        }
        dialogOpen = true;
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Audio")
                .setItems(items.toArray(new String[0]), (dlg, which) -> {
                    if (which < selections.length) {
                        PlayerAudio.Selection chosen = selections[which];
                        if (chosen != PlayerAudio.selection(this)) {
                            PlayerAudio.setSelection(this, chosen);
                            recreatePlayerKeepingPosition();
                        }
                    } else if (which - selections.length < infos.size()) {
                        PlayerAudio.TrackInfo info =
                                infos.get(which - selections.length);
                        PlayerAudio.selectTrack(player, info);
                        Toast.makeText(this, info.label,
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Fermer", null)
                .create();
        dialog.setOnDismissListener(d -> {
            dialogOpen = false;
            showTopBar(false);
        });
        dialog.show();
        preparePlayerDialog(dialog);
    }

    private void recreatePlayerKeepingPosition() {
      try {
        recreatePlayerKeepingPositionInternal();
      } catch (Throwable e) {
        showError("Changement de sortie audio impossible. "
                + "Retourne à la liste et réessaie.");
      }
    }

    private void recreatePlayerKeepingPositionInternal() {
        long position = player == null ? 0 : player.getCurrentPosition();
        boolean wasPlaying = player != null && player.getPlayWhenReady();
        Channel c = channels.get(index);
        if (player != null) player.release();
        lastTracks = null;
        audioWarned = false;
        initPlayer();
        playUrl(currentPlayUrl.isEmpty()
                ? FluidityPolicy.preferredUrl(c)
                : currentPlayUrl);
        // Reprise à la position pour les films/séries ; en direct,
        // on repart du bord du flux.
        if (c.vod && position > 0) player.seekTo(position);
        player.setPlayWhenReady(wasPlaying);
        Toast.makeText(this, "Sortie audio : "
                + PlayerAudio.selectionLabel(
                        this, PlayerAudio.selection(this)),
                Toast.LENGTH_SHORT).show();
    }

    private void zap(int delta) {
        zapTo(index + delta, true);
    }

    /** Retour chaîne précédente (touche Last/Recall, 1.6.41). */
    private void zapPrevious() {
        if (channels == null || channels.isEmpty()
                || zapStack.isEmpty()) return;
        int target = zapStack.remove(zapStack.size() - 1);
        zapTo(target, false);
    }

    private void zapTo(int targetIndex, boolean remember) {
        if (channels.isEmpty()) return;
        freshSingleAttempt = false;
        watchdog.reset();
        if (remember) {
            zapStack.add(index);
            while (zapStack.size() > 20) zapStack.remove(0);
        }
        // Progression film/épisode capturée puis écrite
        // après le zap (jamais avant le nouveau flux).
        final Channel previous = channels.get(index);
        final long previousPos = player == null ? 0
                : player.getCurrentPosition();
        final long previousDuration = player == null ? 0
                : player.getDuration();
        index = ((targetIndex % channels.size()) + channels.size())
                % channels.size();
        PlaylistHolder.index = index;
        Channel target = channels.get(index);
        // Retour immédiat : nom + spinner dès la touche,
        // même si l'ouverture est fusionnée (zap rapide).
        titleView.setText(target.name);
        updateSubtitleButton();
        updateSeekButtons();
        errorLayout.setVisibility(View.GONE);
        loadingText.setText("Chargement de " + target.name + "…");
        loadingLayout.setVisibility(View.VISIBLE);
        showTopBar(false);
        final int generation = ++zapGeneration;
        if (pendingZap != null) {
            zapHandler.removeCallbacks(pendingZap);
            pendingZap = null;
        }
        long delay = FluidityPolicy.zapDelayMs(
                System.currentTimeMillis(), lastStreamStartMs);
        Runnable open = () -> {
            pendingZap = null;
            if (generation != zapGeneration) return;
            playCurrent(false, generation);
            // Écriture progression de l'élément quitté,
            // après le démarrage du nouveau flux.
            zapHandler.postDelayed(() -> {
                if (store != null
                        && Library.isResumable(previous)) {
                    try {
                        store.saveProgress(previous,
                                PlaylistHolder.parentChannel,
                                Math.max(0, previousPos),
                                previousDuration > 0
                                        ? previousDuration : 0);
                    } catch (Throwable ignored) {
                    }
                }
            }, 600L);
        };
        if (delay <= 0) {
            open.run();
        } else {
            // Zap rapide : les chaînes intermédiaires
            // n'ouvrent aucune connexion (1 connexion),
            // seule la finale part après stabilisation.
            pendingZap = open;
            zapHandler.postDelayed(open, delay);
        }
    }

    // ---------------- Barre supérieure auto-masquée (1.6.21)

    private void showTopBar(boolean focusBack) {
        if (topBar == null) return;
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        topBar.animate().cancel();
        topBarVisible = true;
        topBar.setVisibility(View.VISIBLE);
        topBar.setAlpha(1f);
        topBar.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (focusBack && backButton != null) {
            backButton.requestFocus();
        }
        scheduleTopBarHide();
    }

    private void scheduleTopBarHide() {
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        topBarHandler.postDelayed(hideTopBarRunnable,
                PlayerBarPolicy.HIDE_DELAY_MS);
    }

    private void hideTopBarIfIdle() {
        if (topBar == null || !topBarVisible) return;
        boolean loading = loadingLayout != null
                && loadingLayout.getVisibility() == View.VISIBLE;
        boolean error = errorLayout != null
                && errorLayout.getVisibility() == View.VISIBLE;
        boolean playing = player != null && player.isPlaying();
        if (!PlayerBarPolicy.shouldHide(
                playing, loading, error, dialogOpen)) {
            // Chargement en cours : re-vérifier bientôt ; pause /
            // erreur / dialogue : rester visible jusqu'au prochain
            // événement (reprise, lecture prête, fermeture).
            if (loading && !error && !dialogOpen) {
                topBarHandler.postDelayed(hideTopBarRunnable, 2000);
            }
            return;
        }
        // Le focus ne doit jamais rester dans une vue masquée :
        // il passe à la racine, toute touche réaffiche la barre
        // et refocalise « Retour ».
        if (topBar.findFocus() != null && rootLayout != null) {
            rootLayout.requestFocus();
        }
        topBar.animate().alpha(0f)
                .setDuration(PlayerBarPolicy.FADE_MS)
                .withEndAction(() -> {
                    if (!topBarVisible) return;
                    topBarVisible = false;
                    topBar.setVisibility(View.GONE);
                    topBar.setAlpha(1f);
                    topBar.setImportantForAccessibility(
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                })
                .start();
    }

    /** Masquage immédiat (Retour, flèche bas depuis la
     *  barre) : focus rendu à la racine, vidéo intacte. */
    private void hideTopBarNow() {
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        if (playerView != null) {
            try { playerView.hideController(); }
            catch (Throwable ignored) {}
        }
        if (topBar == null) return;
        topBar.animate().cancel();
        topBarVisible = false;
        topBar.setVisibility(View.GONE);
        topBar.setAlpha(1f);
        topBar.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (rootLayout != null) rootLayout.requestFocus();
    }

    /**
     * Retour (1.6.40) : barres visibles -> masquer seulement,
     * la vidéo continue ; barres déjà masquées -> quitter.
     * Erreur affichée : quitter directement.
     */
    @Override
    public void onBackPressed() {
        boolean controllerVisible = false;
        try {
            controllerVisible = playerView != null
                    && playerView.isControllerFullyVisible();
        } catch (Throwable ignored) {}
        boolean errorVisible = errorLayout != null
                && errorLayout.getVisibility() == View.VISIBLE;
        boolean loadingVisible = loadingLayout != null
                && loadingLayout.getVisibility() == View.VISIBLE;
        // Chargement figé/après inactivité : Retour = retour
        // liste immédiat, jamais un simple masquage de barre.
        if (!loadingVisible
                && PlayerBarPolicy.backHidesBarFirst(topBarVisible,
                controllerVisible, errorVisible, dialogOpen)) {
            hideTopBarNow();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            showTopBar(false);
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int eventCode = event.getKeyCode();
        // Retour toujours fonctionnel (1.6.43), avant la vue
        // au focus / contrôleur PlayerView / overlay : en
        // chargement, erreur ou image absente, Retour =
        // retour liste immédiat ; sinon comportement barre
        // existant. Dialogue ouvert : il garde son Retour.
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && (eventCode == KeyEvent.KEYCODE_BACK
                        || eventCode == KeyEvent.KEYCODE_ESCAPE)
                && mainMenuOpen()) {
            // Retour ferme le menu principal et reprend la
            // lecture (jamais mise en pause pour le menu).
            closeMainMenuOverlay();
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && (eventCode == KeyEvent.KEYCODE_BACK
                        || eventCode == KeyEvent.KEYCODE_ESCAPE)
                && !dialogOpen) {
            boolean loadingVisible = loadingLayout != null
                    && loadingLayout.getVisibility()
                            == View.VISIBLE;
            boolean errorVisible = errorLayout != null
                    && errorLayout.getVisibility()
                            == View.VISIBLE;
            if (loadingVisible || errorVisible
                    || !surfaceTracker.hasFirstFrame()) {
                finish();
                return true;
            }
            onBackPressed();
            return true;
        }
        // Chaîne +/- et Menu aussi en tête : jamais avalés
        // par le contrôleur/focus quand l'image est absente.
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && !dialogOpen) {
            if (eventCode == KeyEvent.KEYCODE_CHANNEL_UP
                    && RemoteKeys.channelZapDelta(eventCode) == 1) {
                zap(1);
                return true;
            }
            if (eventCode == KeyEvent.KEYCODE_CHANNEL_DOWN
                    && RemoteKeys.channelZapDelta(eventCode) == -1) {
                zap(-1);
                return true;
            }
            if (event.getRepeatCount() == 0
                    && (eventCode == KeyEvent.KEYCODE_MENU
                            || eventCode
                                    == KeyEvent.KEYCODE_SETTINGS
                            || eventCode
                                    == KeyEvent.KEYCODE_BUTTON_MODE)) {
                if (mainMenuOpen()) closeMainMenuOverlay();
                else showMainMenuOverlay();
                return true;
            }
        }
        // Menu principal ouvert : D-pad piégé dans le menu,
        // la lecture continue derrière (aucun zap/seek).
        if (mainMenuOpen()
                && event.getAction() == KeyEvent.ACTION_DOWN) {
            boolean okRepeat = event.getRepeatCount() > 0
                    && (eventCode
                            == KeyEvent.KEYCODE_DPAD_CENTER
                            || eventCode == KeyEvent.KEYCODE_ENTER
                            || eventCode
                                    == KeyEvent.KEYCODE_NUMPAD_ENTER
                            || eventCode
                                    == KeyEvent.KEYCODE_BUTTON_A);
            if (!okRepeat && handleMainMenuKey(eventCode)) {
                return true;
            }
            if (eventCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || eventCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    || eventCode == KeyEvent.KEYCODE_DPAD_UP
                    || eventCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
        }
        // Appui long alimentation (post-1.6.43), si le
        // système/firmware l'expose à l'app : minuteur armé
        // au DOWN + ouverture au UP long, menu dédié
        // Redémarrer / Arrêter l'app + limite boîtier.
        // Appui court laissé au système (non consommé).
        // Si le firmware (Z8 Pro/Z+ Neo) intercepte tout,
        // aucun code n'arrive : Menu donne le même menu.
        int learnedPower = store == null ? 0
                : store.intPref("power_key_code", 0);
        if (RemoteKeys.isPowerKey(eventCode, learnedPower)) {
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
                    return super.dispatchKeyEvent(event);
                }
                if (action
                        == RemoteKeys.PowerAction.OPEN_MENU) {
                    powerHandler.removeCallbacks(powerTimer);
                    showPowerMenuDialog();
                    return true;
                }
                if (action
                        == RemoteKeys.PowerAction.CONSUME) {
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                powerHandler.removeCallbacks(powerTimer);
                RemoteKeys.PowerAction action =
                        powerLongPress.onUp(nowMs,
                                event.isLongPress());
                if (action
                        == RemoteKeys.PowerAction.OPEN_MENU) {
                    showPowerMenuDialog();
                    return true;
                }
                if (action
                        == RemoteKeys.PowerAction.CONSUME) {
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
            return super.dispatchKeyEvent(event);
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0
                && !RemoteKeys.isKnownKey(eventCode)
                && !isFavoriteKey1642(eventCode)
                && store != null) {
            // Journal sanitisé touche inconnue (code vendeur
            // Favori Formuler…) : codes seulement.
            android.util.Log.i("DonbonbonKeys",
                    RemoteKeys.unknownKeyLogLine(eventCode,
                            event.getScanCode()));
            store.setIntPref("last_unknown_key_code", eventCode);
            store.setIntPref("last_unknown_scan_code",
                    event.getScanCode());
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getKeyCode() != KeyEvent.KEYCODE_BACK) {
            int code = event.getKeyCode();
            // Direct plein écran (1.6.42) : gauche/droite =
            // navigation entre les éléments de l'écran
            // (barre du lecteur / boutons d'erreur), JAMAIS
            // zap. Zap : Chaîne +/-, menu ou liste seulement.
            // Film/épisode/replay : ±10 s conservés ci-dessous.
            if (!isSeekableContent() && !dialogOpen
                    && RemoteKeys.arrowAction(false)
                            == RemoteKeys.ArrowAction
                                    .NAVIGATE_SCREEN
                    && (code == KeyEvent.KEYCODE_DPAD_LEFT
                            || code
                                    == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                moveScreenFocus1642(
                        code == KeyEvent.KEYCODE_DPAD_RIGHT
                                ? 1 : -1);
                return true;
            }
            // Film/épisode/replay (1.6.40) : gauche/droite
            // reculent/avancent de 10 s, barre masquée comme
            // visible — sauf quand le focus est dans la barre
            // (gauche/droite y naviguent entre boutons, les
            // boutons ±10 s y font le seek). Touches média
            // retour/avance rapide : seek toujours.
            if (isSeekableContent()
                    && PlayerSeekPolicy.isSeekKey(code)
                    && !dialogOpen) {
                boolean dpadArrow = code
                        == KeyEvent.KEYCODE_DPAD_LEFT
                        || code == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (!dpadArrow
                        || !topBarVisible || !focusInTopBar()) {
                    seekBy(PlayerSeekPolicy.deltaForKey(code));
                    return true;
                }
            }
            // Flèche bas depuis la barre : la masquer et
            // rendre les flèches au lecteur (seek/zapping).
            if (code == KeyEvent.KEYCODE_DPAD_DOWN
                    && topBarVisible && focusInTopBar()
                    && !dialogOpen) {
                hideTopBarNow();
                return true;
            }
            boolean wasHidden = !topBarVisible;
            showTopBar(wasHidden);
            // Barre masquée : la première touche de navigation ne
            // fait que réafficher (pas de zapping/validation
            // surprise) ; touches média/chaîne/favori agissent.
            // Exception ci-dessus : flèches seek film/épisode.
            if (wasHidden && PlayerBarPolicy.isRevealOnlyKey(code)) {
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Touche favori télécommande (1.6.42 : codes larges
        // documentés + code appris, voir RemoteKeys).
        if (isFavoriteKey1642(keyCode)) {
            toggleFavorite();
            return true;
        }
        // Touche sous-titres télécommande (Captions), Films/Séries.
        if (keyCode == KeyEvent.KEYCODE_CAPTIONS
                && isSubtitleContent()) {
            showSubtitlesDialog();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_SETTINGS
                || keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (mainMenuOpen()) closeMainMenuOverlay();
            else showMainMenuOverlay();
            return true;
        }
        // Navigation télécommande / D-pad
        switch (keyCode) {
            case KeyEvent.KEYCODE_LAST_CHANNEL:
                zapPrevious();
                return true;
            case KeyEvent.KEYCODE_CHANNEL_UP:
                // Zap Direct (1.6.42) : Chaîne +/- seulement
                // (ou menu/liste). Flèches = navigation écran,
                // média suivant/précédent ne zappent plus.
                if (RemoteKeys.channelZapDelta(keyCode) == 1) {
                    zap(1);
                }
                return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (RemoteKeys.channelZapDelta(keyCode) == -1) {
                    zap(-1);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                // Direct : navigation écran (dispatchKeyEvent).
                // Film/épisode/replay : seek ±10 s
                // (dispatchKeyEvent). Jamais de zap ici.
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (player != null) {
                    if (player.isPlaying()) player.pause();
                    else player.play();
                    return true;
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------ 1.6.42
    // Anti-blocage lecteur, navigation écran Direct, menu
    // arrêt/redémarrage app, touche favori large/apprise.

    private boolean isFavoriteKey1642(int keyCode) {
        int learned = store == null ? 0
                : store.intPref("favorite_key_code", 0);
        return RemoteKeys.isFavoriteKey(keyCode, learned);
    }

    /**
     * Gauche/droite en Direct : déplace le focus entre les
     * éléments visibles de l'écran (barre du lecteur, ou
     * boutons d'erreur si elle est affichée). Borné aux
     * extrémités, aucun zap, aucune connexion ouverte.
     */
    private void moveScreenFocus1642(int delta) {
        boolean errorVisible = errorLayout != null
                && errorLayout.getVisibility() == View.VISIBLE;
        LinearLayout bar = errorVisible ? errorButtonsLayout
                : topBar;
        if (bar == null) return;
        if (!errorVisible) showTopBar(false);
        java.util.List<Button> buttons = new ArrayList<>();
        for (int i = 0; i < bar.getChildCount(); i++) {
            View child = bar.getChildAt(i);
            if (child instanceof Button
                    && child.getVisibility() == View.VISIBLE
                    && child.isEnabled()) {
                buttons.add((Button) child);
            }
        }
        if (buttons.isEmpty()) return;
        int current = -1;
        View focused = getCurrentFocus();
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i) == focused) current = i;
        }
        int target;
        if (current < 0) {
            target = delta > 0 ? 0 : buttons.size() - 1;
        } else {
            target = Math.max(0, Math.min(buttons.size() - 1,
                    current + delta));
        }
        Button button = buttons.get(target);
        button.requestFocus();
        button.post(button::requestFocus);
    }

    /**
     * Watchdog lecture : chargement figé ou image gelée ->
     * récupération bornée (relance même flux, puis repli
     * variante, puis erreur claire). Ancien flux toujours
     * fermé avant le nouveau (playUrl : stop + clear),
     * 1 connexion respectée, aucun préchargement voisin,
     * aucun redémarrage du boîtier.
     */
    private void observeWatchdog() {
        try {
            if (player == null || channels == null
                    || channels.isEmpty()) return;
            boolean errorVisible = errorLayout != null
                    && errorLayout.getVisibility() == View.VISIBLE;
            // Ouverture après longue inactivité : 1 essai
            // borné 12 s, aucune relance/repli automatique,
            // flux fermé, timeout clair, retour liste focalisé.
            if (freshSingleAttempt && !errorVisible
                    && player.getPlaybackState()
                            != Player.STATE_READY
                    && playStartedAtMs > 0
                    && System.currentTimeMillis()
                            - playStartedAtMs
                            >= IdleCatalogPolicy
                                    .CHANNEL_OPEN_TIMEOUT_MS) {
                zapGeneration++;
                stopCurrentStream();
                showError("La chaîne n'a pas démarré dans les "
                        + "12 secondes après la longue "
                        + "inactivité. Session périmée fermée, "
                        + "un seul essai effectué : reviens à "
                        + "la liste puis rouvre-la, ou réessaie "
                        + "une fois.", true);
                return;
            }
            // Son/position avancent sans image : récupération
            // surface bornée avant le watchdog classique
            // (qui voyait READY + position = sain).
            if (observeVideoSurface()) return;
            Channel c = channels.get(index);
            String fallback = FluidityPolicy.fallbackUrl(c);
            boolean fallbackAvailable = !triedAlt
                    && !fallback.isEmpty()
                    && !fallback.equals(currentPlayUrl);
            PlayerWatchdog.State state;
            switch (player.getPlaybackState()) {
                case Player.STATE_BUFFERING:
                    state = PlayerWatchdog.State.BUFFERING;
                    break;
                case Player.STATE_READY:
                    state = PlayerWatchdog.State.READY;
                    break;
                case Player.STATE_ENDED:
                    state = PlayerWatchdog.State.ENDED;
                    break;
                default:
                    state = PlayerWatchdog.State.IDLE;
                    break;
            }
            PlayerWatchdog.Action action = watchdog.observe(
                    System.currentTimeMillis(), state,
                    player.getPlayWhenReady(), player.isPlaying(),
                    Math.max(0, player.getCurrentPosition()),
                    !errorVisible, fallbackAvailable);
            switch (action) {
                case RELAUNCH_SAME:
                    android.util.Log.w("DonbonbonPlayer",
                            "watchdog relance flux (blocage zap/"
                            + "lecture, tentative "
                            + watchdog.recoveries() + ")");
                    Toast.makeText(this, "Flux bloqué :"
                            + " relance automatique…",
                            Toast.LENGTH_SHORT).show();
                    relaunchCurrentStream1642();
                    break;
                case TRY_FALLBACK:
                    android.util.Log.w("DonbonbonPlayer",
                            "watchdog repli variante flux");
                    triedAlt = true;
                    if (Library.isResumable(c)) {
                        pendingSeekMs = Math.max(0,
                                player.getCurrentPosition());
                    }
                    loadingLayout.setVisibility(View.VISIBLE);
                    playUrl(fallback);
                    break;
                case SHOW_ERROR:
                    android.util.Log.w("DonbonbonPlayer",
                            "watchdog blocage persistant");
                    stopCurrentStream();
                    showError("Ce flux reste bloqué malgré les"
                            + " relances automatiques. Réessaie,"
                            + " passe à la chaîne suivante,"
                            + " reviens à la liste ou redémarre"
                            + " l'application — pas besoin de"
                            + " redémarrer le boîtier.");
                    break;
                default:
                    break;
            }
        } catch (Throwable ignored) {
            // Le watchdog ne doit jamais fermer l'app.
        }
    }

    /** Relance le flux courant après fermeture propre. */
    private void relaunchCurrentStream1642() {
        Channel c = channels.get(index);
        if (Library.isResumable(c) && player != null) {
            pendingSeekMs = Math.max(0,
                    player.getCurrentPosition());
        }
        String url = currentPlayUrl == null
                || currentPlayUrl.isEmpty()
                ? FluidityPolicy.preferredUrl(c) : currentPlayUrl;
        loadingText.setText("Chargement de " + c.name + "…");
        loadingLayout.setVisibility(View.VISIBLE);
        errorLayout.setVisibility(View.GONE);
        // playUrl ferme l'ancien flux avant le nouveau.
        playUrl(url);
    }

    // ---- Menu principal en surimpression (1.6.45) ----

    private void buildMainMenuOverlay(FrameLayout root) {
        mainMenuScrim = new View(this);
        mainMenuScrim.setBackgroundColor(0x99000000);
        mainMenuScrim.setVisibility(View.GONE);
        mainMenuScrim.setClickable(true);
        mainMenuScrim.setFocusable(false);
        mainMenuScrim.setOnClickListener(
                v -> closeMainMenuOverlay());
        root.addView(mainMenuScrim,
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        mainMenuLayout = new LinearLayout(this);
        mainMenuLayout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF52E2114, 0xF50B0805});
        float r = dp(20);
        bg.setCornerRadii(new float[]{
                0, 0, r, r, r, r, 0, 0});
        bg.setStroke(dp(1), 0xFF4A3A26);
        mainMenuLayout.setBackground(bg);
        mainMenuLayout.setElevation(dp(16));
        mainMenuLayout.setPadding(dp(18), dp(20), dp(18),
                dp(18));
        mainMenuLayout.setVisibility(View.GONE);
        mainMenuLayout.setClickable(true);
        // Contenu défilant borné (1.6.48) : en paysage
        // smartphone (~360 dp de haut) les derniers items
        // étaient coupés ; D-pad/tactile défilent.
        ScrollView menuScroll = new ScrollView(this);
        menuScroll.setFillViewport(true);
        menuScroll.setFocusable(false);
        LinearLayout menuContent = new LinearLayout(this);
        menuContent.setOrientation(LinearLayout.VERTICAL);
        menuScroll.addView(menuContent);
        mainMenuLayout.addView(menuScroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
        TextView title = new TextView(this);
        title.setText("DONBONBON TV");
        title.setTextColor(0xFFFFF8EC);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(6), dp(4), dp(6), dp(12));
        menuContent.addView(title);
        for (int i = 0; i < PlayerMainMenu.KEYS.length; i++) {
            final String key = PlayerMainMenu.KEYS[i];
            Button b = overlayButton(PlayerMainMenu.LABELS[i]);
            b.setId(View.generateViewId());
            b.setTag(key);
            b.setGravity(Gravity.START
                    | Gravity.CENTER_VERTICAL);
            android.content.res.Configuration itemCfg =
                    getResources().getConfiguration();
            boolean itemCompact = MobileLayoutPolicy
                    .playerCompact(itemCfg.screenWidthDp,
                            itemCfg.screenHeightDp);
            b.setTextSize(itemCompact ? 15 : 17);
            b.setMinHeight(dp(MobileLayoutPolicy
                    .playerMenuButtonHeightDp(itemCompact)));
            // overlayButton réaffiche la barre au focus :
            // ici le menu seul doit rester au premier plan.
            b.setOnFocusChangeListener(null);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(3), 0, dp(3));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> chooseMainMenu(key));
            mainMenuButtons.add(b);
            menuContent.addView(b);
        }
        TextView hint = new TextView(this);
        hint.setText("Retour : fermer et reprendre la lecture");
        hint.setTextColor(0xFFCBBFA8);
        hint.setTextSize(13);
        hint.setPadding(dp(6), dp(12), dp(6), dp(4));
        menuContent.addView(hint);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(dp(MobileLayoutPolicy
                        .playerMenuWidthDp(getResources()
                                .getConfiguration()
                                .screenWidthDp)),
                        ViewGroup.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.START;
        mainMenuLayout.setLayoutParams(lp);
        root.addView(mainMenuLayout);
    }

    private boolean mainMenuOpen() {
        return mainMenuLayout != null
                && mainMenuLayout.getVisibility()
                        == View.VISIBLE;
    }

    private void showMainMenuOverlay() {
        if (mainMenuLayout == null || dialogOpen) return;
        // Lecture inchangée derrière : aucune pause, aucune
        // reconnexion pour ouvrir/fermer le menu.
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        if (mainMenuScrim != null) {
            mainMenuScrim.setVisibility(View.VISIBLE);
            mainMenuScrim.bringToFront();
        }
        mainMenuLayout.setVisibility(View.VISIBLE);
        mainMenuLayout.bringToFront();
        if (ramOverlay != null
                && ramOverlay.getVisibility() == View.VISIBLE) {
            ramOverlay.bringToFront();
        }
        // Focus initial : section du contenu en lecture.
        String currentKey = "direct";
        if (channels != null && index >= 0
                && index < channels.size()) {
            Channel c = channels.get(index);
            if (c.vod) currentKey = "films";
            else if (c.series) currentKey = "series";
        }
        Button target = mainMenuButtons.isEmpty()
                ? null : mainMenuButtons.get(0);
        for (Button b : mainMenuButtons) {
            if (currentKey.equals(b.getTag())) target = b;
        }
        if (target != null) {
            final Button initial = target;
            initial.requestFocus();
            mainMenuLayout.post(() -> {
                if (mainMenuOpen()) initial.requestFocus();
            });
        }
    }

    private void closeMainMenuOverlay() {
        if (mainMenuLayout != null) {
            mainMenuLayout.setVisibility(View.GONE);
        }
        if (mainMenuScrim != null) {
            mainMenuScrim.setVisibility(View.GONE);
        }
        // Reprise immédiate : la lecture n'a jamais été
        // pausée ; barre réaffichée brièvement.
        showTopBar(false);
        if (rootLayout != null) rootLayout.requestFocus();
    }

    private boolean handleMainMenuKey(int code) {
        int current = -1;
        View focused = getCurrentFocus();
        for (int i = 0; i < mainMenuButtons.size(); i++) {
            if (mainMenuButtons.get(i) == focused) current = i;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_UP: {
                int delta = code == KeyEvent.KEYCODE_DPAD_DOWN
                        ? 1 : -1;
                int target = current < 0
                        ? (delta > 0 ? 0
                                : mainMenuButtons.size() - 1)
                        : Math.max(0, Math.min(
                                mainMenuButtons.size() - 1,
                                current + delta));
                Button b = mainMenuButtons.get(target);
                b.requestFocus();
                b.post(b::requestFocus);
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (current >= 0) {
                    mainMenuButtons.get(current).performClick();
                } else if (!mainMenuButtons.isEmpty()) {
                    mainMenuButtons.get(0).requestFocus();
                }
                return true;
            default:
                return false;
        }
    }

    private void chooseMainMenu(String key) {
        if (PlayerMainMenu.isPlayerMenu(key)) {
            closeMainMenuOverlay();
            showPlayerMenuDialog();
            return;
        }
        String pending = PlayerMainMenu.pendingFor(key);
        if (pending.isEmpty()) {
            closeMainMenuOverlay();
            return;
        }
        // Section demandée : quitter le lecteur proprement
        // (flux fermé avant le retour liste, 1 connexion),
        // l'écran principal ouvre l'onglet/Paramètres.
        PlaylistHolder.pendingMainTab = pending;
        saveCurrentProgress();
        stopCurrentStream();
        finish();
    }

    // ---- Pastille RAM lecteur (1.6.45) ----

    private boolean ramOverlayEnabled() {
        return store != null
                && store.intPref("ram_overlay", 0) != 0;
    }

    private void buildRamOverlay(FrameLayout root) {
        ramOverlay = new TextView(this);
        ramOverlay.setTextColor(0xFFFFF8EC);
        ramOverlay.setTextSize(13);
        ramOverlay.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE62A2015, 0xE6171310});
        bg.setCornerRadius(dp(999));
        bg.setStroke(dp(1), 0xFF4A3A26);
        ramOverlay.setBackground(bg);
        ramOverlay.setPadding(dp(14), dp(6), dp(14), dp(6));
        ramOverlay.setFocusable(false);
        ramOverlay.setClickable(false);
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
        if (ramOverlayEnabled()) {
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
            android.app.ActivityManager am =
                    getSystemService(
                            android.app.ActivityManager.class);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo info =
                        new android.app.ActivityManager
                                .MemoryInfo();
                am.getMemoryInfo(info);
                total = info.totalMem;
                avail = info.availMem;
                android.os.Debug.MemoryInfo[] mine =
                        am.getProcessMemoryInfo(new int[]{
                                android.os.Process.myPid()});
                if (mine != null && mine.length > 0
                        && mine[0] != null) {
                    appPss = mine[0].getTotalPss() * 1024L;
                }
            }
        } catch (Throwable ignored) {}
        ramOverlay.setText(RamInfo.label(total, avail, appPss));
        ramOverlay.setVisibility(View.VISIBLE);
    }

    /** Menu lecteur : liste/favori/arrêt/redémarrage app. */
    private void showPlayerMenuDialog() {
        if (channels == null || channels.isEmpty()) return;
        Channel c = channels.get(index);
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add("‹ Retour à la liste des chaînes");
        actions.add(this::finish);
        if (c.isFavoriteable()) {
            labels.add(store != null && store.isFavorite(c)
                    ? "★ Retirer des favoris : " + c.name
                    : "☆ Ajouter aux favoris : " + c.name);
            actions.add(this::toggleFavorite);
        }
        if (!isSeekableContent()) {
            labels.add("⏮ Chaîne précédente (zap menu)");
            actions.add(() -> zap(-1));
            labels.add("⏭ Chaîne suivante (zap menu)");
            actions.add(() -> zap(1));
            labels.add("↺ Chaîne précédente regardée");
            actions.add(this::zapPrevious);
        }
        labels.add("⏹ Arrêter la lecture");
        actions.add(() -> {
            saveCurrentProgress();
            stopCurrentStream();
            watchdog.reset();
            loadingLayout.setVisibility(View.GONE);
            showTopBar(true);
            Toast.makeText(this, "Lecture arrêtée — Retour"
                    + " pour la liste, Chaîne +/- pour"
                    + " relancer un flux.", Toast.LENGTH_LONG)
                    .show();
        });
        labels.add("↻ Redémarrer l'application proprement");
        actions.add(this::restartApp1642);
        labels.add("⏻ Arrêter l'app (forcer l'arrêt)");
        actions.add(this::confirmForceStopApp1642);
        labels.add(RemoteKeys.POWER_BOX_LIMIT_LABEL);
        actions.add(() -> Toast.makeText(this,
                RemoteKeys.POWER_BOX_LIMIT_TEXT,
                Toast.LENGTH_LONG).show());
        dialogOpen = true;
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Menu — " + c.name)
                .setItems(labels.toArray(new String[0]),
                        (d, which) -> actions.get(which).run())
                .setNegativeButton("Fermer", null)
                .create();
        dialog.setOnDismissListener(d -> {
            dialogOpen = false;
            showTopBar(false);
        });
        dialog.show();
        preparePlayerDialog(dialog);
    }

    /** Menu appui long alimentation : D-pad, libellés
     *  partagés, limite boîtier écrite dans le menu. */
    private void showPowerMenuDialog() {
        if (dialogOpen) return;
        String[] core = RemoteKeys.powerMenuLabels();
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> actions = new ArrayList<>();
        labels.add(core[0]);
        actions.add(this::restartApp1642);
        labels.add(core[1]);
        actions.add(this::confirmForceStopApp1642);
        labels.add("⏹ Arrêter la lecture et revenir à la liste");
        actions.add(this::finish);
        labels.add(core[2]);
        actions.add(() -> Toast.makeText(this,
                RemoteKeys.POWER_BOX_LIMIT_TEXT,
                Toast.LENGTH_LONG).show());
        dialogOpen = true;
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Alimentation — Donbonbon TV")
                .setItems(labels.toArray(new String[0]),
                        (d, which) -> actions.get(which).run())
                .setNegativeButton("Fermer", null)
                .create();
        dialog.setOnDismissListener(d -> {
            dialogOpen = false;
            showTopBar(false);
        });
        dialog.show();
        preparePlayerDialog(dialog);
    }

    private void restartApp1642() {
        try {
            saveCurrentProgress();
            stopCurrentStream();
            android.content.Intent intent =
                    new android.content.Intent(this,
                            MainActivity.class);
            intent.addFlags(android.content.Intent
                    .FLAG_ACTIVITY_NEW_TASK
                    | android.content.Intent
                            .FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finishAffinity();
        } catch (Throwable e) {
            showError("Redémarrage de l'application"
                    + " impossible. Retourne à la liste, ou"
                    + " ferme et rouvre Donbonbon TV.");
        }
    }

    private void confirmForceStopApp1642() {
        dialogOpen = true;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Forcer l'arrêt ?")
                .setMessage("Donbonbon TV va se fermer"
                        + " complètement (le boîtier reste"
                        + " allumé). Sources, favoris et"
                        + " réglages sont conservés.")
                .setPositiveButton("Forcer l'arrêt", (d, w) -> {
                    try {
                        saveCurrentProgress();
                        stopCurrentStream();
                        finishAffinity();
                    } catch (Throwable ignored) {
                    }
                    new Handler(Looper.getMainLooper())
                            .postDelayed(() -> {
                                android.os.Process.killProcess(
                                        android.os.Process.myPid());
                            }, 300L);
                })
                .setNegativeButton("Annuler", null)
                .create();
        dialog.setOnDismissListener(d -> dialogOpen = false);
        dialog.show();
        preparePlayerDialog(dialog);
        Button cancel = dialog.getButton(
                AlertDialog.BUTTON_NEGATIVE);
        if (cancel != null) {
            cancel.requestFocus();
            cancel.post(cancel::requestFocus);
        }
    }

    @Override
    protected void onPause() {
        ramHandler.removeCallbacks(ramTicker);
        powerHandler.removeCallbacks(powerTimer);
        powerLongPress.cancel();
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        super.onPause();
        saveCurrentProgress();
        try {
            if (player != null) player.pause();
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        powerHandler.removeCallbacks(powerTimer);
        powerLongPress.cancel();
        uiWatchdogStopped = true;
        zapGeneration++;
        if (pendingZap != null) {
            zapHandler.removeCallbacks(pendingZap);
            pendingZap = null;
        }
        if (deferredStoreWrite != null) {
            // Récent de la chaîne finale : écrit avant sortie.
            zapHandler.removeCallbacks(deferredStoreWrite);
            deferredStoreWrite.run();
            deferredStoreWrite = null;
        }
        saveCurrentProgress();
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        progressHandler.removeCallbacks(progressSaver);
        watchdogHandler.removeCallbacks(watchdogTick);
        seekHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
        try {
            if (player != null) {
                player.release();
                player = null;
            }
        } catch (Throwable ignored) {
        }
    }
}
