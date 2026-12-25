"""Research only: original tiny RAR4/RAR5 STORE fixtures; observe system libarchive.
No archive-provided paths written, no compression implementation, no network.
"""
import ctypes as C, ctypes.util, struct, zlib
P=C.c_void_p; I=C.c_int; S=C.c_size_t
lib=C.CDLL(ctypes.util.find_library('archive'))
def bind(name,restype,*args):
    f=getattr(lib,name); f.restype=restype; f.argtypes=args; return f
version=bind('archive_version_string',C.c_char_p)
new=bind('archive_read_new',P);free=bind('archive_read_free',I,P)
rar=bind('archive_read_support_format_rar',I,P);rar5=bind('archive_read_support_format_rar5',I,P)
openmem=bind('archive_read_open_memory',I,P,P,S);nexthead=bind('archive_read_next_header',I,P,C.POINTER(P));read=bind('archive_read_data',C.c_ssize_t,P,P,S)
name=bind('archive_entry_pathname',C.c_char_p,P);size=bind('archive_entry_size',C.c_longlong,P);kind=bind('archive_entry_filetype',I,P)
crc=lambda b:zlib.crc32(b)&0xffffffff
text='1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n'.encode()
def vint(n):
    b=bytearray()
    while n>=128:b.append((n&127)|128);n>>=7
    b.append(n);return bytes(b)
def h4(t,flags,body):
    b=struct.pack('<BHH',t,flags,7+len(body))+body;return struct.pack('<H',crc(b)&65535)+b
def h5(body):
    b=vint(len(body))+body;return struct.pack('<I',crc(b))+b
def archive(v,n=b'test.srt',data=text,checksum=None,attr=0o100644,main_flags=0,end_flags=0,include_end=True):
    c=crc(data) if checksum is None else checksum
    if v==4:
        f=struct.pack('<IIBIIBBHI',len(data),len(data),3,c,0,29,0x30,len(n),attr)+n
        return b'Rar!\x1a\x07\x00'+h4(0x73,0,b'\0'*6)+h4(0x74,0x8000,f)+data+h4(0x7b,0x4000,b'')
    f=b''.join(map(vint,[2,2,len(data),4,len(data),attr]))+struct.pack('<I',c)+b''.join(map(vint,[0,1,len(n)]))+n
    return b'Rar!\x1a\x07\x01\x00'+h5(b'\x01\x00'+vint(main_flags))+h5(f)+data+(h5(b'\x05\x00'+vint(end_flags)) if include_end else b'')
def inspect(blob,v):
    a=new();assert a
    try:
        assert (rar if v==4 else rar5)(a)==0
        backing=C.create_string_buffer(blob);status=openmem(a,backing,len(blob))
        if status!=0:return ('open',status)
        e=P();status=nexthead(a,C.byref(e))
        if status!=0:return ('header',status)
        n=name(e);s=size(e);k=kind(e);out=bytearray();buf=C.create_string_buffer(32768)
        if s<0 or s>4*1024*1024:return ('size',s)
        while True:
            got=read(a,buf,len(buf))
            if got<0:return ('read',got,n,k,len(out))
            if got==0:break
            out+=buf.raw[:got]
            if len(out)>s or len(out)>4*1024*1024:return ('limit',len(out))
        return ('ok',n,k,s,bytes(out)==text,nexthead(a,C.byref(e)))
    finally:free(a)
if __name__=='__main__':
    print(version().decode())
    count=0
    for v in (4,5):
        good=archive(v)
        fixtures=[('valid',good),('bad CRC',archive(v,checksum=crc(text)^1)),('traversal',archive(v,n=b'../x.srt')),('truncated',good[:-15]),('symlink',archive(v,attr=0o120777))]
        for label,b in fixtures:
            observed=inspect(b,v)
            print(v,label,observed,flush=True)
            if label=='valid':
                assert observed==('ok',b'test.srt',0o100000,len(text),True,1),observed
                count+=1
            elif label=='truncated':
                assert observed[0]!='ok',observed
                count+=1
            # Other outcomes are observational: a fixed reader may reject more.
    print('PASS positive/truncation gates='+str(count)+' observations=10')
