package io.saarthi.brain;
import java.nio.file.Path;
import java.util.List;
import static io.saarthi.brain.PhoneBrain.*;

/** Real neural inference; separate from stubbed contract validation. */
public final class RealModelTest {
    private static final class SyntheticNotes implements SkyDiveEngine.Platform {
        int stage;
        public Frame observe(String app){
            List<Control> controls=switch(stage){
                case 0 -> List.of(new Control("c1","Weather",true,false,false,false),new Control("c2","Notes",true,false,false,false));
                case 1 -> List.of(new Control("c1","New note",true,false,false,false),new Control("c2","Help",true,false,false,false));
                default -> List.of(new Control("c3","Note editor",false,true,false,false));
            };
            return new Frame("sim-"+stage,app,false,controls);
        }
        public Receipt execute(Action action,Frame expected){
            String id=stage==0?"c2":"c1";
            if(stage>=2||!observe(expected.packageName()).equals(expected)||action.kind()!=Kind.CLICK||!action.id().equals(id))
                return new Receipt(false,"unexpected simulated action");
            stage++;return new Receipt(true,"simulated app updated");
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=3)throw new IllegalArgumentException("mode model-path SHA256");
        boolean instruction=args[0].equals("instruction");
        try(var model=new LocalGgufModel(Path.of(args[1]),args[2],new LocalGgufModel.Config(instruction?2048:256,2,120000))){
            if(!instruction){
                var output=model.generate(new LanguageModel.Request("","Once upon a time",16,"",false));
                if(output.isBlank())throw new AssertionError("Native model returned no tokens");
                System.out.println("Real GGUF sampled output: "+output.replaceAll("[\\p{Cntrl}]"," "));
                var constrained=model.generate(new LanguageModel.Request("","Once upon a time",16,"root ::= \"SAARTHI\"",false));
                if(!constrained.equals("SAARTHI"))throw new AssertionError("Native grammar not respected: "+constrained);
                System.out.println("Native grammar gate verified");
            }else{
                var frame=new Frame("synthetic-1","com.example.notes",false,List.of(
                    new Control("c1","Weather",true,false,false,false),
                    new Control("c2","Notes",true,false,false,false)));
                var task=new Session(model,"com.example.notes","Open Notes by clicking the Notes control.",Mode.DRY);
                var proposal=task.plan(frame);
                System.out.println("Real instruction model proposed: "+proposal.action().display());
                if(proposal.action().kind()!=Kind.CLICK||!proposal.action().id().equals("c2"))
                    throw new AssertionError("Real model picked an incorrect action");
                task.manualDone(proposal.ticket());
                System.out.println("Instruction planning passed (synthetic screen, no actual phone control)");
                // Real model proposals drive a stateful in-memory adapter through two different frames.
                var app=new SyntheticNotes();
                var engine=new SkyDiveEngine(model,app);
                String id=engine.runTask("com.example.notes",
                    "Click Notes, then click New note when it becomes visible. The goal is to open the note editor.",Mode.ACT);
                var first=engine.next(id);
                if(first.action().kind()!=Kind.CLICK||!first.action().id().equals("c2"))
                    throw new AssertionError("Real model did not open Notes: "+first.action().display());
                if(!engine.allow(id,first.ticket()).accepted())throw new AssertionError("First adapter action refused");
                var second=engine.next(id);
                if(second.action().kind()!=Kind.CLICK||!second.action().id().equals("c1"))
                    throw new AssertionError("Real model did not choose New note: "+second.action().display());
                if(!engine.allow(id,second.ticket()).accepted()||app.stage!=2)
                    throw new AssertionError("Second adapter action did not open editor");
                System.out.println("Real model multi-step: "+first.action().display()+" -> "+second.action().display()+"; simulated editor opened");
                // This benchmark verifies the two actions only, not independent model completion judgment.
                engine.stop(id);

            }
        }
    }
}
