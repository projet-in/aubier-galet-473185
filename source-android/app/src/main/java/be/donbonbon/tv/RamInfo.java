package be.donbonbon.tv;

import java.util.Locale;

/**
 * Suivi RAM activable (1.6.45) : formatage pur.
 * Android ne donne pas la consommation exacte d'une autre
 * application à une app ordinaire : on affiche la RAM du
 * boîtier (totale, utilisée, libre, via ActivityManager)
 * et la mémoire propre de Donbonbon TV (PSS du processus).
 * Pour estimer une autre app : relever le libre avant,
 * ouvrir l'autre app, relever pendant — l'écart est une
 * estimation, pas une mesure par application.
 */
public final class RamInfo {

    private RamInfo() {}

    /** Octets -> « 1,4 Gio » / « 512 Mio » / « 900 Kio ». */
    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 Mio";
        double gib = bytes / 1073741824.0;
        if (gib >= 1.0) {
            return String.format(Locale.FRANCE, "%.1f Gio", gib)
                    .replace('.', ',');
        }
        double mib = bytes / 1048576.0;
        if (mib >= 1.0) {
            return Math.round(mib) + " Mio";
        }
        return Math.max(1, Math.round(bytes / 1024.0)) + " Kio";
    }

    public static long usedBytes(long totalBytes,
                                 long availBytes) {
        if (totalBytes <= 0) return 0L;
        return Math.max(0L, totalBytes
                - Math.max(0L, availBytes));
    }

    /**
     * Libellé compact de la pastille à l'écran :
     * « RAM libre 812 Mio / 2,0 Gio · utilisée 1,2 Gio ·
     * app 96 Mio ». PSS app <= 0 = inconnu, omis.
     */
    public static String label(long totalBytes, long availBytes,
                               long appPssBytes) {
        if (totalBytes <= 0) return "RAM : inconnue";
        StringBuilder sb = new StringBuilder("RAM libre ");
        sb.append(formatBytes(Math.max(0L, availBytes)));
        sb.append(" / ").append(formatBytes(totalBytes));
        sb.append(" · utilisée ")
                .append(formatBytes(usedBytes(totalBytes,
                        availBytes)));
        if (appPssBytes > 0) {
            sb.append(" · app ").append(formatBytes(appPssBytes));
        }
        return sb.toString();
    }
}
