"use strict";
/* Presentation only. Reuses nav(), glyph(), status() and the existing composer. */
window.SaarthiCelestial=(()=>{
  const grid=$("celestialWorkspaceGrid"),notice=$("celestialProviderNotice"),prompt=$("prompt"),composer=$("composer");
  const descriptions={Chat:"Think and create",Memory:"Remember context",Research:"Explore sources",Planning:"Turn goals into steps",Code:"Build and refine",Workspace:"Organize projects"};
  for(const [name,icon] of modes.filter(item=>item[0]!=="Home")){
    const card=button("",()=>nav(name));card.className="celestial-card";card.dataset.workspace=name;
    const iconBox=el("span",undefined,"bento-icon");iconBox.append(glyph(icon));
    const copy=el("span",undefined,"bento-copy");copy.append(el("strong",name),el("small",descriptions[name]));
    const arrow=el("span","↗","bento-arrow");arrow.setAttribute("aria-hidden","true");
    card.append(iconBox,copy,arrow);grid.append(card);
  }
  let dismissed=false,connectionReady=false,connectionLabel="Checking AI";
  function renderNotice(){
    const inChat=$("main").dataset.view==="conversation";
    const needsSetup=connectionLabel==="Local tools available"||connectionLabel==="Connection unavailable";
    notice.hidden=!(inChat&&needsSetup&&!connectionReady&&!dismissed);
    $("celestialProviderText").textContent=connectionLabel==="Connection unavailable"?"Connection unavailable · Local tools available":"AI setup required · Local tools available";
  }
  function updateConnection(ready,label){
    if(connectionReady&&!ready)dismissed=false;
    connectionReady=Boolean(ready);connectionLabel=label;renderNotice();
  }
  $("celestialProviderDismiss").addEventListener("click",()=>{dismissed=true;renderNotice()});
  $("celestialProviderSettings").addEventListener("click",()=>{nav("Settings");$("bodhRoute").focus()});
  new MutationObserver(renderNotice).observe($("main"),{attributes:true,attributeFilter:["data-view"]});
  const current=$("status");updateConnection(current.classList.contains("ready"),current.textContent.trim());
  function decorateSuggestions(){
    for(const b of $("suggestions").querySelectorAll("button")){
      if(b.querySelector(".starter-icon"))continue;
      const i=el("span",undefined,"starter-icon");i.setAttribute("aria-hidden","true");
      const label=b.textContent.toLowerCase();
      const icon=/calc|code|debug/.test(label)?"code":/explor|research|source/.test(label)?"research":/plan|goal/.test(label)?"planning":"chat";
      i.append(glyph(icon));b.prepend(i);
    }
  }
  new MutationObserver(decorateSuggestions).observe($("suggestions"),{childList:true});
  decorateSuggestions();
  const nativeGrow=CSS.supports("field-sizing","content");let pending=0;
  function syncComposer(){
    composer.dataset.draft=String(Boolean(prompt.value.trim()));
    if(!nativeGrow&&prompt.getClientRects().length){
      prompt.style.height="auto";
      const max=parseFloat(getComputedStyle(prompt).maxHeight)||168;
      prompt.style.height=Math.min(max,Math.max(46,prompt.scrollHeight))+"px";
    }
  }
  function queueSync(){if(pending)return;pending=requestAnimationFrame(()=>{pending=0;syncComposer()})}
  prompt.addEventListener("input",syncComposer);prompt.addEventListener("focus",queueSync);
  composer.addEventListener("submit",queueSync);document.addEventListener("click",queueSync,{passive:true});window.addEventListener("resize",queueSync,{passive:true});
  new MutationObserver(queueSync).observe($("main"),{attributes:true,attributeFilter:["data-view"]});
  new MutationObserver(queueSync).observe($("send"),{attributes:true,attributeFilter:["disabled","hidden"]});
  new MutationObserver(queueSync).observe(document.documentElement,{attributes:true,attributeFilter:["data-voice","data-ai-state"]});
  syncComposer();return {updateConnection};
})();
