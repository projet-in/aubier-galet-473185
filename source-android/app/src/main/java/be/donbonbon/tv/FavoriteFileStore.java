package be.donbonbon.tv;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fichier interne des favoris (1.6.45, correctif Z8 Pro :
 * favoris perdus après extinction/redémarrage complet).
 *
 * Diagnostic : les favoris ne vivaient que dans un gros JSON
 * chiffré Android Keystore + SharedPreferences
 * (donbonbon_secure). Pendant le fonctionnement tout tient en
 * mémoire ; après un redémarrage complet d'un boîtier ancien,
 * si la clé Keystore ou le fichier de préférences devient
 * illisible (ou si l'écriture commit n'a pas survécu à la
 * coupure), la relecture rend « illisible » et l'écran repart
 * de zéro, alors que les métadonnées d'un favori ne sont pas
 * secrètes : clé hashée, nom, groupe, identifiants
 * fournisseur non secrets (streamId/seriesId/archiveId),
 * jamais d'URL de flux ni d'identifiant de connexion.
 *
 * Ici : fichier interne privé de l'app (filesDir), écriture
 * atomique (temporaire + fsync + renommage + fsync dossier),
 * copie de secours identique (.bak) écrite de la même façon,
 * somme SHA-256 de contrôle en fin de fichier, relecture
 * vérifiée après écriture (clés relues == clés écrites).
 * Le chiffré historique reste une copie secondaire et la
 * source de migration/union au premier lancement 1.6.45,
 * mais il n'est plus le seul endroit où vivent les favoris.
 *
 * Jamais dans ce fichier : logo (URL, peut porter des
 * paramètres), commande Stalker (peut porter un jeton),
 * URL de flux, identifiants. Ces champs sont vidés à
 * l'écriture (voir sanitize) ; la copie chiffrée secondaire,
 * quand elle est lisible, les restitue en mémoire.
 *
 * Logique pure (java.io seul) : testable hors Android,
 * y compris ajout -> arrêt -> redémarrage simulé (nouvelle
 * lecture du même dossier).
 */
public final class FavoriteFileStore {

    private FavoriteFileStore() {}

    public static final String FILE_NAME = "favoris-v1.tsv";
    public static final String BACKUP_NAME = "favoris-v1.tsv.bak";
    private static final String HEADER = "DONBONBON-FAVORITES-1";

    /** Colonnes d'une ligne favori, ordre fixe version 1. */
    public static final int COL_KEY = 0;
    public static final int COL_NAME = 1;
    public static final int COL_LOGO = 2;
    public static final int COL_GROUP = 3;
    public static final int COL_SOURCE_ID = 4;
    public static final int COL_VOD = 5;
    public static final int COL_WHEN = 6;
    public static final int COL_KIND = 7;
    public static final int COL_STREAM_ID = 8;
    public static final int COL_SERIES_ID = 9;
    public static final int COL_ARCHIVE_ID = 10;
    public static final int COL_GROUP_KEY = 11;
    public static final int COL_EXT = 12;
    public static final int COL_SEASON = 13;
    public static final int COL_EPISODE = 14;
    public static final int COL_PARENT_KEY = 15;
    public static final int COL_STALKER_CMD = 16;
    public static final int COL_STALKER_TYPE = 17;
    public static final int COL_STALKER_EPISODES = 18;
    public static final int COL_POSITION_MS = 19;
    public static final int COL_DURATION_MS = 20;
    public static final int COLUMNS = 21;

    /** Résultat de lecture : absent != illisible. */
    public static final class Result {
        /** Au moins un fichier (principal ou secours) existe. */
        public boolean present;
        /** Un état valide a été lu (ou aucun fichier). */
        public boolean readable;
        /** L'état vient de la copie de secours. */
        public boolean fromBackup;
        /** Génération/heure d'écriture du fichier lu. */
        public long generation;
        /** Lignes dédoublonnées par clé, ordre conservé. */
        public final List<String[]> rows = new ArrayList<>();

        public List<String> keys() {
            List<String> out = new ArrayList<>();
            for (String[] row : rows) out.add(row[COL_KEY]);
            return out;
        }
    }

    /**
     * Copie assainie pour le fichier clair interne : logo et
     * commande Stalker vidés (URL/jeton possibles), clés
     * vides écartées, doublons fusionnés (dernière occurrence
     * gagne, comme la lecture JSON historique).
     */
    public static List<String[]> sanitize(List<String[]> rows) {
        Map<String, String[]> byKey = new LinkedHashMap<>();
        if (rows != null) {
            for (String[] row : rows) {
                if (row == null || row.length == 0
                        || row[COL_KEY] == null
                        || row[COL_KEY].trim().isEmpty()) {
                    continue;
                }
                String[] copy = new String[COLUMNS];
                for (int i = 0; i < COLUMNS; i++) {
                    copy[i] = i < row.length && row[i] != null
                            ? row[i] : "";
                }
                copy[COL_LOGO] = "";
                copy[COL_STALKER_CMD] = "";
                byKey.remove(copy[COL_KEY]);
                byKey.put(copy[COL_KEY], copy);
            }
        }
        return new ArrayList<>(byKey.values());
    }

    /** Sérialise (en-tête, lignes échappées, SHA-256). */
    public static byte[] serialize(List<String[]> rows,
                                   long generation) {
        StringBuilder sb = new StringBuilder();
        sb.append(HEADER).append('\t').append(generation)
                .append('\n');
        for (String[] row : sanitize(rows)) {
            for (int i = 0; i < COLUMNS; i++) {
                if (i > 0) sb.append('\t');
                sb.append(escape(row[i]));
            }
            sb.append('\n');
        }
        String body = sb.toString();
        return (body + "#sha256=" + sha256Hex(body) + "\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Parse et vérifie la somme de contrôle ; null si le
     * contenu est corrompu/tronqué (jamais un état partiel
     * pris pour un état vide).
     */
    public static Result parse(byte[] bytes) {
        if (bytes == null) return null;
        try {
            String text = new String(bytes,
                    StandardCharsets.UTF_8);
            int marker = text.lastIndexOf("\n#sha256=");
            if (marker < 0) return null;
            String body = text.substring(0, marker + 1);
            String expected = text.substring(marker + 9).trim();
            if (!sha256Hex(body).equals(expected)) return null;
            String[] lines = body.split("\n", -1);
            if (lines.length == 0) return null;
            String[] head = lines[0].split("\t", -1);
            if (head.length < 2 || !HEADER.equals(head[0])) {
                return null;
            }
            Result result = new Result();
            result.present = true;
            result.readable = true;
            try {
                result.generation = Long.parseLong(head[1]);
            } catch (NumberFormatException e) {
                result.generation = 0L;
            }
            Map<String, String[]> byKey = new LinkedHashMap<>();
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].isEmpty()) continue;
                String[] fields = lines[i].split("\t", -1);
                String[] row = new String[COLUMNS];
                for (int c = 0; c < COLUMNS; c++) {
                    row[c] = c < fields.length
                            ? unescape(fields[c]) : "";
                }
                if (row[COL_KEY].trim().isEmpty()) continue;
                byKey.remove(row[COL_KEY]);
                byKey.put(row[COL_KEY], row);
            }
            result.rows.addAll(byKey.values());
            return result;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Lecture : principal d'abord, secours si principal
     * absent/corrompu. Aucun fichier = présent=false,
     * lisible=true, zéro ligne. Fichiers présents mais tous
     * corrompus = lisible=false (ne pas écraser à l'aveugle).
     */
    public static Result read(File dir) {
        Result result = new Result();
        if (dir == null) {
            result.readable = false;
            return result;
        }
        File main = new File(dir, FILE_NAME);
        File backup = new File(dir, BACKUP_NAME);
        boolean mainExists = main.isFile();
        boolean backupExists = backup.isFile();
        result.present = mainExists || backupExists;
        if (!result.present) {
            result.readable = true;
            return result;
        }
        if (mainExists) {
            Result parsed = parse(readAll(main));
            if (parsed != null) return parsed;
        }
        if (backupExists) {
            Result parsed = parse(readAll(backup));
            if (parsed != null) {
                parsed.fromBackup = true;
                return parsed;
            }
        }
        result.readable = false;
        return result;
    }

    /**
     * Écriture durable et vérifiée : temporaire dans le même
     * dossier, fsync du fichier, renommage atomique sur le
     * principal, fsync du dossier, même contenu sur le
     * secours, puis relecture du principal (somme de
     * contrôle + clés exactement égales). true seulement si
     * la relecture confirme l'état écrit : un échec laisse
     * l'ancien état (principal ou secours) récupérable et
     * l'appelant garde son cache mémoire (dirty).
     */
    public static boolean writeAtomic(File dir,
                                      List<String[]> rows,
                                      long generation) {
        if (dir == null) return false;
        try {
            if (!dir.isDirectory() && !dir.mkdirs()
                    && !dir.isDirectory()) {
                return false;
            }
            List<String[]> clean = sanitize(rows);
            byte[] bytes = serialize(clean, generation);
            File main = new File(dir, FILE_NAME);
            if (!writeOneAtomic(dir, main, bytes)) return false;
            // Secours identique : best effort, le principal
            // vérifié ci-dessous fait foi pour le succès.
            writeOneAtomic(dir, new File(dir, BACKUP_NAME),
                    bytes);
            Result reread = parse(readAll(main));
            if (reread == null) return false;
            List<String> expected = new ArrayList<>();
            for (String[] row : clean) {
                expected.add(row[COL_KEY]);
            }
            return reread.keys().equals(expected);
        } catch (Throwable e) {
            return false;
        }
    }

    private static boolean writeOneAtomic(File dir, File target,
                                          byte[] bytes) {
        File tmp = new File(dir, target.getName() + ".tmp");
        try {
            try (FileOutputStream out =
                         new FileOutputStream(tmp)) {
                out.write(bytes);
                out.flush();
                out.getFD().sync();
            }
            if (!tmp.renameTo(target)) {
                // Certains systèmes de fichiers anciens refusent
                // de renommer par-dessus : repli suppression +
                // renommage (le secours couvre la fenêtre).
                if (target.exists() && !target.delete()) {
                    return false;
                }
                if (!tmp.renameTo(target)) return false;
            }
            syncDir(dir);
            return true;
        } catch (Throwable e) {
            try {
                if (tmp.exists()) tmp.delete();
            } catch (Throwable ignored) {}
            return false;
        }
    }

    /** fsync du dossier : le renommage lui-même survit à la
     *  coupure, pas seulement le contenu du fichier. */
    private static void syncDir(File dir) {
        try (RandomAccessFile raf =
                     new RandomAccessFile(dir, "r")) {
            raf.getChannel().force(true);
        } catch (Throwable ignored) {
            // Boîtier exotique : le fsync fichier + renommage
            // reste appliqué, jamais fatal.
        }
    }

    private static byte[] readAll(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            // Favoris bornés (groupes HD : quelques milliers de
            // lignes) ; plafond dur anti-fichier aberrant.
            byte[] buffer = new byte[64 * 1024];
            java.io.ByteArrayOutputStream out =
                    new java.io.ByteArrayOutputStream();
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                if (out.size() > 32 * 1024 * 1024) return null;
            }
            return out.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }

    /** Empreinte d'état sur disque (détection de changement
     *  par une autre instance sans relire tout le fichier). */
    public static String stamp(File dir) {
        if (dir == null) return "absent";
        return stampOf(new File(dir, FILE_NAME)) + "|"
                + stampOf(new File(dir, BACKUP_NAME));
    }

    private static String stampOf(File file) {
        return file.isFile()
                ? file.lastModified() + ":" + file.length()
                : "-";
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\t", "\\t")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    private static String unescape(String value) {
        if (value == null || value.indexOf('\\') < 0) {
            return value == null ? "" : value;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                if (next == 't') sb.append('\t');
                else if (next == 'n') sb.append('\n');
                else if (next == 'r') sb.append('\r');
                else sb.append(next);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String sha256Hex(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(
                            StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit(
                        (b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
