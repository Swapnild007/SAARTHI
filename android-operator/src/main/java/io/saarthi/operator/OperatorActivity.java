package io.saarthi.operator;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static io.saarthi.brain.PhoneBrain.*;

/** Foreground Android host for real, explicitly approved public intent handoffs. */
public final class OperatorActivity extends Activity {
    private static final int DOCUMENT=41;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private List<Commands.AppTarget> apps=List.of();
    private Spinner appPicker,modePicker;
    private EditText goal;
    private TextView review,status,capability;
    private Button start,approve,stop,yes,no,appChoice,refreshApps,noteExample,calendarExample,fileExample;
    private OperatorTask task;
    private boolean leftForHandoff,writing;
    private volatile boolean destroyed,writeCancelled;
    private final OperatorTask.Gateway gateway=new OperatorTask.Gateway(){
        public boolean available(Commands.Command command){return canDispatch(command);}
        public Receipt dispatch(Commands.Command command){
            try{
                Intent intent=intentFor(command);
                if(!canDispatch(command))return new Receipt(false,"Android handler is no longer available");
                leftForHandoff=false;
                if(command.kind()==Commands.Kind.TEXT_FILE)startActivityForResult(intent,DOCUMENT);
                else startActivity(intent);
                return new Receipt(true,command.kind()==Commands.Kind.TEXT_FILE?
                    "Android document picker opened":"Android handoff requested");
            }catch(ActivityNotFoundException|SecurityException e){return new Receipt(false,"Android declined this handoff");}
        }
    };
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(18),dp(20),dp(24));body.setBackgroundColor(0xff071b23);
        scroll.addView(body);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            var bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        TextView header=label("SAARTHI",32);header.setTextColor(0xffead398);body.addView(header);
        body.addView(label("openSkydive-inspired Android operator",17));
        body.addView(label("Local command mode • No model download • No screen-control permission",14));
        capability=label("",14);body.addView(capability);
        body.addView(label("Task",19));
        goal=new EditText(this);goal.setTextColor(0xffedf7f6);goal.setHintTextColor(0xffa6c4c8);
        goal.setHint("Open Calculator");goal.setTextSize(17);goal.setMinLines(2);goal.setMaxLines(6);
        goal.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Commands.MAX_BODY+100)});
        body.addView(goal,new LinearLayout.LayoutParams(-1,-2));
        body.addView(label("Installed apps",14));
        appPicker=new Spinner(this);body.addView(appPicker);
        appChoice=button(body,"Use selected app",v->{int n=appPicker.getSelectedItemPosition();if(n>=0&&n<apps.size())goal.setText("Open "+apps.get(n).pickerLabel());});
        refreshApps=button(body,"Refresh app list",v->loadApps());
        noteExample=button(body,"Open note editor",v->goal.setText("Open note editor"));
        calendarExample=button(body,"Draft calendar event",v->goal.setText("Draft calendar event: SAARTHI test"));
        fileExample=button(body,"Create a real text file",v->goal.setText("Create text file saarthi-test.txt: Hello from SAARTHI"));
        body.addView(label("Execution mode",15));
        modePicker=new Spinner(this);
        var modes=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,List.of("Act — ask before handoff","Dry — preview only","Guide — do it yourself"));
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);modePicker.setAdapter(modes);body.addView(modePicker);
        start=button(body,"Review task",v->submit());
        status=label("Enter a supported task to start.",17);status.setTextColor(0xffb5e7d7);body.addView(status);
        review=label("",15);review.setTextIsSelectable(true);body.addView(review);
        approve=button(body,"Approve handoff",v->approve());
        yes=button(body,"I verified the result",v->finish(true));
        no=button(body,"The result did not work",v->finish(false));
        stop=button(body,"Stop task",v->stopTask());
        body.addView(label("This version launches real apps and uses documented Android handoffs. It does not read or tap other apps' screens, run Python, send messages, or change settings. The upstream desktop MCP server is not exposed.",13));
        loadApps();refresh();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(0xffe2eff0);t.setPadding(0,dp(8),0,dp(5));return t;}
    private Button button(LinearLayout root,String text,View.OnClickListener listener){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(listener);root.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
    private List<Commands.AppTarget> discoverApps(){
        PackageManager pm=getPackageManager();
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        var result=new ArrayList<Commands.AppTarget>();
        for(ResolveInfo r:pm.queryIntentActivities(main,0)){
            var a=r.activityInfo;
            if(a==null||!a.enabled||!a.exported||Commands.APP.equals(a.packageName))continue;
            try{result.add(new Commands.AppTarget(r.loadLabel(pm).toString(),a.packageName,a.name));}
            catch(IllegalArgumentException ignored){} // restricted or malformed target
        }
        return result.stream().distinct().sorted(Comparator.comparing(Commands.AppTarget::label,String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Commands.AppTarget::pkg).thenComparing(Commands.AppTarget::activity)).toList();
    }
    private void loadApps(){
        apps=discoverApps();var names=apps.stream().map(Commands.AppTarget::pickerLabel).toList();
        var adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);appPicker.setAdapter(adapter);
        capability.setText(apps.size()+" launchable activities found. Other actions require a compatible Android handler.");
    }
    private Intent intentFor(Commands.Command command){
        return switch(command.kind()){
            case OPEN_APP -> new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(command.app().pkg(),command.app().activity()));
            case NOTE_EDITOR -> new Intent(Intent.ACTION_CREATE_NOTE);
            case CALENDAR_DRAFT -> new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE,command.title());
            case TEXT_FILE -> new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,command.title());
        };
    }
    private boolean canDispatch(Commands.Command command){
        if(command.kind()==Commands.Kind.OPEN_APP)return discoverApps().contains(command.app());
        return intentFor(command).resolveActivity(getPackageManager())!=null;
    }
    private Mode selectedMode(){
        return switch(modePicker.getSelectedItemPosition()){case 1->Mode.DRY;case 2->Mode.GUIDE;default->Mode.ACT;};
    }
    private boolean active(){return task!=null&&task.stage()!=OperatorTask.Stage.COMPLETE&&task.stage()!=OperatorTask.Stage.STOPPED;}
    private void refresh(){
        boolean idle=!active()&&!writing;
        for(View v:List.of(goal,appPicker,modePicker,start,appChoice,refreshApps,noteExample,calendarExample,fileExample))v.setEnabled(idle);
        if(idle&&apps.isEmpty())appChoice.setEnabled(false);
        boolean waiting=active()&&task.stage()==OperatorTask.Stage.REVIEW;
        approve.setVisibility(waiting?View.VISIBLE:View.GONE);
        if(waiting)approve.setText(switch(task.mode()){
            case ACT -> "Approve handoff";case DRY -> "Finish preview (no action)";case GUIDE -> "I followed the guide";
        });
        boolean verifying=active()&&task.stage()==OperatorTask.Stage.VERIFY;
        yes.setVisibility(verifying?View.VISIBLE:View.GONE);no.setVisibility(verifying?View.VISIBLE:View.GONE);
        stop.setVisibility(active()?View.VISIBLE:View.GONE);
    }
    private void hideKeyboard(){var manager=getSystemService(InputMethodManager.class);if(manager!=null)manager.hideSoftInputFromWindow(goal.getWindowToken(),0);}
    private void submit(){
        if(active()||writing)return;
        hideKeyboard();
        try{
            var command=Commands.parse(goal.getText().toString(),discoverApps());
            var mode=selectedMode();
            task=new OperatorTask(command,mode,io.saarthi.brain.SkyDiveEngine.Route.HANDOFF,gateway);
            review.setText(command.review()+(mode==Mode.GUIDE?"\n\nGuide: "+command.guide():""));
            status.setText(switch(mode){
                case ACT -> "Waiting for approval • no action taken";
                case DRY -> "Dry run • no action will be taken";
                case GUIDE -> "Guide • complete the task manually, then return";
            });
        }catch(RuntimeException e){task=null;review.setText("");status.setText("Cannot start: "+e.getMessage());}
        refresh();
    }
    private void approve(){
        if(task==null||task.stage()!=OperatorTask.Stage.REVIEW)return;
        try{
            switch(task.mode()){
                case DRY -> {task.finishDry();status.setText("Plan complete. No Android action was dispatched.");}
                case GUIDE -> {task.guideDone();status.setText("Please verify the result yourself.");}
                case ACT -> {
                    var receipt=task.approve(task.ticket());
                    status.setText(receipt.accepted()?receipt.explanation()+". Waiting for your return or document result.":"Not executed: "+receipt.explanation());
                }
            }
        }catch(RuntimeException e){task.stop();status.setText("Handoff stopped: "+e.getMessage());}
        refresh();
    }
    private void finish(boolean confirmed){
        if(task==null||task.stage()!=OperatorTask.Stage.VERIFY)return;
        try{task.verify(task.ticket(),confirmed);status.setText(confirmed?
            "Task complete • result confirmed by you.":"Task stopped • result not confirmed. No automatic retry.");}
        catch(RuntimeException e){task.stop();status.setText("Verification failed. Task stopped.");}
        refresh();
    }
    private void stopTask(){
        if(task!=null)task.stop();
        writeCancelled=true;
        status.setText(writing?"Stopped. A document write already started may finish; it cannot be undone.":"Stopped. No additional action will be taken.");
        refresh();
    }
    @Override protected void onPause(){
        if(active()&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL&&task.command().kind()!=Commands.Kind.TEXT_FILE)leftForHandoff=true;
        // An Act review cannot survive the host leaving the foreground before dispatch.
        if(active()&&task.stage()==OperatorTask.Stage.REVIEW&&task.mode()==Mode.ACT)stopTask();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        if(leftForHandoff&&active()&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL&&task.command().kind()!=Commands.Kind.TEXT_FILE){
            leftForHandoff=false;
            try{task.externalReturned(true);status.setText("Returned from Android handoff. Did the intended app or editor open?");}
            catch(RuntimeException e){task.stop();status.setText("Handoff status unavailable. Task stopped.");}
            refresh();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=DOCUMENT||!active()||task.stage()!=OperatorTask.Stage.AWAITING_EXTERNAL||task.command().kind()!=Commands.Kind.TEXT_FILE)return;
        if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme())){
            task.externalReturned(false);status.setText("Document creation cancelled. No content written by SAARTHI.");refresh();return;
        }
        OperatorTask captured=task;Uri uri=data.getData();byte[] bytes=captured.command().body().getBytes(StandardCharsets.UTF_8);
        writeCancelled=false;writing=true;status.setText("Writing the approved text to your chosen document…");refresh();
        worker.execute(()->{
            boolean success=false;
            // Android grants only this document URI. No storage permission, persisted URI grants or directory access.
            if(!destroyed&&!writeCancelled){
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out!=null){out.write(bytes);out.flush();success=true;}
                }catch(IOException|SecurityException|IllegalArgumentException ignored){success=false;}
            }
            final boolean ok=success;
            runOnUiThread(()->{
                if(destroyed)return;
                writing=false;
                if(task==captured&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL){
                    try{task.externalReturned(ok);status.setText(ok?
                        "Wrote "+bytes.length+" UTF-8 bytes to the chosen document. Open the file to verify the text.":
                        "Write failed. A blank or partial document may remain; check the location manually.");}
                    catch(RuntimeException e){task.stop();status.setText("Document outcome uncertain. Verify manually.");}
                }
                refresh();
            });
        });
    }
    @Override protected void onDestroy(){destroyed=true;writeCancelled=true;if(task!=null)task.stop();worker.shutdown();super.onDestroy();}
}
