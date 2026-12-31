package com.neuropilot.core;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

/** Conservative, local-only draft policy. No network or send operations. */
public final class GmailPolicy {
    private GmailPolicy() {}
    private static final Pattern ADDRESS=Pattern.compile("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+");
    private static final Pattern MESSAGE_ID=Pattern.compile("<[A-Za-z0-9.!#$%&'*+/=?^_`{|}~@-]+>");
    public static boolean safeId(String id){return id!=null&&id.matches("[A-Za-z0-9_-]{1,128}");}
    public static String mailbox(String raw){
        if(raw==null||raw.length()>320||raw.codePoints().anyMatch(Character::isISOControl))return "";
        String s=raw.trim(); int l=s.indexOf('<'), r=s.indexOf('>');
        if(l>=0||r>=0){if(l<=0||r!=s.length()-1||s.indexOf('<',l+1)>=0||s.indexOf('>',r+1)>=0||s.substring(0,l).contains(",")||s.substring(0,l).contains(";"))return "";s=s.substring(l+1,r).trim();}
        return s.length()<=254&&ADDRESS.matcher(s).matches()&&!s.contains("..")?s:"";
    }
    public static boolean safeSubject(String s){return s!=null&&!s.trim().isEmpty()&&s.getBytes(StandardCharsets.UTF_8).length<=180&&!s.codePoints().anyMatch(Character::isISOControl);}
    public static boolean safeMessageId(String s){return s!=null&&s.length()<=250&&MESSAGE_ID.matcher(s).matches()&&s.contains("@");}
    public static boolean sensitive(String s){
        if(s==null)return true;
        String v=java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return v.matches("(?s).*(\\b(otp|password|passcode|pin|cvv|verification code|recovery code|reset code|security code|bank account|credit card|api key|private key)\\b|\\p{Nd}{4,}).*");
    }
    public static String template(String mode,boolean hindi){
        return switch(mode==null?"":mode){
            case "ack" -> "Thank you for your email. I have received it.";
            case "later" -> "Thank you for your email. I will review it and get back to you.";
            case "clarify" -> "Could you please share a little more information? Thank you.";
            default -> "";
        };
    }
    public static boolean eligible(String from,String replyTo,String subject,String snippet,String messageId,String threadId){
        String addr=mailbox(replyTo==null||replyTo.trim().isEmpty()?from:replyTo);
        String src=mailbox(from);
        return !addr.isEmpty()&&!src.isEmpty()&&addr.equalsIgnoreCase(src)&&!addr.toLowerCase(Locale.ROOT).matches(".*(no[-_.]?reply|do[-_.]?not[-_.]?reply).*" )&&safeSubject(subject)&&safeMessageId(messageId)&&safeId(threadId)&&!sensitive(subject)&&!sensitive(snippet);
    }
    public static String rawReply(String recipient,String subject,String messageId,String body){
        if(recipient==null||recipient.isEmpty()||!recipient.equals(mailbox(recipient))||!safeSubject(subject)||!safeMessageId(messageId)||body==null||body.trim().isEmpty()||body.length()>4000||sensitive(body)||body.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t'))throw new IllegalArgumentException("Unsafe draft");
        String subj=subject.regionMatches(true,0,"Re:",0,3)?subject:"Re: "+subject;
        // Fold UTF-8 encoded words on code point boundaries (RFC 2047, <=75 chars per word).
        StringBuilder encoded=new StringBuilder(), chunk=new StringBuilder();
        for(int cp:subj.codePoints().toArray()){
            String ch=new String(Character.toChars(cp));
            if((chunk.toString()+ch).getBytes(StandardCharsets.UTF_8).length>42){appendWord(encoded,chunk.toString());chunk.setLength(0);}chunk.append(ch);
        }
        if(chunk.length()>0)appendWord(encoded,chunk.toString());
        String normalized=body.replace("\r\n","\n").replace('\r','\n').replace("\n","\r\n");
        String mime="To: "+recipient+"\r\nSubject: "+encoded+"\r\nIn-Reply-To: "+messageId+"\r\nReferences: "+messageId+"\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"+Base64.getMimeEncoder(76,new byte[]{13,10}).encodeToString(normalized.getBytes(StandardCharsets.UTF_8))+"\r\n";
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mime.getBytes(StandardCharsets.UTF_8));
    }
    private static void appendWord(StringBuilder b,String s){if(b.length()>0)b.append("\r\n ");b.append("=?UTF-8?B?").append(Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8))).append("?=");}
}
