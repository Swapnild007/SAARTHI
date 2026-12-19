package io.saarthi.operator;

import io.saarthi.brain.*;
import java.util.*;
import static io.saarthi.brain.PhoneBrain.*;

/**
 * Adapter for existing openSkydive-derived handoff and drive lifecycle.
 * Frames expose actual supported Android capabilities, NOT another app's screen.
 * Exactly one authorized OS handoff; no raw intent extras, arbitrary code or input injection.
 */
final class OperatorTask {
    interface Gateway {
        boolean available(Commands.Command command);
        /** Starts the exact approved Android handoff. Acceptance is not completion. */
        Receipt dispatch(Commands.Command command);
    }
    enum Stage { REVIEW, AWAITING_EXTERNAL, VERIFY, COMPLETE, HANDOFF_SENT, STOPPED }
    private final Commands.Command command;
    private final Mode mode;
    private final SkyDiveEngine.Route route;
    private final Gateway gateway;
    private final SkyDiveEngine engine;
    private final String id;
    private Frame frame;
    private Stage stage=Stage.REVIEW;
    private Proposal pending;
    private boolean dispatched;
    OperatorTask(Commands.Command command,Mode mode,SkyDiveEngine.Route route,Gateway gateway){
        this.command=Objects.requireNonNull(command);this.mode=Objects.requireNonNull(mode);
        this.route=Objects.requireNonNull(route);this.gateway=Objects.requireNonNull(gateway);
        if(!gateway.available(command)&&mode==Mode.ACT)throw new IllegalStateException("No compatible Android handler is available for this task");
        frame=offer();
        // A fixed command grammar chooses one public Android capability. No LLM or pretend model output.
        engine=new SkyDiveEngine(ignored->stage==Stage.VERIFY?"DONE":"CLICK c1",new SkyDiveEngine.Platform(){
            public Frame observe(String app){
                if(!Commands.APP.equals(app))throw new IllegalStateException("Wrong task scope");
                if(stage==Stage.REVIEW&&mode==Mode.ACT&&!gateway.available(command))
                    throw new IllegalStateException("Android handler is no longer available");
                return frame;
            }
            public Receipt execute(Action action,Frame expected){
                if(mode!=Mode.ACT||stage!=Stage.REVIEW||dispatched||!frame.equals(expected)||
                    action.kind()!=Kind.CLICK||!action.id().equals("c1")||!gateway.available(command))
                    return new Receipt(false,"Handoff refused or stale");
                dispatched=true;stage=Stage.AWAITING_EXTERNAL;frame=empty();
                // A failure or exception is never retried automatically.
                return gateway.dispatch(command);
            }
        });
        id=route==SkyDiveEngine.Route.HANDOFF?engine.runTask(Commands.APP,command.summary(),mode):
            engine.driver().begin(Commands.APP,command.summary(),mode);
        pending=plan(false);
    }
    private Frame offer(){return new Frame(UUID.randomUUID().toString(),Commands.APP,false,
        List.of(new Control("c1","Android handoff",true,false,false,false)));}
    private Frame empty(){return new Frame(UUID.randomUUID().toString(),Commands.APP,false,List.of());}
    private Proposal plan(boolean completion){
        if(route==SkyDiveEngine.Route.HANDOFF)return engine.next(id);
        var seen=engine.driver().observe(id);
        return completion?engine.driver().finish(id,seen.frameId()):engine.driver().act(id,seen.frameId(),"CLICK c1");
    }
    Commands.Command command(){return command;}
    Mode mode(){return mode;}
    Stage stage(){return stage;}
    String ticket(){return pending==null?null:pending.ticket();}
    SkyDiveEngine.Status status(){return engine.taskStatus(id);}
    Receipt approve(String ticket){
        if(mode!=Mode.ACT||stage!=Stage.REVIEW)throw new IllegalStateException("Act review required");
        try{
            Receipt receipt=engine.allow(id,ticket);
            pending=null;
            if(!receipt.accepted())stop();
            return receipt;
        }catch(RuntimeException e){stop();throw e;}
    }
    /** For a foreground, explicitly initiated quick app launch only; no general auto approval. */
    Receipt approveQuickLaunch(){
        if(command.kind()!=Commands.Kind.OPEN_APP||mode!=Mode.ACT||stage!=Stage.REVIEW)
            throw new IllegalStateException("Quick launch is limited to opening an app");
        return approve(ticket());
    }
    /** Handoff accepted and host returned; do not fabricate independent app verification. */
    void endUnverifiedLaunch(){
        if(command.kind()!=Commands.Kind.OPEN_APP||mode!=Mode.ACT||stage!=Stage.AWAITING_EXTERNAL||!dispatched)
            throw new IllegalStateException("No quick app launch outstanding");
        engine.stop(id);pending=null;stage=Stage.HANDOFF_SENT;
    }
    void finishDry(){
        if(mode!=Mode.DRY||stage!=Stage.REVIEW)throw new IllegalStateException("Dry review required");
        engine.manualDone(id,ticket());pending=null;stage=Stage.STOPPED;
    }
    void guideDone(){
        if(mode!=Mode.GUIDE||stage!=Stage.REVIEW)throw new IllegalStateException("Guide review required");
        engine.manualDone(id,ticket());stage=Stage.VERIFY;frame=empty();pending=plan(true);
    }
    /** Android returned to the host, or the document write completed. This still requires user verification. */
    void externalReturned(boolean outcomeKnown){
        if(stage!=Stage.AWAITING_EXTERNAL)throw new IllegalStateException("No outstanding external handoff");
        if(!outcomeKnown){stop();return;}
        stage=Stage.VERIFY;frame=empty();pending=plan(true);
    }
    void verify(String ticket,boolean confirmed){
        if(stage!=Stage.VERIFY)throw new IllegalStateException("No result pending verification");
        engine.verify(id,ticket,confirmed);
        pending=null;
        if(confirmed)stage=Stage.COMPLETE;
        else stop();
    }
    void stop(){
        engine.stop(id);pending=null;
        if(stage!=Stage.COMPLETE&&stage!=Stage.HANDOFF_SENT)stage=Stage.STOPPED;
    }
}
