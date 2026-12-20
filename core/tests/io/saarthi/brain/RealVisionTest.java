package io.saarthi.brain;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import static io.saarthi.brain.PhoneBrain.*;

/** No accessibility labels, OCR library or image filenames are passed to the vision model. */
public final class RealVisionTest {
    private static final String APP="com.example.visualtest";
    private static final int W=448,H=448;
    private static ScreenVision.Capture render(String id,Color color,String word){
        var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(244,246,248));g.fillRect(0,0,W,H);
        g.setColor(new Color(36,42,50));g.fillRect(0,0,W,68);
        g.setFont(new Font("SansSerif",Font.BOLD,27));g.setColor(Color.WHITE);g.drawString("Notes",24,43);
        g.setColor(Color.WHITE);g.fillRoundRect(24,96,400,310,20,20);
        g.setColor(color);g.fillRoundRect(43,163,362,166,22,22);
        g.setColor(Color.WHITE);g.setFont(new Font("SansSerif",Font.BOLD,70));
        var metric=g.getFontMetrics();g.drawString(word,(W-metric.stringWidth(word))/2,267);
        g.dispose();
        byte[] rgb=new byte[W*H*3];
        int i=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int pixel=image.getRGB(x,y);rgb[i++]=(byte)(pixel>>16);rgb[i++]=(byte)(pixel>>8);rgb[i++]=(byte)pixel;
        }
        return new ScreenVision.Capture(id,APP,W,H,rgb);
    }
    private static void expect(ScreenVision model,ScreenVision.Capture capture,ScreenVision.Query query,String expected){
        var frame=new Frame(capture.frameId(),APP,false,List.of());
        String answer=model.ask(frame,capture,query);
        System.out.println("Pixel-only benchmark: "+capture.frameId()+" -> "+answer+" (expected "+expected+")");
        if(!expected.equals(answer))throw new AssertionError("Incorrect visual answer: "+answer+" expected "+expected);
    }
    public static void main(String[] args)throws Exception{
        if(args.length!=4)throw new IllegalArgumentException("model model-sha projector projector-sha");
        try(var local=new LocalVisionModel(Path.of(args[0]),args[1],Path.of(args[2]),args[3],new LocalGgufModel.Config(2048,2,150000))){
            var model=new ScreenVision(local);
            var color=new ScreenVision.Query("What color is the large central button? Answer red or blue.",
                    "root ::= \"red\" | \"blue\"",8);
            var text=new ScreenVision.Query("Read the word in large white letters on the center button. Answer OPEN or CLOSE.",
                    "root ::= \"OPEN\" | \"CLOSE\"",8);
            // Same prompts; the answer must change when pixels change. Frame IDs carry no answer.
            var a=render("sample-01",new Color(220,25,30),"OPEN");
            var b=render("sample-02",new Color(24,80,219),"CLOSE");
            expect(model,a,color,"red");expect(model,b,color,"blue");
            expect(model,a,text,"OPEN");expect(model,b,text,"CLOSE");
            var c=render("sample-03",new Color(220,25,30),"CLOSE");
            var d=render("sample-04",new Color(24,80,219),"OPEN");
            expect(model,c,text,"CLOSE");expect(model,d,text,"OPEN");
            var description=model.describe(new Frame(a.frameId(),APP,false,List.of()),a);
            System.out.println("Pixel-only free description: "+description.description().replaceAll("[\\p{Cntrl}]"," "));
            System.out.println("Real vision benchmark: 6/6 contrastive answers passed; generated UI pixels only, not a physical device");
        }
    }
}
