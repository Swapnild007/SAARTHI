"use strict";
(function(root){
 const profiles=Object.freeze({
  eco:Object.freeze({tokens:96,limitMs:45000,cooldownMs:12000,idleMs:30000}),
  balanced:Object.freeze({tokens:192,limitMs:90000,cooldownMs:5000,idleMs:60000}),
  performance:Object.freeze({tokens:384,limitMs:150000,cooldownMs:3000,idleMs:120000})
 });
 function profile(mode){return Object.hasOwn(profiles,mode)?profiles[mode]:profiles.balanced}
 function decide({mode="balanced",hidden=false,battery=null,lastEnd=null,now=0}={}){
  let p=profile(mode);
  if(hidden)return {ok:false,reason:"Bring SAARTHI to the foreground before generating."};
  if(battery&&battery.charging===false&&Number.isFinite(battery.level)){
   if(battery.level<=.10)return {ok:false,reason:"Battery at or below 10%. Charge the device or use /kb."};
   if(battery.level<=.20)p=profiles.eco;
  }
  const remaining=lastEnd===null?0:Math.max(0,p.cooldownMs-(now-lastEnd));
  if(remaining>0)return {ok:false,reason:"Resource cooldown: retry in "+Math.ceil(remaining/1000)+" seconds, or use /kb.",remaining};
  return {ok:true,...p};
 }
 const api={profiles,profile,decide};if(typeof module==="object"&&module.exports)module.exports=api;else root.SaarthiResourcePolicy=api;
})(typeof globalThis==="object"?globalThis:this);
