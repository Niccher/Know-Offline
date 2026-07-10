package com.niccher.knowoffline;

/**
 * Provides the Hugging Face token to the rest of the app.
 *
 * The real token value is NEVER written in this file or any other .java
 * file. It's injected at build time from local.properties (which is
 * git-ignored) into BuildConfig.HF_TOKEN — see the gradle snippet below.
 *
 * Note on Android specifically: even with this pattern, a determined
 * attacker can decompile your APK and pull the token out of BuildConfig,
 * since it ends up as a plain string constant in the compiled bytecode.
 * That's an acceptable tradeoff for a personal/offline tool you're not
 * distributing widely, but if you ever publish this app, don't ship your
 * own HF token in it — instead have each user paste their own token into
 * an in-app settings screen (stored via EncryptedSharedPreferences), or
 * proxy downloads through a backend you control.
 */
public class TokenConfig {

    public static String getHfToken() {
        String token = BuildConfig.HF_TOKEN;
        if (token == null || token.isEmpty() || token.equals("null")) {
            throw new IllegalStateException(
                "HF_TOKEN is not set. Add hf.token=hf_xxxxx to local.properties "
                + "(see app/build.gradle for how it's wired up), then rebuild.");
        }
        return token;
    }
}
