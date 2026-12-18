package io.saarthi.brain;

import java.util.*;
import static io.saarthi.brain.PhoneBrain.*;

/**
 * Headless adaptation of openSkydive's single-task handoff/drive boundary.
 * No MCP transport or Python execution. Only the trusted local host receives
 * approval, clarification, execution, and verification methods.
 */
public final class SkyDiveEngine {
    public enum Route { HANDOFF, DRIVE }
    public record Status(String taskId, Route route, Mode mode, Phase phase, boolean busy, List<String> steps) {}
    public record View(String frameId, String packageName, List<Control> safeControls) {}
    public interface Platform {
        /** Trusted adapter: ID changes whenever screen evidence changes, and after every dispatch. */
        Frame observe(String packageName);
        /** Recheck exact evidence at dispatch, enforce permissions; never retry an uncertain action. */
        Receipt execute(Action action, Frame expected);
    }
    public record GroundedObservation(Frame frame,ScreenVision.Capture capture,VisualGrounding.ControlMap geometry){
        public GroundedObservation{
            ScreenVision.checkCapture(frame,capture);
            if(geometry==null||!geometry.matches(frame,capture))throw new IllegalArgumentException("Grounding observation geometry mismatch");
        }
    }
    /** Future platform adapter supplies atomic, fresh pixel and geometry evidence. No raw coordinate command. */
    public interface GroundedPlatform extends Platform{
        GroundedObservation observeGrounding(String packageName);
        Receipt executeGrounded(Action action,Frame expected,VisualGrounding.Review evidence);
    }
    /** Narrow capability for a local caller agent. No approval or execution methods. */
    public interface Driver {
        String begin(String application,String goal,Mode mode);
        View observe(String taskId);
        Proposal act(String taskId,String frameId,String typedAction);
        Proposal finish(String taskId,String frameId);
        Status taskStatus(String taskId);
        void stop(String taskId);
    }
    private static final class Task {
        final String id=UUID.randomUUID().toString(), app;
        final Route route; final Mode mode; final Session session;
        Frame observed;
        Task(LanguageModel model,String app,String goal,Route route,Mode mode){
            this.app=app;this.route=route;this.mode=mode;
            session=new Session(model,app,goal,mode);
        }
    }
    private final LanguageModel model;
    private final Platform platform;
    private Task current;
    public SkyDiveEngine(LanguageModel model,Platform platform){
        this.model=Objects.requireNonNull(model);this.platform=Objects.requireNonNull(platform);
    }
    private synchronized String start(String app,String goal,Route route,Mode mode){
        if(current!=null&&(!current.session.terminal()||current.session.busy()))
            throw new IllegalStateException("Another task is active or still releasing its adapter");
        current=new Task(model,app,goal,route,mode);
        return current.id;
    }
    private synchronized Task task(String id){
        if(current==null||!current.id.equals(id))throw new IllegalStateException("No matching task");
        return current;
    }
    public String runTask(String app,String goal,Mode mode){return start(app,goal,Route.HANDOFF,mode);}
    private Frame read(Task t){
        Frame frame=platform.observe(t.app);
        PhoneBrain.checkTarget(t.app,frame);
        return frame;
    }
    /** Model proposes, but never executes. Host calls again after a new observation is required. */
    public Proposal next(String id){
        Task t=task(id);
        if(t.route!=Route.HANDOFF)throw new IllegalStateException("Drive task requires caller proposals");
        return t.session.plan(read(t));
    }
    /** Trusted host supplies an authorized RGB capture of exactly the current app frame. */
    public Proposal nextWithVision(String id,ScreenVision vision,ScreenVision.Capture capture){
        Task t=task(id);
        if(t.route!=Route.HANDOFF)throw new IllegalStateException("Drive task requires caller proposals");
        return t.session.planVision(read(t),vision,capture);
    }
    /** Read one coherent trusted window observation; no externally supplied screenshot. */
    public Proposal nextWithVision(String id,ScreenVision vision){
        Task t=task(id);
        if(t.route!=Route.HANDOFF)throw new IllegalStateException("Drive task requires caller proposals");
        var observation=groundingPlatform().observeGrounding(t.app);
        checkTarget(t.app,observation.frame());
        return t.session.planVision(observation.frame(),vision,observation.capture());
    }
    private GroundedPlatform groundingPlatform(){
        if(!(platform instanceof GroundedPlatform p))throw new IllegalStateException("Platform has no trusted screenshot/geometry adapter");
        return p;
    }
    public Proposal nextGroundedClick(String id,VisualGrounding grounder,int columns,int rows,VisualGrounding.Request request){
        Task t=task(id);
        if(t.route!=Route.HANDOFF)throw new IllegalStateException("Grounding is a handoff operation");
        var observation=groundingPlatform().observeGrounding(t.app);
        checkTarget(t.app,observation.frame());
        return t.session.planGroundedClick(observation.frame(),observation.capture(),grounder,
            VisualGrounding.grid(observation.capture(),columns,rows),request,observation.geometry());
    }
    public Optional<VisualGrounding.Review> groundedPreview(String id){return task(id).session.groundedPreview();}
    public Optional<VisualGrounding.Outcome> groundingOutcome(String id){return task(id).session.groundingOutcome();}
    public Receipt allowGrounded(String id,String ticket){
        Task t=task(id);var p=groundingPlatform();var fresh=p.observeGrounding(t.app);
        checkTarget(t.app,fresh.frame());
        return t.session.approveGrounded(ticket,fresh.frame(),fresh.capture(),fresh.geometry(),p::executeGrounded);
    }
    public Status taskStatus(String id){
        Task t=task(id);
        synchronized(t.session){
            return new Status(t.id,t.route,t.mode,t.session.phase(),t.session.busy(),t.session.history());
        }
    }
    public Proposal pending(String id){return task(id).session.pending();}
    public Receipt allow(String id,String ticket){
        Task t=task(id);
        return t.session.approve(ticket,read(t),platform::execute);
    }
    public void skip(String id,String ticket){Task t=task(id);synchronized(t){t.session.skip(ticket);t.observed=null;}}
    public void clarify(String id,String ticket,String answer){Task t=task(id);synchronized(t){t.session.clarify(ticket,answer);t.observed=null;}}
    public void manualDone(String id,String ticket){Task t=task(id);synchronized(t){t.session.manualDone(ticket);t.observed=null;}}
    public void verify(String id,String ticket,boolean confirmed){
        Task t=task(id);synchronized(t){t.session.verify(ticket,read(t),confirmed);t.observed=null;}
    }
    /** Host invokes this on physical user activity or explicit pause. */
    public void pause(String id){Task t=task(id);synchronized(t){t.session.pause();t.observed=null;}}
    public void resume(String id){Task t=task(id);synchronized(t){t.session.resume();t.observed=null;}}
    public void stop(String id){task(id).session.stop();}
    private Task driven(String id){
        Task t=task(id);
        if(t.route!=Route.DRIVE)throw new IllegalStateException("Not a drive task");
        return t;
    }
    public Driver driver(){
        return new Driver(){
            public String begin(String app,String goal,Mode mode){return start(app,goal,Route.DRIVE,mode);}
            public View observe(String id){
                Task t=driven(id);
                synchronized(t){
                    Phase p=t.session.phase();
                    if(t.session.terminal()||t.session.busy()||p==Phase.PAUSED)throw new IllegalStateException("Task cannot observe now");
                    Frame frame=read(t);t.observed=frame;
                    return new View(frame.id(),frame.packageName(),frame.controls().stream().filter(Control::safe).toList());
                }
            }
            public Proposal act(String id,String frameId,String typedAction){
                Task t=driven(id);
                synchronized(t){
                    Frame latest=read(t);
                    if(t.observed==null||!t.observed.id().equals(frameId)||!t.observed.equals(latest))
                        throw new IllegalStateException("Caller observation is missing or stale");
                    return t.session.proposeExternal(latest,typedAction);
                }
            }
            public Proposal finish(String id,String frameId){return act(id,frameId,"DONE");}
            public Status taskStatus(String id){driven(id);return SkyDiveEngine.this.taskStatus(id);}
            public void stop(String id){driven(id);SkyDiveEngine.this.stop(id);}
        };
    }
}
