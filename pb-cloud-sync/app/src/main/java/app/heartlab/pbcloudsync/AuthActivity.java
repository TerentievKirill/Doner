package app.heartlab.pbcloudsync;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AuthActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TokenStore store;
    private EditText email, password;
    private TextView status;
    private Button find, verify, logout;
    private boolean busy;
    private interface Task { void run() throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store = new TokenStore(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        TextView title = new TextView(this);
        title.setTextSize(25);
        title.setText("PocketBook Cloud");
        content.addView(title);
        status = new TextView(this);
        content.addView(status);
        email = new EditText(this);
        email.setHint("Email");
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setSingleLine(true);
        content.addView(email);
        password = new EditText(this);
        password.setHint("Пароль");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        password.setSingleLine(true);
        content.addView(password);
        find = new Button(this);
        find.setText("Найти аккаунт и войти");
        content.addView(find);
        find.setOnClickListener(v -> {
            String address = email.getText().toString().trim();
            if (address.isEmpty() || password.length() == 0) {
                status.setText("Введите email и пароль"); return;
            }
            task("Поиск провайдеров…", () -> {
                List<CloudAuth.Provider> providers = CloudAuth.providers(address);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    String[] labels = new String[providers.size()];
                    for (int i = 0; i < labels.length; i++) labels[i] = providers.get(i).toString();
                    new AlertDialog.Builder(this).setTitle("Выберите магазин")
                            .setItems(labels, (dialog, index) -> login(address, providers.get(index)))
                            .setNegativeButton("Отмена", null).show();
                });
            });
        });
        verify = new Button(this);
        verify.setText("Проверить соединение");
        content.addView(verify);
        verify.setOnClickListener(v -> task("Проверка…", () -> {
            JSONObject session = store.read();
            if (session == null) throw new java.io.IOException("Сначала войдите");
            String access = session.getString("access_token");
            String refresh = session.getString("refresh_token");
            boolean renewed = false;
            if (session.optLong("expires_at") <= System.currentTimeMillis() + 60000L) {
                JSONObject tokens = CloudAuth.renew(session.getString("refresh_token"));
                store.save(tokens, session.getString("email"));
                access = tokens.getString("access_token");
                refresh = tokens.getString("refresh_token");
                renewed = true;
            }
            try { CloudAuth.verify(access); }
            catch (CloudAuth.ApiException e) {
                if (e.status != 401 || renewed) throw e;
                JSONObject tokens = CloudAuth.renew(refresh);
                store.save(tokens, session.getString("email"));
                CloudAuth.verify(tokens.getString("access_token"));
            }
            show("Подключение подтверждено");
        }));
        logout = new Button(this);
        logout.setText("Удалить сессию с телефона");
        content.addView(logout);
        logout.setOnClickListener(v -> {
            store.clear();
            status.setText("Вы не вошли");
            updateButtons();
        });
        try {
            JSONObject session = store.read();
            status.setText(session == null ? "Вы не вошли" : "Сессия сохранена: " + session.optString("email"));
        } catch (Exception e) { status.setText("Не удалось прочитать сессию. Удалите её и войдите снова."); }
        updateButtons();
    }
    private void login(String address, CloudAuth.Provider provider) {
        String pass = password.getText().toString();
        password.setText("");
        if (pass.isEmpty()) { status.setText("Введите пароль снова"); return; }
        task("Вход…", () -> {
            JSONObject tokens = CloudAuth.login(address, pass, provider);
            CloudAuth.verify(tokens.getString("access_token"));
            store.save(tokens, address);
            show("Вход подтверждён: " + address);
        });
    }
    private void show(String message) {
        runOnUiThread(() -> { if (!isDestroyed()) status.setText(message); });
    }
    private void task(String progress, Task operation) {
        if (busy) return;
        busy = true;
        status.setText(progress);
        updateButtons();
        executor.execute(() -> {
            try { operation.run(); }
            catch (CloudAuth.ApiException e) { show(e.getMessage()); }
            catch (java.io.IOException e) {
                // Never show URLs, response bodies, or credential-bearing errors.
                show("Запрос не выполнен: " + (e.getClass() == java.io.IOException.class && e.getMessage() != null && e.getMessage().matches("^[А-Яа-яЁё].*") ? e.getMessage() : e.getClass().getSimpleName()));
            }
            catch (Exception e) { show("Ошибка: " + e.getClass().getSimpleName()); }
            finally { runOnUiThread(() -> { if (!isDestroyed()) { busy = false; updateButtons(); } }); }
        });
    }
    private void updateButtons() {
        find.setEnabled(!busy);
        verify.setEnabled(!busy);
        logout.setEnabled(!busy);
        email.setEnabled(!busy);
        password.setEnabled(!busy);
    }
    @Override protected void onDestroy() {
        password.setText("");
        executor.shutdownNow();
        super.onDestroy();
    }
}
