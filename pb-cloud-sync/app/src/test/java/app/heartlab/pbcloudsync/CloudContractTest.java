package app.heartlab.pbcloudsync;
import org.junit.*;
import org.json.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class CloudContractTest {
    private CloudAuth.Transport original;
    @Before public void setup(){original=CloudAuth.transport;}
    @After public void restore(){CloudAuth.transport=original;}
    private JSONObject tokens()throws Exception{return new JSONObject().put("access_token","dummy").put("refresh_token","refresh").put("expires_in",600);}
    @Test public void loginWithShopAndRefresh()throws Exception{
        CloudAuth.transport=(m,p,b,t,bytes)->{
            assertEquals("POST",m);
            if(p.equals("auth/renew-token")){assertEquals("refresh_token",b.getString("grant_type"));assertEquals("refresh",b.getString("refresh_token"));}
            else{assertEquals("auth/login-by-shop/pocketbook_de/1",p);assertEquals("reader@example.invalid",b.getString("username"));assertFalse(b.has("client_secret"));}
            return tokens();
        };
        CloudAuth.Provider p=new CloudAuth.Provider("pocketbook_de","1","Test","",false,true);
        assertEquals("dummy",CloudAuth.login("reader@example.invalid","test-password",p,"","","").getString("access_token"));
        assertEquals("refresh",CloudAuth.renew("refresh").getString("refresh_token"));
    }
    @Test public void discoverFromOfficialShops()throws Exception{
        CloudAuth.transport=(m,p,b,t,bytes)->new JSONArray().put(new JSONObject().put("shops",new JSONArray()
            .put(new JSONObject().put("name","PB").put("authenticationUrl","https://cloud.pocketbook.com/auth/login-by-shop/pocketbook_de/1"))
            .put(new JSONObject().put("name","Fake").put("authenticationUrl","https://example.invalid/auth/login-by-shop/evil/1"))));
        assertEquals(1,CloudAuth.shops("").size());
    }
    @Test public void wholeFileAndHash()throws Exception{
        File f=File.createTempFile("pbtest",".epub");try{
            try(OutputStream out=new FileOutputStream(f)){out.write(new byte[]{1,2,3});}
            CloudSync.Digests h=CloudSync.hashes(f);assertEquals("5289df737df57326fcdd22597afb1fac",h.md5);assertEquals(64,h.sha.length());
            CloudAuth.transport=(m,p,b,t,bytes)->{assertEquals("PUT",m);assertTrue(p.contains("force_overwrite=0"));assertTrue(p.contains("file_md5="+h.md5));assertArrayEquals(new byte[]{1,2,3},bytes);assertEquals("dummy",t);return new JSONObject().put("fast_hash",h.md5).put("name","book.epub");};
            assertEquals("book.epub",CloudAuth.upload("dummy",f,"book.epub",h.md5).getString("name"));
        }finally{f.delete();}
    }
    @Test public void chunksRespectOffsetAndServerSession()throws Exception{
        File f=File.createTempFile("pbtest",".pdf");try{
            try(RandomAccessFile raf=new RandomAccessFile(f,"rw")){raf.setLength(5*1024*1024+17);}
            String md5=CloudSync.hashes(f).md5;final int[] calls={0};
            CloudAuth.transport=(m,p,b,t,bytes)->{calls[0]++;assertTrue(p.contains("fast_hash="+md5));
                if(calls[0]==1){assertTrue(p.contains("offset=0"));assertEquals(5*1024*1024,bytes.length);return new JSONObject().put("upload_id","sample-id").put("offset",5242880);}
                assertTrue(p.contains("upload_id=sample-id"));assertTrue(p.contains("offset=5242880"));assertEquals(17,bytes.length);return new JSONObject().put("fast_hash",md5).put("name","book.pdf");};
            CloudAuth.upload("dummy",f,"book.pdf",md5);assertEquals(2,calls[0]);
        }finally{f.delete();}
    }
    @Test public void noOverwriteAndUnsupportedFormats(){
        assertEquals("novel-0123456789.fb2.zip",CloudSync.uniqueName("novel.fb2.zip","0123456789abcdef0123456789abcdef"));
        assertTrue(BookScanner.isBook("x.FB2.ZIP"));assertFalse(BookScanner.isBook("x.epub.part"));assertTrue(CloudSync.isPending("in_process"));assertFalse(CloudSync.isPending("failed"));
    }
    @Test public void statusDoesNotSwallowAuthError()throws Exception{
        CloudAuth.transport=(m,p,b,t,bytes)->{throw new CloudAuth.ApiException(401,224,"files");};
        try{CloudAuth.status("dummy","book.epub","abc");fail();}catch(CloudAuth.ApiException e){assertEquals(401,e.status);}
    }
}
