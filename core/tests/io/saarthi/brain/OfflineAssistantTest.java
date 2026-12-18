package io.saarthi.brain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

public final class OfflineAssistantTest {
    private static int checks;
    private static void check(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
    @FunctionalInterface private interface Checked {void call() throws Exception;}
    private static void reject(Checked c,String msg)throws Exception{
        checks++;
        try{c.call();throw new AssertionError("Unexpected success: "+msg);}
        catch(IllegalStateException|IllegalArgumentException expected){}
    }
    private static final class TestModel implements LanguageModel {
        String answer="Local answer";LanguageModel.Request last;int calls,closes;
        CountDownLatch entered,continueModel;
        @Override public String generate(LanguageModel.Request req){
            calls++;last=req;
            if(entered!=null){
                entered.countDown();
                try{if(!continueModel.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Test timed out");}
                catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}
            }
            return req.grammar().isEmpty()?answer:"CLICK c1";
        }
        public void close(){closes++;}
    }
    private static final class TestVision implements ScreenVision.Model{
        int calls,closes;
        public String read(ScreenVision.Capture image,ScreenVision.Query q){
            calls++;
            if(q.grammar().isEmpty())return "Two buttons are visible.";
            return (image.rgb()[0]&255)==200?"OPEN":"CLOSE";
        }
        public void close(){closes++;}
    }
    private static final class TestPlatform implements OfflineAssistant.TaskPlatform {
        final String pkg;int revision,reads,groundedReads,dispatches,closes;
        volatile boolean closed;
        TestPlatform(String pkg){this.pkg=pkg;}
        Frame frame(){return new Frame("f"+revision,pkg,false,List.of(new Control("c1","",true,false,false,false),
                                                    new Control("c2","",true,false,false,false)));}
        private void open(){if(closed)throw new IllegalStateException("closed");}
        public Frame observe(String packageName){open();if(!pkg.equals(packageName))throw new IllegalStateException("wrong app");reads++;return frame();}
        public SkyDiveEngine.GroundedObservation observeGrounding(String packageName){
            open();if(!pkg.equals(packageName))throw new IllegalStateException("wrong app");groundedReads++;
            var f=frame();byte[] rgb=new byte[8*4*3];
            for(int y=0;y<4;y++)for(int x=0;x<8;x++)rgb[(y*8+x)*3]=(byte)(x<4?200:20);
            var c=new ScreenVision.Capture(f.id(),pkg,8,4,rgb);
            return new SkyDiveEngine.GroundedObservation(f,c,ControlMap.from(f,c,List.of(
                new ControlBound("c1",new Rect(1,1,3,3)),new ControlBound("c2",new Rect(5,1,7,3)))));
        }
        public Receipt execute(Action action,Frame expected){
            open();if(!expected.equals(frame()))return new Receipt(false,"Changed");
            dispatches++;revision++;return new Receipt(true,"Accepted by simulated OS");
        }
        public Receipt executeGrounded(Action action,Frame expected,Review review){
            var o=observeGrounding(pkg);
            if(!review.matches(o.frame(),o.capture(),o.geometry())||!review.controlId().equals(action.id()))return new Receipt(false,"Stale");
            return execute(action,expected);
        }
        public void close(){closed=true;closes++;}
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("offline-assistant-test");
        Path notesPath=dir.resolve("notes");
        var notes=new NoteMemory(notesPath);
        var textModels=new ArrayList<TestModel>();var visualModels=new ArrayList<TestVision>();var platforms=new ArrayList<TestPlatform>();
        var assistant=new OfflineAssistant(()->{var m=new TestModel();textModels.add(m);return m;},
            ()->{var m=new TestVision();visualModels.add(m);return m;},notes,
            pkg->{var p=new TestPlatform(pkg);platforms.add(p);return p;});
        try{
            check(!assistant.state().languageLoaded()&&!assistant.state().visionLoaded(),"lazy startup");
            reject(()->assistant.beginTask("com.bank.app","Open",Mode.ACT,SkyDiveEngine.Route.HANDOFF),"restricted scope");
            check(platforms.isEmpty()&&textModels.isEmpty(),"invalid scope never opens OS or loads model");
            assistant.remember("My project is called Orchard.");
            assistant.remember("Unrelated note");
            check(textModels.isEmpty()&&platforms.isEmpty(),"memory alone never loads model or OS");
            var ordinary=assistant.answer("What is my project?",null);
            check(ordinary.referenceNotes()==0&&ordinary.text().equals("Local answer"),"answer without consent to use notes");
            var language=textModels.get(0);
            check(!language.last.prompt().contains("Orchard"),"no memory data in normal prompt");
            check(!assistant.state().visionLoaded()&&platforms.isEmpty(),"text only loads text model");
            var withNotes=assistant.answer("What is my project?","project");
            check(withNotes.referenceNotes()==1&&language.last.prompt().contains("Orchard")&&!language.last.prompt().contains("Unrelated"),"only matching opt-in notes");
            check(textModels.size()==1&&notes.read().size()==2,"model reused; no automatic question retention");
            check(assistant.recall("Orchard").size()==1,"explicit recall");
            String app="com.example.notes";
            String task=assistant.beginTask(app,"Open editor",Mode.ACT,SkyDiveEngine.Route.HANDOFF);
            var p=platforms.get(0);
            check(assistant.state().taskId().equals(task)&&p.pkg.equals(app),"one selected app scope");
            reject(()->assistant.answer("Hello",null),"chat not concurrent with active task");
            reject(()->assistant.remember("new"),"memory writes not during task");
            reject(()->assistant.unloadModels(),"no unload during task");
            reject(()->assistant.beginTask("com.example.other","Open",Mode.ACT,SkyDiveEngine.Route.HANDOFF),"single active task");
            reject(()->assistant.releaseTask(task),"cannot release an active task");
            var first=assistant.nextVisual(task);
            check(visualModels.size()==1&&p.groundedReads==1&&p.reads==0,"visual planning uses one coherent capture");
            check(language.last.prompt().contains("Two buttons")&&first.action().id().equals("c1"),"visual evidence enters planner");
            check(p.dispatches==0,"planning cannot execute");
            check(assistant.approve(task,first.ticket()).accepted()&&p.dispatches==1,"approved typed action");
            reject(()->assistant.approve(task,first.ticket()),"consumed approval");
            var grounded=assistant.nextGrounded(task,2,1,new Request("Read button word.","OPEN",List.of("OPEN","CLOSE")));
            check(grounded.action().id().equals("c1")&&assistant.groundedPreview(task).isPresent(),"grounded route shared");
            reject(()->assistant.approve(task,grounded.ticket()),"cannot bypass visual review");
            check(assistant.approveGrounded(task,grounded.ticket()).accepted()&&p.dispatches==2,"grounded approval");
            check(visualModels.size()==1&&textModels.size()==1,"both model instances reused");
            assistant.stop(task);
            check(p.closed&&p.closes==1&&assistant.taskStatus(task).phase()==Phase.STOPPED,"stop revokes task platform");
            reject(()->assistant.next(task),"revoked action cannot proceed");
            assistant.releaseTask(task);
            check(p.closes==1&&assistant.state().taskId().isEmpty(),"release idempotent cleanup");
            reject(()->assistant.taskStatus(task),"released task ID invalid");
            String drive=assistant.beginTask("com.example.reader","Scroll",Mode.GUIDE,SkyDiveEngine.Route.DRIVE);
            var preview=assistant.observeDrive(drive);
            var proposal=assistant.proposeDrive(drive,preview.frameId(),"CLICK c1");
            reject(()->assistant.approve(drive,proposal.ticket()),"guide action cannot execute");
            assistant.manualDone(drive,proposal.ticket());
            check(platforms.get(1).dispatches==0,"driver proposal did not execute");
            assistant.stop(drive);assistant.releaseTask(drive);
            assistant.unloadModels();
            check(language.closes==1&&visualModels.get(0).closes==1&&!assistant.state().languageLoaded()&&!assistant.state().visionLoaded(),"idle unload closes both");
            assistant.answer("Reload",null);
            check(textModels.size()==2&&visualModels.size()==1,"text reload only");
            var blocking=textModels.get(1);blocking.entered=new CountDownLatch(1);blocking.continueModel=new CountDownLatch(1);
            var pending=assistant.beginTask(app,"Open",Mode.ACT,SkyDiveEngine.Route.HANDOFF);
            var revoked=platforms.get(2);var outcome=new AtomicReference<Throwable>();
            Thread worker=new Thread(()->{try{assistant.next(pending);}catch(Throwable e){outcome.set(e);}});
            worker.start();
            try{
                check(blocking.entered.await(3,TimeUnit.SECONDS),"inference entered");
                check(assistant.state().busy(),"inference lease active");
                reject(()->assistant.close(),"cannot close model during inference");
                reject(()->assistant.next(pending),"cannot start another operation");
                assistant.stop(pending);
                check(revoked.closed&&assistant.taskStatus(pending).phase()==Phase.STOPPED,"stop immediately revokes OS scope");
                reject(()->assistant.releaseTask(pending),"must wait for inference to unwind");
            }finally{blocking.continueModel.countDown();worker.join(6000);}
            check(!worker.isAlive()&&outcome.get() instanceof IllegalStateException,"late result discarded");
            check(revoked.dispatches==0&&!assistant.state().busy(),"no dispatch after stop");
            assistant.releaseTask(pending);
            assistant.clearNotes();check(notes.read().isEmpty(),"explicit clear");
            assistant.close();assistant.close();
            check(assistant.state().closed()&&blocking.closes==1&&revoked.closes==1,"shutdown closes models and scope once");
            reject(()->assistant.answer("Closed",null),"closed coordinator rejects requests");
        }finally{
            assistant.close();Files.deleteIfExists(notesPath);Files.deleteIfExists(dir);
        }
        System.out.println("Unified offline assistant contract: "+checks+" checks passed (fake models and OS; no physical Android)");
    }
}
