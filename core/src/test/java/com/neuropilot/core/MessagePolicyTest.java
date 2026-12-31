package com.neuropilot.core;
import static com.neuropilot.core.MessagePolicy.*;
import static com.neuropilot.core.MessagePolicy.Mode.*;
public class MessagePolicyTest {
    static int n;
    static void eq(Object a,Object b){n++;if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        String pkg="com.whatsapp", body="Hello, are you free?";
        for(String s:new String[]{"OTP is 123456","Your code is １２３４５６","PIN","bank details","123-456","1 2 3 4","hi\u200bthere","CVV","recovery code","UPI","Aadhaar","verification"})eq(classify(s),Risk.SENSITIVE);
        for(String s:new String[]{"https://example.com","www.example.com","You won a prize","send money","bit.ly/x","urgent reply","refund"})eq(classify(s),Risk.SUSPICIOUS);
        for(String s:new String[]{null,"","   ","x".repeat(1501)})eq(classify(s),Risk.UNSUPPORTED);
        for(String s:new String[]{body,"Hello there","Meet at 5","Hi there!"})eq(classify(s),Risk.NORMAL);
        for(String s:new String[]{pkg,"com.whatsapp.w4b","com.google.android.apps.messaging","com.samsung.android.messaging"})eq(supported(s),true);
        for(String s:new String[]{null,"com.fake","com.whatsapp.clone"})eq(supported(s),false);
        for(Mode m:Mode.values())eq(eligible(m,pkg,false,"Friend",body),m!=OFF);
        eq(eligible(null,pkg,false,"Friend",body),false);eq(eligible(MANUAL,pkg,true,"Friend",body),false);eq(eligible(MANUAL,pkg,false,"OTP",body),false);eq(eligible(MANUAL,pkg,false,"",body),false);eq(eligible(MANUAL,pkg,false,"Friend","123456"),false);eq(eligible(MANUAL,"com.fake",false,"Friend",body),false);
        eq(draft(OFF,body,false),"");eq(draft(MANUAL,body,false),"");eq(draft(STUDY,"123456",false),"");eq(draft(MEETING,body,false),"I'm in a meeting. I'll reply later.");eq(draft(STUDY,body,true),"I'm studying right now. I'll reply when I'm free.");eq(draft(SLEEP,body,false),"I'm unavailable right now. I'll reply later.");eq(draft(SUGGESTION,body,false),"Thanks for your message. I'll get back to you.");
        eq(validReply("Thanks!"),true);eq(validReply("OTP 123456"),false);eq(validReply("https://example.com"),false);eq(validReply("x".repeat(501)),false);eq(validReply(null),false);
        System.out.println(n+" message policy checks passed");
    }
}
