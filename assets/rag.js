"use strict";
window.SaarthiRag=(()=>{
 const E=window.SaarthiRagEngine,L=E.LIMITS;
 if(!Array.isArray(state.ragDocuments))state.ragDocuments=[];
 state.ragDocuments=state.ragDocuments.filter(E.valid).slice(0,L.documents);
 if(typeof state.ragEnabled!=="boolean")state.ragEnabled=false;
 const note=s=>$("ragStatus").textContent=s;
 let cache=null,localCache=null,fileEpoch=0;const builtin=window.SaarthiOfflineCorpus;const localKey="saarthi.offline.only.v1";let forced=false;try{forced=localStorage.getItem(localKey)==="true"}catch{}
 function persist(next,enabled=state.ragEnabled){
   const prev=state.ragDocuments,flag=state.ragEnabled;
   state.ragDocuments=next;state.ragEnabled=enabled;
   try{localStorage.setItem(key,JSON.stringify(state))}catch{state.ragDocuments=prev;state.ragEnabled=flag;note("Device storage is full or unavailable. No change was saved.");render();return false}
   cache=null;localCache=null;render();return true;
 }
 function getIndex(){return cache??(cache=E.index(state.ragDocuments))}
 function search(q){return E.retrieve(getIndex(),q)}
 function localSearch(q){if(!localCache)localCache=[...E.index(builtin),...E.index(state.ragDocuments.map(d=>({...d,approved:true})))];return E.retrieve(localCache,q)}
 function localOnly(){return forced}
 function setLocalOnly(value){forced=Boolean(value);try{localStorage.setItem(localKey,String(forced))}catch{}$("ragLocalOnly").checked=forced;health();note(forced?"Local-only chat enabled. No cloud-model requests will be sent.":"Online chat enabled when connected.")}
 $("ragLocalOnly").addEventListener("change",()=>setLocalOnly($("ragLocalOnly").checked));
 function offlineReply(q){const query=q.replace(/^\/kb(?:\s+|$)/i,"").trim();const found=localSearch(query);const reply=found.length?"## Offline knowledge\nRetrieved locally; no AI provider was contacted.\n\n"+found.map((p,i)=>"**["+String(i+1)+"] "+p.title+" · passage "+p.chunk+"**\n\n"+p.text).join("\n\n"):"No matching local passages. Try a specific keyword or add reference material in Settings → Memory → Knowledge desk. A new AI-generated answer requires connectivity and a configured provider.";return window.SaarthiBrain.localReply(q,reply)}
 function context(q){if(!state.ragEnabled||q.startsWith("/"))return [];return search(q).map(({title,chunk,text})=>({title,chunk,text}))}
 function render(){
   $("ragEnabled").checked=state.ragEnabled;$("ragLocalOnly").checked=forced;$("starterKnowledgeCount").textContent=builtin.length+" built-in offline reference guides · "+state.ragDocuments.length+" personal sources.";const out=$("ragDocuments");out.replaceChildren();
   if(!state.ragDocuments.length)out.append(el("p","No reference material yet. Add a trusted source.","entry-status"));
   for(const d of state.ragDocuments){
     const row=el("article",undefined,"rag-source"),info=el("div");info.append(el("strong",d.title),el("small",d.text.length.toLocaleString()+" characters · "+E.chunk(d.text).length+" passages"));
     const check=el("input");check.type="checkbox";check.checked=d.approved===true;check.setAttribute("aria-label","Approve "+d.title+" for AI retrieval");
     const label=el("label");label.append(check,document.createTextNode(" Approved for AI use"));check.addEventListener("change",()=>{persist(state.ragDocuments.map(x=>x.id===d.id?{...x,approved:check.checked}:x));$("ragResults").replaceChildren()});
     const view=el("details");view.append(el("summary","View source"),el("pre",d.text));const del=button("Remove",()=>{if(confirm("Remove this source from future retrieval? Prior chat evidence is not removed.")){if(persist(state.ragDocuments.filter(x=>x.id!==d.id))){$("ragResults").replaceChildren();note("Source removed.")}}});
     row.append(info,label,view,del);out.append(row);
   }
 }
 $("ragEnabled").addEventListener("change",()=>{if(persist(state.ragDocuments,$("ragEnabled").checked))note(state.ragEnabled?"Approved matching passages may now be sent to configured AI providers.":"Automatic RAG disabled. Local search is available.")});
 $("ragFile").addEventListener("change",async()=>{
   const epoch=++fileEpoch,f=$("ragFile").files[0];if(!f)return;
   if(!/\.(txt|md|csv|json)$/i.test(f.name)||f.size>400000){note("Choose a supported UTF-8 file no larger than 400 KB.");return}
   try{const decoded=new TextDecoder("utf-8",{fatal:true}).decode(await f.arrayBuffer());if(epoch!==fileEpoch)return;if(decoded.length>L.documentChars||decoded.includes("\0"))throw Error();$("ragName").value=f.name.slice(0,160);$("ragText").value=decoded;$("ragApprove").checked=false;note("Review the content before saving. Nothing was uploaded.")}
   catch{if(epoch===fileEpoch)note("File is not supported UTF-8 text or exceeds the character limit.")}
 });
 $("ragForm").addEventListener("submit",e=>{
   e.preventDefault();const title=$("ragName").value.trim(),text=$("ragText").value.trim();
   if(!title||!text||text.length>L.documentChars||text.includes("\0")){note("Enter a title and valid reference text.");return}
   if(state.ragDocuments.some(x=>x.text===text)){note("This reference content already exists.");return}
   if(state.ragDocuments.length>=L.documents||state.ragDocuments.reduce((n,d)=>n+d.text.length,0)+text.length>L.totalChars){note("Library limit reached: 20 sources and 500,000 characters total.");return}
   if(persist([...state.ragDocuments,{id:uid(),title,text,approved:$("ragApprove").checked,created:new Date().toISOString()}])){fileEpoch++;e.target.reset();$("ragResults").replaceChildren();note("Reference saved locally. "+(state.ragEnabled?"RAG is enabled.":"Enable RAG to use approved sources in AI chats."))}
 });
 function evidenceItems(container,items){for(const r of items){const item=el("div",undefined,"rag-passage");item.append(el("strong",(r.id?"["+r.id+"] ":"")+r.title+" · passage "+r.chunk),el("pre",r.text));if(typeof r.cited==="boolean")item.append(el("small",r.cited?"Marker appears in answer":"Retrieved; not explicitly cited"));container.append(item)}}
 $("ragSearch").addEventListener("click",()=>{const out=$("ragResults");out.replaceChildren();const found=localSearch($("ragQuery").value);if(found.length)evidenceItems(out,found);else out.append(el("p","No matching local passages."))});
 function handle(q){const text=q.trim().toLowerCase().replace(/[?.!]+$/g,"").replace(/\s+/g," ");if(/^(?:who (?:are|is) (?:you|u|saarthi)|what (?:are|is) (?:you|u|saarthi)|introduce yourself|tell me about yourself|तू कोण आहेस|तुम कौन हो)$/.test(text))return window.SaarthiBrain.localReply(q,"I am **SAARTHI**, Swapnil’s personal AI system. I combine external language models, local memory, reference retrieval and supported tools. SAARTHI is the application, not the underlying model. I can search saved information and perform supported local operations without internet; new model-generated answers need a connected provider.");const command=text.match(/^\/offline(?: (on|off))?$/);if(command){if(command[1])setLocalOnly(command[1]==="on");return window.SaarthiBrain.localReply(q,forced?"Local-only chat is enabled. Use /offline off to return to online AI.":"Online AI is enabled when connected. Use /offline on for local retrieval.")}if(/^\/kb(?:\s|$)/i.test(q))return offlineReply(q);return false}
 function renderEvidence(row,data){if(!data||!Array.isArray(data.passages)||!data.passages.length)return;const box=el("details",undefined,"rag-evidence");box.append(el("summary","Local knowledge · "+data.passages.length+" retrieved passages"));box.append(el("p",data.citation_status==="unknown_marker"?"Warning: the answer contains an unknown source marker. Verify the evidence.":data.citation_status==="no_markers"?"The model did not cite the retrieved passages explicitly. Verify the answer.":"Source markers identify retrieved evidence, not verified factual correctness."));evidenceItems(box,data.passages.slice(0,L.topK));row.append(box)}
 render();if(forced)health();return {render,context,handle,renderEvidence,offlineReply,localOnly,setLocalOnly};
})();
