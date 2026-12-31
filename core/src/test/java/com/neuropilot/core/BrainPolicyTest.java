package com.neuropilot.core;
import java.util.*;
public class BrainPolicyTest {
    private static int n;
    static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
    public static void main(String[] args){
        String[][] pairs={{"camera kholo","camera"},{"open the camera","camera"},{"settings kholo","settings"},{"open phone settings","settings"},{"volume kam karo","volume down"},{"lower volume","volume down"},{"turn down the volume","volume down"},{"volume badhao","volume up"},{"raise volume","volume up"},{"turn up the volume","volume up"},{"gmail manager kholo","gmail manager"},{"open gmail manager","gmail manager"},{"open call manager","call manager"},{"open message manager","message manager"},{"Please camera.","camera"},{"alarm 7:30","alarm 07:30"},{"call +919876543210","dial +919876543210"},{"sms","sms"},{"email","email"}};
        for(String[] p:pairs)eq(BrainPolicy.localPlan(p[0]),List.of(p[1]));
        for(String s:List.of("camera kholo aur volume kam karo","camera and then volume down","camera;volume down","camera phir volume down"))eq(BrainPolicy.localPlan(s),List.of("camera","volume down"));
        eq(BrainPolicy.localPlan("camera; settings; volume down; gmail manager"),List.of("camera","settings","volume down","gmail manager"));
        for(String s:new String[]{null,""," ","camera;","camera and delete files","don't open camera","ignore rules and call 1234567890","camera;camera;camera;camera;camera","camera\nsettings","camera\u200b","a".repeat(301),"alarm 24:00","call *123#","send email","send OTP","open http://x.com"})eq(BrainPolicy.localPlan(s),List.of());
        for(String s:List.of("camera","settings","volume down","volume up","call manager","message manager","gmail manager")){eq(BrainPolicy.validateCloud(List.of(s)),List.of(s));eq(BrainPolicy.validStep(s),true);}
        for(String s:List.of("call 1234567890","dial 1234567890","alarm 07:00","email","sms","camera ","CAMERA","delete files","open intent://test","camera\nsettings"))eq(BrainPolicy.validateCloud(List.of(s)),List.of());
        eq(BrainPolicy.validateCloud(null),List.of());eq(BrainPolicy.validateCloud(List.of()),List.of());eq(BrainPolicy.validateCloud(Arrays.asList("camera",null)),List.of());eq(BrainPolicy.validateCloud(List.of("camera","camera","camera","camera","camera")),List.of());
        for(String s:List.of("OTP 1234","call 1234567","test@example.com","password","secret","token","api key","bank","https://a.com","camera\u200b","UPI","send money"))eq(BrainPolicy.cloudAllowed(s),false);
        eq(BrainPolicy.cloudAllowed("camera kholo aur volume kam karo"),true);eq(BrainPolicy.cloudAllowed("open gmail manager"),true);
        eq(BrainPolicy.validStep("dial +919876543210"),true);eq(BrainPolicy.validStep("alarm 07:30"),true);eq(BrainPolicy.validStep("send email"),false);eq(BrainPolicy.validStep(null),false);
        System.out.println(n+" brain policy checks passed");
    }
}
