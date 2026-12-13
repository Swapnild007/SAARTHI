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
return {latest,update};
})();
