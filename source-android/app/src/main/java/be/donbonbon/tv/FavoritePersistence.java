package be.donbonbon.tv;

import java.util.Collection;
import java.util.LinkedHashSet;

/**
 * Persistance favoris robuste (correctif post-1.6.43,
 * boîtiers anciens/lents type Formuler Z8 Pro / Z+ Neo /
 * Z10 SE, 2 Go) : logique pure, testable hors Android.
 *
 * Constat code : les favoris vivent en un seul gros JSON
 * chiffré réécrit en entier à chaque bascule/ajout en
 * masse (groupes HD auto 1.6.43 : jusqu'à 3 000 entrées).
 * Avant ce correctif, l'écriture était asynchrone
 * (apply), ses échecs avalés en silence, la relecture
 * confondait « absent » et « illisible » (repli vide) et
 * chaque instance de Store réécrivait son cache mémoire
 * tel quel : un échec d'écriture/lecture ou un cache
 * périmé (lecteur, recreate, rappel différé) suffisait à
 * faire disparaître tous les favoris d'un coup à la
 * relecture (onResume / redémarrage), favoris manuels
 * compris.
 *
 * Règles ici : fusion à trois voies avant toute écriture
 * (base connue, persisté relu, mémoire), jamais
 * d'écrasement d'un persisté illisible jamais lu avec
 * succès, jamais d'abandon d'un cache mémoire non
 * confirmé à la relecture, restauration = union.
 */
public final class FavoritePersistence {

    private FavoritePersistence() {}

    /**
     * Fusion à trois voies des clés favorites.
     * {@code base} = clés au dernier état confirmé commun
     * (chargement ou écriture réussie), {@code persisted}
     * = clés relues sur disque à l'instant, {@code memory}
     * = clés du cache de l'instance qui écrit.
     *
     * Résultat : persisté, plus les ajouts mémoire depuis
     * la base, moins les retraits mémoire depuis la base.
     * Un ajout fait par une autre instance entre-temps
     * (persisté seul) survit ; un retrait fait par une
     * autre instance n'est pas ressuscité par un cache
     * périmé ; un retrait explicite de cette instance est
     * respecté. Ordre : persisté d'abord, ajouts ensuite.
     */
    public static LinkedHashSet<String> mergeThreeWay(
            Collection<String> base,
            Collection<String> persisted,
            Collection<String> memory) {
        LinkedHashSet<String> baseSet = clean(base);
        LinkedHashSet<String> result = clean(persisted);
        LinkedHashSet<String> memorySet = clean(memory);
        // Retraits explicites de cette instance.
        for (String key : baseSet) {
            if (!memorySet.contains(key)) result.remove(key);
        }
        // Ajouts de cette instance (et, base inconnue/vide,
        // tout le mémoire : union protectrice).
        for (String key : memorySet) {
            if (!baseSet.contains(key)) result.add(key);
        }
        return result;
    }

    /**
     * Union simple (restauration sauvegarde : les favoris
     * actuels ne sont jamais écrasés par une sauvegarde
     * plus ancienne/vide, les entrées restaurées
     * s'ajoutent), moins d'éventuels retraits explicites.
     */
    public static LinkedHashSet<String> mergeUnion(
            Collection<String> current,
            Collection<String> incoming,
            Collection<String> removed) {
        LinkedHashSet<String> result = clean(current);
        result.addAll(clean(incoming));
        result.removeAll(clean(removed));
        return result;
    }

    /**
     * Peut-on écrire par-dessus le persisté ? Oui s'il vient
     * d'être relu (fusion), ou s'il est illisible mais
     * qu'un état valide a déjà été lu dans cette session
     * (le cache mémoire est alors la copie de secours).
     * Non si le persisté est présent mais illisible et
     * jamais lu avec succès : écrire le cache vide/partiel
     * détruirait des favoris peut-être récupérables.
     */
    public static boolean canOverwrite(boolean everLoadedOk,
                                       boolean persistedReadable) {
        return persistedReadable || everLoadedOk;
    }

    /**
     * À la relecture (onResume/redémarrage simulé), faut-il
     * garder le cache mémoire au lieu de le remplacer par
     * le persisté ? Oui si une écriture n'a pas été
     * confirmée (stockage lent/plein, échec) ou si le
     * persisté est illisible : le remplacer ferait
     * disparaître les favoris affichés d'un coup.
     */
    public static boolean keepMemoryOnReload(
            boolean unconfirmedWrite, boolean persistedReadable) {
        return unconfirmedWrite || !persistedReadable;
    }

    private static LinkedHashSet<String> clean(
            Collection<String> keys) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null && !key.isEmpty()) out.add(key);
            }
        }
        return out;
    }
}
