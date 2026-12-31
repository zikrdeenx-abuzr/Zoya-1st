package com.neuropilot.assistant;
import com.neuropilot.core.RemotePolicy;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
final class RemoteClient {
    private RemoteClient(){}
    static String origin(String value){
        URI u=URI.create(value.trim());
        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new IllegalArgumentException("HTTPS origin required");
        return u.resolve("/").toString();
    }
    static JSONObject request(String origin,String token,String path,JSONObject body)throws Exception{
        if(!RemotePolicy.token(token))throw new IllegalArgumentException("Invalid key");
        return exchange(origin,token,path,body,4096);
    }
    static JSONObject callNotes(String origin,String token)throws Exception{
        if(!token.matches("[A-Za-z0-9_-]{32,128}"))throw new IllegalArgumentException("Invalid credential");
        return exchange(origin,token,"/v1/test-call-notes",null,65536);
    }
    private static JSONObject exchange(String origin,String token,String path,JSONObject body,int limit)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)URI.create(origin(origin)).resolve(path).toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(5000);c.setReadTimeout(5000);
        c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");
        try{
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(data.length);try(OutputStream o=c.getOutputStream()){o.write(data);}}
            if(c.getResponseCode()!=200)throw new IOException("Relay rejected request");
            ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[512];int n;while((n=in.read(buf))!=-1){if(b.size()+n>limit)throw new IOException("Response too large");b.write(buf,0,n);}}
            return new JSONObject(b.toString("UTF-8"));
        }finally{c.disconnect();}
    }
}
