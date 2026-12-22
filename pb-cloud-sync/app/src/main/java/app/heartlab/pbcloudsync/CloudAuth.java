package app.heartlab.pbcloudsync;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;

final class CloudAuth {
    // v2 endpoints are documented; password request fields are based on
    // the older public client contract and still need live validation.
    private static final String BASE = "https://cloud.pocketbook.com/api/v2.0/";
    static final class ApiException extends IOException {
        final int status;
        ApiException(int status, int code, String stage) {
            super(stage + ": HTTP " + status + (code >= 0 ? ", PB code " + code : ""));
            this.status = status;
        }
    }
    static final class Provider {
        final String alias, shop, name;
        Provider(JSONObject p) {
            alias = p.optString("alias", p.optString("provider_alias", ""));
            shop = p.optString("shop_id", "");
            name = p.optString("name", alias);
        }
        @Override public String toString() { return name + (shop.isEmpty() ? "" : " (" + shop + ")"); }
    }

    private static String enc(String s) throws java.io.UnsupportedEncodingException { return URLEncoder.encode(s, "UTF-8"); }

    private static JSONObject request(String method, String path, JSONObject body, String token) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) new URL(BASE + path).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestMethod(method);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Accept-Language", "ru");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try (java.io.OutputStream out = c.getOutputStream()) { out.write(bytes); }
            }
            int status = c.getResponseCode();
            InputStream raw = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            if (raw != null) try (InputStream in = raw) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) != -1) {
                    if (buffer.size() + n > 1024 * 1024) throw new IOException("Слишком большой ответ API");
                    buffer.write(b, 0, n);
                }
            }
            JSONObject json;
            try { json = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8)); }
            catch (Exception e) { json = new JSONObject(); }
            String stage = path.split("\\?", 2)[0];
            if (status < 200 || status >= 300 || json.optInt("error_code", 0) != 0)
                throw new ApiException(status, json.optInt("error_code", -1), stage);
            return json;
        } finally { c.disconnect(); }
    }

    static List<Provider> providers(String email) throws Exception {
        JSONObject result = request("GET", "auth/login?username=" + enc(email), null, null);
        JSONArray rows = result.optJSONArray("providers");
        if (rows == null) rows = result.optJSONArray("auth-providers");
        List<Provider> list = new ArrayList<>();
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            Provider p = new Provider(row);
            if (p.alias.matches("[A-Za-z0-9_-]+")) list.add(p);
        }
        if (list.isEmpty()) throw new IOException("API не вернул доступных провайдеров");
        return list;
    }

    static JSONObject login(String email, String password, Provider p) throws Exception {
        JSONObject body = new JSONObject().put("username", email).put("password", password)
                .put("grant_type", "password");
        if (!p.shop.isEmpty()) body.put("shop_id", p.shop);
        JSONObject tokens = request("POST", "auth/login/" + p.alias, body, null);
        validate(tokens);
        return tokens;
    }

    static JSONObject renew(String refresh) throws Exception {
        JSONObject tokens = request("POST", "auth/renew-token",
                new JSONObject().put("refresh_token", refresh), null);
        if (!tokens.has("refresh_token")) tokens.put("refresh_token", refresh);
        validate(tokens);
        return tokens;
    }

    static void validate(JSONObject tokens) throws Exception {
        if (tokens.optString("access_token", "").isEmpty() || tokens.optString("refresh_token", "").isEmpty())
            throw new IOException("API не вернул пару токенов. Возможно, требуется дополнительный этап входа.");
    }

    static void verify(String access) throws Exception {
        JSONObject user = request("GET", "user", null, access);
        if (user.length() == 0) throw new IOException("API не вернул профиль пользователя");
    }
}
