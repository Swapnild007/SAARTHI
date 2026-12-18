package io.saarthi.adapter;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static io.saarthi.brain.PhoneBrain.*;
import io.saarthi.brain.VisualGrounding.Rect;

/**
 * API 34+ Android implementation. Host must supply an explicitly enabled
 * AccessibilityService and forward events/interrupts; never enables itself.
 * Only one selected app, local window screenshots and typed node actions.
 */
public final class AndroidAccessibilityGateway implements WindowGateway {
    private static final int MAX_TREE_NODES=350, MAX_DEPTH=32;
    private static final long SCREENSHOT_INTERVAL_MS=550, CAPTURE_TIMEOUT_MS=3000;
    private final AccessibilityService service;
    private final String scope;
    private final AtomicLong epoch=new AtomicLong();
    private final AtomicBoolean open=new AtomicBoolean(true);
    private long lastCaptureStarted;
    private record Read(Window snapshot,Map<String,AccessibilityNodeInfo> handles){}
    public AndroidAccessibilityGateway(AccessibilityService service,String selectedPackage){
        this.service=Objects.requireNonNull(service);
        if(restricted(selectedPackage)||service.getPackageName().equals(selectedPackage))
            throw new IllegalArgumentException("Invalid selected app");
        scope=selectedPackage;
    }
    /** Call on every accessibility event; no event text, source or contents retained. */
    public void onAccessibilityEvent(AccessibilityEvent ignored){if(open.get())epoch.incrementAndGet();}
    /** Revoke this session on user stop/interrupt/service disconnect. */
    @Override public void close(){if(open.getAndSet(false))epoch.incrementAndGet();}
    private void check(String pkg){
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Run adapter calls on a worker thread");
        if(!open.get()||!scope.equals(pkg))throw new IllegalStateException("Window access revoked or out of scope");
        var keyguard=(KeyguardManager)service.getSystemService(Context.KEYGUARD_SERVICE);
        var power=(PowerManager)service.getSystemService(Context.POWER_SERVICE);
        if(keyguard==null||power==null||keyguard.isKeyguardLocked()||!power.isInteractive())
            throw new IllegalStateException("Locked or inactive display");
        AccessibilityServiceInfo info=service.getServiceInfo();
        if(info==null||(info.flags&AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)==0||
           (info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)==0||
           (info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT)==0)
            throw new IllegalStateException("Accessibility window and screenshot capabilities required");
        float scale=service.getMagnificationController().getScale();
        if(!Float.isFinite(scale)||Math.abs(scale-1f)>0.001f)throw new IllegalStateException("Magnified viewport not supported");
    }
    private static Rect bounds(android.graphics.Rect r){return new Rect(r.left,r.top,r.right,r.bottom);}
    private static boolean samePackage(CharSequence value,String pkg){return value!=null&&pkg.contentEquals(value);}
    private Read readWindow(String pkg){
        check(pkg);long before=epoch.get();
        List<AccessibilityWindowInfo> windows=service.getWindows();
        if(windows==null||windows.isEmpty())throw new IllegalStateException("No interactive windows");
        AccessibilityWindowInfo selected=null;
        for(var w:windows)if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&w.isActive()&&w.isFocused()&&w.getDisplayId()==Display.DEFAULT_DISPLAY){
            if(selected!=null)throw new IllegalStateException("More than one active application window");
            selected=w;
        }
        if(selected==null)throw new IllegalStateException("Selected app is not the active focused window");
        android.graphics.Rect raw=new android.graphics.Rect();selected.getBoundsInScreen(raw);Rect viewport=bounds(raw);
        if(viewport.width()>8192||viewport.height()>8192||(long)viewport.width()*viewport.height()>8L*1024*1024)
            throw new IllegalStateException("Window exceeds capture budget");
        for(var w:windows)if(w.getId()!=selected.getId()&&w.getDisplayId()==Display.DEFAULT_DISPLAY&&w.getLayer()>=selected.getLayer()){
            android.graphics.Rect other=new android.graphics.Rect();w.getBoundsInScreen(other);
            if(android.graphics.Rect.intersects(raw,other))
                throw new IllegalStateException("Another window obscures selected app; dismiss overlays or keyboard");
        }
        AccessibilityNodeInfo root=selected.getRoot();
        if(root==null||!samePackage(root.getPackageName(),pkg)||root.getWindowId()!=selected.getId())
            throw new IllegalStateException("Active window is outside the selected application");
        var nodes=new ArrayList<Node>();var handles=new HashMap<String,AccessibilityNodeInfo>();int[] count={0};
        collect(root,"0",0,selected.getId(),viewport,nodes,handles,count);
        check(pkg);
        var active=service.getRootInActiveWindow();
        if(active==null||active.getWindowId()!=selected.getId()||!samePackage(active.getPackageName(),pkg)||before!=epoch.get())
            throw new IllegalStateException("Active window changed while reading");
        return new Read(new Window(pkg,selected.getId(),before,viewport,false,nodes),handles);
    }
    private static String str(CharSequence val){return val==null?"":val.toString();}
    private static String identity(AccessibilityNodeInfo n){
        try{
            var md=MessageDigest.getInstance("SHA-256");
            for(String s:List.of(str(n.getUniqueId()),str(n.getClassName()),str(n.getViewIdResourceName()))){
                byte[] b=s.getBytes(StandardCharsets.UTF_8);
                md.update(java.nio.ByteBuffer.allocate(4).putInt(b.length).array());md.update(b);
            }
            StringBuilder out=new StringBuilder();for(byte b:md.digest())out.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));return out.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static boolean supports(AccessibilityNodeInfo n,int id){return n.getActionList().stream().anyMatch(a->a.getId()==id);}
    private Node describe(AccessibilityNodeInfo n,String path,int windowId,Rect viewport){
        if(!samePackage(n.getPackageName(),scope)||n.getWindowId()!=windowId)
            throw new IllegalStateException("Foreign accessibility node");
        // Do not read text from protected/sensitive fields, even if not visible.
        if(n.isPassword()||n.isAccessibilityDataSensitive())throw new IllegalStateException("Protected accessibility data");
        if(!n.isVisibleToUser())return null;
        boolean enabled=n.isEnabled();
        boolean click=enabled&&n.isClickable()&&supports(n,AccessibilityNodeInfo.ACTION_CLICK);
        boolean edit=enabled&&n.isEditable()&&supports(n,AccessibilityNodeInfo.ACTION_SET_TEXT);
        boolean up=enabled&&n.isScrollable()&&supports(n,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId());
        boolean down=enabled&&n.isScrollable()&&supports(n,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId());
        String label=n.isEditable()?str(n.getHintText()):str(n.getText());
        if(label.isBlank())label=str(n.getContentDescription());
        label=label.replaceAll("[\\p{Cntrl}]"," ").strip();
        if(label.length()>160){
            if(click||edit||up||down)throw new IllegalStateException("Actionable label exceeds review budget");
            label=label.substring(0,160);
        }
        if(label.isBlank()&&!click&&!edit&&!up&&!down)return null;
        android.graphics.Rect local=new android.graphics.Rect(),screen=new android.graphics.Rect();
        n.getBoundsInWindow(local);n.getBoundsInScreen(screen);
        if(local.isEmpty()||local.left<0||local.top<0||local.right>viewport.width()||local.bottom>viewport.height()||
            screen.left!=viewport.left()+local.left||screen.top!=viewport.top()+local.top||
            screen.right!=viewport.left()+local.right||screen.bottom!=viewport.top()+local.bottom)
            throw new IllegalStateException("Node bounds do not map exactly to selected window");
        return new Node(path,identity(n),label,bounds(local),click,edit,up,down,false);
    }
    private void collect(AccessibilityNodeInfo n,String path,int depth,int win,Rect viewport,
            List<Node> nodes,Map<String,AccessibilityNodeInfo> handles,int[] count){
        if(n==null||depth>MAX_DEPTH||++count[0]>MAX_TREE_NODES||n.getChildCount()>MAX_TREE_NODES)
            throw new IllegalStateException("Incomplete or excessive accessibility tree");
        Node observed=describe(n,path,win,viewport);
        if(observed!=null){if(nodes.size()>=80)throw new IllegalStateException("Control budget exceeded");nodes.add(observed);handles.put(path,n);}
        for(int i=0;i<n.getChildCount();i++)collect(n.getChild(i),path+"/"+i,depth+1,win,viewport,nodes,handles,count);
    }
    @Override public Window inspect(String packageName){return readWindow(packageName).snapshot();}
    @Override public synchronized Pixels capture(Window expected){
        Objects.requireNonNull(expected);check(expected.packageName());
        long wait=SCREENSHOT_INTERVAL_MS-(SystemClock.uptimeMillis()-lastCaptureStarted);
        if(wait>0)try{Thread.sleep(wait);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Screenshot interrupted");}
        if(!inspect(scope).equals(expected))throw new IllegalStateException("Window changed before screenshot");
        long started=SystemClock.uptimeMillis();lastCaptureStarted=started;
        var promise=new CompletableFuture<Pixels>();
        try{
            // A window screenshot, never a display-wide or secure-window fallback.
            service.takeScreenshotOfWindow(expected.windowId(),Runnable::run,new AccessibilityService.TakeScreenshotCallback(){
                @Override public void onFailure(int errorCode){promise.completeExceptionally(new IllegalStateException("Android denied window screenshot ("+errorCode+")"));}
                @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                    try(HardwareBuffer buffer=result.getHardwareBuffer()){
                        if(promise.isDone())return;
                        if(!open.get()||epoch.get()!=expected.epoch()||result.getTimestamp()<started||
                           result.getTimestamp()>SystemClock.uptimeMillis())throw new IllegalStateException("Late or stale screenshot");
                        promise.complete(toPixels(buffer,result,expected));
                    }catch(RuntimeException e){promise.completeExceptionally(new IllegalStateException("Screenshot pixels unavailable"));}
                }
            });
            Pixels pixels=promise.get(CAPTURE_TIMEOUT_MS,TimeUnit.MILLISECONDS);
            if(!inspect(scope).equals(expected))throw new IllegalStateException("Window changed after screenshot");
            return pixels;
        }catch(TimeoutException e){promise.cancel(false);throw new IllegalStateException("Window screenshot timed out");}
        catch(InterruptedException e){promise.cancel(false);Thread.currentThread().interrupt();throw new IllegalStateException("Window screenshot interrupted");}
        catch(ExecutionException e){throw new IllegalStateException("Window screenshot refused or stale");}
        catch(RuntimeException e){promise.cancel(false);throw e;}
    }
    private static Pixels toPixels(HardwareBuffer buffer,AccessibilityService.ScreenshotResult result,Window expected){
        if(buffer.getWidth()!=expected.viewport().width()||buffer.getHeight()!=expected.viewport().height())
            throw new IllegalStateException("Screenshot extent differs from window geometry");
        Bitmap hardware=null,software=null,scaled=null;
        try{
            hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
            if(hardware==null)throw new IllegalStateException("Hardware screenshot unavailable");
            software=hardware.copy(Bitmap.Config.ARGB_8888,false);
            if(software==null)throw new IllegalStateException("Screenshot conversion denied");
            int ow=software.getWidth(),oh=software.getHeight();
            double factor=Math.min(1.0,1024.0/Math.max(ow,oh));
            int w=Math.max(1,(int)Math.floor(ow*factor)),h=Math.max(1,(int)Math.floor(oh*factor));
            scaled=w==ow&&h==oh?software:Bitmap.createScaledBitmap(software,w,h,true);
            int[] argb=new int[w*h];scaled.getPixels(argb,0,w,0,0,w,h);
            byte[] rgb=new byte[w*h*3];int i=0;
            for(int pixel:argb){rgb[i++]=(byte)(pixel>>16);rgb[i++]=(byte)(pixel>>8);rgb[i++]=(byte)pixel;}
            return new Pixels(ow,oh,w,h,rgb);
        }finally{
            if(scaled!=null&&scaled!=software)scaled.recycle();
            if(software!=null)software.recycle();
            if(hardware!=null)hardware.recycle();
        }
    }
    @Override public Receipt dispatch(Window expected,Node target,Action action){
        Objects.requireNonNull(target);Objects.requireNonNull(action);check(expected.packageName());
        Read latest=readWindow(scope);
        if(!latest.snapshot().equals(expected)||!target.safe()||!expected.nodes().contains(target))
            return new Receipt(false,"Window or target changed");
        AccessibilityNodeInfo n=latest.handles().get(target.key());
        if(n==null||!n.refresh()||!target.equals(describe(n,target.key(),expected.windowId(),expected.viewport())))
            return new Receipt(false,"Target no longer matches");
        int androidAction;Bundle arguments=null;
        switch(action.kind()){
            case CLICK->{if(!target.click())return new Receipt(false,"Click not advertised");androidAction=AccessibilityNodeInfo.ACTION_CLICK;}
            case TYPE->{if(!target.edit()||action.text().isBlank())return new Receipt(false,"Text replacement not advertised");
                androidAction=AccessibilityNodeInfo.ACTION_SET_TEXT;arguments=new Bundle();arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,action.text());}
            case SCROLL_UP->{if(!target.up())return new Receipt(false,"Upward scroll not advertised");androidAction=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.getId();}
            case SCROLL_DOWN->{if(!target.down())return new Receipt(false,"Downward scroll not advertised");androidAction=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.getId();}
            default->{return new Receipt(false,"Only typed local node actions permitted");}
        }
        check(scope);
        var active=service.getRootInActiveWindow();
        if(active==null||active.getWindowId()!=expected.windowId()||!samePackage(active.getPackageName(),scope)||epoch.get()!=expected.epoch())
            return new Receipt(false,"Window changed immediately before dispatch");
        // Android does not expose an atomic screenshot-plus-action transaction. The final
        // epoch/root/node checks reduce the race but cannot eliminate cross-process UI changes.
        try{
            boolean ok=arguments==null?n.performAction(androidAction):n.performAction(androidAction,arguments);
            return new Receipt(ok,ok?"Android accepted typed action; verify outcome":"Android refused typed action");
        }finally{epoch.incrementAndGet();}
    }
}
