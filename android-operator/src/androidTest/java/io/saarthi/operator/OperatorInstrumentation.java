package io.saarthi.operator;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.Predicate;

/** Emulator-only instrumentation. Production APK contains no UiAutomation or test fixture. */
public final class OperatorInstrumentation extends Instrumentation {
    private OperatorActivity activity;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            String operator=getTargetContext().getPackageName(), fixture=getContext().getPackageName();
            if(operator.endsWith(".preview") && !"SAARTHI Preview".contentEquals(getTargetContext().getApplicationInfo().loadLabel(getTargetContext().getPackageManager())))
                throw new AssertionError("Preview launcher label did not resolve");
            Intent intent=new Intent(getTargetContext(),OperatorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity=(OperatorActivity)startActivitySync(intent);
            waitPackage(p->p.equals(operator));
            click("More options");
            enter("Open SAARTHI QA Target",1,false);
            click("Run command");expectText("Dry run");
            click("Finish preview (no action)");expectText("No Android action was dispatched");
            waitPackage(p->p.equals(operator));

            // Quick typed command uses the same approved launch path as a unique final voice command.
            enter("Open SAARTHI QA Target",0,false);
            click("Run command");
            waitPackage(p->p.equals(fixture));
            getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            waitPackage(p->p.equals(operator));
            expectText("App handoff sent. Ready for your next command.");

            enter("Open SAARTHI QA Target",0,true);
            click("Run command");expectText("Waiting for approval");
            waitPackage(p->p.equals(operator));
            click("Approve handoff");
            waitPackage(p->p.equals(fixture));
            getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            waitPackage(p->p.equals(operator));
            expectText("Returned from Android handoff");
            click("I verified the result");expectText("Task complete");

            enter("Create text file saarthi-qa.txt: QA text",0,false);
            click("Run command");expectText("Waiting for approval");
            click("Approve handoff");
            waitPackage(p->p.contains("documentsui"));
            getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            waitPackage(p->p.equals(operator));
            expectText("Document creation cancelled");
            var monitor=addMonitor(OfflineTextActivity.class.getName(),null,false);
            click("Ask offline");
            Activity text=waitForMonitorWithTimeout(monitor,8000);
            if(text==null)throw new AssertionError("Ask offline did not open the in-app screen");
            runOnMainSync(()->{
                View root=text.getWindow().getDecorView();
                View generate=find(root,v->v instanceof Button b&&b.getText().toString().equals("Generate offline reply"));
                if(generate==null||generate.isEnabled())throw new AssertionError("Generation must be disabled without a model");
                View notice=find(root,v->v instanceof TextView t&&(t.getText().toString().contains("needs a 64-bit ARM phone")
                    ||t.getText().toString().contains("Import the model to generate")));
                if(notice==null)throw new AssertionError("Expected an honest offline readiness message");
                text.finish();
            });
            waitForIdleSync();
            result.putString("SAARTHI_SMOKE_PASS","true");
            result.putString("verified","Direct and reviewed real external app launches, no-action Dry run, explicit result verification, real Android document picker, cancelled picker writes nothing. Offline text screen opens and refuses generation without a model. No microphone or model inference tested.");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            result.putString("SAARTHI_SMOKE_PASS","false");
            result.putString("failure",failure.toString());
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void enter(String text,int mode,boolean review){
        runOnMainSync(()->{
            View root=activity.getWindow().getDecorView();
            EditText edit=(EditText)find(root,v->v instanceof EditText);
            edit.setText(text);
            // Mode picker is the second spinner; installed-app picker is first.
            java.util.ArrayList<Spinner> spinners=new java.util.ArrayList<>();collect(root,spinners);
            if(spinners.size()!=3)throw new AssertionError("Expected three spinners");
            spinners.get(1).setSelection(mode);
            ((CheckBox)find(root,v->v instanceof CheckBox)).setChecked(review);
        });
        waitForIdleSync();
    }
    private void click(String label){
        runOnMainSync(()->{
            View button=find(activity.getWindow().getDecorView(),v->v instanceof Button b&&b.isShown()&&b.getText().toString().equals(label));
            if(button==null||!button.isEnabled())throw new AssertionError("Button unavailable: "+label);
            button.performClick();
        });
        waitForIdleSync();
    }
    private void expectText(String part){
        long end=SystemClock.uptimeMillis()+8000;
        while(SystemClock.uptimeMillis()<end){
            boolean[] present={false};runOnMainSync(()->present[0]=find(activity.getWindow().getDecorView(),v->v instanceof TextView t&&t.getText().toString().contains(part))!=null);
            if(present[0])return;SystemClock.sleep(200);
        }
        throw new AssertionError("Expected status: "+part);
    }
    private void waitPackage(Predicate<String> expected){
        long end=SystemClock.uptimeMillis()+15000;String last="";
        while(SystemClock.uptimeMillis()<end){
            AccessibilityNodeInfo node=getUiAutomation().getRootInActiveWindow();
            if(node!=null){
                last=String.valueOf(node.getPackageName());
                node.recycle();
                if(expected.test(last))return;
            }
            SystemClock.sleep(250);
        }
        throw new AssertionError("Unexpected foreground package: "+last);
    }
    private static View find(View v,Predicate<View> predicate){
        if(predicate.test(v))return v;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),predicate);if(found!=null)return found;}
        return null;
    }
    private static void collect(View v,java.util.List<Spinner> result){
        if(v instanceof Spinner s)result.add(s);
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),result);
    }
}
