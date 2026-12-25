import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.regex.*;

/** Research only: strict SRT validation; no rendering or output publication. */
public final class SubtitleTextProbe {
    static final int MAX_BYTES=4*1024*1024, MAX_CUES=20000, MAX_TEXT=8192;
    static final Pattern TIMING=Pattern.compile("([0-9]{2}):([0-5][0-9]):([0-5][0-9]),([0-9]{3})[ \\t]+-->[ \\t]+([0-9]{2}):([0-5][0-9]):([0-5][0-9]),([0-9]{3})");
    enum Encoding { AUTO, WINDOWS_1254, ISO_8859_9 }
    static void need(boolean ok,String why) throws IOException {if(!ok)throw new IOException(why);}
    static String decode(byte[] b,int offset,Charset cs) throws IOException {
        return cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(b,offset,b.length-offset)).toString();
    }
    static boolean prefix(byte[] b,int... p){if(b.length<p.length)return false;for(int i=0;i<p.length;i++)if((b[i]&255)!=p[i])return false;return true;}
    static String normalize(byte[] b,Encoding mode) throws IOException {
        need(b!=null&&b.length>0&&b.length<=MAX_BYTES&&mode!=null,"input limits");
        String text;
        if(prefix(b,0xff,0xfe,0,0)||prefix(b,0,0,0xfe,0xff))throw new IOException("UTF-32 unsupported");
        if(prefix(b,0xef,0xbb,0xbf)){need(mode==Encoding.AUTO,"BOM conflict");text=decode(b,3,StandardCharsets.UTF_8);}
        else if(prefix(b,0xff,0xfe)){need(mode==Encoding.AUTO,"BOM conflict");text=decode(b,2,StandardCharsets.UTF_16LE);}
        else if(prefix(b,0xfe,0xff)){need(mode==Encoding.AUTO,"BOM conflict");text=decode(b,2,StandardCharsets.UTF_16BE);}
        else if(mode==Encoding.AUTO){text=decode(b,0,StandardCharsets.UTF_8);} // Legacy decoding requires explicit selection.
        else text=decode(b,0,Charset.forName(mode==Encoding.WINDOWS_1254?"windows-1254":"ISO-8859-9"));
        for(int i=0;i<text.length();){int cp=text.codePointAt(i);int type=Character.getType(cp);
            need((cp=='\n'||cp=='\r'||cp=='\t'||type!=Character.CONTROL)&&cp!=0xfffd&&cp!=0xfeff,"invalid text character");
            need(!(cp>=0x202a&&cp<=0x202e)&&!(cp>=0x2066&&cp<=0x2069),"bidi override unsupported");
            i+=Character.charCount(cp);
        }
        return text.replace("\r\n","\n").replace('\r','\n');
    }
    static long millis(Matcher m,int i){return ((Long.parseLong(m.group(i))*60+Long.parseLong(m.group(i+1)))*60+Long.parseLong(m.group(i+2)))*1000+Long.parseLong(m.group(i+3));}
    static int validate(String text,long runtimeMs) throws IOException {
        need(text!=null&&text.length()>0&&text.length()<=MAX_BYTES&&runtimeMs>=0&&runtimeMs<=360000000L,"text/runtime bounds");
        // Line cursor, no split of the whole document into a second array.
        try(java.io.BufferedReader lines=new java.io.BufferedReader(new java.io.StringReader(text))){
            String line;int count=0;long previousStart=-1;
            while((line=lines.readLine())!=null){
                if(line.trim().isEmpty())continue;
                need(line.matches("[0-9]{1,9}"),"cue index");
                need(++count<=MAX_CUES,"cue count");
                line=lines.readLine();need(line!=null&&line.length()<=128,"missing timing");
                Matcher m=TIMING.matcher(line);need(m.matches(),"timing syntax");
                long start=millis(m,1),end=millis(m,5);
                need(start>=previousStart&&end>start&&(runtimeMs==0||end<=runtimeMs+10000),"cue interval");previousStart=start;
                int size=0;boolean content=false;
                while((line=lines.readLine())!=null&&!line.trim().isEmpty()){
                    size+=line.length()+1;need(size<=MAX_TEXT,"cue text limit");content=true;
                    // A timing line within dialogue can indicate a missing block separator.
                    need(!TIMING.matcher(line).matches(),"missing cue separator");
                    // This strict subset preserves plain dialogue only. Styled/markup input is unsupported.
                    need(line.indexOf('<')<0&&line.indexOf('>')<0&&line.indexOf('{')<0&&line.indexOf('}')<0,"unsupported styled text");
                }
                need(content,"empty cue");
            }
            need(count>0,"no cues");return count;
        }
    }
    static byte[] encode(String s,Charset cs){return s.getBytes(cs);}
    static byte[] withBom(byte[] p,byte[] b){byte[] a=new byte[p.length+b.length];System.arraycopy(p,0,a,0,p.length);System.arraycopy(b,0,a,p.length,b.length);return a;}
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{try{c.run();}catch(IOException expected){return;}throw new AssertionError("unexpected acceptance");}
    public static void main(String[] args)throws Exception{
        String original="1\n00:00:01,000 --> 00:00:03,000\nİstanbul, çığ, şüphe, güzel.\n\n2\n00:00:02,500 --> 00:00:04,000\nÇevirmen: Örnek\n";
        int count=0;
        for(byte[] b:new byte[][]{encode(original,StandardCharsets.UTF_8),withBom(new byte[]{(byte)0xef,(byte)0xbb,(byte)0xbf},encode(original,StandardCharsets.UTF_8)),withBom(new byte[]{(byte)0xff,(byte)0xfe},encode(original,StandardCharsets.UTF_16LE)),withBom(new byte[]{(byte)0xfe,(byte)0xff},encode(original,StandardCharsets.UTF_16BE)),encode(original.replace("\n","\r\n"),StandardCharsets.UTF_8),encode(original.replace('\n','\r'),StandardCharsets.UTF_8)}){
            String s=normalize(b,Encoding.AUTO);if(!original.equals(s)||validate(s,4000)!=2)throw new AssertionError("roundtrip");count++;
        }
        for(Encoding e:new Encoding[]{Encoding.WINDOWS_1254,Encoding.ISO_8859_9}){
            byte[] b=encode(original,Charset.forName(e==Encoding.WINDOWS_1254?"windows-1254":"ISO-8859-9"));
            if(!normalize(b,e).equals(original))throw new AssertionError("legacy roundtrip");count++;
            reject(()->normalize(b,Encoding.AUTO));count++;
        }
        reject(()->normalize(new byte[]{(byte)0xc0,(byte)0xaf},Encoding.AUTO));count++;
        reject(()->normalize(new byte[]{(byte)0xff,(byte)0xfe,0},Encoding.AUTO));count++;
        reject(()->normalize(new byte[]{(byte)0xff,(byte)0xfe,0,0},Encoding.AUTO));count++;
        reject(()->normalize(encode("a\u0000b",StandardCharsets.UTF_8),Encoding.AUTO));count++;
        reject(()->normalize(encode("a\ufffdb",StandardCharsets.UTF_8),Encoding.AUTO));count++;
        reject(()->normalize(encode("a\u202eb",StandardCharsets.UTF_8),Encoding.AUTO));count++;
        reject(()->normalize(withBom(new byte[]{(byte)0xef,(byte)0xbb,(byte)0xbf},encode(original,StandardCharsets.UTF_8)),Encoding.WINDOWS_1254));count++;
        reject(()->normalize(new byte[MAX_BYTES+1],Encoding.AUTO));count++;
        reject(()->validate(original.replace("00:00:03,000","00:00:00,999"),0));count++;
        reject(()->validate(original.replace("00:00:01,000","00:60:01,000"),0));count++;
        reject(()->validate(original.replace("00:00:02,500","00:00:00,500"),0));count++;
        reject(()->validate(original.replace("00:00:04,000","00:10:04,000"),4000));count++;
        reject(()->validate(original.replace("Çevirmen: Örnek","<script>alert(1)</script>"),0));count++;
        reject(()->validate(original.replace("Çevirmen: Örnek",""),0));count++;
        reject(()->validate(original.replace("Çevirmen: Örnek",new String(new char[MAX_TEXT+1]).replace('\0','x')),0));count++;
        reject(()->validate("WEBVTT\n",0));count++;
        reject(()->validate("\n",0));count++;
        System.out.println("PASS strict SRT text checks="+count);
    }
}
