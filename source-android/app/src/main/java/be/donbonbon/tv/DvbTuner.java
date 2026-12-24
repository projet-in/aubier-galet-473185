package be.donbonbon.tv;

/**
 * Tuner DVB-T USB (1.6.42), logique pure et honnête.
 *
 * Android ne fournit aucun pilote DVB-T générique aux
 * applications : un stick USB TNT ne peut être lu que si
 * le fabricant du boîtier (ou une app tierce installée)
 * expose une entrée TV via l'Android TV Input Framework
 * (TvInputManager, type TYPE_TUNER) ou une entrée
 * passthrough. Sans cela, Donbonbon TV détecte et nomme
 * le matériel USB connu, explique la limite, et ne prétend
 * jamais lire le flux. Si une entrée système existe, elle
 * est listée et lançable (entrée passthrough ou écran de
 * réglage de l'entrée fournie par le système).
 */
public final class DvbTuner {

    private DvbTuner() {}

    // TvInputInfo.TYPE_TUNER (valeur plateforme).
    public static final int TYPE_TUNER = 0;

    public enum Verdict {
        /** Entrée tuner système présente : lançable. */
        TUNER_INPUT_PRESENT,
        /** Entrée passthrough (HDMI…) présente, pas de tuner. */
        PASSTHROUGH_ONLY,
        /** Stick DVB-T USB connu détecté, aucun pilote/entrée. */
        USB_KNOWN_NO_DRIVER,
        /** Périphérique USB présent, modèle non reconnu. */
        USB_UNKNOWN,
        /** Rien détecté : modèle probablement non équipé. */
        NOTHING_DETECTED
    }

    public static Verdict verdict(boolean tunerInputPresent,
                                  boolean passthroughPresent,
                                  int knownUsbTuners,
                                  int otherUsbDevices) {
        if (tunerInputPresent) return Verdict.TUNER_INPUT_PRESENT;
        if (knownUsbTuners > 0) return Verdict.USB_KNOWN_NO_DRIVER;
        if (passthroughPresent) return Verdict.PASSTHROUGH_ONLY;
        if (otherUsbDevices > 0) return Verdict.USB_UNKNOWN;
        return Verdict.NOTHING_DETECTED;
    }

    /** Libellé français d'un type d'entrée TV système. */
    public static String inputTypeLabel(int type) {
        switch (type) {
            case TYPE_TUNER: return "Tuner (TNT/DVB)";
            case 1007: return "HDMI";
            case 1001: return "Composite";
            case 1002: return "S-Video";
            case 1003: return "Péritel/SCART";
            case 1004: return "Composante";
            case 1005: return "VGA";
            case 1006: return "DVI";
            case 1008: return "DisplayPort";
            default: return "Autre entrée TV";
        }
    }

    /**
     * Sticks DVB-T/T2 USB connus (vendor:product), détection
     * seulement — aucun de ces pilotes n'est embarqué.
     * Retourne "" si inconnu.
     */
    public static String knownUsbTunerName(int vendorId,
                                           int productId) {
        int v = vendorId & 0xFFFF;
        int p = productId & 0xFFFF;
        // Realtek RTL2832U (très répandu, DVB-T)
        if (v == 0x0BDA && (p == 0x2832 || p == 0x2838
                || p == 0x2837 || p == 0x2840)) {
            return "Realtek RTL2832U (DVB-T)";
        }
        // Afatech AF9015 / AF9035
        if (v == 0x15A4 && (p == 0x9015 || p == 0x9016
                || p == 0x9035)) {
            return "Afatech AF9015/AF9035 (DVB-T)";
        }
        // ITE IT9135 / IT9137
        if (v == 0x048D && (p == 0x9006 || p == 0x9135
                || p == 0x9137)) {
            return "ITE IT9135 (DVB-T)";
        }
        // Sony CXD2820R / CXD2837 (DVB-T2, ex. PCTV 292e)
        if (v == 0x2013 && p == 0x025F) {
            return "PCTV 292e (DVB-T2)";
        }
        if (v == 0x0572 && (p == 0xC688 || p == 0xC689)) {
            return "Conexant CXD2820R (DVB-T2)";
        }
        // Hauppauge WinTV (divers DVB-T)
        if (v == 0x2040 && (p == 0x9580 || p == 0x9300
                || p == 0x2000 || p == 0x2001)) {
            return "Hauppauge WinTV (DVB-T)";
        }
        // TerraTec / Siano / DiBcom
        if (v == 0x0CCD && (p == 0x00A9 || p == 0x00B3
                || p == 0x00D3)) {
            return "TerraTec (DVB-T)";
        }
        if (v == 0x187F && p == 0x0600) {
            return "Siano (DVB-T)";
        }
        if (v == 0x10B8 && (p == 0x0BB8 || p == 0x0BB9)) {
            return "DiBcom (DVB-T)";
        }
        // Astrometa DVB-T2 (Realtek/Sony)
        if (v == 0x15F4 && (p == 0x0131 || p == 0x0133)) {
            return "Astrometa (DVB-T2)";
        }
        return "";
    }

    /** Identifiant USB affichable, sans numéro de série. */
    public static String usbIdLabel(int vendorId, int productId) {
        return String.format(java.util.Locale.ROOT, "%04x:%04x",
                vendorId & 0xFFFF, productId & 0xFFFF);
    }
}
