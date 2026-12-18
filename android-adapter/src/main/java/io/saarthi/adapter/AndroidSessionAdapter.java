package io.saarthi.adapter;

import io.saarthi.brain.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static io.saarthi.brain.PhoneBrain.*;
import static io.saarthi.brain.VisualGrounding.*;

/** Single explicitly selected app. A complete pixel snapshot is mandatory for every read/dispatch. */
public final class AndroidSessionAdapter implements SkyDiveEngine.GroundedPlatform,AutoCloseable {
    private final String scope;
    private final WindowGateway gateway;
    private final AtomicBoolean open=new AtomicBoolean(true);
    private long dispatchRevision;
    private record Observation(WindowGateway.Window window,Frame frame,ScreenVision.Capture capture,ControlMap map){}
    public AndroidSessionAdapter(String selectedPackage,WindowGateway gateway){
        if(PhoneBrain.restricted(selectedPackage))throw new IllegalArgumentException("Selected application is restricted");
        scope=selectedPackage;this.gateway=Objects.requireNonNull(gateway);
    }
    private void checkOpen(String pkg){
        if(!open.get()||!scope.equals(pkg))throw new IllegalStateException("Selected app session is closed or out of scope");
    }
    private void checkWindow(WindowGateway.Window w){
        if(w==null||!scope.equals(w.packageName())||w.protectedWindow())throw new IllegalStateException("Protected or foreign window");
        if(w.nodes().stream().anyMatch(WindowGateway.Node::sensitive))
            throw new IllegalStateException("Sensitive accessibility data is present");
    }
    private static String hex(byte[] bits){StringBuilder s=new StringBuilder();for(byte b:bits)s.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));return s.toString();}
    private static void rect(DataOutputStream out,Rect r)throws IOException{
        out.writeInt(r.left());out.writeInt(r.top());out.writeInt(r.right());out.writeInt(r.bottom());
    }
    /** Epoch is checked during each capture and dispatch, not part of stable content identity after a review UI closes. */
    private String revision(WindowGateway.Window w,String pixelDigest){
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),md))){
                out.writeUTF(scope);out.writeInt(w.windowId());out.writeLong(dispatchRevision);rect(out,w.viewport());
                out.writeUTF(pixelDigest);out.writeInt(w.nodes().size());
                for(var n:w.nodes()){
                    out.writeUTF(n.key());out.writeUTF(n.identity());out.writeUTF(n.label());rect(out,n.area());
                    out.writeBoolean(n.click());out.writeBoolean(n.edit());out.writeBoolean(n.up());out.writeBoolean(n.down());out.writeBoolean(n.sensitive());
                }
            }
            return "android-"+hex(md.digest());
        }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException("Cannot validate observation identity",e);}
    }
    /** Scale window-local coordinates into the actual bounded screenshot, conservatively outward. */
    static Rect scale(Rect area,WindowGateway.Pixels pixels){
        int l=(int)((long)area.left()*pixels.width()/pixels.originalWidth());
        int t=(int)((long)area.top()*pixels.height()/pixels.originalHeight());
        int r=(int)(((long)area.right()*pixels.width()+pixels.originalWidth()-1)/pixels.originalWidth());
        int b=(int)(((long)area.bottom()*pixels.height()+pixels.originalHeight()-1)/pixels.originalHeight());
        return new Rect(l,t,r,b);
    }
    private Observation read(String pkg){
        checkOpen(pkg);
        var first=gateway.inspect(scope);checkWindow(first);
        var pixels=gateway.capture(first);
        if(pixels==null||pixels.originalWidth()!=first.viewport().width()||pixels.originalHeight()!=first.viewport().height())
            throw new IllegalStateException("Window screenshot dimensions do not match observed geometry");
        var after=gateway.inspect(scope);checkWindow(after);checkOpen(pkg);
        if(!first.equals(after))throw new IllegalStateException("Window changed during screenshot acquisition");
        var hashInput=new ScreenVision.Capture("digest",scope,pixels.width(),pixels.height(),pixels.rgb());
        String id=revision(first,hashInput.digest());
        var capture=new ScreenVision.Capture(id,scope,pixels.width(),pixels.height(),pixels.rgb());
        List<Control> controls=new ArrayList<>();List<ControlBound> bounds=new ArrayList<>();
        int i=0;for(var n:first.nodes()){
            String control="c"+(++i);
            controls.add(new Control(control,n.label(),n.click(),n.edit(),n.up()||n.down(),!n.safe()));
            bounds.add(new ControlBound(control,scale(n.area(),pixels)));
        }
        Frame frame=new Frame(id,scope,false,controls);
        return new Observation(first,frame,capture,ControlMap.from(frame,capture,bounds));
    }
    @Override public synchronized Frame observe(String packageName){return read(packageName).frame();}
    @Override public synchronized SkyDiveEngine.GroundedObservation observeGrounding(String packageName){
        var o=read(packageName);return new SkyDiveEngine.GroundedObservation(o.frame(),o.capture(),o.map());
    }
    private Receipt dispatch(Action action,Frame expected,Review review){
        checkOpen(scope);
        Objects.requireNonNull(action);Objects.requireNonNull(expected);
        if(action.kind()!=Kind.CLICK&&action.kind()!=Kind.TYPE&&action.kind()!=Kind.SCROLL_UP&&action.kind()!=Kind.SCROLL_DOWN)
            return new Receipt(false,"Unsupported local action");
        var current=read(scope);
        if(!expected.equals(current.frame()))return new Receipt(false,"Screen changed; fresh plan required");
        if(review!=null&&(!action.id().equals(review.controlId())||
                !review.matches(current.frame(),current.capture(),current.map())))
            return new Receipt(false,"Visual evidence changed; nothing dispatched");
        Control target=current.frame().find(action.id());
        if(target==null||!target.safe())return new Receipt(false,"Missing or restricted control");
        int index=Integer.parseInt(action.id().substring(1))-1;
        WindowGateway.Node node=current.window().nodes().get(index);
        boolean supported=switch(action.kind()){
            case CLICK->node.click();
            case TYPE->node.edit()&&!action.text().isBlank();
            case SCROLL_UP->node.up();
            case SCROLL_DOWN->node.down();
            default->false;
        };
        if(!supported||!node.safe())return new Receipt(false,"Unsupported or restricted control");
        checkOpen(scope);
        dispatchRevision++; // invalidate observation even if OS refuses or outcome is uncertain.
        return Objects.requireNonNull(gateway.dispatch(current.window(),node,action));
    }
    @Override public synchronized Receipt execute(Action action,Frame expected){return dispatch(action,expected,null);}
    @Override public synchronized Receipt executeGrounded(Action action,Frame expected,Review evidence){
        return dispatch(action,expected,Objects.requireNonNull(evidence));
    }
    @Override public void close(){if(open.getAndSet(false))gateway.close();}
}
