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
    private static final int DOCUMENT=41,MICROPHONE=42;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private List<Commands.AppTarget> apps=List.of();
    private Spinner appPicker,modePicker,languagePicker;
    private CheckBox reviewLaunch;
    private LinearLayout advanced;
    private LocalSpeech speech;
    private EditText goal;
    private TextView review,status,capability;
    private Button speak,askOffline,more,start,approve,stop,yes,no,appChoice,refreshApps,noteExample,calendarExample,fileExample;
    private OperatorTask task;
    private boolean leftForHandoff,writing,foreground,quickHandoff;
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
        speech=new LocalSpeech(this);
        TextView header=label("SAARTHI",32);header.setTextColor(0xffead398);body.addView(header);
        body.addView(label("Voice-first Android operator",17));
        body.addView(label("Say “Open Calculator”. App launches run immediately; other actions ask first.",15));
        speak=button(body,"Speak & run",v->speak());
        speak.setTextSize(21);speak.setMinHeight(dp(64));speak.setTextColor(0xff081c24);
        android.graphics.drawable.GradientDrawable micSurface=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xfff4dc9e,0xffbca06c});
        micSurface.setCornerRadius(dp(20));speak.setBackground(micSurface);
        status=label("Ready. Tap to speak or type a command.",17);status.setTextColor(0xffb5e7d7);body.addView(status);
        goal=new EditText(this);goal.setTextColor(0xffedf7f6);goal.setHintTextColor(0xffa6c4c8);
        goal.setHint("Type instead…");goal.setTextSize(17);goal.setMinLines(1);goal.setMaxLines(4);
        goal.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Commands.MAX_BODY+100)});
        body.addView(goal,new LinearLayout.LayoutParams(-1,-2));
        start=button(body,"Run command",v->submit());
        askOffline=button(body,"Ask offline",v->{
            if(foreground&&!active()&&!writing&&!speech.listening())
                startActivity(new Intent(this,OfflineTextActivity.class));
        });
        review=label("",15);review.setTextIsSelectable(true);body.addView(review);
        approve=button(body,"Approve handoff",v->approve());
        yes=button(body,"I verified the result",v->finish(true));
        no=button(body,"The result did not work",v->finish(false));
        stop=button(body,"Stop task",v->stopTask());
        more=button(body,"More options",v->{
            boolean open=advanced.getVisibility()!=View.VISIBLE;
            advanced.setVisibility(open?View.VISIBLE:View.GONE);more.setText(open?"Hide options":"More options");
        });
        advanced=new LinearLayout(this);advanced.setOrientation(LinearLayout.VERTICAL);body.addView(advanced);
        capability=label("",14);advanced.addView(capability);
        advanced.addView(label("Installed apps",14));
        appPicker=new Spinner(this);advanced.addView(appPicker);
        appChoice=button(advanced,"Use selected app",v->{int n=appPicker.getSelectedItemPosition();if(n>=0&&n<apps.size())goal.setText("Open "+apps.get(n).pickerLabel());});
        refreshApps=button(advanced,"Refresh app list",v->loadApps());
        noteExample=button(advanced,"Open note editor",v->goal.setText("Open note editor"));
        calendarExample=button(advanced,"Draft calendar event",v->goal.setText("Draft calendar event: SAARTHI test"));
        fileExample=button(advanced,"Create a real text file",v->goal.setText("Create text file saarthi-test.txt: Hello from SAARTHI"));
        advanced.addView(label("Execution mode",15));
        modePicker=new Spinner(this);
        var modes=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,List.of("Act","Dry — preview only","Guide — do it yourself"));
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);modePicker.setAdapter(modes);advanced.addView(modePicker);
        reviewLaunch=new CheckBox(this);reviewLaunch.setText("Review app launches before opening");reviewLaunch.setTextColor(0xffe2eff0);advanced.addView(reviewLaunch);
        advanced.addView(label("Speech language",15));
        languagePicker=new Spinner(this);
        var languages=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,List.of("English (India)","English (US)","English (UK)"));
        languages.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);languagePicker.setAdapter(languages);advanced.addView(languagePicker);
        advanced.setVisibility(View.GONE);
        body.addView(label("Only listens after you tap. On-device speech support depends on your phone. No cloud fallback or automatic screen control.",13));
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
    private boolean active(){return task!=null&&task.stage()!=OperatorTask.Stage.COMPLETE&&task.stage()!=OperatorTask.Stage.STOPPED&&task.stage()!=OperatorTask.Stage.HANDOFF_SENT;}
    private void refresh(){
        boolean listening=speech.listening(),idle=!active()&&!writing&&!listening;
        for(View v:List.of(goal,appPicker,modePicker,start,appChoice,refreshApps,noteExample,calendarExample,fileExample,languagePicker,reviewLaunch,more,askOffline))v.setEnabled(idle);
        speak.setEnabled(idle||listening);speak.setText(listening?"Cancel listening":"Speak & run");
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
    private void speak(){
        if(speech.listening()){speech.cancel();status.setText("Listening cancelled.");refresh();return;}
        if(!foreground||!hasWindowFocus()||active()||writing)return;
        hideKeyboard();
        if(!LocalSpeech.available(this)){
            status.setText("Offline speech service unavailable on this device. Type a command instead.");
            return;
        }
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},MICROPHONE);return;
        }
        String locale=switch(languagePicker.getSelectedItemPosition()){case 1->"en-US";case 2->"en-GB";default->"en-IN";};
        speech.start(locale,new LocalSpeech.Listener(){
            public void status(String text){if(foreground&&!destroyed){OperatorActivity.this.status.setText(text);refresh();}}
            public void failed(String reason){if(foreground&&!destroyed){OperatorActivity.this.status.setText(reason);refresh();}}
            public void finished(List<String> alternatives,float[] confidence){
                if(!foreground||!hasWindowFocus()||destroyed||active()||writing){refresh();return;}
                var result=VoiceCommands.fromFinalResults(alternatives,confidence,discoverApps());
                goal.setText(result.transcript());
                if(result.command()==null){status.setText(result.reason());refresh();return;}
                begin(result.command(),result.quickLaunch(),result.reason());
            }
        });
        refresh();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==MICROPHONE&&!destroyed){
            status.setText(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED?
                "Microphone allowed. Tap Speak & run to start.":"Microphone not allowed. You can still type a command.");
            refresh();
        }
    }
    private void submit(){
        if(!foreground||active()||writing||speech.listening())return;
        hideKeyboard();
        try{begin(VoiceCommands.resolve(goal.getText().toString(),discoverApps()),true,"");}
        catch(RuntimeException e){status.setText("Cannot start: "+e.getMessage());review.setText("");refresh();}
    }
    private void begin(Commands.Command command,boolean quickAllowed,String reason){
        quickHandoff=false;
        try{
            var mode=selectedMode();
            task=new OperatorTask(command,mode,io.saarthi.brain.SkyDiveEngine.Route.HANDOFF,gateway);
            review.setText(command.review()+(mode==Mode.GUIDE?"\n\nGuide: "+command.guide():""));
            if(VoiceCommands.shouldQuickLaunch(command,mode,quickAllowed,reviewLaunch.isChecked())){
                // The explicit Speak & run / Run command gesture authorizes this exact harmless launch.
                quickHandoff=true;
                var receipt=task.approveQuickLaunch();
                status.setText(receipt.accepted()?"Opening "+command.app().label()+"…":"Not executed: "+receipt.explanation());
                if(!receipt.accepted())quickHandoff=false;
            }else{
                status.setText(switch(mode){
                    case ACT -> (reason.isBlank()?"Waiting for approval • no action taken":reason+" No action taken.");
                    case DRY -> "Dry run • no action will be taken";
                    case GUIDE -> "Guide • complete the task manually, then return";
                });
            }
        }catch(RuntimeException e){if(task!=null)task.stop();task=null;quickHandoff=false;review.setText("");status.setText("Cannot start: "+e.getMessage());}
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
        foreground=false;
        if(speech.listening()){speech.cancel();status.setText("Listening stopped when SAARTHI left the foreground.");refresh();}
        if(active()&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL&&task.command().kind()!=Commands.Kind.TEXT_FILE)leftForHandoff=true;
        // An Act review cannot survive the host leaving the foreground before dispatch.
        if(active()&&task.stage()==OperatorTask.Stage.REVIEW&&task.mode()==Mode.ACT)stopTask();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;
        if(leftForHandoff&&active()&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL&&task.command().kind()!=Commands.Kind.TEXT_FILE){
            leftForHandoff=false;
            try{
                if(quickHandoff){
                    task.endUnverifiedLaunch();review.setText("");goal.setText("");
                    status.setText("App handoff sent. Ready for your next command.");
                }else{
                    task.externalReturned(true);status.setText("Returned from Android handoff. Did the intended app or editor open?");
                }
            }catch(RuntimeException e){task.stop();status.setText("Handoff status unavailable. Task stopped.");}
            quickHandoff=false;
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
    @Override protected void onDestroy(){destroyed=true;writeCancelled=true;if(speech!=null)speech.cancel();if(task!=null)task.stop();worker.shutdown();super.onDestroy();}
}
