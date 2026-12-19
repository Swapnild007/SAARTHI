package io.saarthi.adapter;

import java.util.*;
import io.saarthi.brain.PhoneBrain;
import io.saarthi.brain.ScreenVision;
import io.saarthi.brain.VisualGrounding.Rect;

/** Trusted, local OS boundary. No screen streams, network endpoints, or arbitrary commands. */
public interface WindowGateway extends AutoCloseable {
    record Node(String key,String identity,String label,Rect area,boolean click,boolean edit,
                boolean up,boolean down,boolean sensitive){
        public Node{
            if(key==null||!key.matches("0(?:/[0-9]{1,4}){0,35}")||identity==null||identity.length()>500||
                label==null||label.length()>160||area==null)throw new IllegalArgumentException("Invalid observed node");
        }
        public boolean safe(){return !sensitive&&!PhoneBrain.sensitive(label);}
    }
    record Window(String packageName,int windowId,long epoch,Rect viewport,boolean protectedWindow,List<Node> nodes){
        public Window{
            if(PhoneBrain.restricted(packageName)||windowId<0||epoch<0||viewport==null||nodes==null||nodes.size()>80)
                throw new IllegalArgumentException("Invalid window observation");
            nodes=List.copyOf(nodes);Set<String> keys=new HashSet<>();
            for(Node n:nodes)if(!keys.add(n.key())||!n.area().inside(viewport.width(),viewport.height()))
                throw new IllegalArgumentException("Incomplete or invalid node geometry");
        }
    }
    record Pixels(int originalWidth,int originalHeight,int width,int height,byte[] rgb){
        public Pixels{
            if(originalWidth<1||originalHeight<1||originalWidth>8192||originalHeight>8192||
                (long)originalWidth*originalHeight>8L*1024*1024||width<1||height<1||width>ScreenVision.MAX_EDGE||
                height>ScreenVision.MAX_EDGE||width>originalWidth||height>originalHeight||
                rgb==null||rgb.length!=(long)width*height*3)throw new IllegalArgumentException("Invalid window pixels");
            rgb=rgb.clone();
        }
        @Override public byte[] rgb(){return rgb.clone();}
    }
    /** Only the active, selected, unobscured application window. */
    Window inspect(String packageName);
    /** Window-specific screenshot; deny protected windows and do not fall back. */
    Pixels capture(Window expected);
    /** Re-read exact window/epoch and refresh the original node before dispatch. */
    PhoneBrain.Receipt dispatch(Window expected,Node target,PhoneBrain.Action action);
    @Override void close();
}
