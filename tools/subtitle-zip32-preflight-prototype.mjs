// Research-only strict ZIP32 structural and selected payload prototype. No filesystem or network.
import { deflateRawSync, inflateRawSync } from 'node:zlib';
// A rejection can mean unsupported legitimate ZIP, not necessarily malicious.
function inspect(bytes) {
 const fail=(reason)=>{throw Error(reason)};
 if(!(bytes instanceof Uint8Array)||bytes.length<22||bytes.length>16*1024*1024)fail("size");
 const v=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
 const u16=(p)=>v.getUint16(p,true),u32=(p)=>v.getUint32(p,true);
 // Initial prototype deliberately accepts no archive comment or extra fields.
 const end=bytes.length-22;
 if(u32(end)!==0x06054b50||u16(end+20)!==0)fail("EOCD");
 const count=u16(end+10),cs=u32(end+12),co=u32(end+16);
 if(u16(end+4)||u16(end+6)||u16(end+8)!==count||!count||count>512||cs>1024*1024||co+cs!==end)fail("central bounds");
 const entries=[],names=new Set();let p=co,total=0;
 for(let i=0;i<count;i++){
  if(p+46>end||u32(p)!==0x02014b50)fail("central header");
  const made=u16(p+4),need=u16(p+6),flags=u16(p+8),method=u16(p+10),crc=u32(p+16),packed=u32(p+20),size=u32(p+24),nl=u16(p+28),xl=u16(p+30),cl=u16(p+32),disk=u16(p+34),attr=u32(p+38),off=u32(p+42);
  if(need>20||disk||xl||cl||!nl||nl>512||p+46+nl>end)fail("unsupported metadata");
  if(![0,8].includes(method)||(flags&~(method===8?0x80e:0x808))!==0)fail("flags/method");
  if(method===0&&packed!==size)fail("stored size");
  if(size>4*1024*1024||size>Math.max(1,packed)*200||(total+=size)>64*1024*1024)fail("budget");
  const raw=bytes.subarray(p+46,p+46+nl);
  // Explicit UTF-8 flag is authoritative for this subset; ambiguous legacy names abstain.
  if(!(flags&0x800)&&raw.some(x=>x<32||x>126))fail("unsupported legacy name encoding");
  let name;
  try{name=(flags&0x800)?new TextDecoder("utf-8",{fatal:true,ignoreBOM:true}).decode(raw):String.fromCharCode(...raw);}
  catch{fail("invalid UTF-8 name");}
  if(/[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]/u.test(name))fail("name control");
  name=name.normalize("NFC");
  if(name.includes("\\")||name.includes(":")||name.startsWith("/")||name.endsWith("/")||name.split("/").length>8||name.split("/").some(x=>!x||x==="."||x===".."||x.endsWith(".")||x.endsWith(" ")))fail("path");
  const key=name.toLowerCase().normalize("NFC");if(names.has(key))fail("duplicate");names.add(key);
  // UNIX external file type: require regular or absent. DOS directory/volume label excluded.
  const type=(attr>>>16)&0xf000;
  if(![0,3].includes(made>>>8))fail("unsupported host metadata");
  if(type!==0&&type!==0x8000)fail("file type");
  if(attr&0x18)fail("directory/volume");
  if(!/\.(srt|ass|ssa|vtt|ttml|dfxp|sub|idx|nfo|txt)$/i.test(name))fail("entry type");
  if(off+30>co||u32(off)!==0x04034b50)fail("local header");
  const ln=u16(off+26),lx=u16(off+28);
  if(u16(off+4)!==need||u16(off+6)!==flags||u16(off+8)!==method||ln!==nl||lx!==0||off+30+ln>co)fail("local mismatch");
  for(let k=0;k<nl;k++)if(bytes[off+30+k]!==raw[k])fail("local name");
  const data=off+30+ln,after=data+packed;
  if(after>co)fail("data bounds");
  const local=[u32(off+14),u32(off+18),u32(off+22)],central=[crc,packed,size];
  if(flags&8){
    if(local.some((x,k)=>x!==0&&x!==central[k]))fail("descriptor placeholder");
  }else if(local.some((x,k)=>x!==central[k]))fail("local sizes/CRC");
  entries.push({name,off,data,after,packed,size,crc,method,descriptor:!!(flags&8)});p+=46+nl;
 }
 if(p!==end)fail("central size");
 const ordered=[...entries].sort((a,b)=>a.off-b.off);
 if(ordered[0].off!==0)fail("prefix");
 for(let i=0;i<ordered.length;i++){
   const e=ordered[i],next=i+1<ordered.length?ordered[i+1].off:co;
   if(e.descriptor){
     const n=next-e.after;
     if(n!==12&&n!==16)fail("descriptor bounds");
     const q=e.after+(n===16?4:0);
     if((n===16&&u32(e.after)!==0x08074b50)||u32(q)!==e.crc||u32(q+4)!==e.packed||u32(q+8)!==e.size)fail("descriptor values");
   }else if(e.after!==next)fail("gap/overlap");
 }
 return entries;
}
function crc32(b){let c=0xffffffff;for(const x of b){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0);}return (c^0xffffffff)>>>0;}
function verifySelected(bytes,index){
 // Re-inspect the same in-memory bytes; callers cannot supply arbitrary offsets.
 const e=inspect(bytes)[index];if(!e)throw Error("invalid selected entry");
 const packed=bytes.subarray(e.data,e.after);
 let output;
 if(e.method===0)output=packed;
 else{
   const result=inflateRawSync(packed,{info:true,maxOutputLength:Math.max(1,e.size)});
   if(result.engine.bytesWritten!==e.packed)throw Error("compressed consumption");
   output=result.buffer;
 }
 if(output.length!==e.size||crc32(output)!==e.crc)throw Error("payload integrity");
 return true;
}
// Small synthetic ZIP32 fixture creator. Overrides intentionally create inconsistent inputs.
function zip(rows){
 const local=[],central=[];let offset=0;
 const ascii=s=>Array.from(s,c=>c.charCodeAt(0));
 const w16=(b,x)=>b.push(x&255,(x>>>8)&255);
 const w32=(b,x)=>b.push(x&255,(x>>>8)&255,(x>>>16)&255,(x>>>24)&255);
 for(const row of rows){
  const name=row.nameBytes??(row.utf8?Array.from(Buffer.from(row.name,"utf8")):ascii(row.name));
  const data=Array.from(Buffer.from(row.text??"test","utf8")),method=row.method??0;
  const payload=row.packed??(method===8?Array.from(deflateRawSync(Buffer.from(data))):data);
  const crc=row.crc??crc32(data),size=row.size??data.length,flags=(row.descriptor?8:0)|(row.utf8?0x800:0)|(row.flags??0),attr=row.attr??0x81a40000;
  const l=[];w32(l,0x04034b50);w16(l,20);w16(l,flags);w16(l,method);w32(l,0);
  for(const x of [crc,payload.length,size])w32(l,row.descriptor?0:x);
  w16(l,name.length);w16(l,0);l.push(...name,...payload);
  if(row.descriptor){if(row.descriptor==="signed")w32(l,0x08074b50);for(const x of [crc,payload.length,size])w32(l,x);}
  const c=[];w32(c,0x02014b50);w16(c,row.made??0x0314);w16(c,20);w16(c,flags);w16(c,method);w32(c,0);
  for(const x of [crc,payload.length,size])w32(c,x);
  w16(c,name.length);w16(c,0);w16(c,0);w16(c,0);w16(c,0);w32(c,attr);w32(c,offset);c.push(...name);
  local.push(...l);central.push(...c);offset+=l.length;
 }
 const e=[];w32(e,0x06054b50);w16(e,0);w16(e,0);w16(e,rows.length);w16(e,rows.length);w32(e,central.length);w32(e,local.length);w16(e,0);
 return Uint8Array.from([...local,...central,...e]);
}
function run(){
 let count=0;
 const good=zip([{name:"S01E01.srt",text:"one"},{name:"S01E02.srt",text:"two",descriptor:"signed"},{name:"S01E03.srt",text:"three",descriptor:"unsigned"}]);
 const entries=inspect(good);if(entries.length!==3||!entries.every((e,i)=>verifySelected(good,i)))throw Error("valid fixture");count+=3;
 const valid=zip([{name:"good.srt"}]);
 const edit=(p,x)=>{const b=valid.slice();b[p]=x;return b};
 const v=new DataView(valid.buffer),co=v.getUint32(valid.length-6,true);
 const invalid=[
  ["duplicate",zip([{name:"good.srt"},{name:"GOOD.SRT"}])],
  ["traversal",zip([{name:"../x.srt"}])],["absolute",zip([{name:"/x.srt"}])],
  ["windows",zip([{name:"C:/x.srt"}])],["separator",zip([{name:"a\\x.srt"}])],
  ["symlink",zip([{name:"link.srt",attr:0xa1ff0000}])],
  ["nested",zip([{name:"nested.zip"}])],["exe",zip([{name:"run.exe"}])],
  ["truncated",valid.slice(0,-22)],["local name",edit(30,120)],
  ["local CRC",edit(14,0)],["flag mismatch",edit(6,1)],
  ["central size",edit(valid.length-10,0)],["local method",edit(8,8)],
  ["central extra",edit(co+30,1)],["central disk",edit(co+34,1)],
  ["central offset",edit(co+42,1)],["local size",edit(18,0)],
  ["central bad method",edit(co+10,99)],["central flags",edit(co+8,1)]
 ];
 for(const [label,b] of invalid){let rejected=false;try{inspect(b)}catch(e){rejected=true;}if(!rejected)throw Error("accepted "+label);count++;}
 const corrupt=valid.slice();const e=inspect(corrupt)[0];corrupt[e.data]^=1;inspect(corrupt);
 let rejected=false;try{verifySelected(corrupt,0)}catch(e){rejected=true;}if(!rejected)throw Error("CRC");count++;
 // Truncation at every byte boundary of the valid fixture must fail structural inspection.
 for(let n=0;n<valid.length;n++){let rejected=false;try{inspect(valid.slice(0,n))}catch(e){rejected=true;}if(!rejected)throw Error("truncation "+n);count++;}
 const text="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ, şüphe, güzel.\n";
 const packed=Array.from(deflateRawSync(Buffer.from(text,"utf8")));
 const validRows=[
   {name:"Türkçe/S01E04.srt",utf8:true,text,method:8},
   {name:"Türkçe/S01E05.srt",utf8:true,text,method:8,descriptor:"signed",flags:2},
   {name:"S01E06.srt",text,method:8,descriptor:"unsigned",flags:4},
   {name:"empty.srt",text:"",method:8}
 ];
 const sample=zip(validRows);
 if(inspect(sample)[0].name!=="Türkçe/S01E04.srt")throw Error("UTF8");
 for(let i=0;i<validRows.length;i++){verifySelected(sample,i);count++;}
 const rejectMeta=[
   ["canonical duplicate",zip([{name:"ş.srt",utf8:true},{name:"s\u0327.srt",utf8:true}])],
   ["bidi name",zip([{name:"x\u202e.srt",utf8:true}])],
   ["malformed UTF8",zip([{name:"x.srt",nameBytes:[0xc0,0xaf,46,115,114,116],utf8:true}])],
   ["legacy nonASCII",zip([{name:"x.srt",nameBytes:[0x9f,46,115,114,116]}])],
   ["unknown host",zip([{name:"x.srt",made:0x1314}])],
   ["special file",zip([{name:"x.srt",attr:0x21ff0000}])],
   ["invalid STORE flags",zip([{name:"x.srt",flags:2}])],
   ["declared ratio",zip([{name:"x.srt",text:"A".repeat(65536),method:8}])]
 ];
 for(const [label,b] of rejectMeta){let bad=false;try{inspect(b)}catch{bad=true;}if(!bad)throw Error("accepted "+label);count++;}
 const rejectData=[
   ["trailing deflate", {packed:[...packed,0,1,2]}],
   ["concatenated deflate", {packed:[...packed,...packed]}],
   ["truncated deflate", {packed:packed.slice(0,-1)}],
   ["over output limit", {size:5}],
   ["under declared output", {size:Buffer.byteLength(text)+1}],
   ["wrong CRC", {crc:(crc32(Buffer.from(text))^1)>>>0}],
   ["bad compressed block", {packed:[255,255,255]}]
 ];
 for(const [label,patch] of rejectData){
   const b=zip([{name:"x.srt",text,method:8,...patch}]);inspect(b);
   let bad=false;try{verifySelected(b,0)}catch{bad=true;}if(!bad)throw Error("accepted "+label);count++;
 }
 return {checks:count,originalChecks:142,validDeflateCases:validRows.length,additionalMetadataCases:rejectMeta.length,invalidDeflateCases:rejectData.length};
}

console.log(JSON.stringify(run()));
