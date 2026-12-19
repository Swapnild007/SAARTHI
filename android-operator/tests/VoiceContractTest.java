package io.saarthi.operator;
import java.util.*;
import io.saarthi.brain.*;
import static io.saarthi.brain.PhoneBrain.*;
public final class VoiceContractTest {
    private static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("voice check "+checks+" failed");checks++;}
    static void rejects(Runnable r){try{r.run();throw new AssertionError("Expected refusal");}catch(IllegalArgumentException|IllegalStateException expected){checks++;}}
    static final Commands.AppTarget CALC=new Commands.AppTarget("Calculator","com.test.calc","com.test.calc.Main");
    static final Commands.AppTarget CLOCK=new Commands.AppTarget("Clock","com.test.clock","com.test.clock.Main");
    static final Commands.AppTarget DUP=new Commands.AppTarget("Calculator","com.other.calc","com.other.calc.Main");
    static final List<Commands.AppTarget> APPS=List.of(CALC,CLOCK);
    static final Commands.Command OPEN=Commands.parse("Open Calculator",APPS);
    static VoiceCommands.Decision hear(String text,float confidence){return VoiceCommands.fromFinalResults(List.of(text),new float[]{confidence},APPS);}
    static final class Gateway implements OperatorTask.Gateway{
        int calls;boolean available=true,accepted=true;
        public boolean available(Commands.Command c){return available;}
        public Receipt dispatch(Commands.Command c){calls++;return new Receipt(accepted,accepted?"requested":"refused");}
    }
    public static void main(String[] args){
        for(String spoken:List.of("Open Calculator","launch calculator","start Calculator.","Saarthi, please open the calculator app.","Hey Saarthi, can you open Calculator please?")){
            var d=hear(spoken,.98f);check(d.command().equals(OPEN)&&d.quickLaunch());
        }
        check(hear("Open Calculator",.50f).command().equals(OPEN)&&!hear("Open Calculator",.50f).quickLaunch());
        check(!hear("Open Calculator",Float.NaN).quickLaunch());
        check(!hear("Open Calculator",2).quickLaunch());
        check(hear("Open Calculator",-1).quickLaunch());
        check(VoiceCommands.fromFinalResults(List.of("Open Calculator"),null,APPS).quickLaunch());
        check(!VoiceCommands.fromFinalResults(List.of("Open Calculator","Open Clock"),new float[]{.95f,.80f},APPS).quickLaunch());
        check(VoiceCommands.fromFinalResults(List.of("Open Calculator","Launch Calculator"),new float[]{.95f,.80f},APPS).quickLaunch());
        for(String alternative:List.of("Don't open Calculator","Do not launch Calculator","Cancel that","Open Calendar app now","Open Calculator and send message")){
            var ambiguous=VoiceCommands.fromFinalResults(List.of("Open Calculator",alternative),new float[]{.95f,.80f},APPS);
            check(!ambiguous.quickLaunch()&&ambiguous.command().equals(OPEN));
        }
        check(VoiceCommands.fromFinalResults(List.of("Open Calculator","Uh"),new float[]{.95f,.20f},APPS).quickLaunch());
        var conflict=VoiceCommands.fromFinalResults(List.of("Open Calculator","Create text file a.txt: Hi"),new float[]{.95f,.70f},APPS);
        check(!conflict.quickLaunch()&&conflict.command().equals(OPEN));
        check(VoiceCommands.fromFinalResults(List.of("Don't open calculator","Open calculator"),new float[]{.99f,.95f},APPS).command()==null);
        check(VoiceCommands.fromFinalResults(List.of("Open Calculator"),null,List.of(CALC,DUP)).command()==null);
        check(VoiceCommands.fromFinalResults(null,null,APPS).command()==null);
        check(VoiceCommands.fromFinalResults(List.of(""),null,APPS).command()==null);
        for(String s:List.of("stop","open calculator and send message","do not open Calculator","open https://example.org","click c1","Open Calculatr")){
            check(hear(s,.99f).command()==null);
        }
        var note=hear("Open note editor",.99f);check(note.command().kind()==Commands.Kind.NOTE_EDITOR&&!note.quickLaunch());
        var cal=hear("Draft calendar event titled Meeting",.99f);check(cal.command().title().equals("Meeting")&&!cal.quickLaunch());
        var file=hear("Create a text file named test dot txt containing Hello SAARTHI",.99f);
        check(file.command().title().equals("test.txt")&&file.command().body().equals("Hello SAARTHI")&&!file.quickLaunch());
        check(VoiceCommands.shouldQuickLaunch(OPEN,Mode.ACT,true,false));
        check(!VoiceCommands.shouldQuickLaunch(OPEN,Mode.DRY,true,false));
        check(!VoiceCommands.shouldQuickLaunch(OPEN,Mode.GUIDE,true,false));
        check(!VoiceCommands.shouldQuickLaunch(OPEN,Mode.ACT,false,false));
        check(!VoiceCommands.shouldQuickLaunch(OPEN,Mode.ACT,true,true));
        check(!VoiceCommands.shouldQuickLaunch(file.command(),Mode.ACT,true,false));
        for(var route:SkyDiveEngine.Route.values()){
            var g=new Gateway();var t=new OperatorTask(OPEN,Mode.ACT,route,g);
            check(g.calls==0);check(t.approveQuickLaunch().accepted()&&g.calls==1);
            check(t.stage()==OperatorTask.Stage.AWAITING_EXTERNAL);
            rejects(t::approveQuickLaunch);check(g.calls==1);
            t.endUnverifiedLaunch();
            check(t.stage()==OperatorTask.Stage.HANDOFF_SENT&&t.status().phase()==Phase.STOPPED);
            rejects(t::endUnverifiedLaunch);check(g.calls==1);
            var data=new OperatorTask(file.command(),Mode.ACT,route,g);
            rejects(data::approveQuickLaunch);check(g.calls==1);data.stop();
            var dry=new OperatorTask(OPEN,Mode.DRY,route,g);
            rejects(dry::approveQuickLaunch);check(g.calls==1);dry.stop();
            var refused=new OperatorTask(OPEN,Mode.ACT,route,g);g.available=false;
            rejects(refused::approveQuickLaunch);check(g.calls==1);g.available=true;
        }
        System.out.println("Voice commands: "+checks+" checks passed (final transcripts and quick-launch policy; no microphone test)");
    }
}
