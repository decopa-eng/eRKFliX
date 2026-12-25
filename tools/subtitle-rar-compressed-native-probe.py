"""Independent native observation of trusted upstream compressed RAR5 fixture bytes."""
import ctypes as C, hashlib, importlib.util, pathlib, sys
p=pathlib.Path(__file__).with_name("subtitle-rar-reader-probe.py")
spec=importlib.util.spec_from_file_location("rarprobe",p)
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
expected="ae9df0480568cad2c176c7a0cb228a0676ce927a3fbc7df80ae324edc7bf24b0"
def probe(path):
    blob=path.read_bytes()
    assert 0<len(blob)<1024*1024
    a=m.new();assert a
    try:
        assert m.rar5(a)==0
        backing=C.create_string_buffer(blob);assert m.openmem(a,backing,len(blob))==0
        e=m.P();assert m.nexthead(a,C.byref(e))==0
        assert m.name(e)==b"med.bin" and m.kind(e)==0o100000 and m.size(e)==307200
        digest=hashlib.sha256();count=0;buf=C.create_string_buffer(32768)
        while True:
            n=m.read(a,buf,len(buf))
            assert n>=0
            if n==0:break
            count+=n;assert count<=307200;digest.update(buf.raw[:n])
        assert count==307200 and digest.hexdigest()==expected
        assert m.nexthead(a,C.byref(e))==1
        print(path.name,"verified",count,digest.hexdigest())
    finally:m.free(a)
if __name__=="__main__":
    print(m.version().decode())
    for name in ("m3-plain-128k.rar","m5-plain-128k.rar"):
        probe(pathlib.Path(sys.argv[1],name))
    print("PASS native compressed RAR5 checks=2")
