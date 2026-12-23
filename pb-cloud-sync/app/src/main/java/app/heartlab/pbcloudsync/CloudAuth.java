package app.heartlab.pbcloudsync;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class CloudAuth {
    private static final String BASE="https://cloud.pocketbook.com/api/v2.0/";
    static final class ApiException extends IOException {
        final int status, code;
        ApiException(int status,int code,String stage){super(stage+": HTTP "+status+(code>=0?", PB code "+code:""));this.status=status;this.code=code;}
    }
    static final class Provider {
        final String alias,shop,name,loggedBy; final boolean twoFactor, direct;
        Provider(String alias,String shop,String name,String loggedBy,boolean twoFactor,boolean direct){
            this.alias=alias;this.shop=shop;this.name=name;this.loggedBy=loggedBy;this.twoFactor=twoFactor;this.direct=direct;
        }
        public String toString(){return name+" ("+shop+")";}
    }
    static String enc(String s)throws Exception{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    interface Transport{Object send(String method,String path,JSONObject body,String token,byte[] bytes)throws Exception;}
    static Transport transport=CloudAuth::networkRequest;
    static Object request(String method,String path,JSONObject body,String token,byte[] bytes)throws Exception{return transport.send(method,path,body,token,bytes);}
    private static Object networkRequest(String method,String path,JSONObject body,String token,byte[] bytes)throws Exception{
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        HttpsURLConnection c=(HttpsURLConnection)new URL(BASE+path).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(15000);c.setReadTimeout(60000);c.setRequestMethod(method);
            c.setRequestProperty("Accept","application/json");c.setRequestProperty("Accept-Language","ru");
            if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
            byte[] payload=bytes!=null?bytes:body!=null?body.toString().getBytes(StandardCharsets.UTF_8):null;
            if(payload!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type",bytes!=null?"application/octet-stream":"application/json");c.setFixedLengthStreamingMode(payload.length);
                try(OutputStream out=c.getOutputStream()){for(int i=0;i<payload.length;i+=65536){if(Thread.currentThread().isInterrupted())throw new InterruptedException();out.write(payload,i,Math.min(65536,payload.length-i));}}}
            int status=c.getResponseCode(); boolean ok=status>=200&&status<300;
            InputStream raw=ok?c.getInputStream():c.getErrorStream(); ByteArrayOutputStream response=new ByteArrayOutputStream();
            if(raw!=null)try(InputStream in=raw){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(response.size()+n>8*1024*1024)throw new IOException("Слишком большой ответ API");response.write(buf,0,n);}}
            Object parsed;try{parsed=new JSONTokener(response.toString("UTF-8")).nextValue();}catch(Exception e){parsed=null;}
            int code=parsed instanceof JSONObject?((JSONObject)parsed).optInt("error_code",-1):-1;
            String stage=path.split("[/?]",2)[0];
            if(!ok||code>0)throw new ApiException(status,code,stage);
            if(parsed==null)throw new IOException("API не вернул JSON");
            return parsed;
        }finally{c.disconnect();}
    }
    static JSONObject obj(String method,String path,JSONObject body,String token)throws Exception{
        Object r=request(method,path,body,token,null);if(!(r instanceof JSONObject))throw new IOException("Неожиданный формат ответа API");return (JSONObject)r;
    }
    private static void addShop(ArrayList<Provider> result,JSONObject shop){
        if(shop==null||!"active".equals(shop.optString("status","active")))return;
        String uri=shop.optString("authenticationUrl");
        if(uri.isEmpty()||uri.equals("null")){String alias=shop.optString("providerAlias",""),id=shop.optString("id","");if(!alias.matches("[a-zA-Z0-9_-]+")||!id.matches("[a-zA-Z0-9_-]+"))return;uri="https://cloud.pocketbook.com/auth/login-by-shop/"+alias+"/"+id;}
        try{
            URI u=URI.create(uri);if(!"https".equals(u.getScheme())||!"cloud.pocketbook.com".equals(u.getHost()))return;
            String[] path=u.getPath().split("/");
            if(path.length!=5||!"auth".equals(path[1])||!"login-by-shop".equals(path[2])||!path[3].matches("[a-zA-Z0-9_-]+")||path[4].isEmpty())return;
            Provider p=new Provider(path[3],path[4],shop.optString("name",path[3]),"",shop.optBoolean("supports2Fa"),true);
            for(Provider prev:result)if(prev.alias.equals(p.alias)&&prev.shop.equals(p.shop))return;
            result.add(p);
        }catch(Exception ignored){}
    }
    static List<Provider> shops(String query)throws Exception{
        ArrayList<Provider> result=new ArrayList<>();
        if(query.isEmpty()){
            Object reply=request("GET","shops/pocketbook",null,null,null);
            if(reply instanceof JSONArray){JSONArray groups=(JSONArray)reply;for(int i=0;i<groups.length();i++){JSONArray rows=groups.getJSONObject(i).optJSONArray("shops");if(rows!=null)for(int j=0;j<rows.length();j++)addShop(result,rows.optJSONObject(j));}}
        }else{
            JSONObject reply=obj("GET","shops/list?filter_type=search&filter_value="+enc(query)+"&page=1&page_size=25",null,null);
            JSONArray rows=reply.optJSONArray("items");if(rows==null)rows=reply.optJSONArray("shops");if(rows!=null)for(int j=0;j<rows.length();j++)addShop(result,rows.optJSONObject(j));
        }
        if(result.isEmpty())throw new IOException("Магазины не найдены");return result;
    }
    static List<Provider> providers(String email,String client,String secret)throws Exception{
        JSONObject reply=obj("GET","auth/login?username="+enc(email)+"&client_id="+enc(client)+"&client_secret="+enc(secret)+"&platform=android",null,null);
        ArrayList<Provider> result=new ArrayList<>();JSONArray rows=reply.optJSONArray("providers");
        if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);String alias=p.optString("alias");
            if(alias.matches("[a-zA-Z0-9_-]+"))result.add(new Provider(alias,p.optString("shop_id"),p.optString("name",alias),p.optString("logged_by","password"),p.optBoolean("is_2fa_enabled"),false));}
        if(result.isEmpty())throw new IOException("Провайдеры не найдены");return result;
    }
    static void initiate(String email,Provider p,String client,String secret)throws Exception{
        obj("POST","auth/initiate-login",new JSONObject().put("email",email).put("provider",p.alias).put("shop_id",p.shop).put("client_id",client).put("client_secret",secret).put("platform","android"),null);
    }
    static JSONObject login(String email,String password,Provider p,String client,String secret,String code)throws Exception{
        JSONObject body=new JSONObject().put("username",email).put("password",password);
        String path;
        if(p.direct)path="auth/login-by-shop/"+enc(p.alias)+"/"+enc(p.shop);
        else{path="auth/login/"+enc(p.alias);body.put("client_id",client).put("client_secret",secret).put("logged_by",p.loggedBy);
            if(!p.shop.isEmpty())body.put("shop_id",p.shop);if(!code.isEmpty())body.put("2fa_code",code);}
        JSONObject tokens=obj("POST",path,body,null);validate(tokens);return tokens;
    }
    static JSONObject renew(String refresh)throws Exception{
        JSONObject r=obj("POST","auth/renew-token",new JSONObject().put("grant_type","refresh_token").put("refresh_token",refresh),null);
        validate(r);return r;
    }
    static void validate(JSONObject tokens)throws Exception{
        if(tokens.optString("access_token","").isEmpty()||tokens.optString("refresh_token","").isEmpty())throw new IOException("API не вернул пару токенов");
    }
    static String verify(String access)throws Exception{
        JSONObject profile=obj("POST","user",null,access);
        String id=profile.optString("user_id","");if(id.isEmpty()||id.equals("null"))throw new IOException("API не вернул ID пользователя");return id;
    }
    static JSONObject books(String token,int offset)throws Exception{return obj("GET","books?limit=100&offset="+offset+"&status=available",null,token);}
    static String status(String token,String name,String hash)throws Exception{
        try{return obj("GET","files/status/"+enc(name)+"?fast_hash="+hash,null,token).optString("status","unknown");}
        catch(ApiException e){if(e.status==404)return "missing";if(e.status==403&&e.code!=222&&e.code!=223)return "unavailable";throw e;}
    }
    static JSONObject upload(String token,File f,String remote,String md5)throws Exception{
        long total=f.length();int chunkSize=5*1024*1024;boolean chunked=total>chunkSize;long offset=0;String uploadId="";
        String base="files/"+enc(remote)+"?fast_hash="+md5+"&force_overwrite=0&source=pb-cloud-sync";
        try(RandomAccessFile in=new RandomAccessFile(f,"r")){
            while(offset<total){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                int length=(int)Math.min(chunkSize,total-offset);byte[] chunk=new byte[length];in.seek(offset);in.readFully(chunk);
                String path=base;
                if(chunked){path+="&offset="+offset+"&total_size="+total+"&chunk_md5="+hex(MessageDigest.getInstance("MD5").digest(chunk));if(!uploadId.isEmpty())path+="&upload_id="+enc(uploadId);}
                else path+="&file_md5="+md5;
                JSONObject reply=null;
                for(int attempt=0;;attempt++){
                    try{Object raw=request("PUT",path,null,token,chunk);if(!(raw instanceof JSONObject))throw new IOException("Неожиданный ответ загрузки");reply=(JSONObject)raw;break;}
                    catch(ApiException e){if(attempt>=1||!(e.status==503||e.status==524||(e.status==409&&e.code!=303)))throw e;Thread.sleep(5000);}
                    catch(java.net.SocketTimeoutException e){if(attempt>=1||!chunked||uploadId.isEmpty())throw e;Thread.sleep(3000);}
                }
                offset+=length;
                if(offset==total){if(!md5.equalsIgnoreCase(reply.optString("fast_hash"))||reply.optString("name").isEmpty())throw new IOException("API не подтвердил хеш загруженной книги");return reply;}
                uploadId=reply.optString("upload_id");if(uploadId.isEmpty()||reply.optLong("offset",-1)!=offset)throw new IOException("API вернул неверное смещение загрузки");
            }
        }
        throw new IOException("Пустая книга");
    }
}
