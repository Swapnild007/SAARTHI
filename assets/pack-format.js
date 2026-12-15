"use strict";
/* Validated, bounded portable knowledge format. No remote fetch or executable content. */
(function(root){
 const limits=Object.freeze({count:1000,chars:10000000,documentChars:100000,fileBytes:40000000});
 function str(x,max,label){if(typeof x!=="string"||!x.trim()||x.length>max||x.includes("\0"))throw Error("Invalid "+label);return x.trim()}
 function slug(x){x=str(x,56,"identifier");if(!/^[a-z0-9][a-z0-9._-]*$/.test(x))throw Error("Invalid identifier");return x}
 function provenance(x){
  if(!x||typeof x!=="object")throw Error("Source attribution required");
  const p={author:str(x.author,240,"author"),license:str(x.license,240,"license"),source:str(x.source,1000,"source reference")};
  return p;
 }
 function validate(raw){
  if(!raw||typeof raw!=="object"||Array.isArray(raw))throw Error("Expected a JSON object");
  const backup=raw.format==="saarthi-knowledge-backup";
  if(!backup&&raw.format!=="saarthi-knowledge-pack")throw Error("Unsupported knowledge format");
  if(backup&&raw.version!==1)throw Error("Unsupported backup version");
  if(!backup&&raw.schema!==1)throw Error("Unsupported pack schema");
  const manifest=backup?null:{id:slug(raw.id),title:str(raw.title,160,"pack title"),version:raw.version};
  if(manifest&&(!Number.isSafeInteger(manifest.version)||manifest.version<1))throw Error("Pack version must be a positive integer");
  if(!Array.isArray(raw.documents)||raw.documents.length>limits.count||(!backup&&!raw.documents.length))throw Error("Invalid document count");
  let chars=0;const ids=new Set(),texts=new Set();
  const documents=raw.documents.map(x=>{
   if(!x||typeof x!=="object")throw Error("Invalid document");
   const id=backup?str(x.id,128,"document ID"):slug(x.id);
   if(ids.has(id))throw Error("Duplicate document identifier");ids.add(id);
   const text=str(x.text,limits.documentChars,"document text");chars+=text.length;
   if(chars>limits.chars)throw Error("Knowledge character limit exceeded");
   if(!backup&&texts.has(text))throw Error("Duplicate text inside pack");texts.add(text);
   return {id,title:str(x.title,160,"document title"),text,approved:false,attribution:backup?(x.attribution?provenance(x.attribution):null):provenance(x.attribution)};
  });
  return {kind:backup?"backup":"pack",manifest,documents,chars};
 }
 const api={limits,validate,provenance};
 if(typeof module==="object"&&module.exports)module.exports=api;else root.SaarthiPackFormat=api;
})(typeof globalThis==="object"?globalThis:this);
