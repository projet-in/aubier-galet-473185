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
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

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
    private boolean audioWarned;
    private Tracks lastTracks;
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
        if (channels == null || channels.isEmpty()) {
            finish();
            return;
        }
        if (index < 0) index = 0;
        if (index >= channels.size()) index = channels.size() - 1;

        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(0xFF000000);
        // Cible de focus quand la barre est masquée (télécommande /
        // lecteur d'écran) : toute touche réaffiche la barre.
        root.setFocusable(true);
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
                new int[]{0xD906090E, 0x0006090E}));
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
        titleView.setTextColor(0xFFF7F9FC);
        titleView.setTextSize(18);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setShadowLayer(dp(2), 0, dp(1), 0xAA000000);
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleView.setPadding(dp(10), 0, dp(10), 0);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(titleView);

        favoriteButton = overlayButton("☆ Favori");
        favoriteButton.setOnClickListener(v -> toggleFavorite());
        top.addView(favoriteButton);

        restartButton = overlayButton("↺ Début");
        restartButton.setContentDescription(
                "Repartir du début et effacer la reprise");
        restartButton.setVisibility(View.GONE);
        restartButton.setOnClickListener(v -> restartFromBeginning());
        top.addView(restartButton);

        Button audio = overlayButton("Audio");
        audio.setContentDescription("Piste et sortie audio");
        audio.setOnClickListener(v -> showAudioDialog());
        top.addView(audio);

        Button prev = overlayButton("⏮");
        prev.setContentDescription("Chaîne précédente");
        prev.setOnClickListener(v -> zap(-1));
        top.addView(prev);
        Button next = overlayButton("⏭");
        next.setContentDescription("Chaîne suivante");
        next.setOnClickListener(v -> zap(1));
        top.addView(next);

        // Indicateur de chargement : un clic donne toujours un
        // retour visible (spinner + titre) jusqu'à lecture ou erreur.
        loadingLayout = new LinearLayout(this);
        loadingLayout.setOrientation(LinearLayout.VERTICAL);
        loadingLayout.setGravity(Gravity.CENTER);
        loadingLayout.setBackgroundColor(0x9906090E);
        ProgressBar spinner = new ProgressBar(this);
        loadingLayout.addView(spinner);
        loadingText = new TextView(this);
        loadingText.setTextColor(0xFFF7F9FC);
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
                new int[]{0xFF182233, 0xFF0B0F16, 0xFF05080D}));
        errorLayout.setVisibility(View.GONE);
        errorText = new TextView(this);
        errorText.setTextColor(0xFFF7F9FC);
        errorText.setTextSize(17);
        errorText.setLineSpacing(0, 1.3f);
        errorText.setPadding(0, 0, 0, dp(16));
        errorText.setGravity(Gravity.CENTER);
        errorLayout.addView(errorText);
        LinearLayout errorButtons = new LinearLayout(this);
        errorButtons.setOrientation(LinearLayout.HORIZONTAL);
        errorButtons.setGravity(Gravity.CENTER);
        Button retry = overlayButton("Réessayer");
        retry.setOnClickListener(v -> playCurrent(false));
        errorButtons.addView(retry);
        Button nextChannel = overlayButton("Chaîne suivante");
        nextChannel.setOnClickListener(v -> zap(1));
        errorButtons.addView(nextChannel);
        Button backToList = overlayButton("Retour à la liste");
        backToList.setOnClickListener(v -> finish());
        errorButtons.addView(backToList);
        errorLayout.addView(errorButtons);
        root.addView(errorLayout);
        // Barre au-dessus des écrans chargement/erreur : Retour
        // reste utilisable pendant un chargement ou une erreur.
        root.addView(top);

        setContentView(root);
        showTopBar(true);
        hideSystemUi();
        updateFavoriteButton();
        progressHandler.postDelayed(progressSaver, 5000);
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
        b.setTextSize(15);
        b.setMinHeight(dp(48));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setTypeface(Typeface.create(
                "sans-serif-medium", Typeface.NORMAL));
        // Focus D-pad orange + contour blanc (même langage que
        // l'écran principal), pressé ambre, repos translucide.
        StateListDrawable states = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFC46B, 0xFFFFB84D});
        pressed.setCornerRadius(dp(12));
        pressed.setStroke(dp(3), 0xFFF7F9FC);
        states.addState(new int[]{android.R.attr.state_pressed},
                pressed);
        GradientDrawable focused = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFF9A4D, 0xFFFF8A3D});
        focused.setCornerRadius(dp(12));
        focused.setStroke(dp(3), 0xFFF7F9FC);
        states.addState(new int[]{android.R.attr.state_focused},
                focused);
        GradientDrawable rest = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE6232F42, 0xE61B2432});
        rest.setCornerRadius(dp(12));
        rest.setStroke(dp(1), 0xFF2E3D52);
        states.addState(new int[]{}, rest);
        b.setBackground(states);
        int[][] textStates = {
                {android.R.attr.state_pressed},
                {android.R.attr.state_focused}, {}};
        b.setTextColor(new android.content.res.ColorStateList(
                textStates, new int[]{0xFF16100A, 0xFF16100A,
                        0xFFF7F9FC}));
        b.setFocusable(true);
        b.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showTopBar(false);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void hideSystemUi() {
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
        titleView.setText(current.name);
        noteRecent(current);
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
                    loadingLayout.setVisibility(View.VISIBLE);
                    // Chargement pertinent : barre maintenue.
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
            public void onIsPlayingChanged(boolean isPlaying) {
                // Pause : barre visible ; reprise : re-masquage ~6 s.
                showTopBar(false);
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                // Sélection piste audio FR/principale, pas commentaire ;
                // journal sanitisé codec/piste (PlayerAudio).
                lastTracks = tracks;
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
                if (!triedAlt && c.altUrl != null && !c.altUrl.isEmpty()) {
                    // Repli automatique .m3u8 -> .ts (sources Xtream),
                    // à la même position pour un film/épisode.
                    triedAlt = true;
                    if (Library.isResumable(c) && player != null) {
                        pendingSeekMs = Math.max(0,
                                player.getCurrentPosition());
                    }
                    playUrl(c.altUrl);
                    return;
                }
                // Code technique seul (jamais d'URL ni d'identifiant)
                // pour faciliter le diagnostic.
                showError(friendlyPlaybackError(error)
                        + "\n\nCode technique : " + error.errorCode
                        + " (" + error.getErrorCodeName() + ")");
            }
        });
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
        // Erreur pertinente : barre maintenue visible.
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        showTopBar(false);
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        loadingLayout.setVisibility(View.GONE);
        errorText.setText(message);
        errorLayout.setVisibility(View.VISIBLE);
    }

    private void playCurrent(boolean keepAlt) {
        showTopBar(false);
        if (!keepAlt) triedAlt = false;
        Channel c = channels.get(index);
        titleView.setText(c.name);
        noteRecent(c);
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
        errorLayout.setVisibility(View.GONE);
        loadingText.setText("Chargement de " + c.name + "…");
        loadingLayout.setVisibility(View.VISIBLE);
        playUrl(c.url);
    }

    private void playUrl(String url) {
        if (player == null) return;
        if (url == null || url.trim().isEmpty()) {
            showError("Aucun lien de lecture pour cet élément "
                    + "dans ta source.");
            return;
        }
        audioWarned = false;
        // Nouveau flux : volume plein, forçage de piste précédent effacé.
        PlayerAudio.configure(this, player);
        if (pendingSeekMs > 0) {
            player.setMediaItem(MediaItem.fromUri(url), pendingSeekMs);
            pendingSeekMs = 0;
        } else {
            player.setMediaItem(MediaItem.fromUri(url));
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
            boolean narrow = getResources().getConfiguration()
                    .screenWidthDp < 600;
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
        playUrl(triedAlt && c.altUrl != null && !c.altUrl.isEmpty()
                ? c.altUrl : c.url);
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
        if (channels.isEmpty()) return;
        saveCurrentProgress();
        index = (index + delta + channels.size()) % channels.size();
        PlaylistHolder.index = index;
        playCurrent(false);
        Toast.makeText(this, channels.get(index).name, Toast.LENGTH_SHORT).show();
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

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            showTopBar(false);
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN
                && event.getKeyCode() != KeyEvent.KEYCODE_BACK) {
            boolean wasHidden = !topBarVisible;
            showTopBar(wasHidden);
            // Barre masquée : la première touche de navigation ne
            // fait que réafficher (pas de zapping/validation
            // surprise) ; touches média/chaîne/favori agissent.
            if (wasHidden && PlayerBarPolicy.isRevealOnlyKey(
                    event.getKeyCode())) {
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Touche favori télécommande (Favoris/étoile, jaune, F).
        if (keyCode == KeyEvent.KEYCODE_BOOKMARK
                || keyCode == KeyEvent.KEYCODE_STAR
                || keyCode == KeyEvent.KEYCODE_PROG_YELLOW
                || keyCode == KeyEvent.KEYCODE_F) {
            toggleFavorite();
            return true;
        }
        // Navigation télécommande / D-pad
        switch (keyCode) {
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                zap(1);
                return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                zap(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                // Zapping gauche/droite en direct ; en film, laisser l'avance rapide.
                if (player != null && player.isPlaying() && !channels.get(index).vod) {
                    zap(1);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (player != null && player.isPlaying() && !channels.get(index).vod) {
                    zap(-1);
                    return true;
                }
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

    @Override
    protected void onPause() {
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
        saveCurrentProgress();
        topBarHandler.removeCallbacks(hideTopBarRunnable);
        progressHandler.removeCallbacks(progressSaver);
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
