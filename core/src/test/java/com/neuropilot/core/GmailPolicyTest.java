package com.neuropilot.core;
import static com.neuropilot.core.GmailPolicy.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
public class GmailPolicyTest {
    static int n;
    static void eq(Object a,Object b){n++;if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    static void reject(String to,String subject,String id,String body){n++;try{rawReply(to,subject,id,body);throw new AssertionError("accepted unsafe input");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        for(String s:new String[]{"alice@example.com","a.b+tag@example.org","Alice <alice@example.com>"})eq(!mailbox(s).isEmpty(),true);
        for(String s:new String[]{null,"","a@b","a@example.com,b@example.com","Alice <a@b.com> <b@b.com>","a@example.com\r\nBcc: bad@example.org","a..b@example.com","a@example.com;","a@example.com\u0000","Alice, Bob <a@example.com>"})eq(mailbox(s),"");
        for(String s:new String[]{"abc123","a_b-c"})eq(safeId(s),true);
        for(String s:new String[]{null,"","../drafts","a?b","a/b","x".repeat(129)})eq(safeId(s),false);
        for(String s:new String[]{"Hello","Good morning","Re: Meeting"})eq(safeSubject(s),true);
        for(String s:new String[]{null,"","\r\nBcc: test","x".repeat(181)})eq(safeSubject(s),false);
        for(String s:new String[]{"OTP","Password","Verification code","１２３４","api key","CVV","bank account"})eq(sensitive(s),true);
        for(String s:new String[]{"Thanks","Hello there","Meeting at 5","Good morning"})eq(sensitive(s),false);
        String from="Alice <alice@example.com>", id="<abc@example.com>", thread="abc123";
        eq(eligible(from,"","Meeting","Hello",id,thread),true);eq(eligible(from,"alice@example.com","Meeting","Hello",id,thread),true);
        eq(eligible(from,"other@example.com","Meeting","Hello",id,thread),false);eq(eligible("no-reply@example.com","","Meeting","Hello",id,thread),false);eq(eligible(from,"","Password reset","Hello",id,thread),false);eq(eligible(from,"","Meeting","OTP",id,thread),false);eq(eligible(from,"","Meeting","Hello","bad",thread),false);eq(eligible(from,"","Meeting","Hello",id,"../bad"),false);
        eq(template("ack",false),"Thank you for your email. I have received it.");eq(template("later",true).isEmpty(),false);eq(template("unknown",true),"");
        for(String to:new String[]{null,"","Alice <alice@example.com>","a@example.com\nBcc:x@y.com"})reject(to,"Hello",id,"Thanks");
        reject("alice@example.com","Hello\nBcc:x@y.com",id,"Thanks");reject("alice@example.com","Hello","bad","Thanks");reject("alice@example.com","Hello",id,"OTP 123456");reject("alice@example.com","Hello",id,"");reject("alice@example.com","Hello",id,"x".repeat(4001));
        String raw=rawReply("alice@example.com","Hello",id,"Thank you\nThanks");String mime=new String(Base64.getUrlDecoder().decode(raw),StandardCharsets.UTF_8);
        eq(mime.contains("To: alice@example.com\r\n"),true);eq(mime.contains("In-Reply-To: "+id),true);eq(mime.contains("References: "+id),true);eq(mime.contains("=?UTF-8?B?"),true);eq(mime.contains("Content-Transfer-Encoding: base64"),true);eq(raw.contains("="),false);
        eq(new String(Base64.getMimeDecoder().decode(mime.split("\r\n\r\n",2)[1]),StandardCharsets.UTF_8),"Thank you\r\nThanks");
        System.out.println(n+" Gmail policy checks passed");
    }
}
