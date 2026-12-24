package be.donbonbon.tv;

/**
 * Touches télécommande (1.6.42), logique pure testable.
 *
 * Touche Favori Formuler non reconnue : Android n'a pas de
 * KEYCODE_FAVORITE standard. Selon le boîtier/la télécommande,
 * le bouton étoile/favori arrive en BOOKMARK (174), STAR (17),
 * NUMPAD_MULTIPLY (155, étoile pavé), PROG_YELLOW (185, bouton
 * jaune), F (34, clavier), ou en code vendeur propre au
 * fabricant (Amlogic/Formuler/MAG envoient parfois des codes
 * hors table Android, ou un scanCode avec keyCode 0/UNKNOWN).
 * On accepte donc largement les codes documentés ci-dessus,
 * plus un code APPRIS par l'utilisateur (Paramètres >
 * « Apprendre la touche Favori » : la prochaine touche
 * inconnue appuyée devient la touche favori, persistée).
 * Toute touche inconnue est journalisée de façon sanitisée
 * (code + scanCode seulement, aucune donnée personnelle)
 * pour diagnostic, et le dernier code inconnu est visible
 * dans les Paramètres.
 */
public final class RemoteKeys {

    private RemoteKeys() {}

    // Valeurs KeyEvent Android (stables, plateforme).
    public static final int KEY_DPAD_UP = 19;
    public static final int KEY_DPAD_DOWN = 20;
    public static final int KEY_DPAD_LEFT = 21;
    public static final int KEY_DPAD_RIGHT = 22;
    public static final int KEY_DPAD_CENTER = 23;
    public static final int KEY_POWER = 26;
    public static final int KEY_STAR = 17;
    public static final int KEY_F = 34;
    public static final int KEY_BOOKMARK = 174;
    public static final int KEY_PROG_YELLOW = 185;
    public static final int KEY_NUMPAD_MULTIPLY = 155;
    public static final int KEY_CHANNEL_UP = 166;
    public static final int KEY_CHANNEL_DOWN = 167;
    public static final int KEY_LAST_CHANNEL = 229;
    public static final int KEY_TV_POWER = 177;
    public static final int KEY_STB_POWER = 179;
    public static final int KEY_AVR_POWER = 181;
    // KEYCODE_SLEEP / WAKEUP / SOFT_SLEEP : certaines
    // télécommandes (Formuler Z8 Pro selon firmware/mode
    // IR ou Bluetooth) envoient ceux-ci au lieu de POWER.
    // Valeurs numériques : aucun appel d'API récente, sûr
    // sur Android ancien.
    public static final int KEY_SLEEP = 223;
    public static final int KEY_WAKEUP = 224;
    public static final int KEY_SOFT_SLEEP = 276;
    public static final int KEY_BACK = 4;
    public static final int KEY_ESCAPE = 111;
    public static final int KEY_MENU = 82;
    public static final int KEY_ENTER = 66;
    public static final int KEY_NUMPAD_ENTER = 160;

    /** Appui long OK = favori (Direct) : seuil sans lancer. */
    public static final long LONG_OK_MS = 600L;
    /** Appui long alimentation = menu arrêt/redémarrage app. */
    public static final long LONG_POWER_MS = 900L;

    /**
     * Touche favori : codes documentés + code appris.
     * Le code appris 0/-1 = aucun. Un code appris ne peut
     * jamais être une touche de navigation essentielle
     * (voir {@link #isLearnable(int)}), donc aucun risque
     * de casser Retour/OK/flèches en l'apprenant.
     */
    public static boolean isFavoriteKey(int keyCode, int learnedCode) {
        if (learnedCode > 0 && keyCode == learnedCode) return true;
        switch (keyCode) {
            case KEY_BOOKMARK:       // favori/étoile standard TV
            case KEY_STAR:           // étoile télécommande/clavier
            case KEY_NUMPAD_MULTIPLY:// étoile pavé numérique
            case KEY_PROG_YELLOW:    // bouton jaune (convention IPTV)
            case KEY_F:              // touche F clavier/souris air
                return true;
            default:
                return false;
        }
    }

    public static boolean isFavoriteKey(int keyCode) {
        return isFavoriteKey(keyCode, 0);
    }

    /** OK/Entrée (appui long = favori en Direct). */
    public static boolean isOkKey(int keyCode) {
        return keyCode == KEY_DPAD_CENTER
                || keyCode == KEY_ENTER
                || keyCode == KEY_NUMPAD_ENTER
                || keyCode == 96; // KEYCODE_BUTTON_A (manette)
    }

    public static boolean isLongPress(long downMs, long nowMs,
                                      long thresholdMs) {
        return downMs > 0 && nowMs - downMs >= thresholdMs;
    }

    /**
     * Zap Direct (1.6.42) : uniquement Chaîne +/-, jamais les
     * flèches gauche/droite (navigation écran), jamais les
     * touches média suivant/précédent. Le zap reste possible
     * par le menu/liste et les boutons ⏮/⏭ de la barre.
     * Retourne +1/-1, 0 si ce n'est pas une touche de zap.
     */
    public static int channelZapDelta(int keyCode) {
        if (keyCode == KEY_CHANNEL_UP) return 1;
        if (keyCode == KEY_CHANNEL_DOWN) return -1;
        return 0;
    }

    public enum ArrowAction { NAVIGATE_SCREEN, SEEK }

    /**
     * Flèche gauche/droite plein écran : film/épisode/replay
     * = ±10 s ; Direct = navigation entre les éléments de
     * l'écran (barre du lecteur), jamais de zap.
     */
    public static ArrowAction arrowAction(boolean seekableContent) {
        return seekableContent ? ArrowAction.SEEK
                : ArrowAction.NAVIGATE_SCREEN;
    }

    /** Touches alimentation que le système expose parfois. */
    public static boolean isPowerKey(int keyCode) {
        return isPowerKey(keyCode, 0);
    }

    /**
     * Idem + code vendeur APPRIS séparément (Paramètres >
     * « Touche Alimentation », pref power_key_code ; sans
     * rapport avec l'apprentissage Favori, inchangé). Si le
     * firmware Formuler intercepte l'appui long avant l'app,
     * aucun code n'arrive : l'apprentissage ne peut rien y
     * faire et le menu reste accessible par Menu/Paramètres.
     */
    public static boolean isPowerKey(int keyCode,
                                     int learnedCode) {
        if (learnedCode > 0 && keyCode == learnedCode) {
            return true;
        }
        return keyCode == KEY_POWER
                || keyCode == KEY_TV_POWER
                || keyCode == KEY_STB_POWER
                || keyCode == KEY_AVR_POWER
                || keyCode == KEY_SLEEP
                || keyCode == KEY_WAKEUP
                || keyCode == KEY_SOFT_SLEEP;
    }

    /** Un code peut-il devenir la touche alimentation apprise ?
     *  Jamais navigation/Retour/volume (isLearnable), jamais
     *  un code déjà alimentation, jamais la touche Favori
     *  (documentée ou apprise). */
    public static boolean canLearnPowerKey(int keyCode,
                                           int learnedFavorite) {
        return isLearnable(keyCode)
                && !isPowerKey(keyCode)
                && !isFavoriteKey(keyCode, learnedFavorite);
    }

    /** Libellés du menu appui long alimentation, partagés
     *  écran principal / lecteur. La limite boîtier est
     *  écrite DANS le menu : une app non système ne peut ni
     *  éteindre ni redémarrer le boîtier (PowerManager.reboot
     *  / goToSleep et ACTION_REQUEST_SHUTDOWN exigent des
     *  permissions signature système). */
    public static final String POWER_BOX_LIMIT_LABEL =
            "Éteindre / redémarrer le boîtier : impossible"
            + " depuis l'app (Android) — bouton système de"
            + " la télécommande ou du boîtier";
    public static final String POWER_BOX_LIMIT_TEXT =
            "Android interdit à une application non système"
            + " d'éteindre ou de redémarrer le boîtier :"
            + " ça reste le bouton alimentation système de"
            + " la télécommande ou du boîtier (hors app)."
            + "\n\nLe plus proche ici : arrêter Donbonbon"
            + " TV (le boîtier reste allumé, retour à"
            + " l'écran d'accueil) ou redémarrer l'app"
            + " proprement, sans redémarrer le boîtier.";

    public static String[] powerMenuLabels() {
        return new String[]{
                "↻ Redémarrer l'app",
                "⏻ Arrêter l'app",
                POWER_BOX_LIMIT_LABEL};
    }

    public enum PowerAction {
        NONE, SCHEDULE_TIMER, OPEN_MENU, CONSUME
    }

    /**
     * Appui long alimentation, logique pure. Correctif
     * post-1.6.43 (Z8 Pro : « rien ne se passe ») : l'ancien
     * code n'ouvrait le menu que sur une répétition
     * ACTION_DOWN avec isLongPress()/seuil franchi. Or
     * FLAG_LONG_PRESS n'est valide que sur ACTION_UP, et
     * beaucoup de télécommandes/firmwares n'envoient aucune
     * répétition pour Power : le menu ne s'ouvrait jamais.
     * Ici : minuteur armé au DOWN (l'appelant poste un
     * Handler à LONG_POWER_MS), ouverture au minuteur, à
     * une répétition tardive, ou au UP long. Appui court :
     * NONE, laissé au système (veille), non consommé.
     */
    public static final class PowerLongPress {
        private long downMs = -1;
        private boolean handled;

        public PowerAction onDown(long nowMs, int repeatCount) {
            if (repeatCount == 0) {
                downMs = nowMs;
                handled = false;
                return PowerAction.SCHEDULE_TIMER;
            }
            if (!handled && downMs >= 0
                    && nowMs - downMs >= LONG_POWER_MS) {
                handled = true;
                return PowerAction.OPEN_MENU;
            }
            return handled ? PowerAction.CONSUME
                    : PowerAction.NONE;
        }

        /** Minuteur LONG_POWER_MS écoulé, touche toujours bas. */
        public PowerAction onTimer(long nowMs) {
            if (downMs >= 0 && !handled
                    && nowMs - downMs >= LONG_POWER_MS) {
                handled = true;
                return PowerAction.OPEN_MENU;
            }
            return PowerAction.NONE;
        }

        public PowerAction onUp(long nowMs,
                                boolean systemLongPress) {
            boolean wasHandled = handled;
            long down = downMs;
            downMs = -1;
            handled = false;
            if (wasHandled) return PowerAction.CONSUME;
            if (systemLongPress
                    || (down >= 0
                            && nowMs - down >= LONG_POWER_MS)) {
                return PowerAction.OPEN_MENU;
            }
            return PowerAction.NONE;
        }

        /** Annulation (pause/destruction/dialogue) : le
         *  minuteur de l'appelant doit aussi être retiré. */
        public void cancel() {
            downMs = -1;
            handled = false;
        }

        public boolean isHandled() {
            return handled;
        }
    }

    /**
     * Une touche peut-elle devenir la touche favori apprise ?
     * Non pour la navigation essentielle, le volume, Retour,
     * Menu, alimentation et les chiffres (saisie chaîne).
     */
    public static boolean isLearnable(int keyCode) {
        if (keyCode <= 0) return false;
        switch (keyCode) {
            case KEY_DPAD_UP: case KEY_DPAD_DOWN:
            case KEY_DPAD_LEFT: case KEY_DPAD_RIGHT:
            case KEY_DPAD_CENTER: case KEY_ENTER:
            case KEY_NUMPAD_ENTER: case KEY_BACK:
            case KEY_ESCAPE: case KEY_MENU:
            case 3:   // HOME
            case 24:  // VOLUME_UP
            case 25:  // VOLUME_DOWN
            case 164: // VOLUME_MUTE
            case 176: // SETTINGS
            case KEY_POWER: case KEY_TV_POWER:
            case KEY_STB_POWER: case KEY_AVR_POWER:
            case KEY_SLEEP: case KEY_WAKEUP:
            case KEY_SOFT_SLEEP:
            case KEY_CHANNEL_UP: case KEY_CHANNEL_DOWN:
                return false;
            default:
                // Chiffres 0-9 (7..16) et pavé (144..153).
                if (keyCode >= 7 && keyCode <= 16) return false;
                if (keyCode >= 144 && keyCode <= 153) return false;
                return true;
        }
    }

    /**
     * Touche « connue » de l'app : tout le reste est journalisé
     * (sanitisé) comme touche inconnue, pour identifier le
     * code réel d'un bouton vendeur (ex. Favori Formuler).
     */
    public static boolean isKnownKey(int keyCode) {
        if (keyCode <= 0) return false;
        if (keyCode >= 7 && keyCode <= 16) return true;      // chiffres
        if (keyCode >= 144 && keyCode <= 163) return true;   // pavé num.
        if (keyCode >= 29 && keyCode <= 54) return true;     // lettres A-Z
        switch (keyCode) {
            case 3: case 4: case 17: case 19: case 20:
            case 21: case 22: case 23: case 24: case 25:
            case 26: case 61: case 62: case 66: case 82:
            case 84: case 85: case 86: case 87: case 88:
            case 89: case 90: case 92: case 93: case 96:
            case 97: case 99: case 100: case 102: case 103:
            case 104: case 105: case 108: case 109: case 110:
            case 111: case 122: case 123: case 126: case 127:
            case 128: case 130: case 164: case 165: case 166:
            case 167: case 170: case 172: case 173: case 174:
            case 175: case 176: case 177: case 178: case 179:
            case 180: case 181: case 182: case 183: case 184:
            case 185: case 186: case 219: case 220: case 221:
            case 222: case 226: case 227: case 228: case 229:
            case 223: case 224: case 231: case 272: case 273:
            case 274: case 275: case 276:
                return true;
            default:
                return false;
        }
    }

    /** Ligne journal sanitisée : codes seulement, bornés. */
    public static String unknownKeyLogLine(int keyCode, int scanCode) {
        return "touche-inconnue code=" + clampCode(keyCode)
                + " scan=" + clampCode(scanCode);
    }

    private static int clampCode(int code) {
        return Math.max(-1, Math.min(100_000, code));
    }
}
