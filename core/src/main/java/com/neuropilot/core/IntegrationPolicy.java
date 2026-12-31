package com.neuropilot.core;
import java.util.List;
import java.util.Set;
/** Explicitly chosen preferences and reviewed routine presets. No learned personal data. */
public final class IntegrationPolicy {
    private IntegrationPolicy() {}
    private static final Set<String> LANG=Set.of("hi-IN","en-IN","ur-PK");
    private static final Set<String> MODULES=Set.of("voice assistant","gesture lab","eye lab","remote control","security center","screen vision","preferences","personal memory","context intelligence","digital secretary");
    public static String language(String value){return value!=null&&LANG.contains(value)?value:"en-IN";}
    public static int languageIndex(String value){return switch(language(value)){case "en-IN"->1;case "ur-PK"->2;default->0;};}
    public static int style(int value){return value>=0&&value<=2?value:0;}
    public static boolean localModule(String value){return value!=null&&MODULES.contains(value);}
    public static String routine(String id){if(id==null)return "";return switch(id){case "study"->"volume down; call manager";case "communication"->"message manager; gmail manager";case "device"->"settings; volume down";default->"";};}
    public static boolean communicationsAllowed(boolean paused, String mode){return !paused&&mode!=null&&!mode.equals("OFF");}
    public static boolean validImageSize(int width,int height){return width>0&&height>0&&width<=12000&&height<=12000&&(long)width*height<=48_000_000L;}
}
