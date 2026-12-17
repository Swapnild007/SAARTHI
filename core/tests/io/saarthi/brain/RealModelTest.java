package io.saarthi.brain;
import java.nio.file.Path;
import java.util.List;
import static io.saarthi.brain.PhoneBrain.*;

/** Real neural inference; separate from stubbed contract validation. */
public final class RealModelTest {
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
            }
        }
    }
}
