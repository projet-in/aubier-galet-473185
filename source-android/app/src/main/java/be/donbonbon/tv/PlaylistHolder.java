package be.donbonbon.tv;

import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;

/** Passage en mémoire de la liste à lire vers le lecteur (zapping),
 *  sans mettre d'URL (parfois avec identifiants) dans un Intent.
 *  handoffPlayer : lecteur d'aperçu Direct transmis tel quel au
 *  plein écran (même flux, pas de reconnexion), consommé une fois
 *  par PlayerActivity qui en devient propriétaire. */
public final class PlaylistHolder {
    public static List<Channel> channels = new ArrayList<>();
    public static int index = 0;
    public static ExoPlayer handoffPlayer;
    public static String handoffKey = "";
    /** Série parente des épisodes en lecture (récents/reprise
     *  rattachés à la série), null hors épisodes. */
    public static Channel parentChannel;
    /** Source de la liste en lecture (mémoire seulement,
     *  jamais Intent/journal) : résolution create_link
     *  Stalker au zapping dans le lecteur (1.6.36). */
    public static Source source;

    private PlaylistHolder() {}
}
