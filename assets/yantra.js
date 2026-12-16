"use strict";
(()=>{
 const E=window.SaarthiYantraEngine;
 let pending=null,applied=null,run=null;
 const note=text=>$("yantraStatus").textContent=text;
 function refresh(){
  $("yantraRequest").disabled=!!run;
  $("yantraStop").hidden=!run;
  $("yantraApply").disabled=!!run||!pending;
  $("yantraDiscard").disabled=!!run||!pending;
  $("yantraUndo").disabled=!!run||!applied;
 }
 function review(p){
  pending=p;$("yantraReview").hidden=!p;
  $("yantraBefore").textContent=p?p.old:"";
  $("yantraAfter").textContent=p?p.newText:"";
  $("yantraFile").textContent=p?p.name:"";
  refresh();
 }
 function write(text){
  const editor=$("codeEditor");editor.value=text;editor.dispatchEvent(new Event("input",{bubbles:true}));
 }
 $("yantraForm").addEventListener("submit",async e=>{
  e.preventDefault();if(run||busy){note("Another AI operation is active.");return}
  if(!window.SaarthiLocal?.selected()||!window.SaarthiLocal.loaded()){note("Select Device model only and load the model in Settings first. No cloud fallback.");return}
  const editor=$("codeEditor");let s,messages;
  try{s=E.snapshot($("codeName").value,editor.value,editor.selectionStart,editor.selectionEnd);messages=E.prompt(s,$("yantraTask").value)}catch(e){note(e.message);return}
  review(null);run=new AbortController();busy=true;refresh();note("Local model is proposing one edit. No code has been executed.");
  try{
   const reply=await window.SaarthiLocal.proposeCodeEdit(messages,run.signal);
   const p=E.propose(s,reply);
   // Never present a proposal as current if the editor has changed mid-generation.
   E.apply(p,$("codeName").value,editor.value);
   review(p);note("Review the proposed replacement. Nothing has been written.");
  }catch(e){note(e.message||"Local edit failed. No changes were made.")}
  finally{run=null;busy=false;window.SaarthiLocal.refresh();refresh()}
 });
 $("yantraStop").onclick=()=>{if(run)run.abort()};
 $("yantraApply").onclick=()=>{
  if(!pending||run)return;
  try{const changed=E.apply(pending,$("codeName").value,$("codeEditor").value);write(changed);applied=pending;review(null);note("Applied to the editor. No build or test was run. Download the file to save it outside Saarthi.")}
  catch(e){review(null);note(e.message)}
 };
 $("yantraDiscard").onclick=()=>{review(null);note("Proposal discarded. Editor unchanged.")};
 $("yantraUndo").onclick=()=>{
  if(!applied||run)return;
  try{write(E.undo(applied,$("codeName").value,$("codeEditor").value));applied=null;note("Last applied edit undone.")}
  catch(e){note(e.message)}finally{refresh()}
 };
 // Clearing application data also drops transient previews and undo snapshots.
 $("clear").addEventListener("click",()=>{if(!run){review(null);applied=null;$("yantraTask").value="";note("");refresh()}});
 refresh();
})();
