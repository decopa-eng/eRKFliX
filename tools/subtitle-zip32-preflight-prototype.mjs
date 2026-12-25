// Research-only strict ZIP32 structural prototype. No decompression, filesystem or network.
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
  if((flags&~0x808)!==0||![0,8].includes(method))fail("flags/method");
  if(method===0&&packed!==size)fail("stored size");
  if(size>4*1024*1024||size>Math.max(1,packed)*200||(total+=size)>64*1024*1024)fail("budget");
  const raw=bytes.subarray(p+46,p+46+nl);
  // Prototype supports portable ASCII path names only; UTF-8/legacy names require separate qualification.
  if(raw.some(x=>x<32||x>126))fail("name encoding");
  const name=String.fromCharCode(...raw);
  if(name.includes("\\")||name.includes(":")||name.startsWith("/")||name.endsWith("/")||name.split("/").length>8||name.split("/").some(x=>!x||x==="."||x===".."||x.endsWith(".")||x.endsWith(" ")))fail("path");
  const key=name.toLowerCase();if(names.has(key))fail("duplicate");names.add(key);
  // UNIX external file type: require regular or absent. DOS directory/volume label excluded.
  const type=(attr>>>16)&0xf000;
  if((made>>>8)===3&&type!==0&&type!==0x8000)fail("file type");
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
function verifyStored(bytes,e){if(e.method!==0)throw Error("not stored");const data=bytes.subarray(e.data,e.after);if(data.length!==e.size||crc32(data)!==e.crc)throw Error("payload integrity");return true;}
// Synthetic valid ZIP32 fixture creator. STORE only; method 8 metadata fixture is not a valid compressed payload.
function zip(rows){
 const local=[],central=[];let offset=0;
 const ascii=s=>Array.from(s,c=>c.charCodeAt(0));
 const w16=(b,x)=>b.push(x&255,(x>>>8)&255);
 const w32=(b,x)=>b.push(x&255,(x>>>8)&255,(x>>>16)&255,(x>>>24)&255);
 for(const row of rows){
  const name=ascii(row.name),data=ascii(row.text??"test"),crc=crc32(data),flags=row.descriptor?8:0,attr=row.attr??0x81a40000;
  const l=[];w32(l,0x04034b50);w16(l,20);w16(l,flags);w16(l,0);w32(l,0);
  for(const x of [crc,data.length,data.length])w32(l,row.descriptor?0:x);
  w16(l,name.length);w16(l,0);l.push(...name,...data);
  if(row.descriptor){if(row.descriptor==="signed")w32(l,0x08074b50);for(const x of [crc,data.length,data.length])w32(l,x);}
  const c=[];w32(c,0x02014b50);w16(c,0x0314);w16(c,20);w16(c,flags);w16(c,0);w32(c,0);
  for(const x of [crc,data.length,data.length])w32(c,x);
  w16(c,name.length);w16(c,0);w16(c,0);w16(c,0);w16(c,0);w32(c,attr);w32(c,offset);c.push(...name);
  local.push(...l);central.push(...c);offset+=l.length;
 }
 const e=[];w32(e,0x06054b50);w16(e,0);w16(e,0);w16(e,rows.length);w16(e,rows.length);w32(e,central.length);w32(e,local.length);w16(e,0);
 return Uint8Array.from([...local,...central,...e]);
}
function run(){
 let count=0;
 const good=zip([{name:"S01E01.srt",text:"one"},{name:"S01E02.srt",text:"two",descriptor:"signed"},{name:"S01E03.srt",text:"three",descriptor:"unsigned"}]);
 const entries=inspect(good);if(entries.length!==3||!entries.every(e=>verifyStored(good,e)))throw Error("valid fixture");count+=3;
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
 let rejected=false;try{verifyStored(corrupt,e)}catch(e){rejected=true;}if(!rejected)throw Error("CRC");count++;
 // Truncation at every byte boundary of the valid fixture must fail structural inspection.
 for(let n=0;n<valid.length;n++){let rejected=false;try{inspect(valid.slice(0,n))}catch(e){rejected=true;}if(!rejected)throw Error("truncation "+n);count++;}
 return {checks:count,validEntries:3,invalidMetadataCases:invalid.length,truncationCases:valid.length,crcCorruptionCases:1};
}

console.log(JSON.stringify(run()));
