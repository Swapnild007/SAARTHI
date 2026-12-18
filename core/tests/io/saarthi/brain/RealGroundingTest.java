package io.saarthi.brain;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

/** Actual local model sees identical crop questions; only RGB pixels distinguish the targets. */
public final class RealGroundingTest {
    private static final String APP="com.example.visualtest";
    private static final int W=448,H=448;
    private static final Rect TOP=new Rect(43,34,405,190), BOTTOM=new Rect(43,258,405,414);
    private static final Request REQUEST=new Request("Read the word in large white letters on the center button.","OPEN",List.of("OPEN","CLOSE"));
    private static ScreenVision.Capture render(String id,String top,String bottom){
        var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(244,246,248));g.fillRect(0,0,W,H);
        g.setFont(new Font("SansSerif",Font.BOLD,70));
        for(Rect box:List.of(TOP,BOTTOM)){
            // Identical color and geometry: only the visible word separates the controls.
            g.setColor(new Color(24,80,219));g.fillRoundRect(box.left(),box.top(),box.width(),box.height(),22,22);
            g.setColor(Color.WHITE);String text=box.equals(TOP)?top:bottom;
            var m=g.getFontMetrics();
            int baseline=box.top()+(box.height()-m.getHeight())/2+m.getAscent();
            g.drawString(text,(W-m.stringWidth(text))/2,baseline);
        }
        g.dispose();
        byte[] rgb=new byte[W*H*3];int i=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int pixel=image.getRGB(x,y);rgb[i++]=(byte)(pixel>>16);rgb[i++]=(byte)(pixel>>8);rgb[i++]=(byte)pixel;
        }
        return new ScreenVision.Capture(id,APP,W,H,rgb);
    }
    private static final class SimulatedApp implements OfflineAssistant.TaskPlatform{
        private Frame frame;
        private ScreenVision.Capture capture;
        private ControlMap map;
        private int calls;
        private String opened="";
        SimulatedApp(String id,String top,String bottom){
            frame=new Frame(id,APP,false,List.of(new Control("c1","",true,false,false,false),new Control("c2","",true,false,false,false)));
            capture=render(id,top,bottom);map=ControlMap.from(frame,capture,List.of(new ControlBound("c1",TOP),new ControlBound("c2",BOTTOM)));
        }
        public void close(){}
        public Frame observe(String app){return frame;}
        public SkyDiveEngine.GroundedObservation observeGrounding(String app){return new SkyDiveEngine.GroundedObservation(frame,capture,map);}
        public Receipt execute(Action action,Frame expected){throw new AssertionError("Ordinary adapter must never dispatch grounded proposals");}
        public Receipt executeGrounded(Action action,Frame expected,Review evidence){
            if(!evidence.matches(frame,capture,map)||!frame.equals(expected)||!action.id().equals(evidence.controlId()))
                return new Receipt(false,"stale evidence");
            calls++;opened=action.id(); // simulated state change, not device interaction.
            frame=new Frame(frame.id()+"-after",APP,false,List.of());
            capture=new ScreenVision.Capture(frame.id(),APP,W,H,new byte[W*H*3]);
            map=ControlMap.from(frame,capture,List.of());
            return new Receipt(true,"simulated target opened");
        }
    }
    private static void expect(ScreenVision.Model local,String id,String top,String bottom,String target,Outcome expectedOutcome){
        var app=new SimulatedApp(id,top,bottom);
        // Borrow the already opened real vision model; outer try owns its native lifetime.
        try(var assistant=new OfflineAssistant(()->{throw new AssertionError("No text model in focused visual lookup");},
            ()->local::read,new NoteMemory(Path.of("unused-real-vision-notes")),pkg->app)){
        String task=assistant.beginTask(APP,"Click the OPEN button",Mode.ACT,SkyDiveEngine.Route.HANDOFF);
        var proposal=assistant.nextGrounded(task,1,2,REQUEST);
        var preview=assistant.groundedPreview(task);
        Outcome outcome=assistant.groundingOutcome(task).orElseThrow();
        if(outcome!=expectedOutcome)throw new AssertionError("Incorrect real visual outcome: "+outcome+" expected "+expectedOutcome);
        if(target==null){
            if(proposal.action().kind()!=Kind.ASK||preview.isPresent()||app.calls!=0)
                throw new AssertionError("Non-unique target did not abstain");
            System.out.println("Real grounding "+id+": "+outcome+", no simulated dispatch");
        }else{
            Rect expected=target.equals("c1")?TOP:BOTTOM;
            if(proposal.action().kind()!=Kind.CLICK||!target.equals(proposal.action().id())||preview.isEmpty())
                throw new AssertionError("Real pixel grounding chose wrong or uncertain target: "+proposal.action().display());
            var review=preview.get();
            if(!expected.equals(review.controlBounds())||!review.center().equals(expected.center())||app.calls!=0)
                throw new AssertionError("Verified geometry/approval mismatch");
            System.out.println("Real grounding "+id+": "+review.visibleCategory()+" -> "+review.controlId()+
                " at screenshot ("+review.center().x()+","+review.center().y()+")");
            if(!assistant.approveGrounded(task,proposal.ticket()).accepted()||app.calls!=1||!target.equals(app.opened))
                throw new AssertionError("Approved simulated dispatch failed");
        }
        assistant.stop(task);assistant.releaseTask(task);
        if(assistant.state().languageLoaded())throw new AssertionError("Focused visual route loaded text model");
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=4)throw new IllegalArgumentException("model model-sha projector projector-sha");
        try(var local=new LocalVisionModel(Path.of(args[0]),args[1],Path.of(args[2]),args[3],new LocalGgufModel.Config(2048,2,150000))){
            expect(local,"layout-01","OPEN","CLOSE","c1",Outcome.FOUND);
            expect(local,"layout-02","CLOSE","OPEN","c2",Outcome.FOUND);
            expect(local,"layout-03","OPEN","OPEN",null,Outcome.AMBIGUOUS);
            expect(local,"layout-04","CLOSE","CLOSE",null,Outcome.NOT_FOUND);
            System.out.println("Real grounding benchmark: 4/4 layouts passed; 2 approved typed simulated dispatches, 2 abstentions; no Android interaction");
            System.out.println("Unified assistant real visual route verified");
        }
    }
}
