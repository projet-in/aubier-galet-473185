package be.donbonbon.tv;

/** Navigation des dialogues persistants Paramètres
 *  (1.6.43) : position de liste conservée après action,
 *  bornée à la taille courante. Classe pure testable. */
public final class DialogNavPolicy {
    private DialogNavPolicy() {}

    public static int clampPosition(int pos, int count) {
        if (count <= 0) return 0;
        return Math.max(0, Math.min(count - 1, pos));
    }
}
