"use strict";
(function(root){
const stop=new Set("a an the of for in on at to and or is are be was were my me i you your about with from this that what how show find search please".split(" "));
function normalize(value){return String(value??"").normalize("NFKC").toLowerCase().trim()}
function tokens(value){return [...new Set(normalize(value).match(/[\p{L}\p{M}\p{N}]+/gu)||[])].filter(t=>!stop.has(t))}
function intent(value){
 const text=normalize(value).replace(/[?।]+$/u,"").trim();
 const direct=text.match(/^\/(calc|find|plans|context|help)(?:\s+([\s\S]*))?$/u);if(direct)return {kind:direct[1],arg:direct[2]||"",rule:"explicit command"};
 const calc=text.match(/^(?:calculate|compute|what is|किती आहे|गणना करा|हिसाब करो)\s+(.+)$/u);
 if(calc){const expr=calc[1].replace(/\b(?:times|multiplied by)\b/g,"*").replace(/\bdivided by\b/g,"/").replace(/\bplus\b/g,"+").replace(/\bminus\b/g,"-").replace(/[×÷−]/g,c=>({"×":"*","÷":"/","−":"-"})[c]);if(/^[0-9.()+*/%\-\s]+$/.test(expr)&&/[+*/%\-]/.test(expr))return {kind:"calc",arg:expr,rule:"arithmetic phrase"}}
 const find=text.match(/^(?:find|search)\s+(?:my\s+saved|my|local|saved)\s+(?:notes|knowledge|records|projects|memories)(?:\s+(?:for|about|on))?\s+(.+)$/u);
 if(find)return {kind:"find",arg:find[1],rule:"explicit local search"};
 if(/^(?:show (?:me )?my (?:plans|plan progress)|how are my plans going|माझ्या योजना दाखवा|मेरी योजनाएं दिखाओ)$/u.test(text))return {kind:"plans",arg:"",rule:"local plan query"};
 if(/^(?:show (?:me )?my (?:local context|saved context)|what do you remember about me)$/u.test(text))return {kind:"context",arg:"",rule:"local context query"};
 return {kind:"conversation",arg:"",rule:"no supported local action"};
}
function index(state){
 const arr=x=>Array.isArray(x)?x:[];
 return [...arr(state.memories).map(m=>({id:"m:"+m.id,type:"Memory",title:m.category||"Memory",text:String(m.text||""),source:"User-saved memory"})),...arr(state.projects).map(p=>({id:"p:"+p.id,type:"Project",title:String(p.name||""),text:String(p.note||""),source:"User-created project"})),...arr(state.plans).map(p=>({id:"l:"+p.id,type:"Plan",title:String(p.goal||""),text:arr(p.steps).map(s=>(s.done?"[x] ":"[ ] ")+s.text).join("\n"),source:"User-created plan"})),...arr(state.facts).map(f=>({id:"f:"+f.id,type:"Fact",title:f.subject+" "+f.relation+" "+f.object,text:String(f.evidence||""),source:"User-entered assertion, not independently verified",fact:f}))];
}
function retrieve(records,query,type){
 const terms=tokens(query),phrase=normalize(query);
 return records.filter(x=>!type||x.type===type).map(x=>{const title=tokens(x.title),body=tokens(x.text),matched=terms.filter(t=>title.includes(t)||body.includes(t));const score=matched.reduce((s,t)=>s+(title.includes(t)?5:0)+(body.includes(t)?2:0),0)+(phrase&&normalize(x.title+" "+x.text).includes(phrase)?3:0);return {...x,score,matched}}).filter(x=>!terms.length||x.matched.length).sort((a,b)=>b.score-a.score||a.title.localeCompare(b.title));
}
function related(record,records){
 const explicit=record.fact?[record.fact.subject,record.fact.object].map(normalize):[];
 return records.filter(x=>x.id!==record.id).map(x=>{const terms=tokens(record.title+" "+record.text),other=new Set(tokens(x.title+" "+x.text));const shared=terms.filter(t=>t.length>3&&other.has(t));const linked=explicit.length&&explicit.some(t=>t&&normalize(x.title).includes(t));return {...x,shared,linked:!!linked}}).filter(x=>x.linked||x.shared.length>=2).sort((a,b)=>Number(b.linked)-Number(a.linked)||b.shared.length-a.shared.length).slice(0,6)
}
const api={intent,index,retrieve,related,tokens};if(typeof module==="object"&&module.exports)module.exports=api;else root.SaarthiCognition=api;
})(typeof globalThis==="object"?globalThis:this);