import io.saarthi.mobile.TaskPlan;
import java.util.List;
public final class TaskPlanTest {
    private static void check(boolean result,String message){if(!result)throw new AssertionError(message);}
    private static void rejects(String value){try{TaskPlan.compile(value);throw new AssertionError("Unexpected acceptance: "+value);}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        List<TaskPlan.Step> plan=TaskPlan.compile("inspect\nscroll down\ntap Notes\ntype hello\nback");
        check(plan.size()==5,"step count");
        check(plan.get(2).kind()==TaskPlan.Kind.TAP,"tap");
        check(plan.get(3).value().equals("hello"),"text");
        rejects("tap Send"); rejects("tap Delete"); rejects("tap Confirm");
        rejects("run arbitrary shell"); rejects(" "); rejects("tap ");
        rejects(("inspect\n").repeat(13));
        check(TaskPlan.restrictedPackage("com.example.bank"),"bank restriction");
        check(TaskPlan.restrictedPackage("com.android.permissioncontroller"),"permission screen");
        var session = new TaskPlan.Session("com.example.notes",TaskPlan.Mode.ACT,plan);
        check(session.mayAct("com.example.notes"),"selected app");
        check(!session.mayAct("com.other.app"),"outside app");
        session.advance(); check(session.number()==2,"step progress");
        session.stop(); check(!session.mayAct("com.example.notes")&&session.finished(),"stop");
        check(!new TaskPlan.Session("com.example.notes",TaskPlan.Mode.DRY,plan).mayAct("com.example.notes"),"dry");
        check(!new TaskPlan.Session("com.example.notes",TaskPlan.Mode.GUIDE,plan).mayAct("com.example.notes"),"guide");
        System.out.println("TaskPlan: all 17 checks passed");
    }
}
