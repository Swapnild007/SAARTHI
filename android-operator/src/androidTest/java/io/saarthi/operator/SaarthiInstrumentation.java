package io.saarthi.operator;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.function.Predicate;

/**
 * Emulator acceptance: SAARTHI chat (not OperatorActivity) is the launcher;
 * general questions never launch apps and the existing SkyDiveEngine handoff
 * is reachable directly through conversation.
 */
public final class SaarthiInstrumentation extends Instrumentation {
    private SaarthiActivity app;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        String phase="starting";
        try{
            String packageName=getTargetContext().getPackageName();
            if(!packageName.equals("io.saarthi.unified.preview"))
                throw new AssertionError("Unified preview application ID mismatch: "+packageName);
            var pm=getTargetContext().getPackageManager();
            Intent launcher=pm.getLaunchIntentForPackage(packageName);
            if(launcher==null||launcher.getComponent()==null
                ||!launcher.getComponent().getClassName().equals(SaarthiActivity.class.getName()))
                throw new AssertionError("SAARTHI chat must be the only launcher");
            if(!"SAARTHI".contentEquals(getTargetContext().getApplicationInfo().loadLabel(pm)))
                throw new AssertionError("Main app label must be SAARTHI");
            phase="launching SAARTHI";
            app=(SaarthiActivity)startActivitySync(launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            phase="checking SAARTHI foreground";
            waitForPackage(s->s.equals(packageName));
            waitForText("Your AI");
            waitForText("Import offline model");
            phase="checking offline chat";
            type("Explain binary search.");
            click("Send");
            waitForText("Import the supported Qwen GGUF model");
            waitForPackage(s->s.equals(packageName));
            phase="rejecting unsupported device action";
            type("Tap the buy button");
            click("Send");
            waitForText("I cannot safely carry out that device action");
            waitForPackage(s->s.equals(packageName));
            phase="launching QA target through chat";
            type("Open SAARTHI QA Target");
            click("Send");
            phase="waiting for QA target foreground";
            waitForPackage(s->!s.equals(packageName)&&s.contains(".test"));
            phase="returning from QA target";
            getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            waitForPackage(s->s.equals(packageName));
            waitForText("Returned from app launch");
            result.putString("SAARTHI_UNIFIED_SMOKE_PASS","true");
            result.putString("verified","SAARTHI chat is launcher; ordinary questions do not launch apps; unsupported taps refuse; in-chat SkyDiveEngine handoff opens real fixture app. Offline inference and voice not executed.");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){
            result.putString("SAARTHI_UNIFIED_SMOKE_PASS","false");
            result.putString("failure",phase+": "+String.valueOf(failure));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void type(String value){
        runOnMainSync(()->{
            EditText edit=(EditText)find(app.getWindow().getDecorView(),v->v instanceof EditText);
            if(edit==null||!edit.isEnabled())throw new AssertionError("SAARTHI input unavailable");
            edit.setText(value);
        });
        waitForIdleSync();
    }
    private void click(String title){
        runOnMainSync(()->{
            Button b=(Button)find(app.getWindow().getDecorView(),
                v->v instanceof Button button&&button.isShown()&&button.getText().toString().equals(title));
            if(b==null||!b.isEnabled())throw new AssertionError("Missing button: "+title);
            b.performClick();
        });
        waitForIdleSync();
    }
    private void waitForText(String part){
        long deadline=SystemClock.uptimeMillis()+10000;
        while(SystemClock.uptimeMillis()<deadline){
            boolean[] found={false};
            runOnMainSync(()->found[0]=find(app.getWindow().getDecorView(),
                v->v instanceof TextView t&&t.getText().toString().contains(part))!=null);
            if(found[0])return;
            SystemClock.sleep(250);
        }
        throw new AssertionError("Text not visible: "+part);
    }
    private void waitForPackage(Predicate<String> matches){
        long deadline=SystemClock.uptimeMillis()+16000;
        String last="";
        while(SystemClock.uptimeMillis()<deadline){
            AccessibilityNodeInfo node=getUiAutomation().getRootInActiveWindow();
            if(node!=null){
                last=String.valueOf(node.getPackageName());
                node.recycle();
                if(matches.test(last))return;
            }
            SystemClock.sleep(250);
        }
        throw new AssertionError("Unexpected foreground package: "+last);
    }
    private static View find(View root,Predicate<View> matches){
        if(matches.test(root))return root;
        if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            View v=find(g.getChildAt(i),matches);if(v!=null)return v;
        }
        return null;
    }
}
