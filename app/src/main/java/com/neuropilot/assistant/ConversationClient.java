package com.neuropilot.assistant;
import com.neuropilot.core.ConversationPolicy;
import com.neuropilot.core.PersonalizationPolicy;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class ConversationClient {
    record Reply(String text,String provider) {}
    static Reply chat(String origin,String token,String question,List<String> history,List<String> providers,String language,PersonalizationPolicy.Style style)throws Exception{
        Objects.requireNonNull(style);
        URI u=URI.create(origin.trim());
        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new IllegalArgumentException("HTTPS origin only");
        if(!token.matches("[A-Za-z0-9_-]{32,128}")||!ConversationPolicy.allowed(question)||!ConversationPolicy.route(providers)||history.size()>2||!history.stream().allMatch(ConversationPolicy::allowed)||!Set.of("hi-IN","en-IN","ur-PK").contains(language))throw new IllegalArgumentException("Invalid input");
        HttpsURLConnection c=(HttpsURLConnection)u.resolve("/v1/chat").toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(35000);c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Authorization","Bearer "+token);
        try{
            byte[] data=new JSONObject().put("text",question).put("history",new JSONArray(history)).put("providers",new JSONArray(providers)).put("language",language).put("style",style.id).toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            if(c.getResponseCode()!=200)throw new IOException("Gateway rejected request");
            ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[1024];int n;while((n=in.read(buf))!=-1){if(b.size()+n>8192)throw new IOException("Response too large");b.write(buf,0,n);}}
            JSONObject obj=new JSONObject(b.toString("UTF-8"));Object raw=obj.opt("reply");String provider=c.getHeaderField("X-Pilot-Provider");
            if(obj.length()!=1||!(raw instanceof String)||!ConversationPolicy.validReply((String)raw)||!providers.contains(provider))throw new IOException("Invalid reply");
            return new Reply((String)raw,provider);
        }finally{c.disconnect();}
    }
}
