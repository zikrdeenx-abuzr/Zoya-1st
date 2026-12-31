package com.neuropilot.assistant;
import com.neuropilot.core.BrainPolicy;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class BrainClient {
    private BrainClient(){}
    record Proposal(List<String> steps,String provider) {}
    static Proposal plan(String origin,String token,String text,List<String> providers)throws Exception{
        if(providers==null||providers.isEmpty()||providers.size()>2||!Set.of("gemini","openai","claude").containsAll(providers)||new HashSet<>(providers).size()!=providers.size())throw new IllegalArgumentException("Invalid route");
        URI u=URI.create(origin.trim());
        if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new IllegalArgumentException("HTTPS origin only");
        if(!token.matches("[A-Za-z0-9_-]{32,128}")||!BrainPolicy.cloudAllowed(text))throw new IllegalArgumentException("Invalid input");
        HttpsURLConnection c=(HttpsURLConnection)u.resolve("/v1/plan").toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(35000);c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Authorization","Bearer "+token);
        try{
            byte[] data=new JSONObject().put("text",text).put("providers",new JSONArray(providers)).toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            if(c.getResponseCode()!=200)throw new IOException("Gateway rejected request");
            ByteArrayOutputStream b=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[1024];int n;while((n=in.read(buf))!=-1){if(b.size()+n>8192)throw new IOException("Response too large");b.write(buf,0,n);}}
            JSONObject obj=new JSONObject(b.toString("UTF-8"));if(obj.length()!=1)throw new IOException("Invalid plan");JSONArray arr=obj.getJSONArray("steps");if(arr.length()>BrainPolicy.MAX_STEPS)throw new IOException("Too many actions");
            List<String> steps=new ArrayList<>();for(int i=0;i<arr.length();i++){Object s=arr.get(i);if(!(s instanceof String))throw new IOException("Invalid step");steps.add((String)s);}
            String used=c.getHeaderField("X-Pilot-Provider");
            if(used==null||!providers.contains(used))throw new IOException("Unexpected provider");
            List<String> validated=BrainPolicy.validateCloud(steps);
            if(!steps.isEmpty()&&validated.isEmpty())throw new IOException("Invalid plan");
            return new Proposal(validated,used);
        }finally{c.disconnect();}
    }
}
