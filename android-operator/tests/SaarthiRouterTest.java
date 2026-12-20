package io.saarthi.operator;
import java.util.*;
/** Plain Java test: chat questions must never become device actions. */
public final class SaarthiRouterTest {
    static int checks;
    static void require(boolean b){if(!b)throw new AssertionError("Routing check "+checks);checks++;}
    public static void main(String[] a){
        var apps=List.of(new Commands.AppTarget("Calculator","test.calc","test.calc.Home"));
        for(String input:List.of("Explain binary search","How do I open Calculator?","Write a Python function to add two values","What can you do?")){
            require(SaarthiRouter.classify(input,apps,null).kind()==SaarthiRouter.Kind.ANSWER);
        }
        var open=SaarthiRouter.classify("Hey Saarthi, please open the calculator app",apps,null);
        require(open.kind()==SaarthiRouter.Kind.DEVICE);
        require(open.command().kind()==Commands.Kind.OPEN_APP);
        var note=SaarthiRouter.classify("Open note editor",apps,null);
        require(note.kind()==SaarthiRouter.Kind.DEVICE);
        for(String input:List.of("Click Buy","Send money","Delete everything","Open non-existing app",
            "Create text file bad.exe: exploit","Scroll down","Start recording calls")){
            require(SaarthiRouter.classify(input,apps,null).kind()==SaarthiRouter.Kind.UNSUPPORTED);
        }
        require(SaarthiRouter.classify("",apps,null).kind()==SaarthiRouter.Kind.UNSUPPORTED);
        require(SaarthiRouter.classify("Open Calculator",apps,open.command()).kind()==SaarthiRouter.Kind.DEVICE);
        System.out.println("SAARTHI unified chat routing: "+checks+" checks passed.");
    }
}
