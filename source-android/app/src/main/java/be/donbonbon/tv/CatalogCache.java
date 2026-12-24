package be.donbonbon.tv;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.system.Os;
import android.system.OsConstants;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Cache catalogue local chiffré, par section (1.6.34 /
 * 1.7.31). Un jeu de fichiers par source dans le stockage
 * interne, AES-GCM avec clé Android Keystore (clé dédiée) :
 * les URL de flux — qui peuvent contenir des identifiants —
 * ne sont jamais écrites en clair.
 *
 * Avant (v1) : tout le catalogue encodé en un seul texte en
 * mémoire, abandonné en silence au-delà de 32 Mio de
 * caractères (ou mémoire épuisée pendant l'encodage sur
 * boîtier 2 Go) — aucun cache, reconnexion à chaque
 * réouverture, sans aucune trace au journal.
 *
 * V2 : chaque section (direct/films/séries/épisodes) est
 * écrite immédiatement dès qu'elle est chargée, en flux
 * ligne par ligne, en chunks bornés (entrées/caractères),
 * compressée (gzip niveau rapide) puis chiffrée, fsync
 * avant renommage atomique ; la meta chiffrée, remplacée
 * atomiquement en dernier, est le point de validation de
 * la section. Un crash/sortie pendant une section laisse
 * l'ancienne génération de cette section et toutes les
 * autres intactes. Le texte entier du catalogue n'existe
 * jamais en mémoire, ni à l'écriture ni à la lecture.
 * Chaque écriture/lecture de section est journalisée
 * (succès/échec, nombre, tailles, durée — jamais d'URL ni
 * d'identifiant). L'ancien fichier v1 reste lu en repli.
 *
 * Appeler read/write hors du fil UI.
 */
public final class CatalogCache {

    private static final String KEY_ALIAS = "donbonbon_catalog_key";
    private static final int IV_BYTES = 12;
    /** Borne de l'ancien fichier v1 accepté en lecture. */
    private static final long MAX_LEGACY_FILE_BYTES =
            CatalogCacheCodec.MAX_CHARS + 1024L * 1024;
    /** Borne d'un chunk compressé+chiffré sur disque. */
    private static final long MAX_CHUNK_FILE_BYTES =
            12L * 1024 * 1024;
    /** Borne de la meta chiffrée (quelques lignes). */
    private static final long MAX_META_FILE_BYTES = 64L * 1024;

    /** Journal sanitisé (lignes CatalogCacheCodec.logLine). */
    public interface Journal {
        void log(String line);
    }

    /** Résultat de lecture : absent/illisible distingués du
     *  succès partiel, pour sortir immédiatement de la phase
     *  cache sans attendre le watchdog. */
    public static final class ReadResult {
        public CatalogCacheCodec.Snapshot snapshot;
        /** Un fichier cache (v2 ou v1) était présent. */
        public boolean present;
        /** Snapshot utilisable (au moins une section validée). */
        public boolean usable;
        /** "absent", "illisible", "v2", "v2-partiel", "v1". */
        public String status = "absent";
        public long fileBytes;
        public long durationMs;
    }

    private final File dir;
    private volatile Journal journal;
    private SecretKey cachedKey;
    /** Verrou clé seul (1.6.35) : une écriture de section en
     *  cours ne bloque plus la décision/lecture cache sur
     *  l'obtention de la clé Keystore. */
    private final Object keyLock = new Object();
    /** Verrou écritures/suppression (sérialisées entre elles). */
    private final Object writeLock = new Object();

    public CatalogCache(Context ctx) {
        dir = new File(ctx.getFilesDir(), "catalog-cache");
    }

    public void setJournal(Journal journal) {
        this.journal = journal;
    }

    private void log(String line) {
        Journal j = journal;
        if (j != null) {
            try {
                j.log(line);
            } catch (Throwable ignored) {
            }
        }
    }

    private String hashFor(String sourceId) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    String.valueOf(sourceId)
                            .getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format(
                        java.util.Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(
                    String.valueOf(sourceId).hashCode());
        }
    }

    private File legacyFileFor(String sourceId) {
        return new File(dir, hashFor(sourceId) + ".enc");
    }

    private File metaFileFor(String sourceId) {
        return new File(dir, hashFor(sourceId) + "-meta.enc");
    }

    private File chunkFileFor(String sourceId, int section,
                              long generation, int chunk) {
        return new File(dir, hashFor(sourceId) + "-"
                + CatalogCacheCodec.SECTION_NAMES[section]
                + "-" + generation + "-" + chunk + ".enc");
    }

    private SecretKey getOrCreateKey() throws Exception {
        synchronized (keyLock) {
            return getOrCreateKeyLocked();
        }
    }

    private SecretKey getOrCreateKeyLocked() throws Exception {
        if (cachedKey != null) return cachedKey;
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            java.security.KeyStore.Entry entry =
                    ks.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                cachedKey = ((KeyStore.SecretKeyEntry) entry)
                        .getSecretKey();
                return cachedKey;
            }
            ks.deleteEntry(KEY_ALIAS);
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT
                        | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        cachedKey = gen.generateKey();
        return cachedKey;
    }

    /**
     * Présence rapide d'un cache (meta v2 ou fichier v1 de
     * taille plausible) : permet de ne même pas entrer dans
     * la phase « lecture du cache » (et son watchdog) quand
     * il n'y a rien à lire — sortie immédiate vers la
     * connexion, compte à rebours 15 s intact.
     */
    public boolean hasCache(String sourceId) {
        try {
            File meta = metaFileFor(sourceId);
            if (meta.isFile() && meta.length() > IV_BYTES
                    && meta.length() <= MAX_META_FILE_BYTES) {
                return true;
            }
            File legacy = legacyFileFor(sourceId);
            return legacy.isFile() && legacy.length() > IV_BYTES
                    && legacy.length() <= MAX_LEGACY_FILE_BYTES;
        } catch (Throwable e) {
            return false;
        }
    }

    // ------------------------------------------------ Lecture

    /** Résultat de la décision cache (probe, 1.6.35). */
    public static final class Probe {
        /** absent / illisible / vide / present. */
        public String status = "absent";
        public CatalogCacheCodec.Meta meta;
        public boolean legacyPresent;
        public long fileBytes;
        public long durationMs;
        public int totalCount;
        public int sectionsWithChunks;
    }

    /**
     * Décision cache rapide, avant toute lecture de chunks :
     * meta décodée (petit fichier borné) + stat des chunks.
     * Absent/illisible/vide se décident ici, en millisecondes,
     * pour enchaîner immédiatement la connexion sans phase
     * cache longue (régression Formuler 1.6.34 : budget 90 s
     * armé sur la seule présence d'un fichier).
     */
    public Probe probe(String sourceId) {
        long started = System.currentTimeMillis();
        Probe probe = new Probe();
        try {
            File metaFile = metaFileFor(sourceId);
            boolean metaPresent = metaFile.isFile()
                    && metaFile.length() > IV_BYTES
                    && metaFile.length() <= MAX_META_FILE_BYTES;
            File legacy = legacyFileFor(sourceId);
            probe.legacyPresent = legacy.isFile()
                    && legacy.length() > IV_BYTES
                    && legacy.length() <= MAX_LEGACY_FILE_BYTES;
            if (metaPresent) {
                probe.fileBytes = metaFile.length();
                probe.meta = readMeta(metaFile, sourceId);
            } else if (probe.legacyPresent) {
                probe.fileBytes = legacy.length();
            }
            if (probe.meta != null) {
                for (int section = 0;
                        section < CatalogCacheCodec.SECTIONS;
                        section++) {
                    CatalogCacheCodec.SectionMeta sectionMeta =
                            probe.meta.sections[section];
                    if (sectionMeta == null) continue;
                    if (section != CatalogCacheCodec
                            .SECTION_EPISODES) {
                        probe.totalCount += Math.max(0,
                                sectionMeta.count);
                    }
                    if (sectionMeta.count > 0
                            && sectionChunksPresent(sourceId,
                                    sectionMeta)) {
                        probe.sectionsWithChunks++;
                    }
                }
            }
            probe.status = CatalogCacheCodec.cacheDecision(
                    metaPresent, probe.meta != null,
                    probe.legacyPresent, probe.totalCount,
                    probe.sectionsWithChunks);
        } catch (Throwable e) {
            probe.status = "illisible";
            probe.meta = null;
        }
        probe.durationMs = System.currentTimeMillis() - started;
        log(LoadWatchdog.cacheDecisionLogLine(probe.status,
                probe.durationMs, probe.fileBytes));
        return probe;
    }

    private boolean sectionChunksPresent(String sourceId,
            CatalogCacheCodec.SectionMeta sectionMeta) {
        for (int chunk = 0; chunk < sectionMeta.chunks;
                chunk++) {
            File file = chunkFileFor(sourceId,
                    sectionMeta.section,
                    sectionMeta.generation, chunk);
            if (!file.isFile() || file.length() <= IV_BYTES
                    || file.length() > MAX_CHUNK_FILE_BYTES) {
                return false;
            }
        }
        return sectionMeta.chunks > 0;
    }

    /** Lecture sans date limite explicite (compatibilité). */
    public ReadResult read(String sourceId) {
        return read(sourceId, 0L);
    }

    /**
     * Catalogue local de la source, décision d'abord :
     * absent/illisible/vide = retour immédiat sans lire un
     * chunk ; présent = lecture par section bornée par la
     * date limite absolue (deadlineMs, 0 = aucune) et par
     * des lignes bornées, une section illisible/lente
     * n'invalide pas les autres.
     */
    public ReadResult read(String sourceId, long deadlineMs) {
        long started = System.currentTimeMillis();
        ReadResult result = new ReadResult();
        Probe probe = probe(sourceId);
        result.present = !"absent".equals(probe.status);
        result.fileBytes = probe.fileBytes;
        if (LoadWatchdog.cacheDecisionConnectNow(probe.status)) {
            result.status = probe.status;
            result.usable = false;
            result.snapshot = null;
            result.durationMs =
                    System.currentTimeMillis() - started;
            return result;
        }
        try {
            if (probe.meta != null) {
                readV2(sourceId, probe.meta, result, deadlineMs);
                result.durationMs =
                        System.currentTimeMillis() - started;
                return result;
            }
            File legacy = legacyFileFor(sourceId);
            if (legacy.isFile()) {
                result.present = true;
                result.fileBytes = legacy.length();
                CatalogCacheCodec.Snapshot snapshot =
                        readLegacy(legacy, sourceId, deadlineMs);
                result.snapshot = snapshot;
                result.usable = CatalogCacheCodec
                        .isUsableComplete(snapshot, sourceId);
                result.status = result.usable ? "v1" : "illisible";
                log("cache lecture ok="
                        + (result.usable ? "oui" : "non")
                        + " statut=" + result.status
                        + " direct=" + countOf(snapshot,
                                CatalogCacheCodec.SECTION_DIRECT)
                        + " films=" + countOf(snapshot,
                                CatalogCacheCodec.SECTION_FILMS)
                        + " series=" + countOf(snapshot,
                                CatalogCacheCodec.SECTION_SERIES)
                        + " octets=" + result.fileBytes
                        + " duree_ms="
                        + (System.currentTimeMillis() - started));
            } else if (result.present) {
                result.status = "illisible";
            }
        } catch (Throwable e) {
            result.status = result.present ? "illisible" : "absent";
            result.usable = false;
            result.snapshot = null;
            log("cache lecture ok=non statut=" + result.status
                    + " erreur=" + e.getClass().getSimpleName());
        }
        result.durationMs = System.currentTimeMillis() - started;
        return result;
    }

    private static int countOf(
            CatalogCacheCodec.Snapshot snapshot, int section) {
        return CatalogCacheCodec.sectionCount(snapshot, section);
    }

    private void readV2(String sourceId,
                        CatalogCacheCodec.Meta meta,
                        ReadResult result, long deadlineMs) {
        CatalogCacheCodec.Snapshot snapshot =
                new CatalogCacheCodec.Snapshot();
        snapshot.sourceId = sourceId;
        snapshot.savedAtMs = meta.savedAtMs;
        boolean anyOk = false;
        boolean anyFailed = false;
        long totalBytes = 0;
        for (int section = 0;
                section < CatalogCacheCodec.SECTIONS; section++) {
            CatalogCacheCodec.SectionMeta sectionMeta =
                    meta.sections[section];
            if (sectionMeta == null) continue;
            long sectionStarted = System.currentTimeMillis();
            boolean ok = readSection(sourceId, sectionMeta,
                    snapshot, deadlineMs);
            totalBytes += sectionMeta.fileBytes;
            if (ok) {
                anyOk = true;
                snapshot.sectionOk[section] = true;
                if (sectionMeta.savedAtMs > snapshot.savedAtMs) {
                    snapshot.savedAtMs = sectionMeta.savedAtMs;
                }
            } else {
                anyFailed = true;
                CatalogCacheCodec.clearSection(snapshot, section);
            }
            log(CatalogCacheCodec.logLine("lecture", section, ok,
                    ok ? countOf(snapshot, section) : 0,
                    sectionMeta.plainChars, sectionMeta.fileBytes,
                    sectionMeta.chunks,
                    System.currentTimeMillis() - sectionStarted,
                    null));
        }
        snapshot.vodComplete = snapshot.sectionOk[
                CatalogCacheCodec.SECTION_FILMS]
                && meta.sections[CatalogCacheCodec.SECTION_FILMS]
                        != null
                && meta.sections[CatalogCacheCodec.SECTION_FILMS]
                        .complete;
        snapshot.seriesComplete = snapshot.sectionOk[
                CatalogCacheCodec.SECTION_SERIES]
                && meta.sections[CatalogCacheCodec.SECTION_SERIES]
                        != null
                && meta.sections[CatalogCacheCodec.SECTION_SERIES]
                        .complete;
        snapshot.integrityVerified = anyOk;
        result.snapshot = snapshot;
        result.fileBytes = totalBytes;
        result.usable = CatalogCacheCodec.isUsableComplete(
                snapshot, sourceId);
        result.status = !result.usable ? "illisible"
                : anyFailed ? "v2-partiel" : "v2";
    }

    /** Lit une section chunk par chunk, en flux. False dès
     *  qu'un chunk manque/est illisible (section vidée par
     *  l'appelant, autres sections conservées). */
    private boolean readSection(String sourceId,
            CatalogCacheCodec.SectionMeta sectionMeta,
            CatalogCacheCodec.Snapshot snapshot,
            long deadlineMs) {
        int[] counters = {0, 0};
        for (int chunk = 0; chunk < sectionMeta.chunks; chunk++) {
            File file = chunkFileFor(sourceId, sectionMeta.section,
                    sectionMeta.generation, chunk);
            if (!file.isFile() || file.length() <= IV_BYTES
                    || file.length() > MAX_CHUNK_FILE_BYTES) {
                return false;
            }
            try (BufferedReader reader = openDecryptedGzip(file)) {
                if (!CatalogCacheCodec.decodeChunk(reader, sourceId,
                        sectionMeta.section, chunk, snapshot,
                        counters, deadlineMs)) {
                    return false;
                }
            } catch (Throwable e) {
                return false;
            }
        }
        return counters[0] == sectionMeta.count
                && counters[1] == sectionMeta.categories;
    }

    private CatalogCacheCodec.Meta readMeta(File metaFile,
                                            String sourceId) {
        try {
            if (metaFile.length() <= IV_BYTES
                    || metaFile.length() > MAX_META_FILE_BYTES) {
                return null;
            }
            try (BufferedReader reader =
                         openDecryptedGzip(metaFile)) {
                StringBuilder sb = new StringBuilder();
                char[] buffer = new char[4096];
                int n;
                while ((n = reader.read(buffer)) >= 0) {
                    sb.append(buffer, 0, n);
                    if (sb.length() > 65_536) return null;
                }
                return CatalogCacheCodec.decodeMeta(
                        sb.toString(), sourceId);
            }
        } catch (Throwable e) {
            return null;
        }
    }

    /** Ancien format v1 : un fichier, déchiffrement en flux,
     *  décodage ligne par ligne (déjà borné). */
    private CatalogCacheCodec.Snapshot readLegacy(File file,
                                                  String sourceId,
                                                  long deadlineMs) {
        try {
            if (file.length() <= IV_BYTES
                    || file.length() > MAX_LEGACY_FILE_BYTES) {
                return null;
            }
            try (FileInputStream raw = new FileInputStream(file)) {
                byte[] iv = readIv(raw);
                if (iv == null) return null;
                Cipher cipher = Cipher.getInstance(
                        "AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                        new GCMParameterSpec(128, iv));
                try (CipherInputStream in =
                             new CipherInputStream(raw, cipher);
                     BufferedReader reader = new BufferedReader(
                             new InputStreamReader(in,
                                     StandardCharsets.UTF_8),
                             32768)) {
                    return CatalogCacheCodec.decodeStream(
                            reader, sourceId, deadlineMs);
                }
            }
        } catch (Throwable e) {
            return null;
        }
    }

    private byte[] readIv(FileInputStream raw) throws IOException {
        byte[] iv = new byte[IV_BYTES];
        int off = 0;
        while (off < IV_BYTES) {
            int n = raw.read(iv, off, IV_BYTES - off);
            if (n < 0) return null;
            off += n;
        }
        return iv;
    }

    /** Fichier v2 -> texte en flux : déchiffrement puis
     *  décompression, buffers bornés, jamais le chunk entier
     *  en mémoire au-delà des buffers. */
    private BufferedReader openDecryptedGzip(File file)
            throws Exception {
        FileInputStream raw = new FileInputStream(file);
        try {
            byte[] iv = readIv(raw);
            if (iv == null) throw new IOException("iv");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                    new GCMParameterSpec(128, iv));
            CipherInputStream decrypted =
                    new CipherInputStream(raw, cipher);
            GZIPInputStream gunzip =
                    new GZIPInputStream(decrypted, 65536);
            return new BufferedReader(new InputStreamReader(
                    gunzip, StandardCharsets.UTF_8), 32768);
        } catch (Throwable e) {
            try {
                raw.close();
            } catch (Throwable ignored) {
            }
            if (e instanceof Exception) throw (Exception) e;
            throw new IOException("lecture");
        }
    }

    // ------------------------------------------------ Écriture

    /**
     * Écrit toutes les sections présentes du snapshot, une à
     * une, chacune validée immédiatement. Une section en
     * échec n'empêche pas les autres.
     */
    public boolean write(CatalogCacheCodec.Snapshot snapshot) {
        boolean allOk = true;
        for (int section = 0;
                section < CatalogCacheCodec.SECTIONS; section++) {
            if (CatalogCacheCodec.sectionCount(snapshot, section)
                    == 0
                    && section
                            != CatalogCacheCodec.SECTION_EPISODES) {
                continue;
            }
            if (!writeSection(snapshot, section)) allOk = false;
        }
        return allOk;
    }

    /**
     * Persiste une section tout de suite (dès qu'elle est
     * chargée, sans attendre les autres) : chunks bornés
     * compressés+chiffrés, fsync, renommage atomique, meta
     * remplacée atomiquement en dernier. Échec journalisé
     * avec tailles ; ancienne génération conservée.
     * Section vide (hors épisodes) : jamais d'écrasement
     * d'un cache utile par du vide.
     */
    public boolean writeSection(
            CatalogCacheCodec.Snapshot snapshot, int section) {
        synchronized (writeLock) {
            return writeSectionLocked(snapshot, section);
        }
    }

    private boolean writeSectionLocked(
            CatalogCacheCodec.Snapshot snapshot, int section) {
        long started = System.currentTimeMillis();
        int count = CatalogCacheCodec.sectionCount(
                snapshot, section);
        long plainChars = 0;
        long fileBytes = 0;
        int chunks = 0;
        List<File> newFiles = new ArrayList<>();
        try {
            if (snapshot == null || snapshot.sourceId == null
                    || snapshot.sourceId.isEmpty()
                    || section < 0
                    || section >= CatalogCacheCodec.SECTIONS) {
                return false;
            }
            if (count == 0
                    && section
                            != CatalogCacheCodec.SECTION_EPISODES) {
                log(CatalogCacheCodec.logLine("ecriture", section,
                        false, 0, 0, 0, 0,
                        System.currentTimeMillis() - started,
                        null) + " raison=vide");
                return false;
            }
            if (!dir.isDirectory() && !dir.mkdirs()
                    && !dir.isDirectory()) {
                throw new IOException("dossier");
            }
            CatalogCacheCodec.Meta existingMeta = readMeta(
                    metaFileFor(snapshot.sourceId),
                    snapshot.sourceId);
            long generation = System.currentTimeMillis() * 1000L
                    + (System.nanoTime() % 1000L);
            if (generation <= 0) generation = -generation + 1;
            if (existingMeta != null
                    && existingMeta.sections[section] != null
                    && generation <= existingMeta
                            .sections[section].generation) {
                // Jamais réécrire par-dessus la génération
                // validée avant le point de validation.
                generation = existingMeta.sections[section]
                        .generation + 1;
            }
            CatalogCacheCodec.SectionEncoder encoder =
                    new CatalogCacheCodec.SectionEncoder(
                            snapshot, section);
            String pendingLine = encoder.nextLine();
            while (pendingLine != null || chunks == 0) {
                if (chunks >= CatalogCacheCodec
                        .MAX_CHUNKS_PER_SECTION) {
                    throw new IOException("trop-de-chunks");
                }
                File chunkFile = chunkFileFor(snapshot.sourceId,
                        section, generation, chunks);
                File tmp = new File(dir, chunkFile.getName()
                        + ".tmp");
                newFiles.add(tmp);
                int chunkEntries = 0;
                int chunkCategories = 0;
                long chunkChars = 0;
                try (BufferedWriter writer =
                             openEncryptedGzip(tmp)) {
                    String header = encoder.headerLine(chunks);
                    writer.write(header);
                    chunkChars += header.length();
                    while (pendingLine != null) {
                        boolean category =
                                pendingLine.charAt(0) == 'C';
                        if (chunkEntries + chunkCategories > 0
                                && (chunkEntries >= CatalogCacheCodec
                                        .MAX_CHUNK_ENTRIES
                                        || chunkChars
                                                + pendingLine.length()
                                                > CatalogCacheCodec
                                                        .MAX_CHUNK_CHARS)) {
                            break;
                        }
                        writer.write(pendingLine);
                        chunkChars += pendingLine.length();
                        if (category) chunkCategories++;
                        else chunkEntries++;
                        pendingLine = encoder.nextLine();
                    }
                    String end = "ENDCHUNK\t" + chunkEntries
                            + "\t" + chunkCategories + "\n";
                    writer.write(end);
                    chunkChars += end.length();
                }
                plainChars += chunkChars;
                if (plainChars
                        > CatalogCacheCodec.MAX_SECTION_CHARS) {
                    throw new IOException("section-trop-grande");
                }
                if (tmp.length() <= IV_BYTES
                        || tmp.length() > MAX_CHUNK_FILE_BYTES) {
                    throw new IOException("chunk-trop-grand");
                }
                renameAtomic(tmp, chunkFile);
                newFiles.remove(tmp);
                newFiles.add(chunkFile);
                fileBytes += chunkFile.length();
                chunks++;
                if (pendingLine == null) break;
            }
            // Point de validation : meta atomique en dernier.
            CatalogCacheCodec.Meta meta = existingMeta;
            if (meta == null) {
                meta = new CatalogCacheCodec.Meta();
                meta.sourceId = snapshot.sourceId;
            }
            CatalogCacheCodec.SectionMeta sectionMeta =
                    new CatalogCacheCodec.SectionMeta();
            sectionMeta.section = section;
            sectionMeta.generation = generation;
            sectionMeta.count = encoder.count;
            sectionMeta.categories = encoder.categories;
            sectionMeta.chunks = chunks;
            sectionMeta.plainChars = plainChars;
            sectionMeta.fileBytes = fileBytes;
            sectionMeta.complete = encoder.count >= count
                    && (section
                            == CatalogCacheCodec.SECTION_FILMS
                    ? snapshot.vodComplete
                    : section == CatalogCacheCodec.SECTION_SERIES
                            ? snapshot.seriesComplete
                            : count > 0);
            sectionMeta.savedAtMs = snapshot.savedAtMs > 0
                    ? snapshot.savedAtMs
                    : System.currentTimeMillis();
            meta.sections[section] = sectionMeta;
            meta.savedAtMs = Math.max(meta.savedAtMs,
                    sectionMeta.savedAtMs);
            writeMeta(snapshot.sourceId, meta);
            // Validée : ancienne génération de cette section
            // et temporaires orphelins nettoyés (borné).
            cleanupSection(snapshot.sourceId, section, generation);
            log(CatalogCacheCodec.logLine("ecriture", section, true,
                    encoder.count, plainChars, fileBytes, chunks,
                    System.currentTimeMillis() - started, null));
            return true;
        } catch (Throwable e) {
            for (File file : newFiles) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            log(CatalogCacheCodec.logLine("ecriture", section,
                    false, count, plainChars, fileBytes, chunks,
                    System.currentTimeMillis() - started, e));
            return false;
        }
    }

    private void writeMeta(String sourceId,
                           CatalogCacheCodec.Meta meta)
            throws Exception {
        File metaFile = metaFileFor(sourceId);
        File tmp = new File(dir, metaFile.getName() + ".tmp");
        try (BufferedWriter writer = openEncryptedGzip(tmp)) {
            writer.write(CatalogCacheCodec.encodeMeta(meta));
        }
        if (tmp.length() <= IV_BYTES
                || tmp.length() > MAX_META_FILE_BYTES) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("meta");
        }
        renameAtomic(tmp, metaFile);
    }

    /**
     * Ouvre un fichier v2 en écriture : gzip rapide puis
     * chiffrement, IV en tête. La fermeture du writer écrit
     * trailer gzip + tag GCM, puis fsync du fichier avant
     * retour (avant renommage atomique par l'appelant) —
     * sortir de l'app juste après ne perd pas la section.
     */
    private BufferedWriter openEncryptedGzip(File tmp)
            throws Exception {
        final FileOutputStream raw = new FileOutputStream(tmp);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            raw.write(cipher.getIV());
            // Fermeture sans fermer le fichier : fsync après
            // écriture complète (tag GCM inclus), puis close.
            OutputStream shielded = new FilterOutputStream(raw) {
                @Override
                public void close() throws IOException {
                    flush();
                }
            };
            CipherOutputStream encrypted =
                    new CipherOutputStream(shielded, cipher);
            GZIPOutputStream gzip = new GZIPOutputStream(
                    encrypted, 65536) {
                {
                    def.setLevel(Deflater.BEST_SPEED);
                }
            };
            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(gzip,
                            StandardCharsets.UTF_8), 32768);
            return new BufferedWriter(writer) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        try {
                            raw.getFD().sync();
                        } finally {
                            raw.close();
                        }
                    }
                }
            };
        } catch (Throwable e) {
            try {
                raw.close();
            } catch (Throwable ignored) {
            }
            if (e instanceof Exception) throw (Exception) e;
            throw new IOException("ecriture");
        }
    }

    /** Renommage atomique même dossier + fsync du dossier. */
    private void renameAtomic(File tmp, File target)
            throws IOException {
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("renommage");
        }
        syncDirectory();
    }

    private void syncDirectory() {
        FileDescriptor fd = null;
        try {
            fd = Os.open(dir.getAbsolutePath(),
                    OsConstants.O_RDONLY, 0);
            Os.fsync(fd);
        } catch (Throwable ignored) {
            // Best-effort : le fsync fichier + renommage
            // atomique restent la garantie principale.
        } finally {
            if (fd != null) {
                try {
                    Os.close(fd);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Supprime les anciennes générations d'une section et
     *  ses temporaires, garde la génération validée. */
    private void cleanupSection(String sourceId, int section,
                                long keepGeneration) {
        try {
            String prefix = hashFor(sourceId) + "-"
                    + CatalogCacheCodec.SECTION_NAMES[section]
                    + "-";
            String keepPrefix = prefix + keepGeneration + "-";
            File[] files = dir.listFiles();
            if (files == null) return;
            for (File file : files) {
                String name = file.getName();
                if (name.startsWith(prefix)
                        && !name.startsWith(keepPrefix)) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Efface tout le cache d'une source supprimée (v2 + v1). */
    public void remove(String sourceId) {
        synchronized (writeLock) {
            removeLocked(sourceId);
        }
    }

    private void removeLocked(String sourceId) {
        try {
            String prefix = hashFor(sourceId);
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    String name = file.getName();
                    if (name.equals(prefix + ".enc")
                            || name.startsWith(prefix + "-")) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
