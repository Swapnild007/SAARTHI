"use strict";
window.SaarthiBodh=(()=>{
let session={openrouter:"",groq:"",gemini:"",groq_free:false,gemini_free:false};
let routing={provider:"auto",fallback:true,groq_model:"auto",gemini_model:"auto"};
const key="saarthi.bodh.encrypted.v1", prefs="saarthi.bodh.routes.v1";
const fields={openrouter:"bodhOR",groq:"bodhGroq",gemini:"bodhGemini"};
const patterns={openrouter:/^sk-or-v1-[a-f0-9]{64}$/i,groq:/^gsk_[A-Za-z0-9_-]{20,200}$/,gemini:/^AIza[A-Za-z0-9_-]{20,100}$/};
const note=value=>$("bodhProviderStatus").textContent=value;
const routeValues=()=>({provider:$("bodhRoute").value,fallback:$("bodhFallback").checked,groq_model:$("bodhGroqModel").value,gemini_model:$("bodhGeminiModel").value});
function syncRoute(){for(const [id,name] of [["bodhRoute","provider"],["bodhGroqModel","groq_model"],["bodhGeminiModel","gemini_model"]])if(Array.from($(id).options).some(x=>x.value===routing[name]))$(id).value=routing[name];$("bodhFallback").checked=routing.fallback!==false;routing=routeValues()}
try{const v=JSON.parse(localStorage.getItem(prefs)||"{}");if(v&&typeof v==="object")routing={...routing,...v}}catch{}
syncRoute();
for(const id of ["bodhRoute","bodhFallback","bodhGroqModel","bodhGeminiModel"])$(id).addEventListener("change",()=>{routing=routeValues();try{localStorage.setItem(prefs,JSON.stringify(routing))}catch{}});
function hasSession(){return Boolean(session.openrouter||session.groq&&session.groq_free||session.gemini&&session.gemini_free)}
function validated(v){for(const p of Object.keys(fields))if(typeof v[p]!=="string"||v[p]&&!patterns[p].test(v[p]))throw Error("Check the "+p+" key format.");if(v.groq&&!v.groq_free)throw Error("Confirm the Groq account is free-only.");if(v.gemini&&!v.gemini_free)throw Error("Confirm the Gemini project is free-only.");return v}
function applied(){for(const p of Object.keys(fields)){$(fields[p]).value="";$(fields[p]).placeholder=session[p]?"Key active in session":"Session key (optional)"}$("bodhGroqFree").checked=session.groq_free;$("bodhGeminiFree").checked=session.gemini_free;note(hasSession()?"Session keys active. Use Check model catalogs to test access.":"No session keys. Deployment providers may still be available.");health()}
function apply(){const next={...session,groq_free:$("bodhGroqFree").checked,gemini_free:$("bodhGeminiFree").checked};for(const p of Object.keys(fields)){const v=$(fields[p]).value.trim();if(v)next[p]=v}session=validated(next);routing=routeValues();applied()}
$("bodhApply").onclick=()=>{try{apply()}catch(e){note(e.message)}};
async function derive(pass,salt){if(pass.length<12)throw Error("Use a passphrase of at least 12 characters.");const material=await crypto.subtle.importKey("raw",new TextEncoder().encode(pass),"PBKDF2",false,["deriveKey"]);return crypto.subtle.deriveKey({name:"PBKDF2",salt,iterations:300000,hash:"SHA-256"},material,{name:"AES-GCM",length:256},false,["encrypt","decrypt"])}
const b64=bytes=>btoa(Array.from(new Uint8Array(bytes),x=>String.fromCharCode(x)).join(""));
const un64=value=>Uint8Array.from(atob(value),x=>x.charCodeAt(0));
let vaultBusy=false;
async function vault(action){if(vaultBusy||busy)return;vaultBusy=true;const pass=$("bodhPass").value;$("bodhPass").value="";try{
 if(action==="save"){if(!hasSession())throw Error("Apply session keys first.");const salt=crypto.getRandomValues(new Uint8Array(16)),iv=crypto.getRandomValues(new Uint8Array(12)),k=await derive(pass,salt);const cipher=await crypto.subtle.encrypt({name:"AES-GCM",iv},k,new TextEncoder().encode(JSON.stringify(session)));localStorage.setItem(key,JSON.stringify({version:1,salt:b64(salt),iv:b64(iv),cipher:b64(cipher)}));note("Encrypted vault saved. Keys must be unlocked after reload.")}
 else{const raw=localStorage.getItem(key);if(!raw||raw.length>12000)throw Error("No valid encrypted vault.");const v=JSON.parse(raw);if(v.version!==1)throw Error("Unsupported vault.");const salt=un64(v.salt),iv=un64(v.iv),cipher=un64(v.cipher);if(salt.length!==16||iv.length!==12||cipher.length>8000)throw Error("Invalid vault.");const k=await derive(pass,salt);const plain=await crypto.subtle.decrypt({name:"AES-GCM",iv},k,cipher);session=validated(JSON.parse(new TextDecoder().decode(plain)));applied()}
 }catch(e){note(action==="unlock"?"Vault unlock failed. Check the passphrase and saved vault.":e.message||"Vault could not be saved.")}
 finally{vaultBusy=false}}
$("bodhSave").onclick=()=>vault("save");$("bodhUnlock").onclick=()=>vault("unlock");
$("bodhClear").onclick=()=>{if(vaultBusy||busy)return;try{localStorage.removeItem(key)}catch{}session={openrouter:"",groq:"",gemini:"",groq_free:false,gemini_free:false};applied();note("Session and saved keys cleared. Deployment configuration is unchanged.")};
$("bodhDiscover").onclick=async()=>{const b=$("bodhDiscover");b.disabled=true;$("bodhCatalog").replaceChildren();note("Checking eligible model catalogs…");try{const r=await fetch("/api/bodh/discover",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({credentials:session,routing}),signal:AbortSignal.timeout(12000)});const d=await r.json();if(!r.ok||!Array.isArray(d.providers))throw Error("Model discovery unavailable.");for(const p of d.providers){const row=el("p");row.append(el("strong",p.provider+" — "),document.createTextNode(p.state.replaceAll("_"," ")+(p.models.length?": "+p.models.join(", "):"")));$("bodhCatalog").append(row)}note("Catalog check complete. This does not prove inference or account billing.")}catch{note("Model discovery failed. Try again.")}finally{b.disabled=false}};
let preview=null;
function clearPreview(){preview?.remove();preview=null}
function delta(text){if(!preview){preview=el("div",undefined,"message assistant bodh-stream");preview.setAttribute("aria-label","Incomplete streaming response");$("messages").append(preview)}preview.append(document.createTextNode(text))}
function stage(title,detail){$("bodhStage").textContent=title;$("bodhDetail").textContent=detail}
async function request(body,signal){
 clearPreview();stage("Preparing request","Selecting an eligible route");
 const r=await fetch("/api/chat",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({...body,stream:true,credentials:session,routing}),signal});
 const type=r.headers.get("content-type")||"";
 if(!r.ok||type.includes("application/json")){const d=await r.json();if(!r.ok||!d.ok)throw Error(d.detail||"AI request failed.");return d}
 if(!type.includes("application/x-ndjson")||!r.body)throw Error("Unexpected server response.");
 const reader=r.body.getReader(),decoder=new TextDecoder();let buffer="",result=null,received=0;
 function event(e){if(e.type==="plan")stage("Preparing "+e.intent.toLowerCase()+" request",e.steps.join(" · "));else if(e.type==="retrieval")stage("Knowledge retrieved",e.count+" relevant local passages supplied");else if(e.type==="attempt")stage("Contacting "+e.provider,e.model);else if(e.type==="route_failed")stage("Route unavailable",e.provider+" · "+e.code+" · checking fallback");else if(e.type==="delta"){delta(e.text);stage("Responding","Receiving model output")}else if(e.type==="error")throw Error(e.detail||"AI request failed.");else if(e.type==="done")result=e}
 try{while(true){const {done,value}=await reader.read();if(done)break;received+=value.byteLength;if(received>1200000)throw Error("Response too large.");buffer+=decoder.decode(value,{stream:true});let n;while((n=buffer.indexOf("\n"))>=0){const line=buffer.slice(0,n);buffer=buffer.slice(n+1);if(line.trim())event(JSON.parse(line))}}buffer+=decoder.decode();if(buffer.trim())event(JSON.parse(buffer));if(!result)throw Error("Response ended before validation. Retry.");return result}
 finally{try{await reader.cancel()}catch{}reader.releaseLock()}
}
return {request,hasSession,clearPreview,stage,delta};
})();
