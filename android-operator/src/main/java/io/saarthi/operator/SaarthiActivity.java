package io.saarthi.operator;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.CalendarContract;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import static io.saarthi.brain.PhoneBrain.*;

/**
 * SAARTHI's single front door: conversational offline replies and the existing
 * openSkydive-derived, ticketed Android handoff engine in one Activity.
 * This is NOT unrestricted accessibility or arbitrary phone automation.
 */
public final class SaarthiActivity extends Activity {
    private static final int MODEL_PICK=43, FILE_PICK=41, MIC_PERMISSION=42;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final int DARK=0xff040c10, PANEL=0xff0b242b, GOLD=0xffe6c26e, TEXT=0xffe8f3f1, MUTED=0xffaac6c5;
    private final ArrayList<Commands.AppTarget> installed=new ArrayList<>();
    private LinearLayout messages,actions,root;
    private ScrollView scroll;
    private TextView availability;
    private EditText entry;
    private Button send,microphone,importModel;
    private LocalSpeech speech;
    private OfflineText brain;
    private OperatorTask task;
    private boolean destroyed,busy,leftForHandoff,quickLaunch,foreground;
    private volatile boolean cancelWrite;

    private final OperatorTask.Gateway platform=new OperatorTask.Gateway(){
        public boolean available(Commands.Command c){return canDispatch(c);}
        public Receipt dispatch(Commands.Command c){
            if(!canDispatch(c))return new Receipt(false,"Android handler unavailable");
            try{
                Intent next=handoff(c);
                if(c.kind()==Commands.Kind.TEXT_FILE)startActivityForResult(next,FILE_PICK);
                else startActivity(next);
                return new Receipt(true,"Android accepted the handoff");
            }catch(ActivityNotFoundException|SecurityException e){
                return new Receipt(false,"Android refused the handoff");
            }
        }
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(DARK);
        getWindow().setNavigationBarColor(DARK);
        brain=new OfflineText(getFilesDir().toPath().resolve("offline-text"));
        speech=new LocalSpeech(this);
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DARK);
        root.setPadding(dp(18),dp(14),dp(18),dp(12));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            var bars=insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(18)+bars.left,dp(14)+bars.top,dp(18)+bars.right,dp(12)+bars.bottom);
            return insets;
        });

        TextView brand=text("SAARTHI",31,GOLD);
        brand.setLetterSpacing(.12f);
        root.addView(brand);
        TextView desc=text("Your AI · On your device",14,MUTED);
        root.addView(desc);
        availability=text("",13,MUTED);
        root.addView(availability);
        importModel=button("Import offline model",false,()->importModel());
        root.addView(importModel);
        View line=new View(this);line.setBackgroundColor(0xff23434b);
        LinearLayout.LayoutParams lineParams=new LinearLayout.LayoutParams(-1,dp(1));
        lineParams.setMargins(0,dp(8),0,dp(8));root.addView(line,lineParams);

        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        messages=new LinearLayout(this);
        messages.setOrientation(LinearLayout.VERTICAL);
        messages.setPadding(0,dp(8),0,dp(12));
        scroll.addView(messages);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));

        actions=new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        root.addView(actions);
        LinearLayout composer=new LinearLayout(this);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        entry=new EditText(this);
        entry.setTextColor(TEXT);entry.setHintTextColor(MUTED);
        entry.setHint("Ask SAARTHI or request a device action");
        entry.setTextSize(15);entry.setMinLines(1);entry.setMaxLines(3);
        entry.setSaveEnabled(false);
        entry.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
        composer.addView(entry,new LinearLayout.LayoutParams(0,-2,1f));
        microphone=button("Voice",false,()->listen());
        composer.addView(microphone,new LinearLayout.LayoutParams(dp(78),dp(54)));
        send=button("Send",true,()->submitTyped());
        composer.addView(send,new LinearLayout.LayoutParams(dp(78),dp(54)));
        root.addView(composer);
        discover();
        bubble("I can answer questions using an imported offline model, or help with supported Android actions. Say or type ‘Open Calculator’. Device control is currently limited to app launches, note and calendar handoffs, and text files.",false);
        updateControls();
    }

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){
        TextView view=new TextView(this);view.setText(value);view.setTextColor(color);
        view.setTextSize(size);view.setPadding(dp(5),dp(5),dp(5),dp(5));
        view.setSaveEnabled(false);return view;
    }
    private GradientDrawable background(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;
    }
    private Button button(String label,boolean primary,Runnable run){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);
        b.setTextColor(primary?DARK:TEXT);
        b.setBackground(background(primary?GOLD:PANEL,18));
        b.setOnClickListener(v->run.run());return b;
    }
    private void bubble(String msg,boolean user){
        TextView view=text(msg,16,TEXT);
        view.setTextIsSelectable(true);
        view.setPadding(dp(14),dp(12),dp(14),dp(12));
        view.setBackground(background(user?0xff23504d:PANEL,18));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);
        p.gravity=user?Gravity.END:Gravity.START;
        p.leftMargin=user?dp(52):0;p.rightMargin=user?0:dp(34);
        p.topMargin=dp(9);
        messages.addView(view,p);
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private void discover(){
        installed.clear();
        PackageManager pm=getPackageManager();
        Intent query=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo r:pm.queryIntentActivities(query,0)){
            var info=r.activityInfo;
            if(info==null||!info.enabled||!info.exported)continue;
            try{installed.add(new Commands.AppTarget(r.loadLabel(pm).toString(),info.packageName,info.name));}
            catch(RuntimeException ignored){}
        }
    }
    private Intent handoff(Commands.Command c){
        return switch(c.kind()){
            case OPEN_APP -> new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(c.app().pkg(),c.app().activity()));
            case NOTE_EDITOR -> new Intent(Intent.ACTION_CREATE_NOTE);
            case CALENDAR_DRAFT -> new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE,c.title());
            case TEXT_FILE -> new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,c.title());
        };
    }
    private boolean canDispatch(Commands.Command c){
        if(c.kind()==Commands.Kind.OPEN_APP){
            discover();return installed.contains(c.app());
        }
        return handoff(c).resolveActivity(getPackageManager())!=null;
    }
    private boolean pending(){
        return task!=null&&(task.stage()==OperatorTask.Stage.REVIEW
            ||task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL||task.stage()==OperatorTask.Stage.VERIFY);
    }
    private boolean canAsk(){return !destroyed&&!busy&&!pending()&&!speech.listening();}
    private boolean isArm64(){return Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");}
    private void updateControls(){
        boolean ready=brain!=null&&brain.ready();
        if(availability!=null)availability.setText((ready?"Offline brain ready":"Offline brain needs a model")
            +"  ·  Device tools: limited");
        if(importModel!=null){
            importModel.setVisibility(ready?View.GONE:View.VISIBLE);
            importModel.setEnabled(!busy&&!pending()&&isArm64());
        }
        if(send!=null)send.setEnabled(canAsk());
        if(entry!=null)entry.setEnabled(!busy&&!pending());
        if(microphone!=null){microphone.setEnabled(!busy&&!pending());microphone.setText(speech.listening()?"Cancel":"Voice");}
    }
    private void submitTyped(){
        if(!canAsk())return;
        String prompt=entry.getText().toString().strip();
        if(prompt.isBlank())return;
        entry.setText("");
        InputMethodManager keyboard=getSystemService(InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(entry.getWindowToken(),0);
        respond(prompt,null,true);
    }
    private void respond(String prompt,Commands.Command recognized,boolean quickAllowed){
        if(busy||pending())return;
        bubble(prompt,true);
        discover();
        SaarthiRouter.Decision decision=SaarthiRouter.classify(prompt,installed,recognized);
        switch(decision.kind()){
            case ANSWER -> generate(prompt);
            case UNSUPPORTED -> bubble(decision.message(),false);
            case DEVICE -> begin(decision.command(),quickAllowed);
        }
        updateControls();
    }
    private void generate(String prompt){
        if(!isArm64()){bubble("Offline inference needs a 64-bit ARM device.",false);return;}
        if(!brain.ready()){bubble("Import the supported Qwen GGUF model above to enable offline answers. The model runs locally; there is no cloud fallback.",false);return;}
        busy=true;updateControls();
        worker.execute(()->{
            String answer;
            try{answer=brain.ask(prompt);}
            catch(LinkageError e){answer="Offline engine is missing in this build.";}
            catch(IOException|RuntimeException e){answer="Offline reply unavailable: "+safeMessage(e);}
            final String output=answer;
            runOnUiThread(()->{if(destroyed)return;busy=false;bubble(output,false);updateControls();});
        });
    }
    private String safeMessage(Exception ex){
        String m=ex.getMessage();
        return m==null||m.isBlank()?"Request did not complete":m.substring(0,Math.min(170,m.length()));
    }
    private void begin(Commands.Command command,boolean quickAllowed){
        try{
            task=new OperatorTask(command,Mode.ACT,io.saarthi.brain.SkyDiveEngine.Route.HANDOFF,platform);
            quickLaunch=command.kind()==Commands.Kind.OPEN_APP&&quickAllowed;
            if(quickLaunch){
                Receipt receipt=task.approveQuickLaunch();
                if(receipt.accepted())bubble("Opening "+command.app().label()+". Android accepted the request; I cannot yet operate or verify that app's screen.",false);
                else{bubble(receipt.explanation(),false);task.stop();task=null;}
            }else{
                bubble("Review device action:\n"+command.review(),false);
                showActions("Approve action",()->approve(), "Cancel",()->stop());
            }
        }catch(RuntimeException e){
            bubble("Could not start device action: "+safeMessage(e),false);
            task=null;
        }
    }
    private void showActions(String first,Runnable a,String second,Runnable b){
        actions.removeAllViews();
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
        Button yes=button(first,true,a),no=button(second,false,b);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1f);
        p.setMargins(dp(2),dp(4),dp(2),dp(4));
        row.addView(yes,p);
        LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(0,dp(52),1f);
        q.setMargins(dp(2),dp(4),dp(2),dp(4));row.addView(no,q);
        actions.addView(row);
    }
    private void approve(){
        if(task==null||task.stage()!=OperatorTask.Stage.REVIEW)return;
        actions.removeAllViews();
        try{
            Receipt result=task.approve(task.ticket());
            if(result.accepted())bubble("Android handoff requested. Return to SAARTHI to confirm the result.",false);
            else{bubble("Android could not execute that action: "+result.explanation(),false);task.stop();task=null;}
        }catch(RuntimeException e){bubble("Action stopped: "+safeMessage(e),false);stop();}
        updateControls();
    }
    private void stop(){
        if(task!=null){task.stop();task=null;}
        cancelWrite=true;quickLaunch=false;leftForHandoff=false;
        actions.removeAllViews();bubble("Stopped. No new action will be issued.",false);
        updateControls();
    }
    private void verify(boolean confirmed){
        if(task==null||task.stage()!=OperatorTask.Stage.VERIFY)return;
        try{task.verify(task.ticket(),confirmed);
            bubble(confirmed?"Result confirmed by you.":"Result not confirmed. Task stopped.",false);
        }catch(RuntimeException e){bubble("Result verification failed.",false);task.stop();}
        task=null;actions.removeAllViews();updateControls();
    }
    private void importModel(){
        if(busy||pending()||!isArm64())return;
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),MODEL_PICK);}
        catch(ActivityNotFoundException e){bubble("Android Files is unavailable.",false);}
    }
    private void listen(){
        if(speech.listening()){speech.cancel();bubble("Voice cancelled.",false);updateControls();return;}
        if(!canAsk()||!foreground||!hasWindowFocus())return;
        if(!LocalSpeech.available(this)){bubble("On-device speech recognition is unavailable. Type instead; no cloud voice fallback.",false);return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_PERMISSION);return;
        }
        speech.start("en-IN",new LocalSpeech.Listener(){
            public void status(String value){if(!destroyed)availability.setText(value);}
            public void failed(String reason){if(!destroyed){bubble(reason,false);updateControls();}}
            public void finished(List<String> alternatives,float[] confidence){
                if(destroyed||!foreground||busy||pending())return;
                var decision=VoiceCommands.fromFinalResults(alternatives,confidence,installed);
                if(decision.transcript().isBlank()){bubble(decision.reason(),false);updateControls();return;}
                respond(decision.transcript(),decision.command(),decision.quickLaunch());
            }
        });
        updateControls();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==MIC_PERMISSION&&!destroyed)bubble(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED
            ?"Microphone allowed. Tap Voice again.":"Microphone permission declined. You can type.",false);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(destroyed)return;
        if(request==MODEL_PICK){
            if(result!=RESULT_OK||data==null||data.getData()==null)return;
            Uri uri=data.getData();
            if(!"content".equals(uri.getScheme())){bubble("Choose the GGUF model using Android Files.",false);return;}
            busy=true;updateControls();bubble("Verifying and importing your offline model…",false);
            worker.execute(()->{
                String outcome;
                try{InputStream stream=getContentResolver().openInputStream(uri);
                    if(stream==null)throw new IOException("File could not be opened");
                    brain.importModel(stream,()->!destroyed&&!Thread.currentThread().isInterrupted());
                    outcome="Offline brain ready. Ask anything in this conversation.";
                }catch(IOException|RuntimeException e){outcome="Model import failed: "+safeMessage(e);}
                final String msg=outcome;
                runOnUiThread(()->{if(destroyed)return;busy=false;bubble(msg,false);updateControls();});
            });return;
        }
        if(request==FILE_PICK&&task!=null&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL){
            if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme())){
                task.externalReturned(false);bubble("Document picker cancelled. No text written.",false);
                task=null;updateControls();return;
            }
            final OperatorTask captured=task;
            final Uri uri=data.getData();
            final byte[] bytes=task.command().body().getBytes(StandardCharsets.UTF_8);
            busy=true;cancelWrite=false;updateControls();
            worker.execute(()->{
                boolean written=false;
                if(!destroyed&&!cancelWrite)try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out!=null){out.write(bytes);out.flush();written=true;}
                }catch(IOException|SecurityException ignored){}
                final boolean ok=written;
                runOnUiThread(()->{
                    if(destroyed)return;busy=false;
                    if(task==captured&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL){
                        task.externalReturned(ok);
                        if(ok){bubble("Document write requested. Open it to verify its content.",false);showActions("It worked",()->verify(true),"Not correct",()->verify(false));}
                        else{bubble("Document write failed or was incomplete. Check the file.",false);task=null;}
                    }
                    updateControls();
                });
            });
        }
    }
    @Override protected void onPause(){
        foreground=false;
        if(speech!=null&&speech.listening())speech.cancel();
        if(task!=null&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL
            &&task.command().kind()!=Commands.Kind.TEXT_FILE)leftForHandoff=true;
        if(task!=null&&task.stage()==OperatorTask.Stage.REVIEW)stop();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;
        if(leftForHandoff&&task!=null&&task.stage()==OperatorTask.Stage.AWAITING_EXTERNAL){
            leftForHandoff=false;
            try{
                if(quickLaunch){
                    task.endUnverifiedLaunch();task=null;
                    bubble("Returned from app launch. Ready for another request; opening an app does not prove a task inside it was completed.",false);
                }else{
                    task.externalReturned(true);
                    bubble("Android returned. Did the requested app or editor open?",false);
                    showActions("It worked",()->verify(true),"Not correct",()->verify(false));
                }
            }catch(RuntimeException ex){task.stop();task=null;bubble("Handoff uncertain; stopped without retry.",false);}
        }
        updateControls();
    }
    @Override protected void onDestroy(){
        destroyed=true;cancelWrite=true;
        if(speech!=null)speech.cancel();
        if(task!=null)task.stop();
        worker.shutdownNow();
        super.onDestroy();
    }
}
