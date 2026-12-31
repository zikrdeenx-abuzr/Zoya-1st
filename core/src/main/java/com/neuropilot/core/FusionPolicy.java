package com.neuropilot.core;
import java.util.*;
/** Sequential, local corroboration of a fixed command. No execution or cloud access. */
public final class FusionPolicy {
 public static final long PROPOSAL_MS=240_000, REVIEW_MS=30_000;
 public static final List<String> TILES=List.of("camera","settings","volume down","volume up");
 public enum Source {VOICE, TYPED, HAND, EYE}
 public record Proposal(String command, Source source,long at){}
 public record Match(Proposal proposal,Source source,long at){}
 private FusionPolicy(){}
 public static String tile(int index){return index>=0&&index<TILES.size()?TILES.get(index):"";}
 public static String canonical(List<String> steps){return steps!=null&&steps.size()==1&&steps.get(0)!=null&&TILES.contains(steps.get(0))?steps.get(0):"";}
 public static Proposal propose(String text,Source source,long now){
  if(now<0||(source!=Source.VOICE&&source!=Source.TYPED))return null;
  String cmd=canonical(BrainPolicy.localPlan(text));return cmd.isEmpty()?null:new Proposal(cmd,source,now);
 }
 private static boolean fresh(long then,long now,long limit){return then>=0&&now>=then&&now-then<=limit;}
 public static boolean valid(Proposal p,long now){return p!=null&&p.command()!=null&&TILES.contains(p.command())&&(p.source()==Source.VOICE||p.source()==Source.TYPED)&&fresh(p.at(),now,PROPOSAL_MS);}
 public static Match match(Proposal p,Source source,int tile,long now){return valid(p,now)&&(source==Source.HAND||source==Source.EYE)&&p.command().equals(tile(tile))?new Match(p,source,now):null;}
 public static String review(Match m,long now){return m!=null&&valid(m.proposal(),now)&&(m.source()==Source.HAND||m.source()==Source.EYE)&&m.at()>=m.proposal().at()&&fresh(m.at(),now,REVIEW_MS)?m.proposal().command():"";}
 /** OCR is display-only; never feeds propose, match, review, or the planner. */
 public static String context(String raw){if(raw==null)return "";String clean=raw.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();int end=clean.offsetByCodePoints(0,Math.min(200,clean.codePointCount(0,clean.length())));return clean.substring(0,end);}
}
