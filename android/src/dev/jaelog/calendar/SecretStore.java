package dev.jaelog.calendar;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Stores a user/password pair encrypted with a non-exportable Android Keystore key. */
final class SecretStore {

  private static final String PREFS = "secrets";
  private static final String KEY_ALIAS = "musecalendar_credentials";
  private static final String TRANSFORM = "AES/GCM/NoPadding";

  private SecretStore() {}

  private static SharedPreferences prefs(Context ctx) {
    return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
  }

  static boolean has(Context ctx, String name) {
    return prefs(ctx).contains(name);
  }

  static void clear(Context ctx, String name) {
    prefs(ctx).edit().remove(name).apply();
  }

  static void save(Context ctx, String name, String user, String password) throws Exception {
    Cipher cipher = Cipher.getInstance(TRANSFORM);
    cipher.init(Cipher.ENCRYPT_MODE, key());
    byte[] data = cipher.doFinal((user + "\n" + password).getBytes(StandardCharsets.UTF_8));
    Base64.Encoder b64 = Base64.getEncoder();
    prefs(ctx).edit()
        .putString(name, b64.encodeToString(cipher.getIV()) + ":" + b64.encodeToString(data))
        .apply();
  }

  /** Returns {user, password}, or null when nothing readable is stored. */
  static String[] load(Context ctx, String name) {
    String raw = prefs(ctx).getString(name, null);
    if (raw == null) return null;
    try {
      String[] parts = raw.split(":", 2);
      Cipher cipher = Cipher.getInstance(TRANSFORM);
      cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(parts[0])));
      String plain = new String(cipher.doFinal(Base64.getDecoder().decode(parts[1])), StandardCharsets.UTF_8);
      String[] pair = plain.split("\n", 2);
      return pair.length == 2 ? pair : null;
    } catch (Exception e) {
      return null;
    }
  }

  private static SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    SecretKey existing = (SecretKey) ks.getKey(KEY_ALIAS, null);
    if (existing != null) return existing;
    KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    gen.init(new KeyGenParameterSpec.Builder(
        KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build());
    return gen.generateKey();
  }
}
