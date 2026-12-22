package be.donbonbon.tv;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.CipherOutputStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Cache catalogue local chiffré (1.6.7 / 1.7.4) : un fichier par
 * source dans le stockage interne, AES-GCM avec clé Android
 * Keystore (même principe que les sources, clé dédiée). Les URL
 * de flux — qui peuvent contenir des identifiants — ne sont
 * jamais écrites en clair. Taille bornée ; tout échec est
 * silencieux (le chargement réseau reste la référence).
 *
 * Appeler read/write hors du fil UI (déchiffrement + parsing).
 */
public final class CatalogCache {

    private static final String KEY_ALIAS = "donbonbon_catalog_key";
    private static final int IV_BYTES = 12;
    /** Borne du fichier chiffré accepté/écrit. */
    private static final long MAX_FILE_BYTES =
            CatalogCacheCodec.MAX_CHARS + 1024L * 1024;

    private final File dir;

    public CatalogCache(Context ctx) {
        dir = new File(ctx.getFilesDir(), "catalog-cache");
    }

    private File fileFor(String sourceId) {
        String name;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    String.valueOf(sourceId)
                            .getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format(
                        java.util.Locale.ROOT, "%02x", b));
            }
            name = sb.toString();
        } catch (Exception e) {
            name = String.valueOf(String.valueOf(sourceId).hashCode());
        }
        return new File(dir, name + ".enc");
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            java.security.KeyStore.Entry entry =
                    ks.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry)
                        .getSecretKey();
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
        return gen.generateKey();
    }

    /** Catalogue local de la source, ou null (absent/corrompu/
     *  autre source/démesuré). */
    public CatalogCacheCodec.Snapshot read(String sourceId) {
        File file = fileFor(sourceId);
        try {
            if (!file.isFile() || file.length() <= IV_BYTES
                    || file.length() > MAX_FILE_BYTES) return null;
            byte[] iv = new byte[IV_BYTES];
            try (FileInputStream raw = new FileInputStream(file)) {
                int off = 0;
                while (off < IV_BYTES) {
                    int n = raw.read(iv, off, IV_BYTES - off);
                    if (n < 0) return null;
                    off += n;
                }
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                        new GCMParameterSpec(128, iv));
                // Décodage en flux ligne par ligne (1.6.12) :
                // plus de texte entier + découpage en mémoire au
                // démarrage (pic suspect du crash smartphone).
                try (CipherInputStream in =
                             new CipherInputStream(raw, cipher);
                     java.io.BufferedReader reader =
                             new java.io.BufferedReader(
                                     new java.io.InputStreamReader(
                                             in, StandardCharsets.UTF_8),
                                     32768)) {
                    return CatalogCacheCodec.decodeStream(reader, sourceId);
                }
            }
        } catch (Throwable e) {
            // Corrompu, clé invalide, mémoire : cache ignoré,
            // chargement réseau bloquant, jamais un crash.
            return null;
        }
    }

    /** Écrit le catalogue chiffré (best-effort, borné).
     *  Seulement un catalogue complet (Films et Séries terminés) :
     *  un chargement partiel ou en échec n'écrase jamais le
     *  dernier cache complet connu. */
    public void write(CatalogCacheCodec.Snapshot snapshot) {
        if (snapshot == null || snapshot.sourceId == null
                || snapshot.sourceId.isEmpty()) return;
        if (!snapshot.vodComplete || !snapshot.seriesComplete) return;
        if (snapshot.live.isEmpty() && snapshot.vod.isEmpty()
                && snapshot.series.isEmpty()) return;
        try {
            String text = CatalogCacheCodec.encode(snapshot);
            if (text.length() > CatalogCacheCodec.MAX_CHARS) return;
            if (!dir.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            File file = fileFor(snapshot.sourceId);
            File tmp = new File(dir, file.getName() + ".tmp");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            try (FileOutputStream raw = new FileOutputStream(tmp)) {
                raw.write(iv);
                try (CipherOutputStream out =
                             new CipherOutputStream(raw, cipher)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
            }
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Throwable ignored) {
            // Cache best-effort : jamais bloquer le chargement.
        }
    }

    /** Efface le cache d'une source supprimée. */
    public void remove(String sourceId) {
        try {
            //noinspection ResultOfMethodCallIgnored
            fileFor(sourceId).delete();
        } catch (Exception ignored) {
        }
    }
}
