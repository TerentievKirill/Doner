package app.heartlab.pbcloudsync;

import android.content.*;
import android.os.Environment;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

final class CloudSync {
    static final class Session{
        final TokenStore store;JSONObject data;final String id,account;
        Session(TokenStore store)throws Exception{
            this.store=store;data=store.read();if(data==null||data.optString("account").isEmpty()||data.optString("session_id").isEmpty())throw new IOException("Сначала войдите в PocketBook Cloud заново");
            id=data.getString("session_id");account=data.getString("account");
        }
        void check()throws Exception{if(Thread.currentThread().isInterrupted())throw new InterruptedException();if(!store.current(id))throw new IOException("Аккаунт изменился");}
        String access(boolean force)throws Exception{
            synchronized(CloudSync.class){
                check();JSONObject current=store.read();
                boolean changed=!data.optString("access_token").equals(current.optString("access_token"));
                if((force&&!changed)||current.optLong("expires_at")<System.currentTimeMillis()+60000){
                    current=store.replace(CloudAuth.renew(current.getString("refresh_token")),current);
                }
                data=current;return data.getString("access_token");
            }
        }
        interface Request<T>{T call(String token)throws Exception;}
        <T>T call(Request<T> op)throws Exception{
            try{return op.call(access(false));}catch(CloudAuth.ApiException e){if(e.status!=401&&!(e.status==403&&(e.code==222||e.code==223)))throw e;return op.call(access(true));}
        }
    }
    static final class Digests{final String md5,sha;Digests(String m,String s){md5=m;sha=s;}}
    static Digests hashes(File f)throws Exception{
        MessageDigest md5=MessageDigest.getInstance("MD5"),sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] bytes=new byte[65536];int n;while((n=in.read(bytes))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedException();md5.update(bytes,0,n);sha.update(bytes,0,n);}}
        return new Digests(CloudAuth.hex(md5.digest()),CloudAuth.hex(sha.digest()));
    }
    static boolean isPending(String status){return "in_process".equals(status)||"new".equals(status);}
    static String uniqueName(String name,String md5){
        int dot=name.toLowerCase(Locale.ROOT).endsWith(".fb2.zip")?name.length()-8:name.lastIndexOf('.');
        if(dot<=0)return name+"-"+md5.substring(0,10);
        return name.substring(0,dot)+"-"+md5.substring(0,10)+name.substring(dot);
    }
    static final class Remote {
        final Set<String> hashes=new HashSet<>();final Set<String> names=new HashSet<>();
    }
    static Remote library(Session s)throws Exception{
        Remote r=new Remote();int offset=0;
        while(offset<100000){
            final int page=offset;JSONObject response=s.call(t->CloudAuth.books(t,page));JSONArray items=response.optJSONArray("items");
            if(items==null)throw new IOException("API не вернул список книг");
            for(int i=0;i<items.length();i++){
                JSONObject b=items.getJSONObject(i);String h=b.optString("fast_hash","");if(!h.isEmpty()&&!b.isNull("fast_hash"))r.hashes.add(h.toLowerCase(Locale.ROOT));
                String md5=CloudAuth.normalizeMd5(b.optString("md5_hash",""));if(!md5.isEmpty())r.hashes.add(md5);
                String name=b.optString("name","");if(!name.isEmpty())r.names.add(name.toLowerCase(Locale.ROOT));
            }
            offset+=items.length();if(items.length()==0||offset>=response.optInt("total",Integer.MAX_VALUE)||items.length()<100)break;
        }
        return r;
    }
    static void run(Context c,BookScanner.Result scan,boolean automatic)throws Exception{
        Session session=new Session(new TokenStore(c));SharedPreferences prefs=ScanJob.prefs(c);
        SharedPreferences ledger=c.getSharedPreferences("sync_ledger_"+session.account,Context.MODE_PRIVATE);
        Remote remote=library(session);
        Set<String> sent=new HashSet<>();int uploaded=0,skipped=0,pending=0,failed=0,remaining=0;String problem="";
        try{
            for(String path:scan.books){
                session.check();if(!SyncSettings.unchanged(c,scan.revision))throw new InterruptedException();if(automatic&&!prefs.getBoolean("automatic",false))break;
                if(!Environment.isExternalStorageManager())throw new IOException("Нет доступа к файлам");
                if(prefs.getBoolean("wifi_only",true)&&!ScanJob.allowedNetwork(c))throw new IOException("Ожидание Wi-Fi или другой безлимитной сети");
                File f=new File(path).getCanonicalFile();
                if(!BookScanner.allowed(scan,f)||!f.isFile()||f.length()==0){skipped++;continue;}
                long length=f.length(),mtime=f.lastModified();
                if(System.currentTimeMillis()-mtime<30000){remaining++;continue;}
                Digests h=hashes(f);
                if(f.length()!=length||f.lastModified()!=mtime){remaining++;continue;}
                if(sent.contains(h.sha)){pending++;continue;}
                String previous=ledger.getString(h.sha,"");String serverHash=ledger.getString("cloud_"+h.sha,h.md5);
                if(previous.equals("done")||remote.hashes.contains(h.md5)||remote.hashes.contains(serverHash.toLowerCase(Locale.ROOT))){ledger.edit().putString(h.sha,"done").apply();skipped++;continue;}
                final String name=f.getName();String state;
                try{state=session.call(t->CloudAuth.status(t,name,serverHash));}
                catch(CloudAuth.ApiException e){
                    if(e.status==415||e.status==400||e.status==422){failed++;problem=name+": "+e.getMessage();continue;}
                    throw e;
                }
                if("done".equals(state)){ledger.edit().putString(h.sha,"done").apply();remote.hashes.add(h.md5);skipped++;continue;}
                if(isPending(state)){ledger.edit().putString(h.sha,"pending").apply();pending++;continue;}
                if("deleted".equals(state)){ledger.edit().putString(h.sha,"done").apply();skipped++;continue;}
                if("failed".equals(state)){failed++;problem="Облако не обработало одну из книг";continue;}
                if(previous.equals("pending")&&"unavailable".equals(state)){pending++;continue;}
                String dest=remote.names.contains(name.toLowerCase(Locale.ROOT))?uniqueName(name,h.md5):name;
                try{
                    if(!SyncSettings.unchanged(c,scan.revision))throw new InterruptedException();
                    JSONObject reply=session.call(t->CloudAuth.upload(t,f,dest,h.md5));
                    if(f.length()!=length||f.lastModified()!=mtime){remaining++;continue;}
                    ledger.edit().putString(h.sha,"pending").putString("cloud_"+h.sha,reply.getString("fast_hash")).commit();sent.add(h.sha);remote.names.add(dest.toLowerCase(Locale.ROOT));uploaded++;
                }catch(CloudAuth.ApiException e){
                    if(e.status==409&&e.code==303){ledger.edit().putString(h.sha,"pending").commit();sent.add(h.sha);pending++;continue;}
                    if(e.status==415||e.status==400||e.status==422){failed++;problem=name+": "+e.getMessage();continue;}
                    throw e;
                }
            }
        }finally{
            if(SyncSettings.unchanged(c,scan.revision))prefs.edit().putLong("last_sync",System.currentTimeMillis()).putInt("uploaded",uploaded).putInt("skipped",skipped)
                    .putInt("pending",pending).putInt("failed",failed).putInt("remaining",remaining).putString("sync_problem",problem).apply();
        }
    }
}
