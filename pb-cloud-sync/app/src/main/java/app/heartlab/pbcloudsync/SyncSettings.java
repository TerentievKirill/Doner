package app.heartlab.pbcloudsync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.File;
import java.io.IOException;
import java.util.*;

final class SyncSettings {
    static final String FOLDERS="book_folders",FORMATS="book_formats",REVISION="settings_revision";
    static final class Config {
        final List<File> roots;
        final Set<String> formats;
        final long revision;
        Config(List<File> r,Set<String> f,long v){roots=r;formats=f;revision=v;}
    }
    static File defaultFolder(){
        File f=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        try{return f.getCanonicalFile();}catch(IOException e){return f.getAbsoluteFile();}
    }
    static Config read(Context c){
        SharedPreferences p=ScanJob.prefs(c);
        Map<String,?> values=p.getAll();
        Object folderValue=values.get(FOLDERS),formatValue=values.get(FORMATS);
        Set<String> paths=strings(folderValue,Collections.singleton(defaultFolder().getAbsolutePath()));
        Set<String> formats=strings(formatValue,new HashSet<>(BookScanner.FORMATS));
        formats.retainAll(BookScanner.FORMATS);
        ArrayList<File> roots=new ArrayList<>();
        for(String path:paths)if(!path.isEmpty())roots.add(new File(path));
        roots.sort(Comparator.comparing(File::getPath));
        long revision=values.get(REVISION) instanceof Long?(Long)values.get(REVISION):0L;
        return new Config(roots,formats,revision);
    }
    private static Set<String> strings(Object value,Set<String> defaults){
        if(!(value instanceof Set))return new HashSet<>(defaults);
        Set<String> out=new HashSet<>();
        for(Object item:(Set<?>)value)if(item instanceof String)out.add((String)item);
        return out;
    }
    static LinkedHashMap<File,String> volumes(Context c){
        LinkedHashMap<File,String> volumes=new LinkedHashMap<>();
        StorageManager manager=c.getSystemService(StorageManager.class);
        if(manager!=null)for(StorageVolume v:manager.getStorageVolumes()){
            File dir=v.getDirectory();
            if(dir!=null)try{volumes.put(dir.getCanonicalFile(),v.isPrimary()?"Память телефона":v.getDescription(c));}catch(IOException ignored){}
        }
        File primary=Environment.getExternalStorageDirectory();
        try{volumes.putIfAbsent(primary.getCanonicalFile(),"Память телефона");}catch(IOException ignored){}
        return volumes;
    }
    static boolean selectable(Context c, File file){
        try{
            File canonical=file.getCanonicalFile();
            for(File volume:volumes(c).keySet()){
                if(!BookScanner.within(volume,canonical))continue;
                File android=new File(volume,"Android");
                if(canonical.equals(android)||BookScanner.within(android,canonical))return false;
                return canonical.isDirectory()&&canonical.canRead();
            }
        }catch(IOException ignored){}
        return false;
    }
    static String folderLabel(Context c,File file){
        try{
            File canonical=file.getCanonicalFile();
            for(Map.Entry<File,String> v:volumes(c).entrySet()){
                if(canonical.equals(v.getKey()))return v.getValue();
                if(BookScanner.within(v.getKey(),canonical))return v.getValue()+" / "+canonical.getPath().substring(v.getKey().getPath().length()+1);
            }
        }catch(IOException ignored){}
        return file.getPath();
    }
    static boolean save(Context c,Collection<File> folders,Set<String> formats){
        Set<String> paths=new HashSet<>();
        for(File f:folders)paths.add(f.getAbsolutePath());
        SharedPreferences p=ScanJob.prefs(c);
        Config old=read(c);
        Set<String> oldPaths=new HashSet<>();for(File folder:old.roots)oldPaths.add(folder.getAbsolutePath());
        if(oldPaths.equals(paths)&&old.formats.equals(formats))return true;
        boolean saved=p.edit().putStringSet(FOLDERS,paths).putStringSet(FORMATS,new HashSet<>(formats))
                .putLong(REVISION,p.getLong(REVISION,0)+1)
                .remove("last_scan").remove("sample").remove("count").remove("inaccessible")
                .remove("last_sync").remove("uploaded").remove("skipped").remove("pending")
                .remove("failed").remove("remaining").remove("sync_problem").remove("error").commit();
        if(saved){
            ScanJob.cancel(c);
            c.getSystemService(android.app.job.JobScheduler.class).cancel(ScanJob.MANUAL);
            if(p.getBoolean("automatic",false))ScanJob.schedule(c);
        }
        return saved;
    }
    static boolean unchanged(Context c,long revision){return ScanJob.prefs(c).getLong(REVISION,0)==revision;}
}
