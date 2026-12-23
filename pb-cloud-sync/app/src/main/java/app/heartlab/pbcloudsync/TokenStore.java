package app.heartlab.pbcloudsync;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class TokenStore {
    private static final String KEY = "pb-cloud-session-v1";
    private final SharedPreferences prefs;
    TokenStore(Context c) { prefs = c.getSharedPreferences("cloud_session", Context.MODE_PRIVATE); }
    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) return (SecretKey)store.getKey(KEY, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
    void save(JSONObject tokens, String email, String account) throws Exception { synchronized(TokenStore.class){
        savePayload(tokens,email,account,java.util.UUID.randomUUID().toString());
    }}
    private void savePayload(JSONObject tokens,String email,String account,String sessionId) throws Exception {
        JSONObject payload = new JSONObject()
                .put("access_token", tokens.getString("access_token"))
                .put("refresh_token", tokens.getString("refresh_token"))
                .put("email", email).put("account",account).put("session_id",sessionId)
                .put("expires_at", System.currentTimeMillis() + 1000L * Math.max(0, tokens.optLong("expires_in", 0)));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = cipher.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8));
        if (!prefs.edit().putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("payload", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
            throw new java.io.IOException("Не удалось сохранить сессию");
    }
    JSONObject read() throws Exception { synchronized(TokenStore.class){
        String payload = prefs.getString("payload", null);
        if (payload == null) return null;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
                Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
        return new JSONObject(new String(cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP)), StandardCharsets.UTF_8));
    }
    }
    boolean current(String id) throws Exception { synchronized(TokenStore.class){ JSONObject s=read();return s!=null&&id.equals(s.optString("session_id")); }}
    JSONObject replace(JSONObject tokens,JSONObject previous) throws Exception { synchronized(TokenStore.class){
        if(!current(previous.getString("session_id"))) throw new java.io.IOException("Аккаунт изменился");
        savePayload(tokens,previous.getString("email"),previous.getString("account"),previous.getString("session_id"));return read();
    }}
    void clear() { synchronized(TokenStore.class){prefs.edit().clear().commit();} }
}
