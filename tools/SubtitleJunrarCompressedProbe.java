import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import com.github.junrar.exception.RarException;

/** Trusted upstream-generated synthetic RAR5 fixtures. Research only, no extraction to disk. */
public final class SubtitleJunrarCompressedProbe {
    static final String ORACLE="ae9df0480568cad2c176c7a0cb228a0676ce927a3fbc7df80ae324edc7bf24b0";
    static String digest(byte[] data)throws Exception{
        StringBuilder s=new StringBuilder();
        for(byte v:MessageDigest.getInstance("SHA-256").digest(data))
            s.append(String.format(java.util.Locale.ROOT,"%02x",v&255));
        return s.toString();
    }
    static void require(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why);}
    static void reject(File input,String reason)throws Exception{
        boolean rejected=false;
        try{SubtitleJunrarProbe.verify(input,"med.bin",true);}
        catch(IOException|RarException e){
            if(reason!=null&&!reason.equals(e.getMessage()))throw e;
            rejected=true;System.out.println(input.getName()+" rejected "+e.getClass().getSimpleName());
        }
        require(rejected,"invalid compressed fixture accepted");
    }
    public static void main(String[] args)throws Exception{
        require(args.length==1,"fixture directory required");
        Path root=Paths.get(args[0]);int checks=0;
        for(String name:new String[]{"m3-plain-128k.rar","m5-plain-128k.rar"}){
            byte[] decoded=SubtitleJunrarProbe.verify(root.resolve(name).toFile(),"med.bin",true);
            require(decoded.length==307200&&ORACLE.equals(digest(decoded)),"oracle digest");
            System.out.println(name+" verified length="+decoded.length+" sha256="+digest(decoded));checks++;
        }
        byte[] original=Files.readAllBytes(root.resolve("m3-plain-128k.rar"));
        Path corrupt=Files.createTempFile(root,"corrupt-", ".rar"), truncated=Files.createTempFile(root,"truncated-", ".rar");
        try{
            byte[] changed=original.clone();changed[changed.length/2]^=(byte)255;
            Files.write(corrupt,changed);reject(corrupt.toFile(),null);checks++;
            Files.write(truncated,java.util.Arrays.copyOf(original,original.length-4096));reject(truncated.toFile(),null);checks++;
            reject(root.resolve("m3-1gb-claim.rar").toFile(),"dictionary claim");checks++;
        }finally{Files.deleteIfExists(corrupt);Files.deleteIfExists(truncated);}
        System.out.println("PASS Junrar compressed RAR5 checks="+checks);
    }
}
