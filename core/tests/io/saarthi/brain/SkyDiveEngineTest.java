package io.saarthi.brain;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static io.saarthi.brain.PhoneBrain.*;

/** Stateful in-memory Notes app, not a physical Android device. */
public final class SkyDiveEngineTest {
    private static final String APP="com.example.notes";
    private static int checks;
    private static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    private static void rejects(Runnable r,String why){checks++;try{r.run();throw new AssertionError("Unexpected success: "+why);}catch(IllegalStateException|IllegalArgumentException expected){}}
    private static Frame home(String id){return new Frame(id,APP,false,List.of(
        new Control("c1","New note",true,false,false,false),
        new Control("c2","Delete",true,false,false,false)));}
    private static final class Notes implements SkyDiveEngine.Platform {
        private int revision, calls;
        private boolean editor, refused, protectedScreen;
        private String value="";
        public synchronized Frame observe(String app){
            if(!APP.equals(app))throw new IllegalArgumentException("Wrong app");
            return new Frame("r"+revision,APP,protectedScreen, editor
                ?List.of(new Control("c3","Note editor "+value,false,true,false,false))
                :home("r"+revision).controls());
        }
        synchronized void change(){revision++;}
        public synchronized Receipt execute(Action a,Frame expected){
            if(!observe(APP).equals(expected))return new Receipt(false,"stale at dispatch");
            calls++;revision++;
            if(refused){refused=false;return new Receipt(false,"temporary refusal");}
            if(!editor&&a.kind()==Kind.CLICK&&a.id().equals("c1"))editor=true;
            else if(editor&&a.kind()==Kind.TYPE&&a.id().equals("c3"))value=a.text();
            else return new Receipt(false,"not supported");
            return new Receipt(true,"adapter accepted");
        }
    }
    private static final class Model implements LanguageModel{
        private final Queue<String> replies=new ArrayDeque<>();
        private final List<String> prompts=new ArrayList<>();
        Model(String... answers){replies.addAll(List.of(answers));}
        public String generate(Request req){prompts.add(req.prompt());return replies.remove();}
    }
    public static void main(String[] args)throws Exception{
        var notes=new Notes();
        var model=new Model("ASK What text should the note contain?","CLICK c1","CLICK c1","CLICK c1","TYPE c3 groceries","DONE","DONE");
        var engine=new SkyDiveEngine(model,notes);var driver=engine.driver();
        String id=engine.runTask(APP,"Create a grocery note",Mode.ACT);
        rejects(()->driver.begin(APP,"Other goal",Mode.ACT),"single owner");
        rejects(()->driver.observe(id),"handoff not caller driven");
        var question=engine.next(id);
        check(engine.taskStatus(id).phase()==Phase.NEEDS_CLARIFICATION,"clarification");
        rejects(()->engine.clarify("wrong",question.ticket(),"groceries"),"wrong task");
        rejects(()->engine.allow(id,question.ticket()),"question cannot execute");
        engine.clarify(id,question.ticket(),"groceries");
        var p=engine.next(id);
        check(model.prompts.get(1).contains("User clarification: groceries"),"answer reached model");
        check(notes.calls==0,"planning is inert");
        notes.change();
        rejects(()->engine.allow(id,p.ticket()),"changed screen");
        engine.skip(id,p.ticket());
        check(engine.taskStatus(id).steps().get(0).contains("skipped"),"skip recorded");
        var retry=engine.next(id);
        rejects(()->engine.allow(id,p.ticket()),"old ticket replay");
        notes.refused=true;
        check(!engine.allow(id,retry.ticket()).accepted(),"adapter refused");
        var retry2=engine.next(id);
        check(model.prompts.get(3).contains("refused"),"refusal in next model request");
        check(engine.allow(id,retry2.ticket()).accepted()&&notes.editor,"editor actually opened in simulated app");
        var typing=engine.next(id);
        check(engine.allow(id,typing.ticket()).accepted(),"typed");
        check(notes.value.equals("groceries"),"state updated in simulated app");
        var done=engine.next(id);
        rejects(()->engine.verify(id,"wrong",true),"completion ticket");
        notes.change();
        rejects(()->engine.verify(id,done.ticket(),true),"stale completion evidence");
        engine.verify(id,done.ticket(),false);
        var done2=engine.next(id);
        engine.verify(id,done2.ticket(),true);
        check(engine.taskStatus(id).phase()==Phase.COMPLETE,"verified complete");
        check(notes.calls==3,"only three explicitly approved dispatches");

        notes=new Notes();
        var n=notes;var driveEngine=new SkyDiveEngine(req->{throw new AssertionError("Drive must not invoke local model");},n);
        var d=driveEngine.driver();String did=d.begin(APP,"Create a note",Mode.ACT);
        var view=d.observe(did);
        check(view.safeControls().size()==1,"sensitive control excluded from drive view");
        n.change();
        rejects(()->d.act(did,view.frameId(),"CLICK c1"),"stale caller view");
        var fresh=d.observe(did);var dp=d.act(did,fresh.frameId(),"CLICK c1");
        check(n.calls==0,"drive only proposes");
        driveEngine.pause(did);
        check(d.taskStatus(did).phase()==Phase.PAUSED,"paused");
        rejects(()->driveEngine.allow(did,dp.ticket()),"pause revokes approval");
        rejects(()->d.observe(did),"paused cannot observe");
        driveEngine.resume(did);
        rejects(()->d.act(did,fresh.frameId(),"CLICK c1"),"resume requires fresh observation");
        var second=d.observe(did);
        var click=d.act(did,second.frameId(),"CLICK c1");
        driveEngine.allow(did,click.ticket());
        var editor=d.observe(did);var type=d.act(did,editor.frameId(),"TYPE c3 hello");
        driveEngine.allow(did,type.ticket());
        check(n.value.equals("hello"),"drive modified state through approved adapter");
        var finalView=d.observe(did);var finish=d.finish(did,finalView.frameId());
        check(d.taskStatus(did).phase()==Phase.VERIFY,"caller finish is not automatic completion");
        driveEngine.verify(did,finish.ticket(),true);
        check(d.taskStatus(did).phase()==Phase.COMPLETE,"drive completed");
        rejects(()->driveEngine.runTask(APP,"",Mode.ACT),"invalid task");

        String guide=d.begin(APP,"guide",Mode.GUIDE);
        rejects(()->d.taskStatus(did),"prior task id isolated");
        var g=d.observe(guide);var gp=d.act(guide,g.frameId(),"TYPE c3 new text");
        rejects(()->driveEngine.allow(guide,gp.ticket()),"guide cannot execute");
        driveEngine.manualDone(guide,gp.ticket());
        check(n.value.equals("hello"),"guide did not alter app");
        d.stop(guide);
        String dry=d.begin(APP,"dry",Mode.DRY);
        var dryView=d.observe(dry);var dryP=d.act(dry,dryView.frameId(),"TYPE c3 dry");
        rejects(()->driveEngine.allow(dry,dryP.ticket()),"dry cannot execute");
        driveEngine.manualDone(dry,dryP.ticket());
        check(d.taskStatus(dry).phase()==Phase.STOPPED,"dry reviewed without executing");
        String protectedId=d.begin(APP,"protected",Mode.ACT);n.protectedScreen=true;
        rejects(()->d.observe(protectedId),"protected screen blocked");
        d.stop(protectedId);n.protectedScreen=false;

        var f=home("first");
        check(PhoneBrain.explicitlyNamedClicks("Click New note, then click Save",f).stream().map(Control::id).toList().equals(List.of("c1")),"grounded visible explicit label");
        check(PhoneBrain.explicitlyNamedClicks("Do not click New note",f).isEmpty(),"no hint for negated command");
        check(PhoneBrain.explicitlyNamedClicks("Click Delete",f).isEmpty(),"no hint for sensitive control");
        check(PhoneBrain.explicitlyNamedClicks("Click New notebook",f).isEmpty(),"no partial label match");
        var duplicate=new Frame("duplicate",APP,false,List.of(new Control("c1","New note",true,false,false,false),new Control("c2","New note",true,false,false,false)));
        check(PhoneBrain.explicitlyNamedClicks("Click New note",duplicate).size()==2,"duplicate label remains ambiguous");
        var slowSession=new Session(req->"CLICK c1",APP,"open",Mode.ACT);
        var a=slowSession.plan(f);
        CountDownLatch executed=new CountDownLatch(1), release=new CountDownLatch(1);
        var result=CompletableFuture.supplyAsync(()->slowSession.approve(a.ticket(),f,(action,frame)->{
            executed.countDown();
            try{if(!release.await(3,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
            catch(InterruptedException e){throw new IllegalStateException(e);}
            return new Receipt(true,"dispatched");
        }));
        check(executed.await(2,TimeUnit.SECONDS),"adapter dispatch started");
        slowSession.stop();check(slowSession.phase()==Phase.STOPPED&&slowSession.busy(),"stop invalidates pending, in-flight dispatch remains busy");
        release.countDown();check(result.get(2,TimeUnit.SECONDS).accepted(),"in-flight result recorded honestly");
        check(slowSession.phase()==Phase.STOPPED&&!slowSession.busy(),"late result cannot revive stopped task");
        rejects(()->slowSession.plan(home("second")),"cannot resume stopped task");

        var failed=new Session(req->"CLICK c1",APP,"open",Mode.ACT);
        var ft=failed.plan(f);
        rejects(()->failed.approve(ft.ticket(),f,(action,frame)->{throw new IllegalStateException("uncertain");}),"failed adapter");
        check(failed.phase()==Phase.FAILED&&failed.history().get(0).contains("unknown"),"unknown outcome not replayed");
        var same=new Session(req->"CLICK c1",APP,"open",Mode.ACT);
        var sameP=same.plan(f);same.skip(sameP.ticket());
        var sameRetry=same.plan(f);check(!sameP.ticket().equals(sameRetry.ticket()),"unchanged screen can replan after skip");
        same.pause();same.resume();
        check(!same.plan(f).ticket().equals(sameRetry.ticket()),"unchanged screen can replan after pause");
        var capped=new Session(req->"CLICK c1",APP,"open",Mode.ACT);
        for(int i=0;i<12;i++){var pp=capped.plan(home("budget"+i));capped.skip(pp.ticket());}
        rejects(()->capped.plan(home("budget12")),"bounded recovery budget");
        check(capped.phase()==Phase.FAILED,"task budget exhausted");
        System.out.println("openSkydive-adapted lifecycle: "+checks+" checks passed (scripted model, stateful simulated app)");
    }
}
