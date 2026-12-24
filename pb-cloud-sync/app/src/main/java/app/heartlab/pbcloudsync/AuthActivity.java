package app.heartlab.pbcloudsync;

import android.app.*;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.util.List;
import java.util.concurrent.*;

public final class AuthActivity extends Activity {
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private TokenStore store;
    private LinearLayout content;
    private EditText email,password,shopQuery,client,secret;
    private TextView status;
    private Button find,advanced,verify,logout,advancedToggle;
    private LinearLayout advancedPanel;
    private boolean busy;
    private interface Task {void run()throws Exception;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);store=new TokenStore(this);
        LinearLayout page=Ui.page(this);
        Ui.text(this,page,"Подключение к PocketBook",26,Ui.INK,true);
        Ui.text(this,page,"Войдите в тот же аккаунт, который используете на читалке.",15,Ui.MUTED,false);
        content=Ui.card(this,page);
        status=Ui.text(this,content,"",15,Ui.INK,true);
        Ui.gap(this,content,12);
        Ui.text(this,content,"Email или логин",14,Ui.MUTED,true);
        email=field("Ваш email",false);
        Ui.text(this,content,"Пароль",14,Ui.MUTED,true);
        password=field("Пароль PocketBook",true);
        Ui.text(this,content,"Магазин",14,Ui.MUTED,true);
        shopQuery=field("Название магазина (необязательно)",false);
        Ui.text(this,content,"Если оставить поле пустым, покажем доступные магазины PocketBook.",13,Ui.MUTED,false);
        find=button("Выбрать магазин и войти",true,()->{
            String user=email.getText().toString().trim(),query=shopQuery.getText().toString().trim();if(user.isEmpty()||password.length()==0){show("Введите логин и пароль");return;}
            task("Получаю магазины…",()->choose(user,CloudAuth.shops(query),"",""));
        });
        LinearLayout more=Ui.card(this,page);
        advancedToggle=Ui.button(this,more,"Расширенный вход",false,v->{
            boolean visible=advancedPanel.getVisibility()==android.view.View.VISIBLE;
            advancedPanel.setVisibility(visible?android.view.View.GONE:android.view.View.VISIBLE);
            advancedToggle.setText(visible?"Расширенный вход":"Скрыть расширенный вход");
        });
        advancedPanel=new LinearLayout(this);advancedPanel.setOrientation(LinearLayout.VERTICAL);more.addView(advancedPanel);
        advancedPanel.setVisibility(android.view.View.GONE);content=advancedPanel;
        Ui.text(this,content,"Только если магазин не найден или требуется 2FA. Для обычного входа ключи не нужны.",14,Ui.MUTED,false);
        client=field("Свой API client_id",false);secret=field("Свой API client_secret",true);
        advanced=button("Вход через API-ключи",true,()->{
            String user=email.getText().toString().trim(),id=client.getText().toString().trim(),key=secret.getText().toString();if(user.isEmpty()||password.length()==0||id.isEmpty()||key.isEmpty()){show("Нужны логин, пароль и свои API-ключи");return;}
            task("Поиск провайдеров…",()->choose(user,CloudAuth.providers(user,id,key),id,key));
        });
        content=Ui.card(this,page);
        verify=button("Проверить подключение",false,()->task("Проверка…",()->{CloudSync.Session session=new CloudSync.Session(store);session.call(CloudAuth::verify);show("Подключение подтверждено");}));
        logout=button("Выйти из аккаунта",false,()->new AlertDialog.Builder(this).setTitle("Выйти из PocketBook Cloud?")
                .setMessage("Автосинхронизация будет выключена. Книги в облаке и на телефоне останутся.")
                .setNegativeButton("Отмена",null).setPositiveButton("Выйти",(d,w)->{ScanJob.prefs(this).edit().putBoolean("automatic",false).apply();ScanJob.cancel(this);store.clear();show("Вы не вошли");}).show());
        button("Назад",false,()->finish());
        try{JSONObject s=store.read();if(s!=null)email.setText(s.optString("email"));show(s==null?"Вы не вошли":"Подключено: "+s.optString("email"));}catch(Exception e){show("Не удалось прочитать сессию. Войдите заново.");}
    }
    private EditText field(String hint,boolean secure){EditText x=new EditText(this);x.setHint(hint);x.setSingleLine(true);x.setSaveEnabled(false);x.setTextSize(16);x.setInputType(InputType.TYPE_CLASS_TEXT|(secure?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_NORMAL));content.addView(x);return x;}
    private Button button(String label,boolean primary,Runnable action){return Ui.button(this,content,label,primary,v->action.run());}
    private void choose(String user,List<CloudAuth.Provider> providers,String id,String key){
        runOnUiThread(()->{if(isFinishing()||isDestroyed())return;if(providers.isEmpty()){show("Магазины не найдены. Попробуйте другое название.");return;}String[] labels=new String[providers.size()];for(int i=0;i<labels.length;i++)labels[i]=providers.get(i).toString();
            new AlertDialog.Builder(this).setTitle("Выберите ваш магазин").setItems(labels,(d,n)->{
                CloudAuth.Provider p=providers.get(n);
                if(p.twoFactor && p.direct){show("Для этого магазина требуется 2FA: используйте вход через свои API-ключи.");return;}
                if(p.twoFactor){task("Запрашиваю код…",()->{CloudAuth.initiate(user,p,id,key);runOnUiThread(()->{if(isDestroyed())return;EditText code=new EditText(this);code.setInputType(InputType.TYPE_CLASS_TEXT);code.setHint("Код из письма");new AlertDialog.Builder(this).setTitle("Двухфакторный вход").setView(code).setPositiveButton("Войти",(dlg,w)->login(user,p,id,key,code.getText().toString().trim())).setNegativeButton("Отмена",null).show();});});}
                else login(user,p,id,key,"");
            }).setNegativeButton("Отмена",null).show();
        });
    }
    private void login(String user,CloudAuth.Provider p,String id,String key,String code){
        String pass=password.getText().toString();password.setText("");secret.setText("");if(pass.isEmpty()){show("Введите пароль снова");return;}
        task("Вход…",()->{JSONObject tokens=CloudAuth.login(user,pass,p,id,key,code);String account=CloudAuth.verify(tokens.getString("access_token"));
            ScanJob.prefs(this).edit().putBoolean("automatic",false).apply();ScanJob.cancel(this);store.save(tokens,user,account);show("Вход подтверждён: "+user);runOnUiThread(()->{if(!isDestroyed()){Toast.makeText(this,"PocketBook Cloud подключён",Toast.LENGTH_SHORT).show();finish();}});});
    }
    private void show(String message){runOnUiThread(()->{if(!isDestroyed())status.setText(message);});}
    private void task(String progress,Task op){
        if(busy)return;busy=true;status.setText(progress);updateButtons();
        executor.execute(()->{try{op.run();}catch(CloudAuth.ApiException e){show(e.getMessage()+"; проверьте магазин и данные входа.");}
        catch(Exception e){show("Ошибка: "+e.getClass().getSimpleName()+(e.getClass()==java.io.IOException.class&&e.getMessage()!=null&&e.getMessage().matches("^[А-Яа-яЁё].*")?": "+e.getMessage():""));}
        finally{runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();}});}});
    }
    private void updateButtons(){for(Button b:new Button[]{find,advanced,verify,logout})b.setEnabled(!busy);for(EditText e:new EditText[]{email,password,shopQuery,client,secret})e.setEnabled(!busy);}
    @Override protected void onDestroy(){password.setText("");secret.setText("");executor.shutdownNow();super.onDestroy();}
}
