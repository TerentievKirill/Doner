package app.heartlab.pbcloudsync;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.util.*;

public final class SettingsActivity extends Activity {
    private final ArrayList<File> folders=new ArrayList<>();
    private final Set<String> formats=new HashSet<>();
    private LinearLayout folderList;
    private TextView formatSummary;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        SyncSettings.Config config=SyncSettings.read(this);
        folders.addAll(config.roots);formats.addAll(config.formats);
        if(state!=null){
            ArrayList<String> paths=state.getStringArrayList("folders"),selected=state.getStringArrayList("formats");
            if(paths!=null){folders.clear();for(String p:paths)folders.add(new File(p));}
            if(selected!=null){formats.clear();formats.addAll(selected);}
        }
        LinearLayout page=Ui.page(this);
        Ui.text(this,page,"Что синхронизировать",26,Ui.INK,true);
        Ui.text(this,page,"Выберите папки и типы файлов. Подпапки тоже проверяются.",15,Ui.MUTED,false);
        LinearLayout sources=Ui.card(this,page);
        Ui.text(this,sources,"Папки",20,Ui.INK,true);
        folderList=new LinearLayout(this);folderList.setOrientation(LinearLayout.VERTICAL);sources.addView(folderList);
        Ui.button(this,sources,"＋ Добавить папку",false,v->openPicker());
        LinearLayout types=Ui.card(this,page);
        Ui.text(this,types,"Форматы книг",20,Ui.INK,true);
        formatSummary=Ui.text(this,types,"",15,Ui.MUTED,false);
        Ui.button(this,types,"Выбрать форматы",false,v->chooseFormats());
        Ui.text(this,types,"PDF, DOC и другие документы могут быть личными. Отмечайте только то, что хотите отправлять в облако.",13,Ui.MUTED,false);
        Ui.gap(this,page,18);
        Ui.button(this,page,"Сохранить настройки",true,v->save());
        Ui.button(this,page,"Отмена",false,v->finish());
        render();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);ArrayList<String> paths=new ArrayList<>();for(File f:folders)paths.add(f.getPath());
        out.putStringArrayList("folders",paths);out.putStringArrayList("formats",new ArrayList<>(formats));
    }
    private void render(){
        folderList.removeAllViews();
        if(folders.isEmpty())Ui.text(this,folderList,"Пока нет папок",15,Ui.MUTED,false);
        for(File folder:folders){
            Ui.gap(this,folderList,8);
            Ui.text(this,folderList,SyncSettings.folderLabel(this,folder),15,Ui.INK,false);
            Ui.button(this,folderList,"Убрать папку",false,v->{folders.remove(folder);render();});
        }
        ArrayList<String> labels=new ArrayList<>();
        for(String s:BookScanner.FORMATS)if(formats.contains(s))labels.add(s.toUpperCase(Locale.ROOT));
        formatSummary.setText(labels.size()+" из "+BookScanner.FORMATS.size()+"\n"+String.join(", ",labels));
    }
    private void openPicker(){
        if(!Environment.isExternalStorageManager()){
            new AlertDialog.Builder(this).setTitle("Нужен доступ к файлам").setMessage("Разрешите BookFerry читать выбранные папки, затем вернитесь сюда.")
                .setNegativeButton("Не сейчас",null).setPositiveButton("Открыть настройки",(d,w)->{
                    try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())));}
                    catch(Exception e){startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
                }).show();return;
        }
        LinkedHashMap<File,String> volumes=SyncSettings.volumes(this);
        List<File> roots=new ArrayList<>(volumes.keySet());
        if(roots.size()==1){browse(roots.get(0),roots.get(0));return;}
        new AlertDialog.Builder(this).setTitle("Выберите накопитель")
                .setItems(volumes.values().toArray(new String[0]),(d,n)->browse(roots.get(n),roots.get(n)))
                .setNegativeButton("Отмена",null).show();
    }
    private void browse(File volume,File dir){
        ArrayList<File> children=new ArrayList<>();
        File[] entries=dir.listFiles();
        if(entries!=null)for(File f:entries)if(SyncSettings.selectable(this,f))try{
            File canonical=f.getCanonicalFile();
            if(BookScanner.within(volume,canonical)&&!canonical.equals(dir))children.add(canonical);
        }catch(IOException ignored){}
        children.sort(Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        boolean root=dir.equals(volume);
        ArrayList<String> names=new ArrayList<>();
        if(!root)names.add("‹ На уровень выше");
        for(File f:children)names.add("▸ "+f.getName());
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(SyncSettings.folderLabel(this,dir))
                .setItems(names.toArray(new String[0]),(d,index)->{
                    if(!root&&index==0){browse(volume,dir.getParentFile());return;}
                    browse(volume,children.get(index-(root?0:1)));
                }).setNegativeButton("Отмена",null);
        if(!root)builder.setPositiveButton("Выбрать эту папку",(d,w)->{
            if(!SyncSettings.selectable(this,dir)){Toast.makeText(this,"Папка недоступна",Toast.LENGTH_SHORT).show();return;}
            if(!folders.contains(dir))folders.add(dir);
            render();
        });else builder.setNeutralButton("Накопители",(d,w)->openPicker());
        builder.show();
    }
    private void chooseFormats(){
        Set<String> draft=new HashSet<>(formats);
        String[] labels=new String[BookScanner.FORMATS.size()];
        boolean[] selected=new boolean[labels.length];
        for(int i=0;i<labels.length;i++){String f=BookScanner.FORMATS.get(i);labels[i]=f.toUpperCase(Locale.ROOT);selected[i]=draft.contains(f);}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Какие файлы отправлять?")
                .setMultiChoiceItems(labels,selected,(d,i,enabled)->{
                    String f=BookScanner.FORMATS.get(i);if(enabled)draft.add(f);else draft.remove(f);
                }).setNeutralButton("Все / ни одного",null).setNegativeButton("Отмена",null)
                .setPositiveButton("Готово",(d,w)->{formats.clear();formats.addAll(draft);render();}).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            boolean all=draft.size()==labels.length;draft.clear();
            if(!all)draft.addAll(BookScanner.FORMATS);
            for(int i=0;i<labels.length;i++)dialog.getListView().setItemChecked(i,!all);
        }));
        dialog.show();
    }
    private void save(){
        if(folders.isEmpty()||formats.isEmpty()){Toast.makeText(this,"Выберите хотя бы одну папку и формат",Toast.LENGTH_LONG).show();return;}
        if(SyncSettings.save(this,folders,formats)){setResult(RESULT_OK);finish();}
        else Toast.makeText(this,"Не удалось сохранить настройки",Toast.LENGTH_SHORT).show();
    }
}
