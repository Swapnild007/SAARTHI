package io.saarthi.brain;
import java.nio.file.Path;
import java.util.List;

/** Headless validation entry point. The eventual Android UI will call the same Java/JNI classes. */
public final class CoreCli {
    public static void main(String[] args)throws Exception{
        if(args.length<3||!List.of("answer","complete").contains(args[0]))
            throw new IllegalArgumentException("answer|complete MODEL.gguf QUESTION [SHA256]");
        try(var model=new LocalGgufModel(Path.of(args[1]),args.length>3?args[3]:"",
                LocalGgufModel.Config.mobile())){
            String content=args[0].equals("answer")?PhoneBrain.answer(model,args[2],List.of()):
                model.generate(new LanguageModel.Request("",args[2],128,"",false));
            System.out.println(content);
        }
    }
}
