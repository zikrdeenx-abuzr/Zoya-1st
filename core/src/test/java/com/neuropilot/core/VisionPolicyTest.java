package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.VisionPolicy.*;
public class VisionPolicyTest {
 static int n; static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static void reject(Runnable r){n++;try{r.run();throw new AssertionError("accepted invalid size");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  eq(decodeSize(100,200),new Size(100,200));eq(decodeSize(4000,2000),new Size(2400,1200));eq(decodeSize(2000,4000),new Size(1200,2400));eq(decodeSize(12000,1),new Size(2400,1));
  for(int[] s:new int[][]{{0,1},{1,0},{-1,1},{1,-1},{12001,1},{1,12001},{12000,12000},{Integer.MAX_VALUE,Integer.MAX_VALUE}})reject(()->decodeSize(s[0],s[1]));
  for(boolean v:new boolean[]{false,true})for(boolean a:new boolean[]{false,true})for(long t:new long[]{-1,0,1,89999,90000,Long.MAX_VALUE})eq(active(v,a,0,t),v&&a&&t>=0&&t<90000);
  eq(active(true,true,-1,0),false);eq(active(true,true,10,9),false);eq(frameDue(-1,0),true);eq(frameDue(-1,-1),false);eq(frameDue(-2,1000),false);
  for(long t:new long[]{-1,0,100,899,900,901,3000,3001,Long.MAX_VALUE}){eq(frameDue(0,t),t>=900);eq(fresh(0,t),t>=0&&t<=3000);}
  eq(fresh(100,99),false);eq(fresh(-1,0),false);
  eq(cleanText(null),"");eq(cleanText(" hello\u202e\u0000\nhindi "),"hello\nhindi");eq(cleanText("😀".repeat(12001)),"😀".repeat(12000));
  eq(combined("abc","abc"),"abc");eq(combined("","hindi"),"hindi");eq(combined("abc",null),"abc");eq(combined("abc","hindi"),"Latin / English:\nabc\n\nDevanagari / Hindi:\nhindi");eq(combined("a".repeat(12000),"b".repeat(12000)).length()<12000,true);
  eq(labels(null),List.of());eq(labels(Arrays.asList(null,new Label(null,.9),new Label("",.9),new Label("bad",Double.NaN),new Label("bad",Double.POSITIVE_INFINITY),new Label("bad",.64),new Label("bad",1.01),new Label("x".repeat(81),.8))),List.of());
  eq(labels(List.of(new Label("Cat",.7),new Label("cat",.9),new Label("Dog",.8))),List.of(new Label("cat",.9),new Label("Dog",.8)));
  eq(labels(List.of(new Label("z",.8),new Label("a",.8))),List.of(new Label("a",.8),new Label("z",.8)));
  var many=new ArrayList<Label>();for(int i=0;i<12;i++)many.add(new Label("label "+i,.66+i*.02));eq(labels(many).size(),5);eq(labels(many).get(0).text(),"label 11");eq(labels(List.of(new Label("threshold",.65))).size(),1);
  System.out.println(n+" vision policy checks passed");
 }
}
