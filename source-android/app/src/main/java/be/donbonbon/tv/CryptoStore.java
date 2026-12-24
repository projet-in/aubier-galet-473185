package be.donbonbon.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stockage local chiffré des données sensibles (sources, identifiants Xtream).
 * Clé AES-GCM générée et conservée dans Android Keystore : elle ne quitte
 * jamais l'appareil. Aucune donnée n'est envoyée à un serveur propre à l'app.
 */
public final class CryptoStore {

    private static final String KEY_ALIAS = "donbonbon_tv_key";
    private static final String PREFS = "donbonbon_secure";

    private final SharedPreferences prefs;

    public CryptoStore(Context ctx) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            java.security.KeyStore.Entry entry =
                    ks.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
            ks.deleteEntry(KEY_ALIAS);
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }

    /**
     * Écriture chiffrée asynchrone (apply). Retourne false
     * si le chiffrement a échoué (mémoire, Keystore) :
     * l'appelant ne doit pas croire la donnée persistée.
     * Ne jamais journaliser le contenu.
     */
    public boolean putEncrypted(String key, String plain) {
        String stored = encrypt(plain);
        if (stored == null) return false;
        try {
            prefs.edit().putString(key, stored).apply();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Écriture chiffrée synchrone et confirmée (commit,
     * API SharedPreferences d'origine, aucune API récente :
     * boîtiers anciens/lents type Z8 Pro / Z+ Neo / Z10 SE).
     * SharedPreferences écrit un fichier temporaire puis le
     * renomme : pas de fichier tronqué si le processus meurt
     * pendant l'écriture, et le retour dit si c'est sur
     * disque. Réservée aux favoris (action utilisateur ou
     * ajout en masse unique), pas aux écritures fréquentes.
     */
    public boolean putEncryptedSync(String key, String plain) {
        String stored = encrypt(plain);
        if (stored == null) return false;
        try {
            return prefs.edit().putString(key, stored).commit();
        } catch (Throwable e) {
            return false;
        }
    }

    private String encrypt(String plain) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] enc = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(enc, Base64.NO_WRAP);
        } catch (Throwable e) {
            return null;
        }
    }

    public String getEncrypted(String key, String fallback) {
        String value = getEncryptedChecked(key);
        return value == null || value.isEmpty() ? fallback : value;
    }

    /**
     * Lecture distinguant absent et illisible (correctif
     * favoris post-1.6.43) : "" = aucune valeur stockée,
     * null = valeur présente mais indéchiffrable/illisible
     * (Keystore, mémoire, stockage corrompu). Confondre les
     * deux faisait passer un échec de lecture pour « zéro
     * favori », puis l'écriture suivante écrasait tout.
     */
    /**
     * Valeur brute stockée ("" = absent, null = illisible),
     * sans déchiffrement : comparer deux bruts dit si une
     * autre instance a écrit entre-temps, sans payer
     * déchiffrement + parse d'un gros JSON favoris à chaque
     * bascule/reprise sur boîtier lent.
     */
    public String rawEncrypted(String key) {
        try {
            String stored = prefs.getString(key, null);
            return stored == null ? "" : stored;
        } catch (Throwable e) {
            return null;
        }
    }

    public String getEncryptedChecked(String key) {
        String stored;
        try {
            stored = prefs.getString(key, null);
        } catch (Throwable e) {
            return null;
        }
        if (stored == null) return "";
        try {
            String[] parts = stored.split(":", 2);
            if (parts.length < 2) return null;
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] enc = Base64.decode(parts[1], Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(enc), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return null;
        }
    }

    public void remove(String key) {
        prefs.edit().remove(key).apply();
    }
}
