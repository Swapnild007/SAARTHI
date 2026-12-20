package io.saarthi.operator;

import android.app.Activity;
import android.content.*;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.WindowInsets;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;

/** An in-app, text-only screen. No exported entry point or tool execution. */
public final class OfflineTextActivity extends Activity {
    private static final int PICK_MODEL=43;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    private boolean busy;
    private OfflineText brain;
    private EditText question;
    private Button choose,ask,remove;
    private TextView status,answer;
    private boolean compatible;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        brain=new OfflineText(getFilesDir().toPath().resolve("offline-text"));
        compatible=Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
        var scroll=new ScrollView(this);
        var body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(0xff071b23);body.setPadding(dp(20),dp(16),dp(20),dp(24));
        scroll.addView(body);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            var bars=insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        body.addView(label("Ask offline",30));
        body.addView(label("Text replies stay on this phone. This screen cannot run commands.",15));
        status=label("",16);body.addView(status);
        choose=button(body,"Import model from Files",()->pickModel());
        body.addView(label("Supported model: Qwen 2.5 0.5B Instruct Q4_K_M (about 491 MB).",14));
        question=new EditText(this);question.setHint("Type a question…");question.setMinLines(2);
        question.setSaveEnabled(false);
        question.setFilters(new InputFilter[]{new InputFilter.LengthFilter(OfflineText.MAX_QUESTION)});
        body.addView(question,new LinearLayout.LayoutParams(-1,-2));
        ask=button(body,"Generate offline reply",()->ask());
        answer=label("",17);answer.setTextIsSelectable(true);answer.setSaveEnabled(false);body.addView(answer);
        remove=button(body,"Remove model from SAARTHI",()->new android.app.AlertDialog.Builder(this)
            .setMessage("Remove SAARTHI's copy? The original file in Files is kept.")
            .setNegativeButton("Keep",null).setPositiveButton("Remove",(d,w)->removeModel()).show());
        status.setText(!compatible?"This test build needs a 64-bit ARM phone for offline replies."
            :brain.ready()?"Model ready. Ask a question.":"Import the model to generate an offline reply.");
        refresh();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){
        var view=new TextView(this);view.setText(text);view.setTextSize(size);view.setTextColor(0xffe2eff0);
        view.setPadding(0,dp(8),0,dp(5));return view;
    }
    private Button button(LinearLayout body,String text,Runnable action){
        var view=new Button(this);view.setText(text);view.setAllCaps(false);
        view.setOnClickListener(v->action.run());body.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private void refresh(){
        boolean ready=brain.ready();
        choose.setEnabled(!busy&&compatible&&!ready);ask.setEnabled(!busy&&compatible&&ready);
        question.setEnabled(!busy&&compatible&&ready);remove.setEnabled(!busy&&ready);
    }
    private void pickModel(){
        if(busy||!compatible)return;
        var intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(intent,PICK_MODEL);}
        catch(ActivityNotFoundException ex){status.setText("Android Files is unavailable.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(closed||busy||!compatible||request!=PICK_MODEL||result!=RESULT_OK||data==null)return;
        var uri=data.getData();
        if(uri==null||!"content".equals(uri.getScheme())){status.setText("Choose a model from Android Files.");return;}
        run("Checking and importing model…",()->{
            InputStream source=getContentResolver().openInputStream(uri);
            if(source==null)throw new IOException("Android could not open that file.");
            brain.importModel(source,()->!closed&&!Thread.currentThread().isInterrupted());
            return new Result("Model ready. Ask a question.","");
        });
    }
    private void ask(){
        if(busy||!compatible||!brain.ready())return;
        String prompt=question.getText().toString();
        if(prompt.isBlank()){status.setText("Type a question first.");return;}
        var keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(question.getWindowToken(),0);
        run("Generating on this phone…",()->new Result("Offline reply",brain.ask(prompt)));
    }
    private void removeModel(){
        if(busy)return;
        run("Removing model…",()->{brain.remove();return new Result("Model removed from SAARTHI.","");});
    }
    private record Result(String status,String answer){}
    private interface Operation{Result call()throws IOException;}
    private void run(String progress,Operation operation){
        busy=true;answer.setText("");status.setText(progress);refresh();
        worker.submit(()->{
            Result result;
            try{result=operation.call();}
            catch(LinkageError e){result=new Result("The offline engine is unavailable in this build.","");}
            catch(IOException|RuntimeException e){
                String message=e.getMessage();
                result=new Result(message==null?"The offline operation did not finish.":message,"");
            }
            Result visible=result;
            runOnUiThread(()->{
                if(closed)return;
                busy=false;status.setText(visible.status());answer.setText(visible.answer());refresh();
            });
        });
    }
    @Override protected void onDestroy(){
        closed=true;worker.shutdownNow();super.onDestroy();
    }
}
