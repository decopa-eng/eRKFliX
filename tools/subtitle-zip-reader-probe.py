"""Bounded synthetic ZIP reader behavior probe; not an archive importer."""
import pathlib, subprocess, tempfile, warnings, zipfile
JAVA = r'''
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class Probe {
  public static void main(String[] args) throws Exception {
    for (String path : args) {
      System.out.print(Path.of(path).getFileName()+" | ");
      try (ZipFile z = new ZipFile(path)) {
        var entries=z.entries(); int count=0, mismatch=0; long bytes=0;
        Set<String> names=new HashSet<>(); boolean duplicate=false;
        while(entries.hasMoreElements()) {
          var e=entries.nextElement(); count++; duplicate |= !names.add(e.getName());
          try(var in=z.getInputStream(e)) {
            CRC32 crc=new CRC32(); byte[] b=new byte[32768]; long n=0; int k;
            while((k=in.read(b))!=-1){ n+=k; if(n>1024*1024)throw new IOException("probe limit");crc.update(b,0,k); }
            bytes+=n; if(crc.getValue()!=e.getCrc()||n!=e.getSize())mismatch++;
          }
        }
        System.out.print("ZipFile OK count="+count+" dup="+duplicate+" bytes="+bytes+" integrityMismatch="+mismatch);
      } catch(Exception e) { System.out.print("ZipFile "+e.getClass().getSimpleName()); }
      try (var in=new ZipInputStream(Files.newInputStream(Path.of(path)))) {
        int count=0; long bytes=0; String first=""; byte[] b=new byte[32768]; ZipEntry e;
        while((e=in.getNextEntry())!=null){ if(count++==0)first=e.getName();int k;while((k=in.read(b))!=-1){bytes+=k;if(bytes>1024*1024)throw new IOException("probe limit");} }
        System.out.println(" | Stream OK count="+count+" bytes="+bytes+" first="+first);
      }catch(Exception e){System.out.println(" | Stream "+e.getClass().getSimpleName());}
    }
  }
}
'''
SRT=b'1\n00:00:01,000 --> 00:00:02,000\nTest\n'
with tempfile.TemporaryDirectory() as temp:
    p=pathlib.Path(temp)
    def make(name, entries, compression=zipfile.ZIP_STORED):
        with warnings.catch_warnings():
            warnings.simplefilter('ignore',UserWarning)
            with zipfile.ZipFile(p/name,'w',compression=compression) as z:
                for key,data in entries:z.writestr(key,data)
        return (p/name).read_bytes()
    original=make('01-valid.zip',[('good.srt',SRT)])
    bad=bytearray(original); start=30+len('good.srt');bad[start]^=1;(p/'02-bad-crc.zip').write_bytes(bad)
    bad=bytearray(original);bad[30:38]=b'evil.srt';(p/'03-name-mismatch.zip').write_bytes(bad)
    make('04-duplicate.zip',[('good.srt',SRT),('good.srt',SRT+b'X')])
    make('05-traversal.zip',[('../x.srt',SRT)])
    link=zipfile.ZipInfo('link.srt');link.create_system=3;link.external_attr=0o120777<<16
    make('06-symlink.zip',[(link,b'good.srt')])
    make('07-ratio.zip',[('large.srt',b'A'*65536)],zipfile.ZIP_DEFLATED)
    (p/'08-truncated-central.zip').write_bytes(original[:-22])
    (p/'Probe.java').write_text(JAVA)
    subprocess.run(['javac',str(p/'Probe.java')],check=True,timeout=30)
    subprocess.run(['java','-Xmx64m','-cp',str(p),'Probe',*[str(x) for x in sorted(p.glob('*.zip'))]],check=True,timeout=30)
