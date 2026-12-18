package io.saarthi.brain;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import static io.saarthi.brain.PhoneBrain.*;

/**
 * Trusted local host composition root. One operation at a time, one selected
 * app task at a time. Answers and memory never invoke a platform. All actual
 * actions still pass through the existing SkyDiveEngine approval lifecycle.
 */
public final class OfflineAssistant implements AutoCloseable {
    public interface TaskPlatform extends SkyDiveEngine.GroundedPlatform, AutoCloseable {
        /** Revoke the app scope immediately; close must be safe during in-flight observation. */
        @Override void close();
    }
    @FunctionalInterface public interface PlatformFactory {
        TaskPlatform open(String selectedPackage);
    }
    public record Answer(String text,int referenceNotes) {}
    public record State(boolean closed,boolean busy,boolean languageLoaded,boolean visionLoaded,
                        String taskId) {}
    private static final class Slot<T extends AutoCloseable> {
        final Supplier<? extends T> factory;
        volatile T loaded;
        Slot(Supplier<? extends T> factory){this.factory=Objects.requireNonNull(factory);}
        T get(){
            if(loaded==null)loaded=Objects.requireNonNull(factory.get(),"Model factory returned null");
            return loaded;
        }
        void unload(){
            T previous=loaded;loaded=null;
            if(previous!=null)try{previous.close();}catch(Exception e){throw new IllegalStateException("Model release failed",e);}
        }
    }
    private static final class Active {
        final String id;final SkyDiveEngine engine;final TaskPlatform platform;
        final AtomicBoolean revoked=new AtomicBoolean();
        private boolean released;
        Active(String id,SkyDiveEngine engine,TaskPlatform platform){this.id=id;this.engine=engine;this.platform=platform;}
        synchronized void revoke(){
            revoked.set(true);
            if(!released){released=true;platform.close();}
        }
    }
    private final Object gate=new Object();
    private final Slot<LanguageModel> language;
    private final Slot<ScreenVision.Model> visual;
    private final NoteMemory notes;
    private final PlatformFactory platforms;
    private final LanguageModel text;
    private final ScreenVision vision;
    private final VisualGrounding grounder;
    private boolean closed,busy;
    private Active active;
    public OfflineAssistant(Supplier<? extends LanguageModel> languageFactory,
                            Supplier<? extends ScreenVision.Model> visionFactory,
                            NoteMemory notes,PlatformFactory platforms){
        language=new Slot<>(languageFactory);visual=new Slot<>(visionFactory);
        this.notes=Objects.requireNonNull(notes);this.platforms=Objects.requireNonNull(platforms);
        text=request->language.get().generate(request);
        vision=new ScreenVision((image,query)->visual.get().read(image,query));
        grounder=new VisualGrounding(vision);
    }
    private void checkOpen(){if(closed)throw new IllegalStateException("Assistant closed");}
    private void reserve(boolean requireNoTask){
        synchronized(gate){
            checkOpen();
            if(busy)throw new IllegalStateException("Assistant already processing a local operation");
            if(requireNoTask&&active!=null)throw new IllegalStateException("Finish and release the current app task first");
            busy=true;
        }
    }
    private void release(){synchronized(gate){busy=false;}}
    private Active find(String task){
        if(active==null||!active.id.equals(task))throw new IllegalStateException("No matching app task");
        return active;
    }
    @FunctionalInterface private interface TaskOperation<T>{T run(Active task);}
    private <T> T taskOperation(String id,TaskOperation<T> work){
        Active current;
        synchronized(gate){
            checkOpen();if(busy)throw new IllegalStateException("Assistant already processing a local operation");
            current=find(id);if(current.revoked.get())throw new IllegalStateException("App task revoked");
            busy=true;
        }
        try{return work.run(current);}finally{release();}
    }
    public State state(){synchronized(gate){
        return new State(closed,busy,language.loaded!=null,visual.loaded!=null,active==null?"":active.id);
    }}
    /** Reference lookup is opt-in for each question. Null means no memory access. */
    public Answer answer(String question,String referenceQuery)throws IOException{
        if(question==null||question.isBlank()||question.length()>3000)throw new IllegalArgumentException("Invalid question");
        if(referenceQuery!=null&&(referenceQuery.isBlank()||referenceQuery.length()>160))
            throw new IllegalArgumentException("Invalid reference query");
        reserve(true);
        try{
            var references=referenceQuery==null?java.util.List.<String>of():notes.search(referenceQuery);
            String result=PhoneBrain.answer(text,question,references);
            if(result==null||result.isBlank()||result.length()>32768)throw new IllegalStateException("Invalid model answer");
            return new Answer(result,references.size());
        }finally{release();}
    }
    public void remember(String note)throws IOException{
        reserve(true);try{notes.remember(note);}finally{release();}
    }
    public java.util.List<String> recall(String query)throws IOException{
        if(query==null||query.isBlank()||query.length()>160)throw new IllegalArgumentException("Invalid reference query");
        reserve(true);try{return notes.search(query);}finally{release();}
    }
    public void clearNotes()throws IOException{
        reserve(true);try{notes.clear();}finally{release();}
    }
    /** Open a fresh, application-scoped adapter only after validating the user request. */
    public String beginTask(String packageName,String goal,Mode mode,SkyDiveEngine.Route route){
        if(restricted(packageName)||goal==null||goal.isBlank()||goal.length()>1000||mode==null||route==null)
            throw new IllegalArgumentException("Invalid application or task");
        reserve(true);TaskPlatform candidate=null;
        try{
            candidate=Objects.requireNonNull(platforms.open(packageName),"No scoped platform");
            SkyDiveEngine engine=new SkyDiveEngine(text,candidate);
            String id=route==SkyDiveEngine.Route.HANDOFF?engine.runTask(packageName,goal,mode):
                engine.driver().begin(packageName,goal,mode);
            synchronized(gate){active=new Active(id,engine,candidate);}
            candidate=null; // ownership transferred
            return id;
        }finally{
            try{if(candidate!=null)candidate.close();}finally{release();}
        }
    }
    public Proposal next(String id){return taskOperation(id,a->a.engine.next(id));}
    /** Pixel observation is acquired internally as one coherent trusted snapshot. */
    public Proposal nextVisual(String id){return taskOperation(id,a->a.engine.nextWithVision(id,vision));}
    public Proposal nextGrounded(String id,int columns,int rows,VisualGrounding.Request request){
        return taskOperation(id,a->a.engine.nextGroundedClick(id,grounder,columns,rows,request));
    }
    public SkyDiveEngine.View observeDrive(String id){return taskOperation(id,a->a.engine.driver().observe(id));}
    public Proposal proposeDrive(String id,String frameId,String typedAction){
        return taskOperation(id,a->a.engine.driver().act(id,frameId,typedAction));
    }
    public SkyDiveEngine.Status taskStatus(String id){
        synchronized(gate){checkOpen();return find(id).engine.taskStatus(id);}
    }
    public Optional<VisualGrounding.Review> groundedPreview(String id){
        synchronized(gate){checkOpen();return find(id).engine.groundedPreview(id);}
    }
    public Optional<VisualGrounding.Outcome> groundingOutcome(String id){
        synchronized(gate){checkOpen();return find(id).engine.groundingOutcome(id);}
    }
    public Receipt approve(String id,String ticket){return taskOperation(id,a->a.engine.allow(id,ticket));}
    public Receipt approveGrounded(String id,String ticket){return taskOperation(id,a->a.engine.allowGrounded(id,ticket));}
    public void skip(String id,String ticket){taskOperation(id,a->{a.engine.skip(id,ticket);return null;});}
    public void clarify(String id,String ticket,String answer){taskOperation(id,a->{a.engine.clarify(id,ticket,answer);return null;});}
    public void manualDone(String id,String ticket){taskOperation(id,a->{a.engine.manualDone(id,ticket);return null;});}
    public void verify(String id,String ticket,boolean confirmed){taskOperation(id,a->{a.engine.verify(id,ticket,confirmed);return null;});}
    public void pause(String id){synchronized(gate){checkOpen();find(id).engine.pause(id);}}
    public void resume(String id){taskOperation(id,a->{a.engine.resume(id);return null;});}
    /** Stop can run during inference or capture. An already handed-off OS action cannot be recalled. */
    public void stop(String id){
        Active task;
        synchronized(gate){checkOpen();task=find(id);task.engine.stop(id);task.revoked.set(true);}
        task.revoke();
    }
    /** Terminal tasks must be released before another app can be selected. */
    public void releaseTask(String id){
        reserve(false);
        try{
            Active task;
            synchronized(gate){
                task=find(id);var status=task.engine.taskStatus(id);
                if(status.busy()||!(status.phase()==Phase.COMPLETE||status.phase()==Phase.STOPPED||status.phase()==Phase.FAILED))
                    throw new IllegalStateException("Stop or finish the task before releasing it");
            }
            try{task.revoke();}finally{synchronized(gate){active=null;}}
        }finally{release();}
    }
    /** Explicit idle-only memory release. Next inference will load on demand. */
    public void unloadModels(){reserve(true);try{unloadBoth();}finally{release();}}
    private void unloadBoth(){
        RuntimeException failure=null;
        try{visual.unload();}catch(RuntimeException e){failure=e;}
        try{language.unload();}catch(RuntimeException e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        if(failure!=null)throw failure;
    }
    /** Models cannot be freed while native inference may be using them. Stop first, then close when idle. */
    @Override public void close(){
        Active task;
        synchronized(gate){
            if(closed)return;
            if(busy)throw new IllegalStateException("Stop the task and wait for the in-flight operation before closing");
            closed=true;task=active;active=null;
        }
        try{if(task!=null){task.engine.stop(task.id);task.revoke();}}finally{unloadBoth();}
    }
}
