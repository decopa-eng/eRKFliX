package dev.jdtech.jellyfin.player.local.archive;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.regex.*;

/** Bounded archive implementation; package-private. No network or player access. */
final class StrictSrt {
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
    /** Exact ASCII decimal index; no per-line regex compilation. */
    private static boolean cueIndex(String line){
        if(line.length()<1||line.length()>9)return false;
        for(int i=0;i<line.length();i++){char c=line.charAt(i);if(c<'0'||c>'9')return false;}
        return true;
    }
    /** Same predicate as String.trim().isEmpty(), without allocating a trimmed string. */
    private static boolean blank(String line){
        for(int i=0;i<line.length();i++)if(line.charAt(i)>' ')return false;
        return true;
    }
    static int validate(String text,long runtimeMs) throws IOException {
        need(text!=null&&text.length()>0&&text.length()<=MAX_BYTES&&runtimeMs>=0&&runtimeMs<=360000000L,"text/runtime bounds");
        // Line cursor, no split of the whole document into a second array.
        try(java.io.BufferedReader lines=new java.io.BufferedReader(new java.io.StringReader(text))){
            String line;int count=0;long previousStart=-1;
            Matcher m=TIMING.matcher("");
            while((line=lines.readLine())!=null){
                if(blank(line))continue;
                need(cueIndex(line),"cue index");
                need(++count<=MAX_CUES,"cue count");
                line=lines.readLine();need(line!=null&&line.length()<=128,"missing timing");
                need(m.reset(line).matches(),"timing syntax");
                long start=millis(m,1),end=millis(m,5);
                need(start>=previousStart&&end>start&&(runtimeMs==0||end<=runtimeMs+10000),"cue interval");previousStart=start;
                int size=0;boolean content=false;
                while((line=lines.readLine())!=null&&!blank(line)){
                    size+=line.length()+1;need(size<=MAX_TEXT,"cue text limit");content=true;
                    // A timing line within dialogue can indicate a missing block separator.
                    need(!m.reset(line).matches(),"missing cue separator");
                    // This strict subset preserves plain dialogue only. Styled/markup input is unsupported.
                    need(line.indexOf('<')<0&&line.indexOf('>')<0&&line.indexOf('{')<0&&line.indexOf('}')<0,"unsupported styled text");
                }
                need(content,"empty cue");
            }
            need(count>0,"no cues");return count;
        }
    }
}
