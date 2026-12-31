package com.neuropilot.assistant;

import com.neuropilot.core.GmailPolicy;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Fixed Google endpoint, foreground callers only, no logging or disk cache. */
final class GmailApi {
    private static final String ROOT="https://gmail.googleapis.com/gmail/v1/users/me/";
    private final String token;
    GmailApi(String token){if(token==null||token.trim().isEmpty())throw new IllegalArgumentException();this.token=token;}
    record Mail(String id,String thread,String from,String replyTo,String subject,String snippet,String messageId,boolean important,boolean unread) {
        boolean eligible(){return GmailPolicy.eligible(from,replyTo,subject,snippet,messageId,thread);}
        String recipient(){return GmailPolicy.mailbox(replyTo.trim().isEmpty()?from:replyTo);}
    }
    private JSONObject request(String path,JSONObject post)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(ROOT+path).openConnection();
        try {
            c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");
            if(post!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=UTF-8");byte[] b=post.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(b.length);try(OutputStream out=c.getOutputStream()){out.write(b);}}
            int code=c.getResponseCode();if(code<200||code>=300)throw new IOException("HTTP "+code);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2_000_000)throw new IOException("Response too large");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));
            }
        }finally{c.disconnect();}
    }
    String account()throws Exception{return request("profile?fields=emailAddress",null).getString("emailAddress");}
    List<Mail> inbox(boolean importantOnly,boolean unreadOnly)throws Exception{
        String path="messages?labelIds=INBOX&maxResults=10&fields=messages(id),nextPageToken"+(importantOnly?"&labelIds=IMPORTANT":"")+(unreadOnly?"&labelIds=UNREAD":"");
        JSONArray a=request(path,null).optJSONArray("messages");List<Mail> result=new ArrayList<>();
        if(a!=null)for(int i=0;i<a.length();i++){
            String id=a.getJSONObject(i).getString("id");if(!GmailPolicy.safeId(id))continue;
            JSONObject m=request("messages/"+id+"?format=metadata&metadataHeaders=From&metadataHeaders=Reply-To&metadataHeaders=Subject&metadataHeaders=Message-ID&fields=id,threadId,labelIds,snippet,payload(headers)",null);
            JSONArray h=m.getJSONObject("payload").optJSONArray("headers"), labels=m.optJSONArray("labelIds");
            result.add(new Mail(id,m.optString("threadId"),header(h,"From"),header(h,"Reply-To"),header(h,"Subject"),m.optString("snippet"),header(h,"Message-ID"),has(labels,"IMPORTANT"),has(labels,"UNREAD")));
        }return result;
    }
    private static String header(JSONArray h,String name){String value="";boolean seen=false;if(h!=null)for(int i=0;i<h.length();i++){JSONObject x=h.optJSONObject(i);if(x!=null&&name.equalsIgnoreCase(x.optString("name"))){if(seen)return "\nINVALID";seen=true;value=x.optString("value");}}return value;}
    private static boolean has(JSONArray a,String s){if(a!=null)for(int i=0;i<a.length();i++)if(s.equals(a.optString(i)))return true;return false;}
    String read(Mail m)throws Exception{
        if(!GmailPolicy.safeId(m.id()))throw new IllegalArgumentException();
        JSONObject data=request("messages/"+m.id()+"?format=full&fields=snippet,payload",null);
        String text=plain(data.optJSONObject("payload"),0);if(text.trim().isEmpty())return "[Plain text unavailable; open Gmail to read HTML or attachments.]\n"+data.optString("snippet");
        return text.length()>12000?text.substring(0,12000)+"\n[Preview truncated]":text;
    }
    private static String plain(JSONObject p,int depth){
        if(p==null||depth>8||!p.optString("filename").isEmpty())return "";
        if("text/plain".equalsIgnoreCase(p.optString("mimeType"))){JSONObject b=p.optJSONObject("body");String s=b==null?"":b.optString("data");if(s.length()>180000)return "";try{return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}catch(IllegalArgumentException e){return "";}}
        JSONArray a=p.optJSONArray("parts");if(a!=null)for(int i=0;i<a.length();i++){String s=plain(a.optJSONObject(i),depth+1);if(!s.trim().isEmpty())return s;}return "";
    }
    void draft(Mail m,String body)throws Exception{
        if(!m.eligible())throw new IllegalArgumentException("Draft not eligible");
        JSONObject message=new JSONObject().put("threadId",m.thread()).put("raw",GmailPolicy.rawReply(m.recipient(),m.subject(),m.messageId(),body));
        JSONObject response=request("drafts",new JSONObject().put("message",message));if(response.optString("id").trim().isEmpty())throw new IOException("Draft confirmation missing");
    }
}
