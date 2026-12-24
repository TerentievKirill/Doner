package app.heartlab.pbcloudsync;

import android.app.Activity;
import android.app.job.JobScheduler;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import java.text.DateFormat;
import java.util.Date;

public final class MainActivity extends Activity {
    private TextView storage, battery, result;
    private Button permission, scan;
    private Switch automatic,wifi;
    private boolean refreshing;
    private SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (p, key) -> runOnUiThread(this::refresh);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = ScanJob.prefs(this);
        if(!prefs.getBoolean("upload_v3_optin",false)){prefs.edit().putBoolean("automatic",false).putBoolean("upload_v3_optin",true).commit();ScanJob.cancel(this);}
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        scroll.addView(content);
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        TextView title = new TextView(this);
        title.setText("BookFerry");
        title.setTextSize(28);
        content.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("Версия 0.3.1 · Книги из Download в PocketBook Cloud. Исходные файлы не удаляются.");
        content.addView(subtitle);
        button(content, "Аккаунт PocketBook Cloud", v -> startActivity(new Intent(this, AuthActivity.class)));
        storage = new TextView(this);
        content.addView(storage);
        permission = button(content, "Разрешить доступ к файлам", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (android.content.ActivityNotFoundException e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        });
        battery = new TextView(this);
        content.addView(battery);
        button(content, "Настройки батареи", v -> {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (android.content.ActivityNotFoundException e) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }
        });
        automatic = new Switch(this);
        automatic.setText("Автозагрузка книг (примерно каждые 15 минут)");
        automatic.setOnCheckedChangeListener((view, enabled) -> {
            if (refreshing) return;
            if (enabled && !hasAccount()) { Toast.makeText(this,"Войдите в PocketBook Cloud",Toast.LENGTH_SHORT).show();refresh();return; }
            prefs.edit().putBoolean("automatic",enabled).apply();
            if (enabled && !ScanJob.schedule(this)) {
                prefs.edit().putBoolean("automatic",false).apply();
                Toast.makeText(this, "Не удалось запланировать задачу", Toast.LENGTH_SHORT).show();
                refresh();
                return;
            }
            if (!enabled) ScanJob.cancel(this);
            prefs.edit().putBoolean("automatic", enabled).apply();
        });
        content.addView(automatic);
        wifi=new Switch(this);wifi.setText("Только Wi-Fi / безлимитная сеть");
        wifi.setOnCheckedChangeListener((v,on)->{if(refreshing)return;prefs.edit().putBoolean("wifi_only",on).apply();if(prefs.getBoolean("automatic",false)){ScanJob.cancel(this);ScanJob.schedule(this);}});content.addView(wifi);
        button(content,"Синхронизировать сейчас",v->{
            if(!hasAccount()){Toast.makeText(this,"Сначала войдите в облако",Toast.LENGTH_SHORT).show();return;}
            new android.app.AlertDialog.Builder(this).setTitle("Отправить книги?")
                .setMessage("Все новые книжные файлы из Download, включая подпапки и PDF, будут отправлены в ваш PocketBook Cloud. Исходники останутся на телефоне.")
                .setPositiveButton("Отправить",(d,n)->Toast.makeText(this,ScanJob.syncNow(this)?"Синхронизация запланирована":"Не удалось запланировать",Toast.LENGTH_SHORT).show()).setNegativeButton("Отмена",null).show();
        });
        scan = button(content, "Проверить папку сейчас", v -> {
            if (ScanJob.scanNow(this)) Toast.makeText(this, "Сканирование запущено", Toast.LENGTH_SHORT).show();
            else Toast.makeText(this, "Не удалось запустить сканирование", Toast.LENGTH_SHORT).show();
        });
        result = new TextView(this);
        result.setTextIsSelectable(true);
        content.addView(result);
    }

    private Button button(LinearLayout parent, String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(click);
        parent.addView(b);
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(listener);
        if (prefs.getBoolean("automatic", false) && Environment.isExternalStorageManager()) ScanJob.schedule(this);
        refresh();
    }

    @Override protected void onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }

    private boolean hasAccount(){try{org.json.JSONObject t=new TokenStore(this).read();return t!=null&&!t.optString("account").isEmpty();}catch(Exception e){return false;}}
    private void refresh() {
        boolean allowed = Environment.isExternalStorageManager();
        boolean unrestricted = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        storage.setText("Доступ к Download: " + (allowed ? "разрешён" : "не разрешён"));
        battery.setText("Исключение из Doze: " + (unrestricted ? "да" : "нет (необязательно)"));
        permission.setEnabled(!allowed);
        automatic.setEnabled(allowed&&hasAccount());
        scan.setEnabled(allowed);
        refreshing = true;
        automatic.setChecked(prefs.getBoolean("automatic", false) && allowed
);
        wifi.setChecked(prefs.getBoolean("wifi_only",true));
        refreshing = false;
        long last = prefs.getLong("last_scan", 0);
        StringBuilder s = new StringBuilder();
        if (last > 0) {
            s.append("Последнее сканирование: ").append(DateFormat.getDateTimeInstance().format(new Date(last)))
                    .append("\nНайдено книг: ").append(prefs.getInt("count", 0))
                    .append("\nНедоступных папок: ").append(prefs.getInt("inaccessible", 0)).append("\n\n");
            try {
                JSONArray sample = new JSONArray(prefs.getString("sample", "[]"));
                for (int i = 0; i < sample.length(); i++) s.append(sample.getString(i)).append('\n');
                if (prefs.getInt("count",0) > sample.length()) s.append("…");
            } catch (Exception ignored) {}
        } else s.append("Сканирование ещё не выполнялось.");
        if(prefs.getLong("last_sync",0)>0)s.append("\nСинхронизация: ").append(DateFormat.getDateTimeInstance().format(new Date(prefs.getLong("last_sync",0)))).append("\nПередано: ").append(prefs.getInt("uploaded",0)).append(" · уже в облаке/истории: ").append(prefs.getInt("skipped",0)).append(" · обработка: ").append(prefs.getInt("pending",0)).append(" · осталось: ").append(prefs.getInt("remaining",0)).append(" · ошибок: ").append(prefs.getInt("failed",0)).append("\n").append(prefs.getString("sync_problem",""));
        String error = prefs.getString("error", "");
        if (!error.isEmpty()) s.append("\nОшибка: ").append(error);
        result.setText(s);
    }
}
