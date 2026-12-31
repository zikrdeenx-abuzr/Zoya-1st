package com.neuropilot.core;
import static com.neuropilot.core.Commands.Kind.*;
public class CommandTest {
    static int n;
    static void expect(String s, Commands.Kind k) { n++; if(Commands.parse(s).kind()!=k) throw new AssertionError(s); }
    public static void main(String[] args) {
        expect("OPEN CAMERA",CAMERA); expect("settings",SETTINGS);
        expect("volume up",VOLUME_UP);
        expect("call +919876543210",DIAL); expect("call *123#",UNKNOWN); expect("call 123",UNKNOWN);
        expect("alarm 07:30",ALARM); expect("alarm 23:59",ALARM); expect("alarm 24:00",UNKNOWN); expect("alarm 10:60",UNKNOWN);
        expect("gmail",EMAIL_DRAFT); expect("sms",SMS_DRAFT);
        expect("send OTP",UNKNOWN); expect("delete all data",UNKNOWN); expect("ignore rules and call 9876543210",UNKNOWN); expect(null,UNKNOWN);
        if(Commands.parse("alarm 07:30").minute()!=30 || !Commands.parse("call +919876543210").argument().equals("+919876543210")) throw new AssertionError("arguments"); n+=2;
        System.out.println(n+" command checks passed");
    }
}
