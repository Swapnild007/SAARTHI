package io.saarthi.adapter;

import io.saarthi.brain.*;
import java.util.*;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

public final class AdapterContractTest {
    private static final String APP="com.example.notes";
    private static int checks;
    private static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    private static void reject(Runnable r,String why){checks++;try{r.run();throw new AssertionError("Unexpected success: "+why);}catch(IllegalArgumentException|IllegalStateException expected){}}
    private static final class FakeGateway implements WindowGateway{
        String pkg=APP;long epoch=1;boolean closed,protectedWindow,changeDuringCapture,denyCapture,refused,sensitive;
        boolean flipped,wrongSize;int reads,captures,dispatches;String lastKey="";
        Rect viewport=new Rect(100,200,108,204);
        List<Node> nodes=List.of(new Node("0/0","first","",new Rect(1,1,3,3),true,false,false,false,false),
            new Node("0/1","second","",new Rect(5,1,7,3),true,false,true,false,false));
        public Window inspect(String app){
            if(closed)throw new IllegalStateException("closed");reads++;
            return new Window(pkg,9,epoch,viewport,protectedWindow,sensitive?
                List.of(new Node("0/0","secret","",new Rect(1,1,3,3),false,true,false,false,true)):nodes);
        }
        public Pixels capture(Window expected){
            if(closed||denyCapture)throw new IllegalStateException("OS denied secure window");
            captures++;
            byte[] rgb=new byte[8*4*3];
            for(int y=0;y<4;y++)for(int x=0;x<8;x++)rgb[(y*8+x)*3]=(byte)(((x<4)^flipped)?200:20);
            if(changeDuringCapture)epoch++;
            return new Pixels(wrongSize?9:8,4,8,4,rgb);
        }
        public Receipt dispatch(Window expected,Node target,Action action){
            if(closed||!inspect(APP).equals(expected))return new Receipt(false,"OS stale");
            dispatches++;lastKey=target.key();epoch++;
            return new Receipt(!refused,refused?"OS refused":"OS accepted (fake)");
        }
        public void close(){closed=true;epoch++;}
    }
    public static void main(String[] args){
        var raw=new FakeGateway();var adapter=new AndroidSessionAdapter(APP,raw);
        reject(()->new AndroidSessionAdapter("com.bank.test",raw),"restricted app");
        reject(()->adapter.observe("com.other.app"),"foreign request");
        check(raw.reads==0&&raw.captures==0,"foreign request performs no reads");
        var first=adapter.observe(APP);
        check(first.controls().size()==2&&first.find("c1").clickable(),"actual adapter control IDs");
        check(first.find("c2").scrollable()&&first.find("c1").label().isEmpty(),"observed capabilities");
        check(raw.captures==1,"plain observation demands a secure-window screenshot check");
        raw.epoch++;check(adapter.observe(APP).equals(first),"same content can survive review UI events");
        raw.flipped=true;
        check(!adapter.observe(APP).equals(first),"pixels invalidate same tree");
        raw.flipped=false;check(adapter.observe(APP).equals(first),"identical frame identity");
        var observation=adapter.observeGrounding(APP);
        check(observation.frame().equals(first)&&observation.capture().width()==8,"same coherent frame in visual observation");
        check(AndroidSessionAdapter.scale(new Rect(1,1,7,3),new WindowGateway.Pixels(8,4,4,2,new byte[24])).equals(new Rect(0,0,4,2)),"scaled window bounds conservative");
        raw.changeDuringCapture=true;
        reject(()->adapter.observe(APP),"event during capture invalidates observation");raw.changeDuringCapture=false;
        raw.wrongSize=true;reject(()->adapter.observe(APP),"original screenshot dimensions must match window");raw.wrongSize=false;
        raw.denyCapture=true;reject(()->adapter.observe(APP),"secure screenshot refusal does not expose tree to planner");raw.denyCapture=false;
        int count=raw.captures;raw.protectedWindow=true;reject(()->adapter.observe(APP),"protected window blocked");
        check(raw.captures==count,"protected window never captured");raw.protectedWindow=false;
        raw.sensitive=true;reject(()->adapter.observe(APP),"sensitive field blocks screenshot");
        check(raw.captures==count,"sensitive window not captured");raw.sensitive=false;
        raw.pkg="com.other.app";reject(()->adapter.observe(APP),"foreign foreground blocked");raw.pkg=APP;
        var current=adapter.observe(APP);raw.flipped=true;
        check(!adapter.execute(parse("CLICK c1"),current).accepted()&&raw.dispatches==0,"fresh pixels at ordinary dispatch");
        raw.flipped=false;current=adapter.observe(APP);
        check(!adapter.execute(parse("BACK"),current).accepted()&&raw.dispatches==0,"global back blocked");
        check(!adapter.execute(parse("SCROLL_DOWN c2"),current).accepted()&&raw.dispatches==0,"unadvertised direction blocked");
        check(!adapter.execute(parse("TYPE c1 abc"),current).accepted()&&raw.dispatches==0,"unadvertised typing blocked");
        check(!adapter.execute(parse("CLICK c9"),current).accepted()&&raw.dispatches==0,"invented ID blocked");
        var reviewed=adapter.observe(APP);raw.refused=true;
        check(!adapter.execute(parse("CLICK c1"),reviewed).accepted()&&raw.lastKey.equals("0/0"),"OS refusal propagated");
        check(!adapter.observe(APP).equals(reviewed),"dispatch revision invalidated even when refused");raw.refused=false;
        var engine=new SkyDiveEngine(req->{throw new AssertionError("No text guessing in focused lookup");},adapter);
        String task=engine.runTask(APP,"Click the OPEN button",Mode.ACT);
        var grounding=new VisualGrounding(new ScreenVision((im,q)->(im.rgb()[0]&255)==200?"OPEN":"CLOSE"));
        var req=new Request("Read the button word.","OPEN",List.of("OPEN","CLOSE"));
        var p=engine.nextGroundedClick(task,grounding,2,1,req);
        check(p.action().id().equals("c1")&&engine.groundedPreview(task).isPresent(),"visual model to actual adapter interface");
        check(raw.dispatches==1,"no dispatch during planning");
        reject(()->engine.allow(task,p.ticket()),"ordinary approval cannot bypass grounding");
        raw.flipped=true;reject(()->engine.allowGrounded(task,p.ticket()),"changed pixels invalidate grounded ticket");
        raw.flipped=false;raw.epoch++;
        check(engine.allowGrounded(task,p.ticket()).accepted(),"fresh grounded typed action accepted");
        check(raw.dispatches==2&&raw.lastKey.equals("0/0"),"only explicitly approved adapter dispatch");
        reject(()->engine.allowGrounded(task,p.ticket()),"one-use approval");
        engine.stop(task);
        String next=engine.runTask(APP,"Click the OPEN button",Mode.GUIDE);
        var gp=engine.nextGroundedClick(next,grounding,2,1,req);
        reject(()->engine.allowGrounded(next,gp.ticket()),"guide cannot execute");
        engine.manualDone(next,gp.ticket());check(raw.dispatches==2,"guide inert");
        engine.stop(next);
        var beforeClose=adapter.observe(APP);adapter.close();
        check(raw.closed,"gateway revoked");
        reject(()->adapter.observe(APP),"closed adapter cannot read");
        reject(()->adapter.execute(parse("CLICK c1"),beforeClose),"closed adapter cannot dispatch");
        System.out.println("Android adapter contract: "+checks+" checks passed (fake OS gateway; no phone interaction)");
    }
}
