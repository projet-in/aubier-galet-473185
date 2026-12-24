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
    /** Ouverture Direct après longue inactivité (1.6.42) :
     *  session périmée fermée côté liste, lecteur = 1 seul
     *  essai borné (12 s), aucun relance/repli automatique,
     *  erreur claire + retour liste. Consommé par le lecteur. */
    public static boolean freshSingleAttempt;
    /** Menu principal du lecteur (1.6.45) : onglet à ouvrir
     *  au retour dans l'écran principal (direct/films/
     *  series/favoris) ou "settings" ; consommé une fois
     *  par MainActivity.onResume. Mémoire seulement. */
    public static String pendingMainTab = "";

    private PlaylistHolder() {}
}
