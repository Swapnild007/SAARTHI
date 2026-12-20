package io.saarthi.brain;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

public final class GroundingContractTest {
    private static final String APP="com.example.notes";
    private static final Rect LEFT=new Rect(0,0,4,4), RIGHT=new Rect(4,0,8,4);
    private static final Request REQ=new Request("Read the large button word.","OPEN",List.of("CLOSE","OPEN"));
    private static int checks;
    private static void check(boolean b,String detail){checks++;if(!b)throw new AssertionError(detail);}
    private static void reject(Runnable r,String detail){checks++;try{r.run();throw new AssertionError("Unexpected success: "+detail);}catch(IllegalArgumentException|IllegalStateException expected){}}
    private static Frame frame(String id){return new Frame(id,APP,false,List.of(
        new Control("c1","",true,false,false,false),new Control("c2","",true,false,false,false)));}
    private static ScreenVision.Capture pixels(String id,boolean flipped){
        byte[] data=new byte[8*4*3];
        for(int y=0;y<4;y++)for(int x=0;x<8;x++)data[(y*8+x)*3]=(byte)((x<4)^flipped?200:20);
        return new ScreenVision.Capture(id,APP,8,4,data);
    }
    private static ControlMap geometry(Frame f,ScreenVision.Capture c){return ControlMap.from(f,c,List.of(
        new ControlBound("c1",new Rect(1,1,3,3)),new ControlBound("c2",new Rect(5,1,7,3))));}
    private static VisualGrounding model(String... answers){
        Queue<String> replies=new ArrayDeque<>(List.of(answers));
        return new VisualGrounding(new ScreenVision((im,q)->replies.remove()));
    }
    private static final class SimPlatform implements SkyDiveEngine.GroundedPlatform{
        Frame frame=frame("stable");ScreenVision.Capture image=pixels("stable",false);
        ControlMap map=geometry(frame,image);int executions,normalExecutions;String clicked="";
        public Frame observe(String app){return frame;}
        public SkyDiveEngine.GroundedObservation observeGrounding(String app){return new SkyDiveEngine.GroundedObservation(frame,image,map);}
        public Receipt execute(Action a,Frame expected){normalExecutions++;return new Receipt(false,"normal path must not dispatch");}
        public Receipt executeGrounded(Action a,Frame expected,Review evidence){
            if(!evidence.matches(frame,image,map)||!expected.equals(frame)||!a.id().equals(evidence.controlId()))return new Receipt(false,"stale");
            executions++;clicked=a.id();frame=frame("accepted-"+executions);image=pixels(frame.id(),false);map=geometry(frame,image);return new Receipt(true,"simulated control accepted");
        }
        void swap(){image=pixels(frame.id(),(image.rgb()[0]&255)==200);map=geometry(frame,image);}
        void move(){map=ControlMap.from(frame,image,List.of(new ControlBound("c1",new Rect(1,0,3,2)),new ControlBound("c2",new Rect(5,1,7,3))));}
    }
    public static void main(String[] args)throws Exception{
        Frame f=frame("r1");var c=pixels("r1",false);var map=geometry(f,c);var grid=grid(c,2,1);
        check(grid.equals(List.of(LEFT,RIGHT)),"grid geometry");
        check((crop(c,LEFT).rgb()[0]&255)==200&&(crop(c,RIGHT).rgb()[0]&255)==20,"actual pixels cropped");
        var odd=new ScreenVision.Capture("odd",APP,7,5,new byte[105]);
        var cells=grid(odd,2,2);check(cells.get(3).equals(new Rect(3,2,7,5)),"odd dimensions cover last pixels");
        check(cells.stream().mapToInt(x->x.width()*x.height()).sum()==35,"no gaps or extra pixels");
        reject(()->new Rect(3,1,3,4),"zero width");
        reject(()->grid(c,7,1),"region limit");
        reject(()->mapToViewport(new Point(8,1),8,4,new Rect(10,20,90,60)),"outside capture");
        check(mapToViewport(new Point(2,1),8,4,new Rect(100,200,900,600)).equals(new Point(350,350)),"explicit scaling and offset");
        reject(()->new Request("Read","OPEN",List.of("OPEN","open")),"duplicate labels");
        reject(()->new Request("Read","OPEN",List.of("OPEN","\"bad")),"grammar injection");
        reject(()->new Request("Read","MISSING",List.of("OPEN","CLOSE")),"target choice required");
        AtomicInteger calls=new AtomicInteger();var classifier=new VisualGrounding(new ScreenVision((im,q)->{
            calls.incrementAndGet();
            check(im.width()==4&&im.height()==4,"model receives cropped pixels");
            check(!q.question().contains("c1")&&!q.question().contains("c2"),"model receives no accessibility IDs");
            return (im.rgb()[0]&255)==200?"OPEN":"CLOSE";
        }));
        var found=classifier.locate(f,c,grid,REQ);
        check(found.outcome()==Outcome.FOUND&&found.matchedRegion().orElseThrow().equals(LEFT),"unique region");
        check(calls.get()==2,"all candidates classified");
        var review=resolve(found,f,c,map).orElseThrow();
        check(review.controlId().equals("c1")&&review.visibleCategory().equals("OPEN"),"pixel evidence resolved to control");
        check(review.center().equals(new Point(1,1)),"center in verified bounds");
        var swapped=pixels("r1",true);
        check(classifier.locate(f,swapped,grid,REQ).matchedRegion().orElseThrow().equals(RIGHT),"different pixels change location");
        check(!review.matches(f,swapped,geometry(f,swapped)),"same revision but changed pixels invalidates review");
        reject(()->resolve(found,f,swapped,geometry(f,swapped)),"stale result cannot resolve");
        var moved=ControlMap.from(f,c,List.of(new ControlBound("c1",new Rect(0,0,2,2)),new ControlBound("c2",new Rect(5,1,7,3))));
        check(!review.matches(f,c,moved),"changed geometry invalidates review");
        check(model("OPEN","OPEN").locate(f,c,grid,REQ).outcome()==Outcome.AMBIGUOUS,"duplicate target blocked");
        check(model("CLOSE","CLOSE").locate(f,c,grid,REQ).outcome()==Outcome.NOT_FOUND,"absent target blocked");
        check(model("OPEN","UNKNOWN").locate(f,c,grid,REQ).outcome()==Outcome.UNCERTAIN,"unknown region must not be ignored");
        check(model("OPEN","CLICK c2").locate(f,c,grid,REQ).outcome()==Outcome.UNCERTAIN,"unexpected response not executable");
        reject(()->classifier.locate(f,c,List.of(LEFT,new Rect(3,0,7,4)),REQ),"overlap blocked");
        reject(()->classifier.locate(f,c,List.of(LEFT,new Rect(4,0,9,4)),REQ),"out of image");
        reject(()->classifier.locate(frame("different"),c,grid,REQ),"stale scope");
        reject(()->classifier.locate(new Frame(f.id(),APP,true,f.controls()),c,grid,REQ),"protected observation");
        reject(()->ControlMap.from(f,c,List.of(new ControlBound("c1",LEFT))),"missing clickable geometry");
        var ambiguous=ControlMap.from(f,c,List.of(new ControlBound("c1",new Rect(0,0,2,2)),new ControlBound("c2",new Rect(2,2,4,4))));
        check(resolve(found,f,c,ambiguous).isEmpty(),"two controls in one crop do not map");
        var partial=ControlMap.from(f,c,List.of(new ControlBound("c1",new Rect(2,0,5,2)),new ControlBound("c2",RIGHT)));
        check(resolve(found,f,c,partial).isEmpty(),"partly contained control blocked");
        var sensitiveFrame=new Frame("r1",APP,false,List.of(new Control("c1","Delete",true,false,false,true),f.controls().get(1)));
        var sensitiveResult=model("OPEN","CLOSE").locate(sensitiveFrame,c,grid,REQ);
        check(resolve(sensitiveResult,sensitiveFrame,c,geometry(sensitiveFrame,c)).isEmpty(),"sensitive control blocked");
        var platform=new SimPlatform();var engine=new SkyDiveEngine(req->{throw new AssertionError("Explicit grounding does not ask text model to guess coordinates");},platform);
        String task=engine.runTask(APP,"Click the OPEN button",Mode.ACT);
        var proposal=engine.nextGroundedClick(task,classifier,2,1,REQ);
        check(proposal.action().id().equals("c1")&&engine.groundedPreview(task).isPresent(),"grounding yields ID and review");
        check(platform.executions==0,"no execution at planning");
        reject(()->engine.allow(task,proposal.ticket()),"ordinary approval cannot bypass pixel check");
        platform.swap();reject(()->engine.allowGrounded(task,proposal.ticket()),"same frame changed pixels");
        platform.swap();platform.move();reject(()->engine.allowGrounded(task,proposal.ticket()),"same pixels changed geometry");
        platform.map=geometry(platform.frame,platform.image);
        check(engine.allowGrounded(task,proposal.ticket()).accepted()&&platform.clicked.equals("c1"),"approved typed simulated dispatch");
        check(platform.executions==1&&platform.normalExecutions==0,"exactly one dispatch");
        reject(()->engine.allowGrounded(task,proposal.ticket()),"ticket replay");
        engine.stop(task);
        String ambiguousTask=engine.runTask(APP,"Click OPEN",Mode.ACT);
        var ask=engine.nextGroundedClick(ambiguousTask,model("OPEN","OPEN"),2,1,REQ);
        check(ask.action().kind()==Kind.ASK&&engine.groundedPreview(ambiguousTask).isEmpty()&&engine.groundingOutcome(ambiguousTask).orElseThrow()==Outcome.AMBIGUOUS,"ambiguity requests clarification");
        reject(()->engine.allowGrounded(ambiguousTask,ask.ticket()),"clarification cannot execute");
        engine.stop(ambiguousTask);
        String guide=engine.runTask(APP,"Click OPEN",Mode.GUIDE);
        var gp=engine.nextGroundedClick(guide,classifier,2,1,REQ);
        reject(()->engine.allowGrounded(guide,gp.ticket()),"guide cannot dispatch");
        engine.manualDone(guide,gp.ticket());check(platform.executions==1,"manual mode no dispatch");
        engine.stop(guide);
        var session=new Session(req->"CLICK c1",APP,"Click OPEN",Mode.ACT);
        var started=new CountDownLatch(1);var released=new CountDownLatch(1);AtomicInteger slowCalls=new AtomicInteger();
        var slow=new VisualGrounding(new ScreenVision((im,q)->{
            slowCalls.incrementAndGet();started.countDown();
            try{if(!released.await(2,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
            catch(InterruptedException e){throw new IllegalStateException(e);}
            return "OPEN";
        }));
        var future=CompletableFuture.supplyAsync(()->session.planGroundedClick(f,c,slow,grid,REQ,map));
        check(started.await(2,TimeUnit.SECONDS),"vision started");
        session.stop();released.countDown();
        checks++;try{future.join();throw new AssertionError("Late visual result accepted");}catch(CompletionException expected){}
        check(session.phase()==Phase.STOPPED&&slowCalls.get()==1&&!session.busy(),"stop prevents remaining region inference");
        System.out.println("Visual grounding contract: "+checks+" checks passed (stub model; pixels, geometry and approval lifecycle)");
    }
}
