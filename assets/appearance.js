"use strict";
(()=>{
 const root=document.documentElement,key="saarthi.appearance.v1",media=matchMedia("(prefers-color-scheme: dark)"),select=document.getElementById("appearancePref"),toggle=document.getElementById("themeToggle");
 let preference="light";
 try{const saved=localStorage.getItem(key);if(["light","dark","system"].includes(saved))preference=saved}catch{}
 function apply(){
   const dark=preference==="dark"||preference==="system"&&media.matches;
   root.dataset.appearance=dark?"dark":"light";
   select.value=preference;
   toggle.setAttribute("aria-label",dark?"Switch to light appearance":"Switch to dark appearance");
   toggle.setAttribute("aria-pressed",String(dark));
   toggle.title=dark?"Light appearance":"Dark appearance";
   document.querySelector('meta[name="theme-color"]').content=dark?"#15191c":"#f5f6f7";
 }
 function set(value){if(!["light","dark","system"].includes(value))return;preference=value;try{localStorage.setItem(key,value)}catch{}apply()}
 select.addEventListener("change",()=>set(select.value));toggle.addEventListener("click",()=>set(root.dataset.appearance==="dark"?"light":"dark"));media.addEventListener("change",()=>{if(preference==="system")apply()});apply();
})();
