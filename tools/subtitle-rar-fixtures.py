"""Create only original tiny synthetic STORE fixtures in a caller-owned empty directory."""
import importlib.util, pathlib, sys
p=pathlib.Path(__file__).with_name("subtitle-rar-reader-probe.py")
spec=importlib.util.spec_from_file_location("rarprobe",p)
mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
out=pathlib.Path(sys.argv[1]);out.mkdir(exist_ok=False)
for v in (4,5):
    good=mod.archive(v)
    fixtures={"valid":good,"bad-crc":mod.archive(v,checksum=mod.crc(mod.text)^1),"traversal":mod.archive(v,n=b"../x.srt"),"truncated":good[:-15],"symlink":mod.archive(v,attr=0o120777)}
    for label,blob in fixtures.items():
        with (out/f"{v}-{label}.rar").open("xb") as f:f.write(blob)
for label,blob in {"solid-main":mod.archive(5,main_flags=4),"volume-main":mod.archive(5,main_flags=1),"next-volume":mod.archive(5,end_flags=1),"missing-end":mod.archive(5,include_end=False)}.items():
    with (out/f"5-{label}.rar").open("xb") as f:f.write(blob)
print("Created 14 synthetic RAR STORE fixtures")
