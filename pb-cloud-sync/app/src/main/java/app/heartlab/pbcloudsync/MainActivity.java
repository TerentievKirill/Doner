package app.heartlab.pbcloudsync;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.job.JobScheduler;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private TextView account,storage,summary,stage,result,battery;
    private Button accountButton,permission,scan,sync,preview;
    private Switch automatic,wifi;
    private boolean refreshing;
    private SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->runOnUiThread(this::refresh);
    @Override public void onCreate(Bundle state){
        super.onCreate(state);prefs=ScanJob.prefs(this);
        if(!prefs.getBoolean("upload_v3_optin",false)){prefs.edit().putBoolean("automatic",false).putBoolean("upload_v3_optin",true).commit();ScanJob.cancel(this);}
        LinearLayout page=Ui.page(this);
        Ui.text(this,page,"BookFerry",32,Ui.INK,true);
        Ui.text(this,page,"Книги с телефона на читалку",16,Ui.MUTED,false);
        LinearLayout profile=Ui.card(this,page);
        Ui.text(this,profile,"PocketBook Cloud",20,Ui.INK,true);
        account=Ui.text(this,profile,"",15,Ui.MUTED,false);
        accountButton=Ui.button(this,profile,"Подключить аккаунт",false,v->startActivity(new Intent(this,AuthActivity.class)));
        LinearLayout source=Ui.card(this,page);
        Ui.text(this,source,"Источник книг",20,Ui.INK,true);
        storage=Ui.text(this,source,"",14,Ui.MUTED,false);
        permission=Ui.button(this,source,"Разрешить доступ к файлам",true,v->{
            try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())));}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
        });
        summary=Ui.text(this,source,"",15,Ui.INK,false);
        Ui.button(this,source,"Папки и форматы",false,v->startActivity(new Intent(this,SettingsActivity.class)));
        LinearLayout operation=Ui.card(this,page);
        Ui.text(this,operation,"Синхронизация",20,Ui.INK,true);
        stage=Ui.text(this,operation,"",15,Ui.MUTED,false);
        sync=Ui.button(this,operation,"Синхронизировать сейчас",true,v->confirmSync());
        scan=Ui.button(this,operation,"Проверить папки (без отправки)",false,v->{
            if(ScanJob.scanNow(this)){Toast.makeText(this,"Ищем книги на телефоне",Toast.LENGTH_SHORT).show();refresh();}
            else Toast.makeText(this,"Не удалось запустить поиск",Toast.LENGTH_SHORT).show();
        });
        result=Ui.text(this,operation,"",15,Ui.INK,false);
        preview=Ui.button(this,operation,"Список найденных файлов",false,v->showPreview());
        LinearLayout settings=Ui.card(this,page);
        Ui.text(this,settings,"Автосинхронизация",20,Ui.INK,true);
        automatic=new Switch(this);automatic.setText("Автоматически отправлять новые книги");settings.addView(automatic);
        automatic.setOnCheckedChangeListener((v,on)->{
            if(refreshing)return;
            if(on&&!ready()){Toast.makeText(this,"Сначала подключите аккаунт и разрешите доступ",Toast.LENGTH_SHORT).show();refresh();return;}
            prefs.edit().putBoolean("automatic",on).apply();
            if(on&&!ScanJob.schedule(this)){prefs.edit().putBoolean("automatic",false).apply();Toast.makeText(this,"Не удалось включить автосинхронизацию",Toast.LENGTH_SHORT).show();}
            if(!on)ScanJob.cancel(this);
            refresh();
        });
        Ui.text(this,settings,"Примерно каждые 15 минут, когда Android позволяет.",13,Ui.MUTED,false);
        Ui.gap(this,settings,13);
        wifi=new Switch(this);wifi.setText("Только Wi-Fi / безлимитная сеть");settings.addView(wifi);
        wifi.setOnCheckedChangeListener((v,on)->{if(refreshing)return;prefs.edit().putBoolean("wifi_only",on).apply();ScanJob.cancel(this);if(prefs.getBoolean("automatic",false))ScanJob.schedule(this);refresh();});
        battery=Ui.text(this,settings,"",13,Ui.MUTED,false);
        Ui.button(this,settings,"Настройки энергосбережения",false,v->{
            try{startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
        });
        Ui.gap(this,page,18);
        Ui.text(this,page,"Оригиналы книг остаются на телефоне. BookFerry 0.4.1",13,Ui.MUTED,false);
    }
    @Override protected void onResume(){super.onResume();prefs.registerOnSharedPreferenceChangeListener(listener);if(prefs.getBoolean("automatic",false)&&ready())ScanJob.schedule(this);refresh();}
    @Override protected void onPause(){prefs.unregisterOnSharedPreferenceChangeListener(listener);super.onPause();}
    private JSONObject session(){try{return new TokenStore(this).read();}catch(Exception e){return null;}}
    private boolean ready(){JSONObject s=session();return Environment.isExternalStorageManager()&&s!=null&&!s.optString("account").isEmpty();}
    private void confirmSync(){
        if(!ready())return;
        new AlertDialog.Builder(this).setTitle("Отправить новые книги?").setMessage("BookFerry проверит выбранные папки, подпапки и форматы. Уже загруженные книги будут пропущены. Оригиналы останутся на телефоне.")
                .setNegativeButton("Отмена",null).setPositiveButton("Отправить",(d,w)->{Toast.makeText(this,ScanJob.syncNow(this)?"Синхронизация запланирована":"Не удалось запланировать",Toast.LENGTH_SHORT).show();refresh();}).show();
    }
    private void showPreview(){
        try{
            JSONArray files=new JSONArray(prefs.getString("sample","[]"));
            ArrayList<String> labels=new ArrayList<>();for(int i=0;i<files.length();i++)labels.add(files.getString(i));
            int count=prefs.getInt("count",0);
            if(count>files.length())labels.add("… и ещё "+(count-files.length())+" файлов");
            if(labels.isEmpty())labels.add("Подходящих файлов нет");
            new AlertDialog.Builder(this).setTitle("Найдено файлов: "+count).setItems(labels.toArray(new String[0]),null).setPositiveButton("Закрыть",null).show();
        }catch(Exception e){Toast.makeText(this,"Список недоступен, выполните поиск снова",Toast.LENGTH_SHORT).show();}
    }
    private void refresh(){
        boolean allowed=Environment.isExternalStorageManager();JSONObject s=session();
        boolean connected=s!=null&&!s.optString("account").isEmpty();
        account.setText(connected?"Подключено: "+s.optString("email"):"Войдите, чтобы отправлять книги на читалку.");
        accountButton.setText(connected?"Управление аккаунтом":"Войти в PocketBook Cloud");
        storage.setText(allowed?"Доступ к папкам разрешён":"Нужно разрешить доступ к файлам.");
        permission.setVisibility(allowed?android.view.View.GONE:android.view.View.VISIBLE);
        SyncSettings.Config config=SyncSettings.read(this);
        ArrayList<String> paths=new ArrayList<>();for(java.io.File f:config.roots)paths.add(SyncSettings.folderLabel(this,f));
        summary.setText(String.join("\n",paths)+"\nВыбрано форматов: "+config.formats.size()+" из "+BookScanner.FORMATS.size());
        boolean configured=!config.roots.isEmpty()&&!config.formats.isEmpty();
        sync.setEnabled(allowed&&connected&&configured);
        scan.setEnabled(allowed&&configured);
        automatic.setEnabled(allowed&&connected&&configured);
        refreshing=true;automatic.setChecked(prefs.getBoolean("automatic",false)&&allowed&&connected);wifi.setChecked(prefs.getBoolean("wifi_only",true));refreshing=false;
        String working=ScanJob.stage;
        if(working.isEmpty()&&getSystemService(JobScheduler.class).getPendingJob(ScanJob.SYNC)!=null)working="Ожидаем подходящую сеть или запуск Android…";
        stage.setText(working.isEmpty()?(connected?"Готово к синхронизации":"Сначала подключите аккаунт"):working);
        long last=prefs.getLong("last_scan",0),lastSync=prefs.getLong("last_sync",0);
        StringBuilder info=new StringBuilder();
        if(last>0)info.append("Найдено книг: ").append(prefs.getInt("count",0)).append("\nПроверено: ").append(time(last));
        else info.append("Папки ещё не проверялись");
        int inaccessible=prefs.getInt("inaccessible",0);
        if(inaccessible>0)info.append("\nНедоступных папок: ").append(inaccessible);
        if(lastSync>0)info.append("\n\nПоследняя отправка: ").append(time(lastSync))
                .append("\nОтправлено: ").append(prefs.getInt("uploaded",0))
                .append("\nУже загружено: ").append(prefs.getInt("skipped",0))
                .append("\nОбрабатывается облаком: ").append(prefs.getInt("pending",0))
                .append("\nОжидают: ").append(prefs.getInt("remaining",0))
                .append("\nОшибок: ").append(prefs.getInt("failed",0));
        String problem=prefs.getString("sync_problem",""),error=prefs.getString("error","");
        if(!problem.isEmpty())info.append("\n").append(problem);
        if(!error.isEmpty())info.append("\nОшибка: ").append(error);
        result.setText(info);preview.setVisibility(last>0?android.view.View.VISIBLE:android.view.View.GONE);
        battery.setText(getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())?"Фоновая работа разрешена":"Если синхронизация задерживается, проверьте энергосбережение.");
    }
    private String time(long t){return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(t));}
}
