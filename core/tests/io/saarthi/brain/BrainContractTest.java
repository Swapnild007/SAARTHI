package io.saarthi.brain;
import static io.saarthi.brain.PhoneBrain.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class BrainContractTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static void reject(Runnable call,String message){checks++;try{call.run();throw new AssertionError("Unexpected success: "+message);}catch(IllegalArgumentException|IllegalStateException expected){}}
    private static Frame frame(String id){return new Frame(id,"com.example.notes",false,List.of(
        new Control("c1","Notes",true,false,false,false),new Control("c2","Delete",true,false,false,false),
        new Control("c3","Editor",false,true,false,false),new Control("c4","List",false,false,true,false)));}
    private static final class StubModel implements LanguageModel{
        private final Queue<String> answers=new ArrayDeque<>();boolean usedGrammar;
        StubModel(String... responses){answers.addAll(List.of(responses));}
        public String generate(Request r){usedGrammar=!r.grammar().isBlank()&&r.prompt().contains("Visible controls");return answers.remove();}
    }
    public static void main(String[] args)throws Exception{
        var f=frame("one");
        check(parse("CLICK c1").kind()==Kind.CLICK,"parse click");
        check(parse("TYPE c3 hello world").text().equals("hello world"),"parse text");
        reject(()->parse("CLICK c01"),"bad id");reject(()->parse("SHELL rm"),"unknown action");
        reject(()->parse("CLICK c1\nCLICK c2"),"multiple actions");
        reject(()->checkAction(f,parse("CLICK c2")),"sensitive label");
        reject(()->checkAction(f,parse("CLICK c3")),"non-clickable");
        reject(()->checkAction(f,parse("CLICK c9")),"hallucinated control");
        reject(()->checkAction(f,parse("TYPE c1 hi")),"non-editable");
        checkAction(f,parse("SCROLL_DOWN c4"));check(true,"scroll valid");
        var model=new StubModel("CLICK c1","DONE");
        var act=new Session(model,"com.example.notes","Open Notes",Mode.ACT);
        var p=act.plan(f);check(model.usedGrammar,"LLM prompt and grammar");
        check(act.phase()==Phase.WAITING_APPROVAL,"wait for approval");
        var count=new AtomicInteger();
        PhoneBrain.Executor executor=(a,view)->{count.incrementAndGet();return new Receipt(true,"accepted by test adapter");};
        reject(()->act.approve("wrong",f,executor),"wrong ticket");
        reject(()->act.approve(p.ticket(),frame("changed"),executor),"stale frame");
        reject(()->act.approve(p.ticket(),new Frame("one","com.other.app",false,f.controls()),executor),"other application");
        reject(()->act.approve(p.ticket(),new Frame("one","com.example.notes",true,f.controls()),executor),"protected window");
        check(count.get()==0,"no premature execution");
        check(act.approve(p.ticket(),f,executor).accepted(),"approved execution");
        check(count.get()==1,"executor invoked once");
        reject(()->act.approve(p.ticket(),f,executor),"ticket replay");
        reject(()->act.plan(f),"fresh observation");
        var completion=act.plan(frame("two"));
        check(act.phase()==Phase.VERIFY,"DONE requires evidence");
        act.verify(completion.ticket(),frame("two"),true);
        check(act.phase()==Phase.COMPLETE,"user verified");
        var guide=new Session(new StubModel("CLICK c1"),"com.example.notes","Open notes",Mode.GUIDE);
        var gp=guide.plan(f);
        reject(()->guide.approve(gp.ticket(),f,executor),"guide cannot execute");
        guide.manualDone(gp.ticket());check(guide.phase()==Phase.NEEDS_OBSERVATION,"guide manual done");
        var dry=new Session(new StubModel("CLICK c1"),"com.example.notes","Open notes",Mode.DRY);
        var dp=dry.plan(f);
        reject(()->dry.approve(dp.ticket(),f,executor),"dry cannot execute");dry.manualDone(dp.ticket());
        check(dry.phase()==Phase.STOPPED,"dry review ends");
        var bad=new Session(new StubModel("CLICK c2"),"com.example.notes","Open notes",Mode.ACT);
        reject(()->bad.plan(f),"model cannot click sensitive");check(bad.phase()==Phase.FAILED,"invalid plan failed closed");
        var stop=new Session(new StubModel("CLICK c1"),"com.example.notes","Open notes",Mode.ACT);
        var sp=stop.plan(f);stop.stop();reject(()->stop.approve(sp.ticket(),f,executor),"stopped task");
        var started=new CountDownLatch(1);var released=new CountDownLatch(1);
        var slow=new Session(req->{started.countDown();try{released.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}return "CLICK c1";},"com.example.notes","Open notes",Mode.ACT);
        var future=CompletableFuture.supplyAsync(()->slow.plan(f));
        check(started.await(2,TimeUnit.SECONDS),"planner started");slow.stop();released.countDown();
        checks++;try{future.join();throw new AssertionError("Stopped generation accepted");}catch(CompletionException expected){}
        check(slow.phase()==Phase.STOPPED,"stale model result discarded");
        check(count.get()==1,"no unexpected executor calls");
        Path temp=Files.createTempDirectory("saarthi-core-test");
        Path file=temp.resolve("local-notes.txt");
        try{
            var mem=new NoteMemory(file);
            check(mem.read().isEmpty(),"fresh memory");mem.remember("Learn Java");
            check(new NoteMemory(file).search("java").equals(List.of("Learn Java")),"persistent note retrieval");
            mem.clear();check(mem.read().isEmpty(),"clear memory");
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(temp);}
        check(PhoneBrain.answer(new StubModel("A coding explanation"),"Explain Java",List.of()).equals("A coding explanation"),"answer model route");
        System.out.println("Brain contract: "+checks+" checks passed (stub model and synthetic observations)");
    }
}
