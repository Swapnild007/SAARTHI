const assert=require("node:assert/strict"), F=require("../assets/pack-format.js");
const doc={id:"one",title:"Test",text:"Test evidence",attribution:{author:"Test",license:"CC0-1.0",source:"Fixture"}};
const p={format:"saarthi-knowledge-pack",schema:1,id:"test",title:"Test pack",version:1,documents:[doc]};
assert.equal(F.validate(p).documents[0].approved,false);
for(const bad of [{...p,schema:2},{...p,version:0},{...p,id:"../test"},{...p,documents:[doc,doc]},{...p,documents:[{...doc,attribution:null}]},{...p,documents:[{...doc,text:"x".repeat(100001)}]}])assert.throws(()=>F.validate(bad));
assert.equal(F.validate({format:"saarthi-knowledge-backup",version:1,documents:[{...doc,approved:true}]}).documents[0].approved,false);
console.log("Pack validation passed");