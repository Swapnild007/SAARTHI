"use strict";
/* Offline BM25 retrieval. No model downloads, network calls, or embedding claims. */
(function(root){
 const LIMITS=Object.freeze({documents:20,documentChars:100000,totalChars:500000,chunkChars:1000,overlap:120,topK:5});
 const stop=new Set("a an and are as at be by can could do does for from had has have how i in is it me my of on or please show that the their this to was were what when where which who why will with would you your".split(" "));
 const normalize=s=>String(s??"").normalize("NFKC").toLowerCase();
 function tokens(s){return (normalize(s).match(/[\p{L}\p{M}\p{N}]+/gu)||[]).filter(x=>!stop.has(x))}
 function chunk(text){
   text=String(text||"").replace(/\r\n?/g,"\n").trim();const output=[];
   for(let start=0;start<text.length;){
     let end=Math.min(text.length,start+LIMITS.chunkChars);
     if(end<text.length){const boundary=Math.max(text.lastIndexOf("\n",end-1),text.lastIndexOf(" ",end-1));if(boundary>start+600)end=boundary+1;if(/[\uD800-\uDBFF]/.test(text[end-1]))end--}
     const body=text.slice(start,end).trim();if(body)output.push({chunk:output.length+1,text:body,start,end});
     if(end===text.length)break;
     start=Math.max(start+1,end-LIMITS.overlap);if(/[\uDC00-\uDFFF]/.test(text[start]))start++;
   }return output;
 }
 function valid(d){return d&&typeof d.id==="string"&&typeof d.title==="string"&&d.title.trim()&&d.title.length<=160&&typeof d.text==="string"&&d.text.length<=LIMITS.documentChars}
 function index(docs){
   const rows=[];
   for(const d of docs.filter(x=>valid(x)&&x.approved===true).slice(0,LIMITS.documents)){
     for(const p of chunk(d.text)){
       const terms=tokens(p.text),titleTerms=new Set(tokens(d.title)),freq=new Map();
       for(const term of terms)freq.set(term,(freq.get(term)||0)+1);
       rows.push({...p,docId:d.id,title:d.title,terms:terms.length,freq,titleTerms});
     }
   }return rows;
 }
 function retrieve(rows,query,k=LIMITS.topK){
   const terms=[...new Set(tokens(query))].slice(0,48);if(!terms.length||!rows.length)return [];
   const avg=Math.max(1,rows.reduce((sum,r)=>sum+r.terms,0)/rows.length);
   const dfs=new Map(terms.map(t=>[t,rows.filter(r=>r.freq.has(t)||r.titleTerms.has(t)).length]));
   const ranked=rows.map(r=>{let score=0,matches=0,bodyMatches=0;
     for(const t of terms){const f=r.freq.get(t)||0,tf=f+(r.titleTerms.has(t)?1.2:0);if(!tf)continue;matches++;if(f)bodyMatches++;
       const df=dfs.get(t),idf=Math.log(1+(rows.length-df+.5)/(df+.5));
       score+=idf*(tf*2.2)/(tf+1.2*(.25+.75*r.terms/avg));
     }
     // A title match alone must not select an unrelated body chunk.
     return {...r,score,bodyMatches,matches};
   }).filter(r=>r.bodyMatches>0&&r.score>0).sort((a,b)=>b.score-a.score||b.matches-a.matches||a.title.localeCompare(b.title)||a.chunk-b.chunk);
   const chosen=[],seen=new Set();
   for(const r of ranked){
     const exact=normalize(r.text).replace(/\s+/g," ");if(seen.has(exact))continue;
     if(chosen.filter(p=>p.docId===r.docId).length>=2)continue;
     chosen.push({docId:r.docId,title:r.title,chunk:r.chunk,text:r.text,score:r.score});seen.add(exact);if(chosen.length>=Math.max(1,Math.min(k,LIMITS.topK)))break;
   }return chosen;
 }
 const api={LIMITS,valid,chunk,index,retrieve,tokens};if(typeof module==="object"&&module.exports)module.exports=api;else root.SaarthiRagEngine=api;
})(typeof globalThis==="object"?globalThis:this);
