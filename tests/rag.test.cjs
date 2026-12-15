"use strict";
const assert=require("node:assert/strict"), E=require("../assets/rag-engine.js");
const docs=[
{id:"a",title:"Forecast",text:"Forecast variance equals actual minus forecast. Staffing should follow interval volume and handle time.",approved:true},
{id:"b",title:"Security",text:"Passwords must never be shared. Incident reporting is mandatory.",approved:true},
{id:"c",title:"Private",text:"Forecast confidential secret.",approved:false},
{id:"d",title:"मराठी",text:"सेवा पातळी लक्ष्य पंचाहत्तर टक्के आहे.",approved:true}
];
const index=E.index(docs);
assert.equal(E.retrieve(index,"forecast variance")[0].docId,"a");
assert.equal(E.retrieve(index,"confidential secret").length,0);
assert.equal(E.retrieve(index,"unknown topic xyz").length,0);
assert.equal(E.retrieve(index,"the and what").length,0);
assert.equal(E.retrieve(index,"सेवा पातळी")[0].docId,"d");
const long="hello world ".repeat(2000);
const chunks=E.chunk(long);
assert(chunks.length>10);assert(chunks.every(p=>p.text.length<=E.LIMITS.chunkChars));
assert.equal(chunks[0].start,0);assert.equal(chunks.at(-1).end,long.trim().length);
assert(chunks.slice(1).every((p,i)=>p.start<chunks[i].end&&p.end>chunks[i].end));
const duplicates=E.index([{id:"x",title:"test",text:long,approved:true}]);
assert(E.retrieve(duplicates,"hello").length<=2);
console.log("RAG retrieval tests passed");
