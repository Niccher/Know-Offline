package com.niccher.knowoffline;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Provides the Hugging Face access token to the app.
 *
 * <p>Lookup priority:
 * <ol>
 *   <li>User-supplied token saved in Settings (encrypted at rest using Android Keystore AES-GCM
 *       in a dedicated {@code KnowOfflineSecrets} preference file excluded from Android Auto-Backup).</li>
 *   <li>Developer build-time fallback {@code BuildConfig.HF_TOKEN} injected from {@code local.properties}
 *       in debug builds (intentionally blank in release builds).</li>
 *   <li>Empty string {@code ""} so ungated models can still be resolved/downloaded without auth.</li>
 * </ol></p>
 */
public class TokenConfig {

    private static final String TAG = "TokenConfig";
    public static final String SECRETS_PREFS_NAME = "KnowOfflineSecrets";
    private static final String KEY_HF_TOKEN_ENC = "hf_token_aes_gcm";
    private static final String KEY_HF_TOKEN_IV  = "hf_token_iv";
    private static final String KEYSTORE_ALIAS   = "KnowOfflineHfTokenKey";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION   = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS        = 128;

    /**
     * Returns the effective Hugging Face token, or {@code ""} if none is configured.
     */
    public static String getHfToken(Context context) {
        String userToken = loadUserToken(context);
        if (userToken != null && !userToken.isEmpty()) {
            return userToken;
        }
        String buildToken = BuildConfig.HF_TOKEN;
        if (buildToken != null && !buildToken.isEmpty() && !"null".equals(buildToken)) {
            return buildToken;
        }
        return "";
    }

    /** Returns true if the user has explicitly saved a personal HF token in Settings. */
    public static boolean hasUserToken(Context context) {
        String token = loadUserToken(context);
        return token != null && !token.isEmpty();
    }

    /** Encrypts and persists the user's Hugging Face token using Android Keystore AES-GCM. */
    public static void saveHfToken(Context context, String rawToken) {
        if (context == null) return;
        String trimmed = rawToken != null ? rawToken.trim() : "";
        if (trimmed.isEmpty()) {
            clearHfToken(context);
            return;
        }
        try {
            SecretKey key = getOrCreateSecretKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(trimmed.getBytes(StandardCharsets.UTF_8));

            SharedPreferences prefs = context.getSharedPreferences(SECRETS_PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .putString(KEY_HF_TOKEN_ENC, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(KEY_HF_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                    .apply();
        } catch (Exception e) {
            Log.e(TAG, "Failed to encrypt HF token with Android Keystore", e);
            throw new IllegalStateException("Could not securely store token: " + e.getMessage(), e);
        }
    }

    /** Removes any user-stored Hugging Face token. */
    public static void clearHfToken(Context context) {
        if (context == null) return;
        context.getSharedPreferences(SECRETS_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HF_TOKEN_ENC)
                .remove(KEY_HF_TOKEN_IV)
                .apply();
    }

    private static String loadUserToken(Context context) {
        if (context == null) return null;
        SharedPreferences prefs = context.getSharedPreferences(SECRETS_PREFS_NAME, Context.MODE_PRIVATE);
        String encB64 = prefs.getString(KEY_HF_TOKEN_ENC, null);
        String ivB64  = prefs.getString(KEY_HF_TOKEN_IV, null);
        if (encB64 == null || ivB64 == null) return null;

        try {
            SecretKey key = getOrCreateSecretKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            byte[] iv = Base64.decode(ivB64, Base64.NO_WRAP);
            byte[] encrypted = Base64.decode(encB64, Base64.NO_WRAP);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] decrypted = cipher.doFinal(encrypted);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "Failed to decrypt stored HF token; clearing corrupted entry", e);
            clearHfToken(context);
            return null;
        }
    }

    private static SecretKey getOrCreateSecretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(KEYSTORE_ALIAS)) {
            KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) ks.getEntry(KEYSTORE_ALIAS, null);
            if (entry != null) {
                return entry.getSecretKey();
            }
        }
        KeyGenerator keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        keyGen.init(new KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return keyGen.generateKey();
    }
}
