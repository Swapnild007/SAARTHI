package io.saarthi.operator;
import io.saarthi.brain.*;
import java.util.*;
import static io.saarthi.brain.PhoneBrain.*;

public final class OperatorContractTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("check "+checks+" failed");checks++;}
    static void rejects(Runnable r){try{r.run();throw new AssertionError("Expected refusal");}catch(IllegalArgumentException|IllegalStateException e){checks++;}}
    static final Commands.AppTarget CALC=new Commands.AppTarget("Calculator","com.example.calc","com.example.calc.Main");
    static final Commands.AppTarget OTHER=new Commands.AppTarget("Calculator","com.other.calc","com.other.calc.Home");
    static final List<Commands.AppTarget> APPS=List.of(CALC,OTHER);
    static final Commands.Command OPEN=Commands.parse("Open "+CALC.pickerLabel(),APPS);
    static final Commands.Command FILE=Commands.parse("Create a text file named saarthi.txt containing Hello\nSAARTHI",APPS);
    static final class MockAndroid implements OperatorTask.Gateway {
        boolean available=true,accept=true,explode;
        int calls;Commands.Command observed;
        public boolean available(Commands.Command c){return available;}
        public Receipt dispatch(Commands.Command c){calls++;observed=c;if(explode)throw new IllegalStateException("interrupted");return new Receipt(accept,accept?"OS accepted request":"OS refused");}
    }
    static OperatorTask task(Commands.Command command,Mode mode,SkyDiveEngine.Route route,MockAndroid gateway){
        return new OperatorTask(command,mode,route,gateway);
    }
    public static void main(String[] args){
        check(OPEN.kind()==Commands.Kind.OPEN_APP&&OPEN.app().equals(CALC));
        check(FILE.kind()==Commands.Kind.TEXT_FILE&&FILE.title().equals("saarthi.txt")&&FILE.body().equals("Hello\nSAARTHI"));
        check(Commands.parse("open note editor",APPS).kind()==Commands.Kind.NOTE_EDITOR);
        check(Commands.parse("Draft calendar event: Meeting",APPS).title().equals("Meeting"));
        check(Commands.parse("open calculator",List.of(CALC)).app().equals(CALC));
        rejects(()->Commands.parse("open calculator",APPS));
        rejects(()->Commands.parse("open nonexistent",APPS));
        rejects(()->Commands.parse("open com.android.settings",APPS));
        rejects(()->new Commands.AppTarget("Settings","com.android.settings","Settings"));
        rejects(()->new Commands.AppTarget("SAARTHI","io.saarthi.operator","Main"));
        rejects(()->Commands.parse("create text file ../test.txt: hi",APPS));
        rejects(()->Commands.parse("create text file test.exe: hi",APPS));
        rejects(()->Commands.parse("create text file a..b.txt: hi",APPS));
        rejects(()->Commands.parse("create text file test.txt: ",APPS));
        rejects(()->Commands.parse("create text file test.txt: "+"a".repeat(4001),APPS));
        rejects(()->Commands.parse("python click(10,10)",APPS));
        rejects(()->Commands.parse("send a message",APPS));
        rejects(()->Commands.parse("open https://example.org",APPS));
        for(var route:SkyDiveEngine.Route.values()){
            for(var command:List.of(OPEN,FILE)){
                MockAndroid g=new MockAndroid();var t=task(command,Mode.ACT,route,g);
                check(t.status().phase()==Phase.WAITING_APPROVAL&&g.calls==0);
                var token=t.ticket();check(t.approve(token).accepted()&&g.calls==1&&g.observed.equals(command));
                check(t.stage()==OperatorTask.Stage.AWAITING_EXTERNAL&&t.status().phase()!=Phase.COMPLETE);
                rejects(()->t.approve(token));check(g.calls==1);
                rejects(()->t.verify(token,true));
                t.externalReturned(true);check(t.status().phase()==Phase.VERIFY);
                t.verify(t.ticket(),true);check(t.stage()==OperatorTask.Stage.COMPLETE&&t.status().phase()==Phase.COMPLETE);
                rejects(()->t.externalReturned(true));check(g.calls==1);
            }
            MockAndroid g=new MockAndroid();var dry=task(OPEN,Mode.DRY,route,g);
            rejects(()->dry.approve(dry.ticket()));dry.finishDry();check(g.calls==0&&dry.stage()==OperatorTask.Stage.STOPPED);
            var guide=task(FILE,Mode.GUIDE,route,g);rejects(()->guide.approve(guide.ticket()));
            guide.guideDone();check(g.calls==0&&guide.stage()==OperatorTask.Stage.VERIFY);
            guide.verify(guide.ticket(),true);check(g.calls==0&&guide.stage()==OperatorTask.Stage.COMPLETE);
            var wrong=task(OPEN,Mode.ACT,route,g);rejects(()->wrong.approve("wrong-ticket"));check(g.calls==0&&wrong.stage()==OperatorTask.Stage.STOPPED);
            var stale=task(OPEN,Mode.ACT,route,g);g.available=false;rejects(()->stale.approve(stale.ticket()));check(g.calls==0);
            rejects(()->task(OPEN,Mode.ACT,route,g));g.available=true;
            var stopped=task(FILE,Mode.ACT,route,g);var old=stopped.ticket();stopped.stop();rejects(()->stopped.approve(old));check(g.calls==0);
            var canceled=task(FILE,Mode.ACT,route,g);canceled.approve(canceled.ticket());canceled.externalReturned(false);
            check(canceled.stage()==OperatorTask.Stage.STOPPED&&canceled.status().phase()==Phase.STOPPED);
            var unverified=task(OPEN,Mode.ACT,route,g);unverified.approve(unverified.ticket());unverified.externalReturned(true);
            unverified.verify(unverified.ticket(),false);check(unverified.stage()==OperatorTask.Stage.STOPPED);
            g.accept=false;var refused=task(OPEN,Mode.ACT,route,g);check(!refused.approve(refused.ticket()).accepted()&&refused.stage()==OperatorTask.Stage.STOPPED);
            g.accept=true;g.explode=true;var failed=task(OPEN,Mode.ACT,route,g);rejects(()->failed.approve(failed.ticket()));check(failed.stage()==OperatorTask.Stage.STOPPED);
        }
        System.out.println("Android operator: "+checks+" contract checks passed (mock Android gateway; real core lifecycle)");
    }
}
