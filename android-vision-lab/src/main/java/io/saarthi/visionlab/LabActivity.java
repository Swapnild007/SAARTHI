package io.saarthi.visionlab;

import android.app.Activity;
import android.os.Bundle;
import android.os.PowerManager;
import android.content.Intent;
import android.net.Uri;
import android.graphics.*;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import io.saarthi.brain.*;

import io.saarthi.visionlab.ModelFiles.Part;
import static io.saarthi.brain.PhoneBrain.*;

/**
 * Foreground-only experiment. Images selected by the user are read-only.
 * A successful visual proposal can change exactly one control in our own fixture.
 * No AccessibilityService, MediaProjection, shell, network, overlays or phone-wide input.
 */
public final class LabActivity extends Activity {
    private static final int PICK_MODEL=21,PICK_PROJECTOR=22,PICK_IMAGE=23;
    private static final String[][] CASES={{"OPEN","CLOSE"},{"CLOSE","OPEN"},{"OPEN","OPEN"},{"CLOSE","CLOSE"}};
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private volatile LabSession active;
    private volatile boolean visible, destroyed;
    private boolean busy;
    private String approval;
    private int layout;
    private ModelFiles models;
    private ImageView preview;
    private TextView status, modelState, sceneState;
    private Button importModel, importProjector, clearModels, cycle, find, image, approve, stop;
    private Bitmap fixture;
    private long started;
    private Uri pickedUri; private int pickedRequest;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        models=new ModelFiles(getFilesDir().toPath().resolve("vision-models"));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),dp(20),dp(18),dp(30));body.setBackgroundColor(0xff071b23);
        scroll.addView(body);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((view,insets)->{
            var bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        getWindow().setStatusBarColor(0xff071b23);getWindow().setNavigationBarColor(0xff071b23);
        TextView heading=label("SAARTHI  /  Vision lab",26);heading.setTextColor(0xffeed89d);body.addView(heading);
        body.addView(label("Offline visual test • ARM64 • No device-control permission",14));
        body.addView(label("1. Import the two verified SmolVLM files",18));
        modelState=label("",14);body.addView(modelState);
        importModel=button(body,"Import vision model (437 MB)",v->pick(PICK_MODEL,"*/*"));
        importProjector=button(body,"Import projector (199 MB)",v->pick(PICK_PROJECTOR,"*/*"));
        clearModels=button(body,"Remove locally imported model files",v->runImport(null,null));
        body.addView(label("Use the pinned download links in the repository. Files are copied into private storage and verified. Keep around 1.3 GB free during setup.",14));
        body.addView(label("2. Test pixel recognition and approval",18));
        sceneState=label("",14);body.addView(sceneState);
        preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription("Own-app test screen or user-selected image");
        body.addView(preview,new LinearLayout.LayoutParams(-1,dp(280)));
        cycle=button(body,"Next test layout",v->{layout=(layout+1)%CASES.length;renderScene("");status.setText("Choose Find OPEN to run local inference.");});
        find=button(body,"Find OPEN from pixels",v->beginGrounding());
        approve=button(body,"Approve selection in test screen",v->approve());
        stop=button(body,"Stop / discard result",v->cancel());
        body.addView(label("3. Read a selected screenshot",18));
        image=button(body,"Choose image and describe offline",v->pick(PICK_IMAGE,"image/*"));
        body.addView(label("Selected images are read-only. Avoid private or financial screenshots. They are never sent to a service.",14));
        status=label("Import both model files to enable inference.",16);status.setTextColor(0xffd7f3eb);body.addView(status);
        renderScene("");refresh();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s,int sp){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(0xffe0edf0);t.setPadding(0,dp(8),0,dp(5));return t;
    }
    private Button button(LinearLayout body,String text,View.OnClickListener action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(action);
        body.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private void renderScene(String selected){
        Bitmap base=Bitmap.createBitmap(LabSession.SIZE,LabSession.SIZE,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(base);canvas.drawColor(0xfff4f6f8);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextSize(70);
        p.setTextAlign(Paint.Align.CENTER);
        var areas=List.of(LabSession.TOP,LabSession.BOTTOM);
        for(int i=0;i<2;i++){
            var a=areas.get(i);p.setColor(0xff1850db);
            canvas.drawRoundRect(a.left(),a.top(),a.right(),a.bottom(),22,22,p);
            p.setColor(Color.WHITE);canvas.drawText(CASES[layout][i],(a.left()+a.right())/2f,
                (a.top()+a.bottom())/2f-(p.ascent()+p.descent())/2f,p);
            if(selected.equals("c"+(i+1))){
                p.setColor(0xff00a45c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(9);
                canvas.drawRoundRect(a.left()-6,a.top()-6,a.right()+6,a.bottom()+6,25,25,p);p.setStyle(Paint.Style.FILL);
            }
        }
        fixture=base;preview.setImageBitmap(base);
        sceneState.setText("Test layout "+(layout+1)+" of 4"+(selected.isEmpty()?"":" • "+(selected.equals("c1")?"Upper":"Lower")+" control selected"));
    }
    private static byte[] rgb(Bitmap bitmap){
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        if(w<1||h<1||w>1024||h>1024)throw new IllegalArgumentException("Image must fit within 1024 pixels per side");
        int[] argb=new int[w*h];bitmap.getPixels(argb,0,w,0,0,w,h);byte[] out=new byte[w*h*3];int n=0;
        for(int v:argb){out[n++]=(byte)(v>>16);out[n++]=(byte)(v>>8);out[n++]=(byte)v;}
        return out;
    }
    private void refresh(){
        boolean idle=!busy&&approval==null;
        modelState.setText("Vision model: "+(models.present(Part.MODEL)?"Imported":"Not imported")+
            "\nProjector: "+(models.present(Part.PROJECTOR)?"Imported":"Not imported"));
        for(Button b:List.of(importModel,importProjector,clearModels,cycle))b.setEnabled(idle);
        find.setEnabled(idle&&models.ready());image.setEnabled(idle&&models.ready());
        approve.setEnabled(!busy&&approval!=null);stop.setEnabled(busy||approval!=null);
    }
    private void pick(int code,String mime){
        if(busy||approval!=null)return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime);
        startActivityForResult(i,code);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        // Results can arrive before onResume; start foreground work only after resume.
        pickedUri=data.getData();pickedRequest=request;
        if(visible)consumePick();
    }
    private void consumePick(){
        Uri uri=pickedUri;int request=pickedRequest;pickedUri=null;
        if(uri==null)return;
        if(request==PICK_MODEL)runImport(Part.MODEL,uri);
        else if(request==PICK_PROJECTOR)runImport(Part.PROJECTOR,uri);
        else if(request==PICK_IMAGE)describe(uri);
    }
    private boolean running(){return !cancelled.get()&&visible&&!destroyed;}
    private void checkRunning(){
        if(!running())throw new IllegalStateException("Operation stopped");
        PowerManager p=getSystemService(PowerManager.class);
        if(p!=null&&p.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_MODERATE)
            throw new IllegalStateException("Device is warm. Wait for it to cool, then retry.");
    }
    private void start(String message){busy=true;cancelled.set(false);approval=null;started=System.nanoTime();status.setText(message);refresh();}
    private void end(String message){if(destroyed)return;busy=false;approval=null;status.setText(cancelled.get()?"Stopped. Pending results discarded.":message);refresh();}
    private String elapsed(){return String.format(java.util.Locale.ROOT,"%.1f s",(System.nanoTime()-started)/1e9);}
    private String error(Throwable e){return cancelled.get()?"Stopped. No result was applied.": "Test stopped: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
    private void closeSession(LabSession session){
        if(session!=null){try{session.close();}finally{if(active==session)active=null;}}
    }
    private void runImport(Part part,Uri uri){
        if(busy||approval!=null)return;
        start(part==null?"Removing local model files…":"Copying and checking SHA-256…");
        worker.execute(()->{
            String message;
            try{
                if(part==null){models.clear();message="Local model files removed.";}
                else {
                    try(InputStream in=getContentResolver().openInputStream(uri)){
                        if(in==null)throw new IOException("Cannot open selected file");
                        models.importFile(part,in,this::running);
                    }
                    message="Model file verified and imported.";
                }
            }catch(Exception e){message=error(e);}
            final String result=message;runOnUiThread(()->end(result));
        });
    }
    private LocalVisionModel openModel()throws IOException{
        checkRunning();
        if(!models.ready())throw new IOException("Import both model files");
        return new LocalVisionModel(models.path(Part.MODEL),Part.MODEL.sha,models.path(Part.PROJECTOR),Part.PROJECTOR.sha,
            new LocalGgufModel.Config(2048,2,90000));
    }
    private void beginGrounding(){
        if(busy||approval!=null||!models.ready())return;
        // Rerender the unmodified fixture; its exact bitmap is the input, not labels or button metadata.
        renderScene("");byte[] pixels=rgb(fixture);
        start("Loading vision model and reading two pixel regions…");
        worker.execute(()->{
            LabSession session=null;boolean retain=false;
            try(LocalVisionModel local=openModel()){
                session=new LabSession(pixels,(capture,query)->{
                    checkRunning();String answer=local.read(capture,query);checkRunning();return answer;
                },getFilesDir().toPath().resolve("unused-notes"));
                active=session;checkRunning();
                var proposal=session.propose();checkRunning();
                var review=session.review();
                String outcome=session.outcome().map(Enum::name).orElse("UNKNOWN");
                if(review.isPresent()&&proposal.action().kind()==Kind.CLICK){
                    String ticket=proposal.ticket();
                    String region=review.get().controlId().equals("c1")?"upper":"lower";
                    String result="Model sees OPEN in the "+region+" control. Review the image, then approve or discard.\nInference: "+elapsed()+".";
                    retain=true;
                    LabSession retained=session;
                    runOnUiThread(()->{
                        if(!running()){closeSession(retained);end("Stopped. No action taken.");return;}
                        busy=false;approval=ticket;status.setText(result);refresh();
                    });
                }else{
                    String expected=layout==2?"AMBIGUOUS":layout==3?"NOT_FOUND":"FOUND";
                    String result=(expected.equals(outcome)?"PASS: ":"FAIL / uncertain: ")+"Model result: "+outcome+". No action proposed.\nInference: "+elapsed()+".";
                    runOnUiThread(()->end(result));
                }
            }catch(Exception|LinkageError e){String message=error(e);runOnUiThread(()->end(message));}
            finally{if(!retain)closeSession(session);}
        });
    }
    private void approve(){
        if(busy||approval==null||active==null)return;
        String ticket=approval;LabSession session=active;approval=null;busy=true;refresh();
        worker.execute(()->{
            String message;String selected="";
            try{
                checkRunning();var receipt=session.approve(ticket);
                if(receipt.accepted()){
                    selected=session.chosen();
                    int idx=selected.equals("c1")?0:1;
                    message=CASES[layout][idx].equals("OPEN")?"PASS: selected the correct OPEN control.":"FAIL: selected the wrong control.";
                }else message="Action refused: "+receipt.explanation();
            }catch(Exception e){message=error(e);}
            finally{closeSession(session);}
            String result=message,chosen=selected;
            runOnUiThread(()->{if(!destroyed&&!chosen.isEmpty()&&!cancelled.get())renderScene(chosen);end(result);});
        });
    }
    private Bitmap readBitmap(Uri uri)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot open image");BitmapFactory.decodeStream(in,null,bounds);}
        if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>32768||bounds.outHeight>32768)
            throw new IOException("Unsupported image dimensions");
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        opts.inSampleSize=1;
        while(Math.max(bounds.outWidth,bounds.outHeight)/opts.inSampleSize>1024)opts.inSampleSize*=2;
        Bitmap b;
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot open image");b=BitmapFactory.decodeStream(in,null,opts);}
        if(b==null)throw new IOException("Unsupported image");
        if(Math.max(b.getWidth(),b.getHeight())>1024){
            float scale=1024f/Math.max(b.getWidth(),b.getHeight());
            Bitmap resized=Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*scale)),Math.max(1,Math.round(b.getHeight()*scale)),true);
            if(b!=resized)b.recycle();b=resized;
        }
        return b;
    }
    private void describe(Uri uri){
        if(busy||approval!=null||!models.ready())return;
        start("Reading selected photo locally…");
        worker.execute(()->{
            try{
                checkRunning();Bitmap b=readBitmap(uri);byte[] bytes=rgb(b);
                String id=UUID.randomUUID().toString();
                var frame=new Frame(id,LabSession.APP,false,List.of());
                var capture=new ScreenVision.Capture(id,LabSession.APP,b.getWidth(),b.getHeight(),bytes);
                runOnUiThread(()->{if(running()){preview.setImageBitmap(b);sceneState.setText("User-selected image • read only");}});
                try(LocalVisionModel local=openModel()){
                    var result=new ScreenVision(local).describe(frame,capture);checkRunning();
                    String message="Local model description (may be inaccurate):\n"+result.description()+"\nInference: "+elapsed()+".";
                    runOnUiThread(()->end(message));
                }
            }catch(Exception|LinkageError e){String message=error(e);runOnUiThread(()->end(message));}
        });
    }
    private void cancel(){
        cancelled.set(true);
        LabSession session=active;
        if(session!=null)try{session.stop();}catch(IllegalStateException ignored){}
        if(approval!=null){
            approval=null;busy=true;refresh();
            worker.execute(()->{closeSession(session);runOnUiThread(()->end("Stopped. No action taken."));});
        }else if(busy)status.setText("Stopping. Native inference may take time to finish…");
    }
    @Override protected void onResume(){super.onResume();visible=true;consumePick();}
    @Override protected void onPause(){visible=false;if(busy||approval!=null)cancel();super.onPause();}
    @Override protected void onDestroy(){destroyed=true;cancel();worker.shutdown();super.onDestroy();}
}
