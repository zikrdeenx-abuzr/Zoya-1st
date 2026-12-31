package com.neuropilot.assistant;

import com.neuropilot.core.ConversationPolicy;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.json.JSONObject;

/** One approved synthesis request. No disk cache, credentials or redirects. */
final class SpeechClient {
    static final int MAX_BYTES=24000*2*45;
    private SpeechClient(){}
    static byte[] synthesize(String origin,String token,String text,String provider,String language)throws Exception{
        URI u=URI.create(origin.trim());
        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new IllegalArgumentException("HTTPS origin only");
        if(!token.matches("[A-Za-z0-9_-]{32,128}")||!ConversationPolicy.allowed(text)||!ConversationPolicy.validReply(text)||!Set.of("gemini","elevenlabs").contains(provider)||!Set.of("hi-IN","en-IN","ur-PK").contains(language))throw new IllegalArgumentException("Invalid input");
        HttpsURLConnection c=(HttpsURLConnection)u.resolve("/v1/speech").toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(35000);c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Authorization","Bearer "+token);
        try{
            byte[] data=new JSONObject().put("text",text).put("provider",provider).put("language",language).toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);try(OutputStream out=c.getOutputStream()){out.write(data);}
            if(c.getResponseCode()!=200||!provider.equals(c.getHeaderField("X-Pilot-Provider"))||!"pcm_s16le_24000_mono".equals(c.getHeaderField("X-Pilot-Audio"))||!"application/octet-stream".equals(c.getContentType()))throw new IOException("Invalid speech response");
            ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted()||b.size()+n>MAX_BYTES)throw new IOException("Interrupted or oversized audio");b.write(buf,0,n);}}
            byte[] pcm=b.toByteArray();if(pcm.length==0||pcm.length%2!=0)throw new IOException("Invalid PCM");return pcm;
        }finally{c.disconnect();}
    }
}
