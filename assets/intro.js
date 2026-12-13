"use strict";
(()=>{
const $=id=>document.getElementById(id),dialog=$("intro"),key="saarthi.intro.v1";
let stage=-1,timer=null,seen=false;
try{seen=localStorage.getItem(key)==="done"}catch{}
const slides=[
{eyebrow:"WELCOME",title:"Welcome to SAARTHI",text:"Your personal AI for reasoning, research, creation and action.",details:["Understand questions and explore ideas","Think through decisions with care"]},
{eyebrow:"CONTEXT & MEMORY",title:"Remember what matters",text:"Keep your own notes, conversations and project context on this device.",details:["Choose what the assistant remembers","Your local data is yours to manage"]},
{eyebrow:"IDEAS INTO ACTION",title:"Find your next step",text:"Plan, learn and build with free-model AI assistance.",details:["Explore topics and coding questions","Local tools work without a model; general AI requires configuration"]}
];
function finish(){clearTimeout(timer);try{localStorage.setItem(key,"done")}catch{};seen=true;if(dialog.open)dialog.close();$("menu").focus({preventScroll:true})}
function render(){clearTimeout(timer);dialog.dataset.stage=stage<0?"splash":"welcome";const splash=stage<0;const s=splash?{eyebrow:"YOUR AI COMPANION",title:"SAARTHI",text:"Think clearly. Move deliberately.",details:[]}:slides[stage];$("introEyebrow").textContent=s.eyebrow;$("introTitle").textContent=s.title;$("introText").textContent=s.text;$("introDetails").replaceChildren();for(const text of s.details){const e=document.createElement("div");e.className="intro-detail";e.textContent=text;$("introDetails").append(e)}$("introDetails").hidden=splash;$("introDots").replaceChildren();for(let i=0;i<slides.length;i++){const dot=document.createElement("span");dot.className=i===stage?"active":"";$("introDots").append(dot)}$("introDots").hidden=splash;$("introDots").setAttribute("aria-label",splash?"Opening":"Step "+(stage+1)+" of "+slides.length);$("introNext").textContent=splash?"Enter SAARTHI →":stage===slides.length-1?"Get started →":"Continue →";if(splash)timer=setTimeout(next,matchMedia("(prefers-reduced-motion: reduce)").matches?400:2200)}
function next(){if(!dialog.open)return;if(stage<0){if(seen){finish();return}stage=0;render();return}if(stage<slides.length-1){stage++;render()}else finish()}
function start(replay=false){clearTimeout(timer);stage=-1;if(replay)seen=false;if(!dialog.open)dialog.showModal();render()}
$("introNext").addEventListener("click",next);$("skipIntro").addEventListener("click",finish);dialog.addEventListener("cancel",e=>{e.preventDefault();finish()});$("replayIntro").addEventListener("click",()=>{if($("send").disabled)return;closeMenu();start(true)});
const bottom=$("bottomNav");const more=document.createElement("button");more.className="mobile-more";more.type="button";more.setAttribute("aria-label","All tools");const img=document.createElement("img");img.src="/assets/feather.svg";img.alt="";more.append(img,document.createTextNode("Tools"));more.addEventListener("click",()=>$("quickCommand").click());bottom.insertBefore(more,bottom.children[2]||null);const you=button("",()=>nav("Settings"));you.dataset.mode="Settings";you.append(glyph("memory"),el("span","You"));bottom.append(you);
if(!seen)start();
})();