package com.sandboxol.blockmango;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Device-local account storage for standalone builds.
 *
 * This does not create online accounts or sync accounts across devices.
 * Passwords are never stored in plaintext; only salted PBKDF2 hashes are stored.
 */
public final class LocalAccountStore {
    private static final String PREFS = "standalone_accounts_v1";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_SALT = "password_salt";
    private static final String KEY_HASH = "password_hash";
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    private static final int ITERATIONS = 120000;

    private LocalAccountStore() {}

    public static final class Result {
        public final boolean success;
        public final String message;
        public final String username;

        private Result(boolean success, String message, String username) {
            this.success = success;
            this.message = message;
            this.username = username;
        }

        static Result ok(String username) {
            return new Result(true, "OK", username);
        }

        static Result error(String message) {
            return new Result(false, message, null);
        }
    }

    /** Creates the single local profile on this device. */
    public static synchronized Result register(Context context, String username, char[] password) {
        if (context == null || password == null) return Result.error("Invalid input.");
        String displayName = username == null ? "" : username.trim();
        if (displayName.length() < 3 || displayName.length() > 24) {
            clear(password);
            return Result.error("Username must be 3–24 characters.");
        }
        if (!displayName.matches("[A-Za-z0-9_]+")) {
            clear(password);
            return Result.error("Use only letters, numbers, and underscore.");
        }
        if (password.length < 8 || password.length > 128) {
            clear(password);
            return Result.error("Password must be 8–128 characters.");
        }

        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.contains(KEY_HASH)) {
            clear(password);
            return Result.error("A local account already exists on this device.");
        }

        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] hash;
        try {
            hash = derive(password, salt);
        } catch (Exception e) {
            clear(password);
            return Result.error("Secure password storage is unavailable on this device.");
        } finally {
            clear(password);
        }

        boolean saved = prefs.edit()
                .putString(KEY_USERNAME, displayName)
                .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .commit();
        return saved ? Result.ok(displayName) : Result.error("Could not save the local account.");
    }

    /** Authenticates against this device's local profile. */
    public static synchronized Result login(Context context, String username, char[] password) {
        if (context == null || password == null) return Result.error("Invalid input.");
        String requested = username == null ? "" : username.trim();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String savedName = prefs.getString(KEY_USERNAME, null);
        String saltText = prefs.getString(KEY_SALT, null);
        String hashText = prefs.getString(KEY_HASH, null);
        if (savedName == null || saltText == null || hashText == null) {
            clear(password);
            return Result.error("No local account yet. Register first.");
        }
        if (!savedName.toLowerCase(Locale.ROOT).equals(requested.toLowerCase(Locale.ROOT))) {
            clear(password);
            return Result.error("Incorrect username or password.");
        }

        try {
            byte[] salt = Base64.decode(saltText, Base64.NO_WRAP);
            byte[] expected = Base64.decode(hashText, Base64.NO_WRAP);
            byte[] actual = derive(password, salt);
            boolean matches = MessageDigest.isEqual(expected, actual);
            clear(password);
            return matches ? Result.ok(savedName) : Result.error("Incorrect username or password.");
        } catch (Exception e) {
            clear(password);
            return Result.error("Could not verify the local account.");
        }
    }

    public static String getRegisteredUsername(Context context) {
        if (context == null) return null;
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_USERNAME, null);
    }

    public static boolean hasAccount(Context context) {
        return getRegisteredUsername(context) != null;
    }

    private static byte[] derive(char[] password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static void clear(char[] password) {
        if (password == null) return;
        for (int i = 0; i < password.length; i++) password[i] = '\\0';
    }
}
