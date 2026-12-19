package io.saarthi.visionlab;

import io.saarthi.brain.*;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

/** Only the two controls in our own test scene exist. There is no Android system action API. */
final class LabSession implements AutoCloseable {
    static final String APP="io.saarthi.visionlab";
    static final int SIZE=448;
    static final Rect TOP=new Rect(43,34,405,190), BOTTOM=new Rect(43,258,405,414);
    static final Request REQUEST=new Request("Read the word in large white letters on the center button.",
        "OPEN",List.of("OPEN","CLOSE"));
    private final LabPlatform platform;
    private final OfflineAssistant assistant;
    private final String task;
    LabSession(byte[] pixels, ScreenVision.Model vision, Path unusedNotes) {
        platform=new LabPlatform(pixels);
        assistant=new OfflineAssistant(()->{throw new IllegalStateException("Text planner not used by visual test");},
            ()->vision::read,new NoteMemory(unusedNotes),pkg->{
                if(!APP.equals(pkg))throw new IllegalArgumentException("Own test screen only");
                return platform;
            });
        task=assistant.beginTask(APP,"Choose the visible OPEN button in this test screen",Mode.ACT,SkyDiveEngine.Route.HANDOFF);
    }
    Proposal propose(){return assistant.nextGrounded(task,1,2,REQUEST);}
    java.util.Optional<Review> review(){return assistant.groundedPreview(task);}
    java.util.Optional<Outcome> outcome(){return assistant.groundingOutcome(task);}
    Receipt approve(String ticket){return assistant.approveGrounded(task,ticket);}
    String chosen(){return platform.chosen();}
    void stop(){assistant.stop(task);}
    @Override public void close(){assistant.close();}
    private static final class LabPlatform implements OfflineAssistant.TaskPlatform {
        private Frame frame;
        private final byte[] pixels;
        private boolean closed;
        private String chosen="";
        LabPlatform(byte[] pixels){
            this.pixels=pixels.clone();
            if(pixels.length!=SIZE*SIZE*3)throw new IllegalArgumentException("Unexpected image size");
            frame=new Frame(UUID.randomUUID().toString(),APP,false,List.of(
                new Control("c1","",true,false,false,false),new Control("c2","",true,false,false,false)));
        }
        public synchronized Frame observe(String app){
            if(closed||!APP.equals(app))throw new IllegalStateException("Test scope unavailable");
            return frame;
        }
        public synchronized SkyDiveEngine.GroundedObservation observeGrounding(String app){
            Frame f=observe(app);
            ScreenVision.Capture c=new ScreenVision.Capture(f.id(),APP,SIZE,SIZE,pixels);
            var map=ControlMap.from(f,c,List.of(new ControlBound("c1",TOP),new ControlBound("c2",BOTTOM)));
            return new SkyDiveEngine.GroundedObservation(f,c,map);
        }
        public Receipt execute(Action action,Frame expected){return new Receipt(false,"Only reviewed visual actions are accepted");}
        public synchronized Receipt executeGrounded(Action action,Frame expected,Review evidence){
            if(closed||!chosen.isEmpty()||action.kind()!=Kind.CLICK||!frame.equals(expected))
                return new Receipt(false,"Test scope changed or already used");
            var current=observeGrounding(APP);
            if(!action.id().equals(evidence.controlId())||!evidence.matches(current.frame(),current.capture(),current.geometry()))
                return new Receipt(false,"Visual evidence changed");
            chosen=action.id();
            frame=new Frame(UUID.randomUUID().toString(),APP,false,List.of());
            closed=true;
            return new Receipt(true,"Selected "+(chosen.equals("c1")?"upper":"lower")+" test control");
        }
        synchronized String chosen(){return chosen;}
        public synchronized void close(){closed=true;}
    }
}
