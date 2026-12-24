package be.donbonbon.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.SubtitleView;

import java.util.ArrayList;
import java.util.List;

/**
 * Sous-titres intégrés Films/Séries (1.6.39 / store 1.7.36) :
 * pistes texte du flux (MKV/MP4/HLS), choix manuel sans
 * redémarrer la lecture (override Media3 appliqué à chaud),
 * préférence persistée (auto = français d'abord, aucun, ou
 * langue choisie) réappliquée à chaque film/épisode.
 * Le Direct n'est pas touché : l'appelant n'applique ceci que
 * pour les films et épisodes.
 */
public final class PlayerSubtitles {

    private static final String TAG = "DonbonbonSubtitles";
    private static final String PREFS = "donbonbon_subtitles";
    private static final String KEY_PREF = "subtitle_preference";

    /** Une piste de sous-titres présentable (choix manuel). */
    public static class TrackInfo {
        public Tracks.Group group;
        public int trackInGroup;
        public String label = "";
        public String language = "";
        public String rawLabel = "";
        public boolean selected;
        public boolean supported;
    }

    private PlayerSubtitles() {}

    /** Préférence persistée : auto (défaut), off, ou langue. */
    public static String preference(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    PREFS, Context.MODE_PRIVATE);
            String raw = prefs.getString(KEY_PREF, "");
            return raw == null || raw.isEmpty()
                    ? SubtitleTrackChoice.PREF_AUTO : raw;
        } catch (Throwable e) {
            return SubtitleTrackChoice.PREF_AUTO;
        }
    }

    public static void setPreference(Context context, String pref) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_PREF,
                            pref == null || pref.isEmpty()
                                    ? SubtitleTrackChoice.PREF_AUTO
                                    : pref)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    /** Pistes texte présentables, libellés langue/libellé sanitisés. */
    public static List<TrackInfo> trackInfos(Tracks tracks) {
        List<TrackInfo> out = new ArrayList<>();
        if (tracks == null) return out;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < group.length; i++) {
                Format f = group.getTrackFormat(i);
                TrackInfo info = new TrackInfo();
                info.group = group;
                info.trackInGroup = i;
                info.language = f.language == null ? "" : f.language;
                info.rawLabel = f.label == null ? "" : f.label;
                info.selected = group.isTrackSelected(i);
                info.supported = group.isTrackSupported(i);
                info.label = SubtitleTrackChoice.displayLabel(
                        f.language, f.label, f.roleFlags,
                        f.selectionFlags, info.supported,
                        info.selected, f.sampleMimeType);
                out.add(info);
            }
        }
        return out;
    }

    /**
     * Applique la préférence (ou le choix manuel exact de la
     * session, prioritaire) au flux courant, sans redémarrer :
     * aucun = type texte désactivé, sinon override sur la piste
     * retenue. Idempotent : aucun appel si la sélection actuelle
     * est déjà la bonne (onTracksChanged se redéclenche après
     * un changement de paramètres, il ne faut pas boucler).
     */
    public static void applyPreference(ExoPlayer player, Tracks tracks,
                                       String preference,
                                       TrackSelectionOverride manual) {
        if (player == null || tracks == null) return;
        List<TrackInfo> infos = trackInfos(tracks);
        TrackInfo desired = null;
        if (manual != null) {
            for (TrackInfo info : infos) {
                if (info.group.getMediaTrackGroup()
                        == manual.mediaTrackGroup
                        && manual.trackIndices.contains(
                                info.trackInGroup)) {
                    desired = info;
                    break;
                }
            }
        }
        if (desired == null
                && !SubtitleTrackChoice.isOff(preference)
                && !infos.isEmpty()) {
            int n = infos.size();
            String[] languages = new String[n];
            String[] labels = new String[n];
            int[] roles = new int[n];
            int[] selections = new int[n];
            boolean[] supported = new boolean[n];
            for (int i = 0; i < n; i++) {
                Format f = infos.get(i).group.getTrackFormat(
                        infos.get(i).trackInGroup);
                languages[i] = f.language == null ? "" : f.language;
                labels[i] = f.label == null ? "" : f.label;
                roles[i] = f.roleFlags;
                selections[i] = f.selectionFlags;
                supported[i] = infos.get(i).supported;
            }
            int best = SubtitleTrackChoice.bestIndex(
                    languages, labels, roles, selections,
                    supported, preference);
            if (best >= 0) desired = infos.get(best);
        }
        boolean textDisabled = player.getTrackSelectionParameters()
                .disabledTrackTypes.contains(C.TRACK_TYPE_TEXT);
        if (desired == null) {
            // Aucun : seulement si une piste texte est ou peut
            // être sélectionnée (évite un appel inutile en boucle).
            boolean anySelected = false;
            for (TrackInfo info : infos) {
                if (info.selected) anySelected = true;
            }
            if (!textDisabled && (anySelected || !infos.isEmpty())) {
                player.setTrackSelectionParameters(
                        player.getTrackSelectionParameters().buildUpon()
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .setTrackTypeDisabled(
                                        C.TRACK_TYPE_TEXT, true)
                                .build());
                Log.i(TAG, "sous-titres: aucun (préférence "
                        + preference + ")");
            }
            return;
        }
        if (textDisabled || !desired.selected) {
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(
                                    C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(
                                    new TrackSelectionOverride(
                                            desired.group
                                                    .getMediaTrackGroup(),
                                            desired.trackInGroup))
                            .build());
            Log.i(TAG, "sous-titres: " + desired.label
                    + " (préférence " + preference + ")");
        }
    }

    /** Choix manuel exact, appliqué immédiatement (lecture en cours). */
    public static TrackSelectionOverride selectTrack(
            ExoPlayer player, TrackInfo info) {
        if (player == null || info == null) return null;
        TrackSelectionOverride override = new TrackSelectionOverride(
                info.group.getMediaTrackGroup(), info.trackInGroup);
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(override)
                        .build());
        Log.i(TAG, "sous-titres choisis manuellement: " + info.label);
        return override;
    }

    /** Aucun sous-titre, appliqué immédiatement. */
    public static void selectOff(ExoPlayer player) {
        if (player == null) return;
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build());
        Log.i(TAG, "sous-titres coupés manuellement");
    }

    /**
     * Style imposé (1.6.40 / store 1.7.37) : blanc, contour
     * noir, aucun rectangle de fond/fenêtre. Les styles
     * embarqués du flux (fond noir des SRT/ASS) sont ignorés
     * pour garantir ce rendu ; la taille embarquée aussi,
     * la taille par défaut Media3 reste lisible boîtier.
     * Les sous-titres image (PGS) ne sont pas concernés.
     */
    public static void applyStyle(SubtitleView view) {
        if (view == null) return;
        try {
            view.setApplyEmbeddedStyles(false);
            view.setApplyEmbeddedFontSizes(false);
            view.setStyle(new CaptionStyleCompat(
                    PlayerSubtitleStyle.FOREGROUND_ARGB,
                    PlayerSubtitleStyle.BACKGROUND_ARGB,
                    PlayerSubtitleStyle.WINDOW_ARGB,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    PlayerSubtitleStyle.EDGE_ARGB,
                    android.graphics.Typeface.DEFAULT_BOLD));
        } catch (Throwable ignored) {
            // Style par défaut plutôt qu'un plantage lecture.
        }
    }

    /** Rend la main à la sélection par défaut (sortie Films/Séries). */
    public static void clearForLive(ExoPlayer player) {
        if (player == null) return;
        boolean hasTextOverride = false;
        for (TrackSelectionOverride override : player
                .getTrackSelectionParameters().overrides.values()) {
            if (override.getType() == C.TRACK_TYPE_TEXT) {
                hasTextOverride = true;
            }
        }
        if (!player.getTrackSelectionParameters().disabledTrackTypes
                .contains(C.TRACK_TYPE_TEXT) && !hasTextOverride) {
            return;
        }
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .build());
    }
}
