"use strict";
window.SaarthiRag=(()=>{
 const E=window.SaarthiRagEngine,store=window.SaarthiKnowledgeStore,L=E.LIMITS,builtin=window.SaarthiOfflineCorpus;
 const localKey="saarthi.offline.only.v1";let forced=false,fileEpoch=0,page=0,renderEpoch=0;
 try{forced=localStorage.getItem(localKey)==="true"}catch{}
 if(typeof state.ragEnabled!=="boolean")state.ragEnabled=false;
 const note=s=>$("ragStatus").textContent=s;
 const legacy=Array.isArray(state.ragDocuments)?state.ragDocuments:[];
 const ready=store.migrate(legacy).then(()=>{
   // Remove the old payload only after the migration transaction completes.
   if(Array.isArray(state.ragDocuments)){const previous=state.ragDocuments;delete state.ragDocuments;try{localStorage.setItem(key,JSON.stringify(state))}catch{state.ragDocuments=previous;note("Database saved. Legacy backup retained because browser storage could not be updated.")}}
   return true;
 }).catch(e=>{note("Knowledge database unavailable: "+(e.message||"Storage error")+". Existing legacy data was preserved.");return false});
 async function ensure(){if(!await ready)throw Error("Knowledge database unavailable. Existing legacy records are preserved.")}
 async function localSearch(q){if(!await ready)return E.retrieve([...E.index(builtin),...E.index(legacy.map(x=>({...x,approved:true})))],q);return store.search(q,{builtin})}
 async function deviceContext(q){if(!state.ragEnabled||q.startsWith("/"))return [];return (await localSearch(q)).slice(0,3).map(({title,chunk,text,attribution})=>({title,chunk,text,attribution}))}
 async function context(q){if(!state.ragEnabled||q.startsWith("/")||forced||navigator.onLine===false)return [];await ensure();const rows=await store.search(q,{cloud:true});return rows.map(({title,chunk,text})=>({title,chunk,text}))}
 function localOnly(){return forced}
 function setLocalOnly(value){forced=Boolean(value);try{localStorage.setItem(localKey,String(forced))}catch{}$("ragLocalOnly").checked=forced;health();note(forced?"Local-only chat enabled. No cloud-model requests will be sent.":"Online chat enabled when connected.")}
 $("ragLocalOnly").addEventListener("change",()=>setLocalOnly($("ragLocalOnly").checked));
 async function offlineReply(q){const query=q.replace(/^\/kb(?:\s+|$)/i,"").trim();const found=await localSearch(query);const reply=found.length?"## Offline knowledge\nRetrieved locally; no AI provider was contacted.\n\n"+found.map((p,i)=>"**["+String(i+1)+"] "+p.title+" · passage "+p.chunk+"**\n\n"+p.text+(p.attribution?"\n\nSource: "+p.attribution.author+" · "+p.attribution.license+" · "+p.attribution.source:"")).join("\n\n"):"No matching local passages. Try a specific keyword or add reference material in Settings → Memory → Knowledge desk. A new AI-generated answer requires connectivity and a configured provider.";return window.SaarthiBrain.localReply(q,reply)}
 async function storageStatus(rows){
   const chars=rows.reduce((n,d)=>n+d.chars,0),chunks=rows.reduce((n,d)=>n+d.passages,0);
   let extra="";try{const e=await navigator.storage.estimate();if(Number.isFinite(e.usage)&&Number.isFinite(e.quota))extra=" · Browser origin: "+(e.usage/1048576).toFixed(1)+" MB used / "+(e.quota/1048576).toFixed(0)+" MB estimated quota";if(await navigator.storage.persisted())extra+=" · Persistent storage granted"}catch{}
   $("ragStorage").textContent="IndexedDB · "+chars.toLocaleString()+" / 10,000,000 characters · "+chunks.toLocaleString()+" indexed passages"+extra;
 }
 async function render(){
   const epoch=++renderEpoch;
   $("ragEnabled").checked=Boolean(state.ragEnabled);$("ragLocalOnly").checked=forced;
   if(!await ready){$("ragStorage").textContent="Database unavailable. Legacy data remains on this device.";return}
   try{
     const rows=(await store.list()).sort((a,b)=>b.created.localeCompare(a.created)||a.id.localeCompare(b.id));if(epoch!==renderEpoch)return;
     $("starterKnowledgeCount").textContent=builtin.length+" built-in offline reference guides · "+rows.length+" / 1,000 personal sources.";
     storageStatus(rows);window.SaarthiPacks?.render();
     const filter=$("ragFilter").value.trim().toLowerCase(),filtered=rows.filter(x=>x.title.toLowerCase().includes(filter));
     const pages=Math.max(1,Math.ceil(filtered.length/20));page=Math.min(page,pages-1);const out=$("ragDocuments");out.replaceChildren();
     $("ragPage").textContent="Page "+(page+1)+" of "+pages;$("ragPrev").disabled=page===0;$("ragNext").disabled=page+1>=pages;
     if(!filtered.length)out.append(el("p","No matching sources. Add a trusted reference.","entry-status"));
     for(const d of filtered.slice(page*20,page*20+20)){
       const row=el("article",undefined,"rag-source"),info=el("div");info.append(el("strong",d.title),el("small",d.chars.toLocaleString()+" characters · "+d.passages+" passages"));
       if(d.attribution)info.append(el("small",d.attribution.author+" · "+d.attribution.license+" · "+d.attribution.source));if(d.packId)info.append(el("small","Pack: "+d.packId+" · version "+d.packVersion));const check=el("input");check.type="checkbox";check.checked=d.approved;check.setAttribute("aria-label","Approve "+d.title+" for AI retrieval");
       const label=el("label");label.append(check,document.createTextNode(" Approved for AI use"));
       check.addEventListener("change",async()=>{check.disabled=true;try{await store.approve(d.id,check.checked);$("ragResults").replaceChildren();await render()}catch(e){note(e.message);check.checked=d.approved;check.disabled=false}});
       const view=el("details"),body=el("pre","Open to load source");view.append(el("summary","View source"),body);
       view.addEventListener("toggle",async()=>{if(view.open)try{body.textContent=await store.read(d.id)||"Source removed."}catch{body.textContent="Source could not be read."}else body.textContent="Open to load source"});
       const del=button("Remove",async()=>{if(!confirm("Remove this source from future retrieval? Prior chat evidence is not removed."))return;del.disabled=true;try{await store.remove(d.id);$("ragResults").replaceChildren();note("Source removed.");await render()}catch(e){note(e.message);del.disabled=false}});
       row.append(info,label,view,del);out.append(row);
     }
   }catch(e){note(e.message||"Unable to read knowledge database.")}
 }
 $("ragFilter").addEventListener("input",()=>{page=0;render()});$("ragPrev").onclick=()=>{page=Math.max(0,page-1);render()};$("ragNext").onclick=()=>{page++;render()};
 $("ragEnabled").addEventListener("change",()=>{state.ragEnabled=$("ragEnabled").checked;save();note(state.ragEnabled?"Approved matching passages may now be sent to configured AI providers.":"Automatic RAG disabled.")});
 $("ragPersist").onclick=async()=>{try{const granted=await navigator.storage.persist();note(granted?"Browser granted persistent storage. Backups are still recommended.":"Browser did not grant persistent storage; export backups regularly.");await render()}catch{note("Persistent storage is unavailable in this browser.")}};
 async function backup(){if(!await ready)return legacy.slice();return store.backup()}
 $("ragBackup").onclick=async()=>{try{const documents=await backup();const url=URL.createObjectURL(new Blob([JSON.stringify({format:"saarthi-knowledge-backup",version:1,documents},null,2)],{type:"application/json"}));const link=el("a");link.href=url;link.download="saarthi-knowledge-backup.json";link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);note("Knowledge backup exported. It contains private source text.")}catch{note("Backup failed. No file created.")}};
 $("ragFile").addEventListener("change",async()=>{const epoch=++fileEpoch,f=$("ragFile").files[0];if(!f)return;if(!/\.(txt|md|csv|json)$/i.test(f.name)||f.size>400000){note("Choose a UTF-8 text file no larger than 400 KB.");return}try{const decoded=new TextDecoder("utf-8",{fatal:true}).decode(await f.arrayBuffer());if(epoch!==fileEpoch)return;if(decoded.length>L.documentChars||decoded.includes("\0"))throw Error();$("ragName").value=f.name.slice(0,160);$("ragText").value=decoded;$("ragApprove").checked=false;note("Review content before saving. Nothing was uploaded.")}catch{if(epoch===fileEpoch)note("Unsupported UTF-8 text or character limit exceeded.")}});
 $("ragForm").addEventListener("submit",async e=>{e.preventDefault();const form=e.target,btn=form.querySelector("button"),title=$("ragName").value.trim(),text=$("ragText").value.trim();if(btn.disabled)return;if(!title||!text||text.length>L.documentChars||text.includes("\0")){note("Enter a title and valid reference text.");return}btn.disabled=true;try{await ensure();await store.add({id:uid(),title,text,approved:$("ragApprove").checked,created:new Date().toISOString()});fileEpoch++;form.reset();page=0;$("ragFilter").value="";$("ragResults").replaceChildren();note("Reference and its passages saved in IndexedDB.");await render()}catch(e){note(e.message||"Source could not be saved.")}finally{btn.disabled=false}});
 function evidenceItems(container,items){for(const r of items){const item=el("div",undefined,"rag-passage");item.append(el("strong",(r.id?"["+r.id+"] ":"")+r.title+" · passage "+r.chunk),el("pre",r.text));if(r.attribution)item.append(el("small",r.attribution.author+" · "+r.attribution.license+" · "+r.attribution.source));if(typeof r.cited==="boolean")item.append(el("small",r.cited?"Marker appears in answer":"Retrieved; not explicitly cited"));container.append(item)}}
 let searchEpoch=0;$("ragSearch").onclick=async()=>{const epoch=++searchEpoch,out=$("ragResults");out.replaceChildren(el("p","Searching local knowledge…"));try{const found=await localSearch($("ragQuery").value);if(epoch!==searchEpoch)return;out.replaceChildren();if(found.length)evidenceItems(out,found);else out.append(el("p","No matching local passages."))}catch(e){if(epoch===searchEpoch)out.replaceChildren(el("p",e.message||"Search failed."))}};
 async function clear(){await ensure();await store.clear();page=0;await render()}
 async function handle(q){const text=q.trim().toLowerCase().replace(/[?.!]+$/g,"").replace(/\s+/g," ");if(/^(?:who (?:are|is) (?:you|u|saarthi)|what (?:are|is) (?:you|u|saarthi)|introduce yourself|tell me about yourself|तू कोण आहेस|तुम कौन हो)$/.test(text))return window.SaarthiBrain.localReply(q,"I am **SAARTHI**, Swapnil’s personal AI system. I combine external language models, local memory, reference retrieval and supported tools. SAARTHI is the application, not the underlying model. I can search saved information and perform supported local operations without internet; new model-generated answers need a connected provider.");const command=text.match(/^\/offline(?: (on|off))?$/);if(command){if(command[1])setLocalOnly(command[1]==="on");return window.SaarthiBrain.localReply(q,forced?"Local-only chat is enabled. Use /offline off to return to online AI.":"Online AI is enabled when connected. Use /offline on for local retrieval.")}if(/^\/kb(?:\s|$)/i.test(q))return offlineReply(q);return false}
 function renderEvidence(row,data){if(!data||!Array.isArray(data.passages)||!data.passages.length)return;const box=el("details",undefined,"rag-evidence");box.append(el("summary","Local knowledge · "+data.passages.length+" retrieved passages"));box.append(el("p",data.citation_status==="unknown_marker"?"Warning: the answer contains an unknown source marker. Verify the evidence.":data.citation_status==="no_markers"?"The model did not cite the retrieved passages explicitly. Verify the answer.":"Source markers identify retrieved evidence, not verified factual correctness."));evidenceItems(box,data.passages.slice(0,L.topK));row.append(box)}
 render();if(forced)health();return {render,context,handle,renderEvidence,offlineReply,localOnly,setLocalOnly,backup,clear,ready,deviceContext};
})();
