"use strict";
/* SMRITI storage v1: transactional documents, metadata and persistent lexical chunks.
   No remote storage. Full-text scan is deliberately bounded until the inverted index phase. */
window.SaarthiKnowledgeStore=(()=>{
 const E=window.SaarthiRagEngine, LIMIT=Object.freeze({documents:1000,chars:10000000,documentChars:100000});
 const req=r=>new Promise((resolve,reject)=>{r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error)});
 let opening;
 function open(){
  if(opening)return opening;
  opening=new Promise((resolve,reject)=>{
   const r=indexedDB.open("saarthi-smriti",1);
   r.onupgradeneeded=()=>{const db=r.result;db.createObjectStore("sources",{keyPath:"id"});db.createObjectStore("texts",{keyPath:"id"});const c=db.createObjectStore("chunks",{keyPath:["docId","chunk"]});c.createIndex("source","docId");db.createObjectStore("meta")};
   r.onsuccess=()=>{const db=r.result;db.onversionchange=()=>{db.close();opening=null};resolve(db)};
   r.onerror=()=>reject(r.error);r.onblocked=()=>reject(Error("Close other SAARTHI tabs to upgrade the database."));
  });opening.catch(()=>{opening=null});return opening;
 }
 async function tx(names,mode,work){
  const db=await open(), t=db.transaction(names,mode);
  const done=new Promise((resolve,reject)=>{t.oncomplete=resolve;t.onabort=()=>reject(t.error||Error("Knowledge transaction aborted"));t.onerror=()=>{}});
  done.catch(()=>{});
  try{const out=await work(t);await done;return out}catch(e){try{t.abort()}catch{}await done.catch(()=>{});throw e}
 }
 function normalize(d){
  if(!E.valid(d)||!d.text.trim()||d.text.includes("\0")||!d.id||d.id.length>128)throw Error("Invalid reference document.");
  return {id:d.id,title:d.title.trim(),text:d.text,approved:d.approved===true,created:typeof d.created==="string"?d.created:new Date().toISOString(),attribution:d.attribution?window.SaarthiPackFormat.provenance(d.attribution):null,packId:d.packId||null,packVersion:d.packVersion||null};
 }
 function records(d){const chunks=E.index([{...d,approved:true}]);return {meta:{id:d.id,title:d.title,approved:d.approved,created:d.created,attribution:d.attribution,packId:d.packId,packVersion:d.packVersion,chars:d.text.length,passages:chunks.length},chunks}}
 function write(t,d){const p=records(d);t.objectStore("sources").add(p.meta);t.objectStore("texts").add({id:d.id,text:d.text});for(const c of p.chunks)t.objectStore("chunks").add(c);return p.meta}
 function scan(store,visit){return new Promise((resolve,reject)=>{const r=store.openCursor();r.onerror=()=>reject(r.error);r.onsuccess=()=>{const c=r.result;if(!c){resolve();return}try{visit(c.value,c);c.continue()}catch(e){reject(e)}}})}
 async function migrate(legacy){
  return tx(["sources","texts","chunks","meta"],"readwrite",async t=>{
   const marker=t.objectStore("meta");
   if(await req(marker.get("legacy-v1")))return;
   const rows=await req(t.objectStore("sources").getAll());
   const ids=new Set(rows.map(x=>x.id));let chars=rows.reduce((n,x)=>n+x.chars,0);
   for(const raw of legacy){const d=normalize(raw);if(ids.has(d.id))continue;if(ids.size>=LIMIT.documents||chars+d.text.length>LIMIT.chars)throw Error("Migration exceeds configured library capacity.");write(t,d);ids.add(d.id);chars+=d.text.length}
   marker.put(true,"legacy-v1");
  });
 }
 async function add(raw){
  const d=normalize(raw);
  return tx(["sources","texts","chunks"],"readwrite",async t=>{
   const rows=await req(t.objectStore("sources").getAll());
   if(rows.length>=LIMIT.documents||rows.reduce((n,x)=>n+x.chars,0)+d.text.length>LIMIT.chars)throw Error("Library limit: 1,000 sources or 10 million characters.");
   // Check same-length candidates only, without loading all document text.
   for(const m of rows.filter(x=>x.chars===d.text.length)){const old=await req(t.objectStore("texts").get(m.id));if(old?.text===d.text)throw Error("This reference content already exists.")}
   return write(t,d);
  });
 }
 const list=()=>tx(["sources"],"readonly",t=>req(t.objectStore("sources").getAll()));
 const read=id=>tx(["texts"],"readonly",async t=>(await req(t.objectStore("texts").get(id)))?.text);
 const approve=(id,approved)=>tx(["sources"],"readwrite",async t=>{const s=t.objectStore("sources"),m=await req(s.get(id));if(!m)throw Error("Source no longer exists.");s.put({...m,approved:approved===true})});
 const remove=id=>tx(["sources","texts","chunks"],"readwrite",async t=>{t.objectStore("sources").delete(id);t.objectStore("texts").delete(id);await scan({openCursor:()=>t.objectStore("chunks").index("source").openCursor(IDBKeyRange.only(id))},(_,c)=>c.delete())});
 const clear=()=>tx(["sources","texts","chunks","meta"],"readwrite",t=>{for(const n of ["sources","texts","chunks"])t.objectStore(n).clear();t.objectStore("meta").clear();t.objectStore("meta").put(true,"legacy-v1")});
 async function backup(){return tx(["sources","texts"],"readonly",async t=>{const rows=await req(t.objectStore("sources").getAll()),texts=await req(t.objectStore("texts").getAll()),by=new Map(texts.map(x=>[x.id,x.text]));return rows.map(m=>({id:m.id,title:m.title,approved:m.approved,created:m.created,attribution:m.attribution||null,text:by.get(m.id)}))})}
 async function search(query,{cloud=false,builtin=[]}={}){
  const terms=[...new Set(E.tokens(query))].slice(0,48);if(!terms.length)return [];
  return tx(["sources","chunks"],"readonly",async t=>{
   const rows=await req(t.objectStore("sources").getAll()),byId=new Map(rows.map(x=>[x.id,x])),allowed=new Set(rows.filter(x=>!cloud||x.approved).map(x=>x.id));
   let n=0,total=0;const df=terms.map(()=>0),candidates=[];
   function inspect(r,embedded=false){
    n++;total+=r.terms;let matches=0,body=0;const tf=terms.map((term,i)=>{const f=r.freq.get(term)||0,v=f+(r.titleTerms.has(term)?1.2:0);if(v){df[i]++;matches++}if(f)body++;return v});
    if(body)candidates.push({docId:r.docId,chunk:r.chunk,title:r.title,terms:r.terms,tf,matches,embedded:embedded?r.text:null});
   }
   for(const d of builtin)for(const row of E.index([{...d,approved:true}]))inspect(row,true);
   await scan(t.objectStore("chunks"),r=>{if(allowed.has(r.docId))inspect(r)});
   const avg=Math.max(1,total/Math.max(1,n));
   for(const c of candidates)c.score=c.tf.reduce((v,f,i)=>v+(f?Math.log(1+(n-df[i]+.5)/(df[i]+.5))*f*2.2/(f+1.2*(.25+.75*c.terms/avg)):0),0);
   candidates.sort((a,b)=>b.score-a.score||b.matches-a.matches||a.title.localeCompare(b.title)||a.chunk-b.chunk);
   const chosen=[],seen=new Set(),counts=new Map();
   for(const c of candidates){if((counts.get(c.docId)||0)>=2)continue;const text=c.embedded??(await req(t.objectStore("chunks").get([c.docId,c.chunk])))?.text;if(!text)continue;const signature=text.normalize("NFKC").toLowerCase().replace(/\s+/g," ");if(seen.has(signature))continue;seen.add(signature);counts.set(c.docId,(counts.get(c.docId)||0)+1);chosen.push({docId:c.docId,title:c.title,chunk:c.chunk,text,score:c.score,attribution:byId.get(c.docId)?.attribution||null,packId:byId.get(c.docId)?.packId||null,packVersion:byId.get(c.docId)?.packVersion||null});if(chosen.length>=E.LIMITS.topK)break}
   return chosen;
  });
 }

 async function dropSource(t,id){t.objectStore("sources").delete(id);t.objectStore("texts").delete(id);await scan({openCursor:()=>t.objectStore("chunks").index("source").openCursor(IDBKeyRange.only(id))},(_,c)=>c.delete())}
 const packKey=id=>"pack:"+id;
 async function packs(){return tx(["meta","sources"],"readonly",async t=>{const result=[];await scan(t.objectStore("meta"),(v,c)=>{if(typeof c.key==="string"&&c.key.startsWith("pack:"))result.push(v)});const rows=await req(t.objectStore("sources").getAll());return result.map(p=>({...p,installed:rows.filter(x=>x.packId===p.id).length}))})}
 async function ingest(raw){
  const p=window.SaarthiPackFormat.validate(raw);
  return tx(["sources","texts","chunks","meta"],"readwrite",async t=>{
   const meta=t.objectStore("meta"),sources=t.objectStore("sources"),texts=t.objectStore("texts");
   let rows=await req(sources.getAll()),previous=null;
   if(p.kind==="pack"){
    previous=await req(meta.get(packKey(p.manifest.id)));
    if(previous&&p.manifest.version<=previous.version)throw Error("This pack version is already installed or older than the installed version.");
    const owned=rows.filter(x=>x.packId===p.manifest.id);
    for(const row of owned)await dropSource(t,row.id);
    rows=rows.filter(x=>x.packId!==p.manifest.id);
   }
   // Exact content comparisons only for equal-length candidates; transaction rolls back on any failure.
   const byLength=new Map();for(const m of rows){if(!byLength.has(m.chars))byLength.set(m.chars,[]);byLength.get(m.chars).push(m)}
   let chars=rows.reduce((n,x)=>n+x.chars,0),count=rows.length,added=0,skipped=0;
   for(const item of p.documents){
    let duplicate=false;
    for(const m of byLength.get(item.text.length)||[]){if((await req(texts.get(m.id)))?.text===item.text){duplicate=true;break}}
    if(duplicate){if(p.kind==="pack")throw Error("Pack contains content already present in another source: "+item.title);skipped++;continue}
    if(count+1>LIMIT.documents||chars+item.text.length>LIMIT.chars)throw Error("Import would exceed library capacity. No changes committed.");
    const id=p.kind==="pack"?"pack:"+p.manifest.id+":"+item.id:crypto.randomUUID();
    const doc=normalize({...item,id,approved:false,packId:p.manifest?.id||null,packVersion:p.manifest?.version||null});
    const m=write(t,doc);if(!byLength.has(m.chars))byLength.set(m.chars,[]);byLength.get(m.chars).push(m);count++;chars+=m.chars;added++;
   }
   if(p.manifest)meta.put({...p.manifest,documents:added,installedAt:new Date().toISOString()},packKey(p.manifest.id));
   return {added,skipped,kind:p.kind,updated:!!previous};
  });
 }
 async function removePack(id){return tx(["sources","texts","chunks","meta"],"readwrite",async t=>{const rows=await req(t.objectStore("sources").getAll());for(const m of rows.filter(x=>x.packId===id))await dropSource(t,m.id);t.objectStore("meta").delete(packKey(id))})}
 return {LIMIT,open,migrate,add,list,read,approve,remove,clear,backup,search,ingest,packs,removePack};
})();
