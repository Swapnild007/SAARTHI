package io.saarthi.visionlab;
import java.nio.file.*;
import java.io.*;
import java.util.Arrays;
import io.saarthi.brain.*;
import static io.saarthi.brain.PhoneBrain.*;

public final class LabSessionTest {
    static int checks;
    static void check(boolean condition){if(!condition)throw new AssertionError("check "+checks+" failed");checks++;}
    static void refused(Runnable action){try{action.run();throw new AssertionError("Expected refusal");}catch(IllegalStateException|IllegalArgumentException expected){checks++;}}
    static final int W=LabSession.SIZE;
    static byte[] pixels(boolean top, boolean bottom){
        byte[] p=new byte[W*W*3];
        Arrays.fill(p,0,p.length/2,top?(byte)1:(byte)2);
        Arrays.fill(p,p.length/2,p.length,bottom?(byte)1:(byte)2);
        return p;
    }
    // Deterministic fake classifier for contract tests only, not an AI benchmark.
    static final ScreenVision.Model fake=(img,query)->img.rgb()[0]==1?"OPEN":"CLOSE";
    public static void main(String[] args)throws Exception{
        Path tmp=Files.createTempDirectory("vision-lab-test");
        try{
            for(boolean top: new boolean[]{true,false})for(boolean bottom:new boolean[]{true,false}){
                try(var lab=new LabSession(pixels(top,bottom),fake,tmp.resolve("unused"))){
                    var proposal=lab.propose();
                    check(lab.chosen().isEmpty());
                    if(top!=bottom){
                        check(proposal.action().kind()==Kind.CLICK);
                        check(lab.review().orElseThrow().controlId().equals(top?"c1":"c2"));
                        refused(()->lab.approve("invalid-ticket"));
                        check(lab.chosen().isEmpty());
                        check(lab.approve(proposal.ticket()).accepted());
                        check(lab.chosen().equals(top?"c1":"c2"));
                        refused(()->lab.approve(proposal.ticket()));
                    }else{
                        check(proposal.action().kind()==Kind.ASK);
                        check(lab.review().isEmpty());
                        check(lab.outcome().orElseThrow()==(top?VisualGrounding.Outcome.AMBIGUOUS:VisualGrounding.Outcome.NOT_FOUND));
                        refused(()->lab.approve(proposal.ticket()));
                        check(lab.chosen().isEmpty());
                    }
                }
            }
            try(var lab=new LabSession(pixels(true,false),fake,tmp.resolve("unused"))){
                var p=lab.propose();lab.stop();refused(()->lab.approve(p.ticket()));check(lab.chosen().isEmpty());
            }
            var m=new ModelFiles(tmp.resolve("models"));check(!m.ready());
            try{m.importFile(ModelFiles.Part.MODEL,new ByteArrayInputStream("GGUFwrong".getBytes()),()->true);throw new AssertionError("Accepted invalid file");}
            catch(IOException expected){checks++;}
            check(!m.ready());
            try(var files=Files.list(tmp.resolve("models"))){check(files.count()==0);}
            m.clear();check(!Files.exists(tmp.resolve("unused")));
        }finally{try(var paths=Files.walk(tmp)){for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("Vision Lab: "+checks+" host contract checks passed (fake model only)");
    }
}
