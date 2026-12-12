"use strict";
window.SaarthiKnowledge=(()=>{
const E=window.SaarthiCognition;let selected=null;
function facts(){if(!Array.isArray(state.facts))state.facts=[];return state.facts}
function records(){facts();return E.index(state)}
function inspect(id){selected=id;const all=records(),x=all.find(r=>r.id===id),d=$("knowledgeDetail");d.replaceChildren();if(!x){d.append(el("p","Select a record to inspect its details and relationships."));return}
d.append(el("span",x.type.toUpperCase(),"eyebrow"),el("h3",x.title),el("p",x.source,"entry-status"),el("div",x.text||"No additional note.","knowledge-evidence"));
if(x.fact){const chain=el("div",undefined,"fact-chain");chain.append(el("strong",x.fact.subject),el("span",x.fact.relation),el("strong",x.fact.object));d.append(chain,button("Remove fact",()=>{if(confirm("Remove this local fact?")){state.facts=facts().filter(f=>"f:"+f.id!==id);selected=null;save();render()}}))}
const rel=E.related(x,all);d.append(el("h4","Related records"));if(!rel.length)d.append(el("p","No explicit or keyword-overlap relationships found.","entry-status"));for(const y of rel){const b=button("",()=>inspect(y.id));b.className="knowledge-row";b.append(el("strong",y.title),el("small",y.linked?"Matching fact endpoint":"Shared terms: "+y.shared.join(", ")));d.append(b)}
}
function render(){const all=records();const sum=$("knowledgeSummary");sum.replaceChildren();for(const type of ["Memory","Project","Plan","Fact"]){const item=el("div",undefined,"knowledge-count");item.append(el("strong",String(all.filter(x=>x.type===type).length)),el("span",type));sum.append(item)}
const rows=E.retrieve(all,$("knowledgeQuery").value,$("knowledgeType").value),out=$("knowledgeResults");out.replaceChildren();if(!rows.length)out.append(el("p","No matching local records.","entry-status"));for(const x of rows){const b=button("",()=>inspect(x.id));b.className="knowledge-row";b.append(el("strong",x.title),el("small",x.type+(x.matched.length?" · "+x.matched.join(", "):"")));out.append(b)}inspect(selected)}
function handle(value){const p=E.intent(value);if(p.kind==="conversation"||p.rule==="explicit command"&&p.kind!=="find")return false;
if(p.kind==="find"){const results=E.retrieve(records(),p.arg,"").slice(0,8);if(!p.arg.trim())return false;return window.SaarthiBrain.localReply(value,results.length?"## Local knowledge results\n"+results.map(x=>"- **"+x.title+"** ("+x.type+") — "+(x.text||x.source).slice(0,180)).join("\n"):"No matching knowledge records. Use the Knowledge desk to add or inspect records.")}
if(p.kind==="calc"){let answer;try{answer="## Calculation\n"+p.arg+" = **"+window.SaarthiBrain.calculate(p.arg)+"**"}catch(e){answer=e.message}return window.SaarthiBrain.localReply(value,answer)}
if(p.kind==="plans")return window.SaarthiBrain.localReply(value,state.plans.length?"## Your plans\n"+state.plans.map(x=>"- "+x.goal+": "+x.steps.filter(s=>s.done).length+"/"+x.steps.length+" milestones completed").join("\n"):"No plans saved yet.");
if(p.kind==="context")return window.SaarthiBrain.localReply(value,"## Local context\n- Memories: "+state.memories.length+"\n- Projects: "+state.projects.length+"\n- Plans: "+state.plans.length+"\n- Structured facts: "+facts().length);
return false}
$("openKnowledge").addEventListener("click",()=>nav("Knowledge"));for(const id of ["knowledgeQuery","knowledgeType"])$(id).addEventListener("input",render);
$("factForm").addEventListener("submit",e=>{e.preventDefault();const subject=$("factSubject").value.trim(),object=$("factObject").value.trim();if(!subject||!object)return;const f={id:uid(),subject,relation:$("factRelation").value,object,evidence:$("factEvidence").value.trim()};facts().push(f);selected="f:"+f.id;save();e.target.reset();$("knowledgeQuery").value="";$("knowledgeType").value="";render()});
$("intentInput").addEventListener("input",()=>{const p=E.intent($("intentInput").value);$("intentResult").textContent=p.kind+" · "+p.rule+(p.arg?" · "+p.arg:"")});
return {render,handle};
})();