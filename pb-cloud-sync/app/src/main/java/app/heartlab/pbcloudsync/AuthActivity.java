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
    private Button find,advanced,verify,logout;
    private boolean busy;
    private interface Task {void run()throws Exception;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);store=new TokenStore(this);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);int pad=(int)(24*getResources().getDisplayMetrics().density);content.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.addView(content);setContentView(scroll);scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets b=insets.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return insets;});
        TextView title=new TextView(this);title.setText("PocketBook Cloud");title.setTextSize(25);content.addView(title);status=new TextView(this);content.addView(status);
        email=field("Email / логин магазина",false);password=field("Пароль",true);shopQuery=field("Магазин (необязательно, поиск по названию)",false);
        find=button("Выбрать магазин и войти",()->{
            String user=email.getText().toString().trim(),query=shopQuery.getText().toString().trim();if(user.isEmpty()||password.length()==0){show("Введите логин и пароль");return;}
            task("Получаю магазины…",()->choose(user,CloudAuth.shops(query),"",""));
        });
        TextView help=new TextView(this);help.setText("Если вашего магазина нет или требуется двухфакторный вход, используйте зарегистрированные в PocketBook ключи приложения. Не вводите ключи чужих приложений.");content.addView(help);
        client=field("Свой API client_id (необязательно)",false);secret=field("Свой API client_secret (необязательно)",true);
        advanced=button("Вход через API-ключи",()->{
            String user=email.getText().toString().trim(),id=client.getText().toString().trim(),key=secret.getText().toString();if(user.isEmpty()||password.length()==0||id.isEmpty()||key.isEmpty()){show("Нужны логин, пароль и свои API-ключи");return;}
            task("Поиск провайдеров…",()->choose(user,CloudAuth.providers(user,id,key),id,key));
        });
        verify=button("Проверить подключение",()->task("Проверка…",()->{CloudSync.Session session=new CloudSync.Session(store);session.call(CloudAuth::verify);show("Подключение подтверждено");}));
        logout=button("Удалить сессию с телефона",()->{ScanJob.prefs(this).edit().putBoolean("automatic",false).apply();ScanJob.cancel(this);store.clear();show("Вы не вошли");});
        try{JSONObject s=store.read();show(s==null?"Вы не вошли":"Сессия: "+s.optString("email"));}catch(Exception e){show("Не удалось прочитать сессию. Войдите заново.");}
    }
    private EditText field(String hint,boolean secure){EditText x=new EditText(this);x.setHint(hint);x.setSingleLine(true);x.setSaveEnabled(false);x.setInputType(InputType.TYPE_CLASS_TEXT|(secure?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_NORMAL));content.addView(x);return x;}
    private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setOnClickListener(v->action.run());content.addView(b);return b;}
    private void choose(String user,List<CloudAuth.Provider> providers,String id,String key){
        runOnUiThread(()->{if(isFinishing()||isDestroyed())return;String[] labels=new String[providers.size()];for(int i=0;i<labels.length;i++)labels[i]=providers.get(i).toString();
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
            ScanJob.prefs(this).edit().putBoolean("automatic",false).apply();ScanJob.cancel(this);store.save(tokens,user,account);show("Вход подтверждён: "+user);});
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
