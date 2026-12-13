"use strict";
window.SaarthiUX=(()=>{
const jump=$("jumpLatest"), motion=matchMedia("(prefers-reduced-motion: reduce)");
const reading=()=>document.documentElement.dataset.motion==="off"||motion.matches;
function nearLatest(){const end=$("messages").lastElementChild;return !end||end.getBoundingClientRect().bottom<=window.innerHeight-($("chatComposer").getBoundingClientRect().height||0)+80}
function update(){jump.hidden=$("main").dataset.view!=="conversation"||!$("messages").lastElementChild||nearLatest()}
function latest(){const end=$("messages").lastElementChild;if(!end)return;end.scrollIntoView({block:"end",behavior:reading()?"instant":"smooth"});update()}
jump.addEventListener("click",latest);
window.addEventListener("scroll",update,{passive:true});window.addEventListener("resize",update,{passive:true});
new MutationObserver(update).observe($("messages"),{childList:true});
new MutationObserver(update).observe($("main"),{attributes:true,attributeFilter:["data-view"]});
const draftKey="saarthi.draft.v1", artKey="saarthi.artwork.v1", prompt=$("prompt"), art=$("artworkFile"), homeArt=$("home").querySelector(".art img"), introArt=$("introCustomArtwork"), chatArt=$("chatArtwork"), original=homeArt.src;
let artVersion=0;
function saveDraft(){try{if(prompt.value)localStorage.setItem(draftKey,prompt.value.slice(0,10000));else localStorage.removeItem(draftKey)}catch{}}
try{prompt.value=localStorage.getItem(draftKey)||""}catch{}
prompt.addEventListener("input",saveDraft);window.addEventListener("pagehide",saveDraft);
function artwork(value){const valid=typeof value==="string"&&/^data:image\/(?:jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(value)&&value.length<2100000;if(!valid)return false;homeArt.src=value;chatArt.src=value;introArt.src=value;introArt.hidden=false;document.documentElement.dataset.customArt="true";return true}
try{if(artwork(localStorage.getItem(artKey)))$("artworkStatus").textContent="Personal artwork loaded from this device."}catch{}
art.addEventListener("change",async()=>{
 const chosen=art.files[0], version=++artVersion;if(!chosen)return;
 if(!["image/jpeg","image/png","image/webp"].includes(chosen.type)||chosen.size>1500000){$("artworkStatus").textContent="Choose a JPG, PNG or WebP image under 1.5 MB.";art.value="";return}
 try{
  const bitmap=await createImageBitmap(chosen);const ok=bitmap.width>0&&bitmap.height>0&&bitmap.width*bitmap.height<=18000000;bitmap.close();if(!ok)throw Error("Image dimensions are too large.");
  const value=await new Promise((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(reader.result);reader.onerror=reject;reader.readAsDataURL(chosen)});
  if(version!==artVersion)return;
  if(!/^data:image\/(?:jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(value))throw Error("Invalid image.");
  localStorage.setItem(artKey,value);artwork(value);
  $("artworkStatus").textContent="Personal artwork saved on this device. Home and welcome updated.";
 }catch(e){if(version===artVersion)$("artworkStatus").textContent="Artwork could not be saved: "+(e.name==="QuotaExceededError"?"device storage is full.":e.message||"unsupported or damaged image.")}
 finally{if(version===artVersion)art.value=""}
});
$("resetArtwork").addEventListener("click",()=>{artVersion++;try{localStorage.removeItem(artKey)}catch{}homeArt.src=original;chatArt.src=original;introArt.hidden=true;introArt.removeAttribute("src");delete document.documentElement.dataset.customArt;$("artworkStatus").textContent="Original artwork restored."});
return {latest,update,saveDraft};
})();
