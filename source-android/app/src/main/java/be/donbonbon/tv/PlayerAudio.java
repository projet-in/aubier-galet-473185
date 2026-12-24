package be.donbonbon.tv;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.decoder.ffmpeg.FfmpegLibrary;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Réglages audio communs aperçu Direct + lecteur plein écran
 * (bug David 2026-12-21 : séries sans son sur boîtier Android,
 * direct OK — pistes AC3/EAC3/DTS non décodées ou passthrough
 * HDMI silencieux).
 *
 * <ul>
 *   <li>Sortie audio réglable, persistée : <b>décodage/stéréo</b>
 *       (défaut boîtier : capacités PCM stéréo, aucun passthrough,
 *       piste AAC/MP3 préférée si présente, sinon FR puis défaut)
 *       ou <b>passthrough HDMI</b> (capacités réelles de l'appareil,
 *       FR/défaut et multicanal prioritaires).</li>
 *   <li>Jamais commentaire/audiodescription si une autre piste
 *       supportée existe ; repli forcé sur la meilleure piste
 *       supportée (voir {@link AudioTrackChoice}).</li>
 *   <li>Volume du lecteur forcé à 1 (jamais muet après l'aperçu) ;
 *       le volume système reste celui de l'utilisateur.</li>
 *   <li>Journal sanitisé (tag DonbonbonAudio) : mode, pistes, codec,
 *       support, sélection, volume — jamais d'URL ni d'identifiant.</li>
 * </ul>
 *
 * <p>Décodage logiciel FFmpeg intégré en repli
 * (EXTENSION_RENDERER_MODE_ON, artefact Jellyfin
 * media3-ffmpeg-decoder, GPL-3.0 — voir LICENCES.md) pour
 * AC3/EAC3/DTS sur boîtier sans décodeur matériel.
 */
public final class PlayerAudio {

    private static final String TAG = "DonbonbonAudio";
    private static final String PREFS = "donbonbon_audio";
    private static final String KEY_MODE = "audio_output_mode";

    /** Sortie effective du lecteur. */
    public enum Mode {
        /** Décodage sur l'appareil, sortie stéréo PCM. */
        DECODE_STEREO,
        /** Flux surround brut vers HDMI/TV/ampli si accepté,
         *  ou capacités natives (smartphone, son déjà OK). */
        PASSTHROUGH
    }

    /** Réglage choisi par l'utilisateur (persisté). */
    public enum Selection {
        /** Défaut : décodage/stéréo sur boîtier Android TV,
         *  comportement natif inchangé sur smartphone/tablette. */
        AUTO,
        DECODE_STEREO,
        PASSTHROUGH
    }

    /** État audio constaté à la réception des pistes. */
    public enum Status {
        OK,
        NO_AUDIO_TRACK,
        NO_SUPPORTED_TRACK
    }

    /** Une piste audio présentable à l'utilisateur (choix manuel). */
    public static class TrackInfo {
        public Tracks.Group group;
        public int trackInGroup;
        public String label = "";
        public boolean selected;
        public boolean supported;
    }

    private static final WeakHashMap<ExoPlayer, Mode> PLAYER_MODES =
            new WeakHashMap<>();

    private PlayerAudio() {}

    public static Selection selection(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);
        String raw;
        try {
            raw = prefs.getString(KEY_MODE, "");
        } catch (Throwable e) {
            raw = "";
        }
        if (Selection.DECODE_STEREO.name().equals(raw)) {
            return Selection.DECODE_STEREO;
        }
        if (Selection.PASSTHROUGH.name().equals(raw)) {
            return Selection.PASSTHROUGH;
        }
        return Selection.AUTO;
    }

    public static void setSelection(Context context, Selection selection) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_MODE, selection.name()).apply();
        Log.i(TAG, "réglage sortie audio=" + selection
                + " effectif=" + mode(context)
                + " boitier=" + isTvBox(context));
    }

    /** Boîtier Android / Android TV ? (smartphone jamais dégradé) */
    public static boolean isTvBox(Context context) {
      try {
        Object svc = context.getSystemService(
                Context.UI_MODE_SERVICE);
        UiModeManager uiMode = svc instanceof UiModeManager
                ? (UiModeManager) svc : null;
        boolean tv = uiMode != null && uiMode.getCurrentModeType()
                == Configuration.UI_MODE_TYPE_TELEVISION;
        PackageManager pm = context.getPackageManager();
        boolean leanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature("android.hardware.type.television");
        boolean touchscreen = pm.hasSystemFeature(
                PackageManager.FEATURE_TOUCHSCREEN);
        boolean telephony = pm.hasSystemFeature(
                PackageManager.FEATURE_TELEPHONY);
        return AudioTrackChoice.isTvBox(tv, leanback, touchscreen, telephony);
      } catch (Throwable e) {
        // Doute : boîtier (décodage/stéréo, le plus sûr).
        return true;
      }
    }

    /** Mode effectif : AUTO = décodage/stéréo sur boîtier,
     *  natif/passthrough sur smartphone (son séries déjà OK). */
    public static Mode mode(Context context) {
        switch (selection(context)) {
            case DECODE_STEREO:
                return Mode.DECODE_STEREO;
            case PASSTHROUGH:
                return Mode.PASSTHROUGH;
            default:
                return isTvBox(context)
                        ? Mode.DECODE_STEREO : Mode.PASSTHROUGH;
        }
    }

    public static String modeLabel(Mode mode) {
        return mode == Mode.PASSTHROUGH
                ? "Passthrough HDMI (surround brut)"
                : "Décodage / stéréo (recommandé boîtier)";
    }

    public static String selectionLabel(Context context, Selection s) {
        switch (s) {
            case DECODE_STEREO:
                return modeLabel(Mode.DECODE_STEREO);
            case PASSTHROUGH:
                return modeLabel(Mode.PASSTHROUGH);
            default:
                return "Automatique (" + (isTvBox(context)
                        ? "boîtier détecté : décodage/stéréo"
                        : "smartphone/tablette : natif") + ")";
        }
    }

    /** Mode avec lequel ce lecteur a été construit, ou null. */
    public static Mode modeOf(ExoPlayer player) {
        return player == null ? null : PLAYER_MODES.get(player);
    }

    /**
     * Crée un lecteur avec la sortie audio du mode courant :
     * décodage/stéréo = capacités par défaut (PCM, pas de
     * passthrough) ; passthrough = capacités réelles HDMI.
     * Le mode est figé à la création (AudioSink) : changer de mode
     * impose de recréer le lecteur.
     */
    /**
     * Crée un lecteur de LECTURE uniquement : jamais appelé au
     * démarrage, à la connexion ni pendant le catalogue
     * (aperçu bloqué par CatalogLoadGate, plein écran sur
     * action de l'utilisateur après chargement). La
     * bibliothèque native FFmpeg n'est donc chargée qu'ici,
     * à la première lecture. Filet Throwable : si la sonde
     * FFmpeg ou la création avec extension échoue (liaison
     * native, mémoire boîtier faible), repli sur un lecteur
     * sans extension FFmpeg au lieu de fermer l'app ; seul
     * un crash natif (signal) resterait non rattrapable, et
     * il ne peut plus survenir à la connexion.
     */
    public static ExoPlayer newPlayer(Context context) {
        try {
            return newPlayerInternal(context, true);
        } catch (Throwable e) {
            Log.w(TAG, "lecteur avec FFmpeg impossible ("
                    + e.getClass().getSimpleName()
                    + "), repli sans extension");
            return newPlayerInternal(context, false);
        }
    }

    /** Sonde FFmpeg sanitisée, lecture uniquement. */
    private static boolean ffmpegAvailable() {
        try {
            boolean available = FfmpegLibrary.isAvailable();
            Log.i(TAG, "ffmpeg disponible=" + available
                    + " version=" + FfmpegLibrary.getVersion()
                    + " ac3=" + FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_AC3)
                    + " eac3=" + FfmpegLibrary.supportsFormat(
                            MimeTypes.AUDIO_E_AC3)
                    + " dts=" + FfmpegLibrary.supportsFormat(
                            MimeTypes.AUDIO_DTS));
            return available;
        } catch (Throwable e) {
            Log.w(TAG, "sonde ffmpeg impossible ("
                    + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private static ExoPlayer newPlayerInternal(Context context,
                                               boolean allowFfmpeg) {
        final Mode mode = mode(context);
        DefaultRenderersFactory factory = new DefaultRenderersFactory(context) {
            @Override
            protected AudioSink buildAudioSink(Context ctx,
                                               boolean enableFloatOutput,
                                               boolean enableAudioTrackPlaybackParams) {
                DefaultAudioSink.Builder builder =
                        new DefaultAudioSink.Builder(ctx)
                                .setEnableFloatOutput(enableFloatOutput)
                                .setEnableAudioTrackPlaybackParams(
                                        enableAudioTrackPlaybackParams);
                if (mode == Mode.DECODE_STEREO) {
                    // PCM stéréo uniquement : force le décodage sur
                    // l'appareil, interdit le passthrough silencieux.
                    builder.setAudioCapabilities(
                            AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES);
                }
                return builder.build();
            }
        };
        factory.setEnableDecoderFallback(true);
        // Décodage logiciel FFmpeg (AC3/EAC3/DTS/MP2 sur boîtier
        // sans décodeur matériel fiable, ex. Formuler Z10 SE).
        // Mode décodage/stéréo : FFmpeg PRÉFÉRÉ au décodeur
        // matériel — certains boîtiers déclarent un décodeur
        // AC3/MP2 qui ne produit aucun son, et le repli matériel
        // ne se déclenche pas s'il s'initialise sans erreur.
        // Si la bibliothèque FFmpeg est absente, son renderer se
        // déclare non supporté et le matériel reprend la main.
        // Mode passthrough (défaut smartphone, son déjà OK) :
        // matériel/passthrough d'abord, FFmpeg en repli.
        factory.setExtensionRendererMode(!allowFfmpeg
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                : mode == Mode.DECODE_STEREO
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        // 1.6.36 fluidité zapping : buffers de démarrage
        // courts (défauts 2 500/5 000 ms avant image),
        // plafond borné boîtier 2 Go, délais HTTP courts
        // (connexion morte = repli/erreur vite, pas 8 s de
        // noir), redirections inter-protocoles acceptées
        // (panneaux qui redirigent http -> https vers leur
        // CDN). Un seul flux à la fois inchangé.
        DefaultLoadControl loadControl =
                new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(
                                FluidityPolicy.BUFFER_MIN_MS,
                                FluidityPolicy.BUFFER_MAX_MS,
                                FluidityPolicy
                                        .BUFFER_FOR_PLAYBACK_MS,
                                FluidityPolicy
                                        .BUFFER_AFTER_REBUFFER_MS)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build();
        DefaultHttpDataSource.Factory httpFactory =
                new DefaultHttpDataSource.Factory()
                        .setConnectTimeoutMs(FluidityPolicy
                                .PLAYER_CONNECT_TIMEOUT_MS)
                        .setReadTimeoutMs(FluidityPolicy
                                .PLAYER_READ_TIMEOUT_MS)
                        .setAllowCrossProtocolRedirects(true)
                        .setUserAgent("DonbonbonTV");
        ExoPlayer player = new ExoPlayer.Builder(context)
                // Avance/recul 10 s (1.6.40) : boutons du
                // contrôleur Media3 alignés sur les flèches.
                .setSeekBackIncrementMs(
                        PlayerSeekPolicy.SEEK_STEP_MS)
                .setSeekForwardIncrementMs(
                        PlayerSeekPolicy.SEEK_STEP_MS)
                .setRenderersFactory(factory)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(
                        new DefaultMediaSourceFactory(context)
                                .setDataSourceFactory(httpFactory))
                .build();
        PLAYER_MODES.put(player, mode);
        configure(context, player);
        boolean ffmpeg = allowFfmpeg && ffmpegAvailable();
        if (mode == Mode.DECODE_STEREO && !ffmpeg) {
            Log.w(TAG, "FFmpeg indisponible en mode décodage : "
                    + "bibliothèque native absente de l'APK ?");
        }
        Log.i(TAG, "lecteur créé mode=" + mode
                + " boitier=" + isTvBox(context));
        return player;
    }

    /** À appeler à chaque nouveau flux (efface un forçage de piste
     *  du flux précédent, réaffirme volume et préférences). */
    public static void configure(Context context, ExoPlayer player) {
        if (player == null) return;
        Mode mode = modeOf(player);
        if (mode == null) mode = mode(context);
        boolean decode = mode == Mode.DECODE_STEREO;
        player.setVolume(1f);
        player.setAudioAttributes(
                new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                true);
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setPreferredAudioLanguages("fr", "fra", "fre")
                        .setPreferredAudioRoleFlags(
                                C.ROLE_FLAG_MAIN | C.ROLE_FLAG_DUB)
                        // Pas de plafond de canaux : une piste 5.1
                        // unique ne doit jamais être écartée par la
                        // sélection (silence total). Le downmix
                        // stéréo est fait par l'AudioSink en mode
                        // décodage (capacités PCM 2 canaux).
                        .setMaxAudioChannelCount(Integer.MAX_VALUE)
                        .setPreferredAudioMimeTypes(decode
                                ? new String[]{MimeTypes.AUDIO_AAC,
                                        MimeTypes.AUDIO_MPEG,
                                        MimeTypes.AUDIO_MPEG_L2,
                                        MimeTypes.AUDIO_OPUS}
                                : new String[]{MimeTypes.AUDIO_E_AC3,
                                        MimeTypes.AUDIO_AC3,
                                        MimeTypes.AUDIO_DTS,
                                        MimeTypes.AUDIO_AAC,
                                        MimeTypes.AUDIO_MPEG})
                        .build());
    }

    /** Garantie non-muet, notamment à la passation aperçu → plein écran. */
    public static void ensureAudible(ExoPlayer player) {
        if (player != null && player.getVolume() < 1f) {
            player.setVolume(1f);
        }
    }

    /** Pistes audio présentables (choix manuel), libellés sanitisés. */
    public static List<TrackInfo> trackInfos(Tracks tracks) {
        List<TrackInfo> out = new ArrayList<>();
        if (tracks == null) return out;
        int n = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                Format f = group.getTrackFormat(i);
                TrackInfo info = new TrackInfo();
                info.group = group;
                info.trackInGroup = i;
                info.selected = group.isTrackSelected(i);
                info.supported = group.isTrackSupported(i);
                n++;
                StringBuilder sb = new StringBuilder();
                sb.append("Piste ").append(n).append(" — ");
                sb.append(f.language == null || f.language.isEmpty()
                        ? "langue ?" : f.language.toUpperCase(
                                java.util.Locale.ROOT));
                sb.append(", ").append(codecLabel(f));
                if (f.channelCount > 0) {
                    sb.append(", ").append(f.channelCount).append(" canaux");
                }
                if (AudioTrackChoice.isCommentary(f.label, f.roleFlags)) {
                    sb.append(", commentaire");
                } else if (AudioTrackChoice.isDescriptive(
                        f.label, f.roleFlags)) {
                    sb.append(", audiodescription");
                } else if ((f.selectionFlags
                        & AudioTrackChoice.SELECTION_DEFAULT) != 0) {
                    sb.append(", par défaut");
                }
                if (!info.supported) sb.append(" — NON SUPPORTÉE ici");
                if (info.selected) sb.append(" ●");
                info.label = sb.toString();
                out.add(info);
            }
        }
        return out;
    }

    private static String codecLabel(Format f) {
        String mime = f.sampleMimeType == null ? ""
                : f.sampleMimeType.toLowerCase(java.util.Locale.ROOT);
        if (mime.contains("mp4a") || mime.contains("aac")) return "AAC";
        if (mime.contains("mpeg") || mime.contains("mp3")) return "MP3";
        if (mime.contains("eac3") || mime.contains("ec-3")) return "EAC3";
        if (mime.contains("ac3")) return "AC3";
        if (mime.contains("dts")) return "DTS";
        if (mime.contains("opus")) return "Opus";
        if (mime.contains("vorbis")) return "Vorbis";
        if (mime.contains("flac")) return "FLAC";
        String raw = mime.isEmpty() && f.codecs != null ? f.codecs : mime;
        raw = raw.replaceAll("[^a-zA-Z0-9._/+\\-]", "");
        return raw.isEmpty() ? "codec ?" : raw;
    }

    /** Codecs des pistes non supportées, pour message clair. */
    public static String unsupportedCodecs(Tracks tracks) {
        List<String> codecs = new ArrayList<>();
        for (TrackInfo info : trackInfos(tracks)) {
            if (!info.supported) {
                String label = codecLabel(
                        info.group.getTrackFormat(info.trackInGroup));
                if (!codecs.contains(label)) codecs.add(label);
            }
        }
        return String.join("/", codecs);
    }

    /** Choix manuel d'une piste (bouton Audio du lecteur). */
    public static void selectTrack(ExoPlayer player, TrackInfo info) {
        if (player == null || info == null) return;
        ensureAudible(player);
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon()
                        .setOverrideForType(new TrackSelectionOverride(
                                info.group.getMediaTrackGroup(),
                                info.trackInGroup))
                        .build());
        Log.i(TAG, "piste audio choisie manuellement: " + info.label);
    }

    /**
     * À appeler sur onTracksChanged : journalise les pistes audio
     * (sanitisé), force une meilleure piste si nécessaire, et rend
     * l'état pour un message utilisateur éventuel.
     */
    public static Status onTracksChanged(Context context, ExoPlayer player,
                                         Tracks tracks, String where) {
        if (player == null || tracks == null) return Status.OK;
        ensureAudible(player);
        Mode mode = modeOf(player);
        if (mode == null) mode = mode(context);
        boolean decode = mode == Mode.DECODE_STEREO;

        List<Tracks.Group> groups = new ArrayList<>();
        List<Integer> trackInGroup = new ArrayList<>();
        List<String> languages = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Integer> roles = new ArrayList<>();
        List<Integer> selections = new ArrayList<>();
        List<Boolean> supported = new ArrayList<>();
        List<Integer> channels = new ArrayList<>();
        List<String> mimes = new ArrayList<>();
        List<String> codecs = new ArrayList<>();
        int selectedIndex = -1;

        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                Format f = group.getTrackFormat(i);
                int index = languages.size();
                groups.add(group);
                trackInGroup.add(i);
                languages.add(f.language == null ? "" : f.language);
                labels.add(f.label == null ? "" : f.label);
                roles.add(f.roleFlags);
                selections.add(f.selectionFlags);
                supported.add(group.isTrackSupported(i));
                channels.add(f.channelCount);
                mimes.add(f.sampleMimeType == null ? "" : f.sampleMimeType);
                codecs.add(f.codecs == null ? "" : f.codecs);
                if (group.isTrackSelected(i)) selectedIndex = index;
            }
        }

        int n = languages.size();
        StringBuilder log = new StringBuilder();
        log.append(where).append(" mode=").append(mode)
                .append(" volume=").append(player.getVolume())
                .append(" pistesAudio=").append(n);
        for (int i = 0; i < n; i++) {
            log.append(" [").append(AudioTrackChoice.describe(
                    i, languages.get(i), labels.get(i), roles.get(i),
                    selections.get(i), supported.get(i),
                    i == selectedIndex, channels.get(i), mimes.get(i),
                    codecs.get(i))).append(']');
        }
        Log.i(TAG, log.toString());

        if (n == 0) return Status.NO_AUDIO_TRACK;

        int best = AudioTrackChoice.bestIndex(
                languages.toArray(new String[0]),
                labels.toArray(new String[0]),
                toIntArray(roles), toIntArray(selections),
                toBoolArray(supported), toIntArray(channels),
                mimes.toArray(new String[0]), decode);
        if (best < 0) return Status.NO_SUPPORTED_TRACK;

        if (AudioTrackChoice.shouldOverride(selectedIndex, best,
                languages.toArray(new String[0]),
                labels.toArray(new String[0]), toIntArray(roles),
                mimes.toArray(new String[0]), decode)) {
            Log.i(TAG, where + " forçage piste audio #" + best
                    + " (sélection par défaut #" + selectedIndex + ")");
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .setOverrideForType(new TrackSelectionOverride(
                                    groups.get(best).getMediaTrackGroup(),
                                    trackInGroup.get(best)))
                            .build());
        }
        return Status.OK;
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }

    private static boolean[] toBoolArray(List<Boolean> list) {
        boolean[] out = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }
}
