"use strict";
// Runtime is version-pinned and stored in a dedicated origin cache. No prompt is sent to a server.
// Only explicit install may use the network; generation and saved-model loads deny fetch.
const RUNTIME="https://cdn.jsdelivr.net/npm/@mlc-ai/web-llm@0.2.84/lib/index.js";
const CACHE="saarthi-device-runtime-v1", MODEL="Qwen2.5-0.5B-Instruct-q4f32_1-MLC";
const networkFetch=self.fetch.bind(self);let online=false,engine=null,lib=null,config=null,active=false;
self.fetch=(input,init)=>{if(!online)return Promise.reject(Error("Network disabled in local inference worker"));return networkFetch(input,init)};
const emit=(id,type,data={})=>self.postMessage({id,type,...data});
async function runtime(allow){
 if(lib)return lib;
 const cache=await caches.open(CACHE);
 let response=await cache.match(RUNTIME);
 if(!response){if(!allow)throw Error("Runtime is not cached. Install the model once online.");response=await networkFetch(RUNTIME,{mode:"cors",credentials:"omit",cache:"no-cache"});if(!response.ok)throw Error("Runtime download failed");await cache.put(RUNTIME,response.clone())}
 const code=await response.blob(),url=URL.createObjectURL(new Blob([code],{type:"text/javascript"}));
 try{lib=await import(url)}finally{URL.revokeObjectURL(url)}
 const row=lib.prebuiltAppConfig.model_list.find(x=>x.model_id===MODEL);if(!row)throw Error("Pinned runtime does not contain the selected model.");
 config={...lib.prebuiltAppConfig,cacheBackend:"cache",model_list:[row]};
 return lib;
}
async function load(id,allow){
 if(!self.isSecureContext||!navigator.gpu||!await navigator.gpu.requestAdapter())throw Error("WebGPU is unavailable in this browser/device.");
 online=allow===true;
 try{
  await runtime(online);
  if(engine)await engine.unload();
  engine=new lib.MLCEngine({appConfig:config,initProgressCallback:p=>emit(id,"progress",{progress:p.progress,text:String(p.text||"").slice(0,300)})});
  await engine.reload(MODEL,{context_window_size:2048});
  emit(id,"loaded",{model:MODEL});
 }catch(e){engine=null;throw e}finally{online=false}
}
async function generate(id,messages,maxTokens){
 if(!engine)throw Error("No local model loaded");
 online=false;let reply="";
 const chunks=await engine.chat.completions.create({messages,stream:true,temperature:0.3,max_tokens:maxTokens});
 for await(const chunk of chunks){const text=chunk.choices?.[0]?.delta?.content;if(typeof text==="string"&&text){reply+=text;emit(id,"delta",{text})}}
 if(!reply.trim())throw Error("Local model returned no text");
 emit(id,"done",{reply,model:MODEL});
}
self.onmessage=async e=>{
 const m=e.data;if(!m||!Number.isSafeInteger(m.id)||active)return;active=true;
 try{
  if(m.type==="load")await load(m.id,m.allowNetwork);
  else if(m.type==="generate")await generate(m.id,m.messages,m.maxTokens);
  else if(m.type==="remove"){online=false;await runtime(false);if(engine){await engine.unload();engine=null}await lib.deleteModelAllInfoInCache(MODEL,config);await caches.delete(CACHE);emit(m.id,"removed")}
  else throw Error("Unknown local worker operation");
 }catch(e){emit(m.id,"error",{message:String(e?.message||e).slice(0,500)})}finally{online=false;active=false}
};
