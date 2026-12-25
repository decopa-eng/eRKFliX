package dev.jdtech.jellyfin.player.local.archive;

import java.io.IOException;
import java.util.Locale;
import java.util.Random;

/** Compare the optimized validator with the exact prior implementation. */
public final class StrictSrtParity {
    interface Check { int run() throws IOException; }
    static String result(Check c) throws IOException {
        try { return "ok:"+c.run(); }
        catch(IOException e){return "reject:"+e.getMessage();}
    }
    static int comparisons=0;
    static void compare(String s,long runtime)throws IOException{
        String before=result(()->ReferenceStrictSrt.validate(s,runtime));
        String after=result(()->StrictSrt.validate(s,runtime));
        if(!before.equals(after))throw new AssertionError("parity case "+comparisons+" "+before+" != "+after);
        comparisons++;
    }
    static String cue(String index,String timing,String body){return index+"\n"+timing+"\n"+body+"\n\n";}
    public static void main(String[] args)throws Exception{
        String timing="00:00:01,000 --> 00:00:02,000";
        String good=cue("1",timing,"İkinci bölüm.");
        String[] indices={"","0","1","000000001","123456789","1234567890"," 1","1 ","-1","+1","１","١","\t","1\t2"};
        String[] timings={timing,"00:00:01,000\t-->\t00:00:02,000","00:00:02,000 --> 00:00:02,000","00:00:03,000 --> 00:00:02,000","00:00:60,000 --> 00:01:02,000","00:00:01.000 --> 00:00:02.000","","00:00:01,000  -->  00:00:02,000"};
        String[] bodies={""," ","\t","  İkinci bölüm. ","line\nline","<i>style</i>","{x}","a\n"+timing,"a\n \n1","é","\u00a0","\u0001","a\r\nb"};
        for(String index:indices)for(String t:timings)for(String body:bodies)compare(cue(index,t,body),0);
        for(long runtime:new long[]{-1,0,1,2000,360000000L,360000001L,Long.MAX_VALUE}){
            compare(good,runtime);compare(null,runtime);compare("",runtime);
        }
        for(int n:new int[]{8190,8191,8192,8193,16384}){
            char[] chars=new char[n];java.util.Arrays.fill(chars,'a');
            compare(cue("1",timing,new String(chars)),0);
        }
        StringBuilder many=new StringBuilder();
        for(int i=1;i<=20001;i++){
            many.append(cue(Integer.toString(i),timing,"same"));
            if(i>=19999)compare(many.toString(),0);
        }
        Random random=new Random(24680);
        char[] alphabet={'0','1','9',' ','\t','\n','\r',':',',','-','>','<','{','}','İ','ç','\u00a0'};
        for(int i=0;i<4096;i++){
            StringBuilder sample=new StringBuilder(good);
            int count=1+random.nextInt(4);
            for(int j=0;j<count;j++){
                int at=random.nextInt(sample.length());
                if(random.nextBoolean())sample.setCharAt(at,alphabet[random.nextInt(alphabet.length)]);
                else sample.insert(at,alphabet[random.nextInt(alphabet.length)]);
            }
            compare(sample.toString(),0);
        }
        System.out.println("PASS exact StrictSrt validation parity comparisons="+comparisons);
    }
}
