package app.heartlab.pbcloudsync;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.util.*;

final class BookScanner {
    static final List<String> FORMATS=Collections.unmodifiableList(Arrays.asList(
            "fb2","fb2.zip","epub","epub3","pdf","djvu","djv","mobi","azw","azw3","prc","pdb",
            "chm","cbz","cbr","rtf","txt","doc","docx","html","htm"));
    static final class Result {
        final List<String> books=new ArrayList<>();
        final List<File> roots=new ArrayList<>();
        final Set<String> formats=new HashSet<>();
        int inaccessible;
        long revision;
    }
    static Result scan(Context c) throws IOException, InterruptedException {
        if(!Environment.isExternalStorageManager())throw new IOException("Разрешите доступ к файлам");
        SyncSettings.Config config=SyncSettings.read(c);
        List<File> permitted=new ArrayList<>();
        for(File root:config.roots)if(SyncSettings.selectable(c,root)&&root.getCanonicalFile().equals(root.getAbsoluteFile()))permitted.add(root);
        Result result=scanDirectories(permitted,config.formats);
        result.inaccessible+=config.roots.size()-permitted.size();
        result.revision=config.revision;
        return result;
    }
    static boolean within(File root,File child){
        return child.getPath().startsWith(root.getPath()+File.separator);
    }
    static boolean allowed(Result result,File file){
        if(!isBook(file.getName(),result.formats))return false;
        for(File root:result.roots)if(within(root,file))return true;
        return false;
    }
    static Result scanDirectories(List<File> roots, Set<String> formats) throws IOException, InterruptedException {
        Result result=new Result();result.formats.addAll(formats);
        Set<String> visited=new HashSet<>(),files=new HashSet<>();
        for(File selected:roots){
            File root;
            try{root=selected.getCanonicalFile();}catch(IOException e){result.inaccessible++;continue;}
            if(!root.isDirectory()){result.inaccessible++;continue;}
            result.roots.add(root);
            ArrayDeque<File> queue=new ArrayDeque<>();queue.add(root);
            while(!queue.isEmpty()){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                File dir;
                try{dir=queue.removeFirst().getCanonicalFile();}catch(IOException e){result.inaccessible++;continue;}
                if(!dir.equals(root)&&!within(root,dir))continue;
                if(!visited.add(dir.getPath()))continue;
                File[] children=dir.listFiles();
                if(children==null){result.inaccessible++;continue;}
                for(File entry:children){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    File f;
                    try{f=entry.getCanonicalFile();}catch(IOException e){result.inaccessible++;continue;}
                    if(!within(root,f))continue;
                    if(f.isDirectory())queue.add(f);
                    else if(f.isFile()&&f.length()>0&&isBook(f.getName(),formats)&&files.add(f.getPath()))result.books.add(f.getPath());
                }
            }
        }
        Collections.sort(result.books);
        return result;
    }
    static String format(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.endsWith(".fb2.zip"))return "fb2.zip";
        int dot=n.lastIndexOf('.');
        if(dot<0)return "";
        String suffix=n.substring(dot+1);
        return FORMATS.contains(suffix)?suffix:"";
    }
    static boolean isBook(String name){return !format(name).isEmpty();}
    static boolean isBook(String name,Set<String> formats){String f=format(name);return !f.isEmpty()&&formats.contains(f);}
}
