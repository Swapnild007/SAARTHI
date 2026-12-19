package io.saarthi.brain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;

/** CPU-only local multimodal GGUF + matching projector. Never captures a screen or executes an action. */
public final class LocalVisionModel implements ScreenVision.Model {
    private long handle;
    private final LocalGgufModel.Config config;
    public LocalVisionModel(Path model,String modelSha,Path projector,String projectorSha,LocalGgufModel.Config config)throws IOException{
        this.config=Objects.requireNonNull(config);
        Path text=verify(model,modelSha), vision=verify(projector,projectorSha);
        if(text.equals(vision))throw new IOException("Model and projector must be distinct files");
        System.loadLibrary("saarthi_inference");
        handle=nativeOpen(bytes(text.toString()),bytes(vision.toString()),config.threads());
        if(handle==0)throw new IllegalStateException("Cannot load local vision model");
    }
    private static Path verify(Path source,String expected)throws IOException{
        if(expected==null||!expected.matches("[a-fA-F0-9]{64}"))throw new IOException("Vision model SHA-256 is required");
        Path path=source.toRealPath();
        if(!Files.isRegularFile(path))throw new IOException("Vision model is not a regular file");
        try(InputStream in=Files.newInputStream(path)){
            var header=in.readNBytes(4);
            if(!Arrays.equals(header,new byte[]{'G','G','U','F'}))throw new IOException("Not a GGUF file");
            var digest=MessageDigest.getInstance("SHA-256");digest.update(header);
            byte[] buffer=new byte[65536];int count;while((count=in.read(buffer))!=-1)digest.update(buffer,0,count);
            StringBuilder hex=new StringBuilder(64);
            for(byte b:digest.digest())hex.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
            if(!hex.toString().equalsIgnoreCase(expected))throw new IOException("Vision model checksum mismatch");
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        return path;
    }
    private static byte[] bytes(String str){return str.getBytes(StandardCharsets.UTF_8);}
    @Override public synchronized String read(ScreenVision.Capture capture,ScreenVision.Query query){
        if(handle==0)throw new IllegalStateException("Vision model closed");
        byte[] result=nativeRead(handle,capture.rgb(),capture.width(),capture.height(),bytes(query.question()),
                bytes(query.grammar()),query.maxTokens(),config.contextTokens(),config.threads(),config.timeoutMs());
        if(result==null)throw new IllegalStateException("Local vision returned no result");
        return new String(result,StandardCharsets.UTF_8);
    }
    @Override public synchronized void close(){if(handle!=0){nativeClose(handle);handle=0;}}
    private static native long nativeOpen(byte[] model,byte[] projector,int threads);
    private static native byte[] nativeRead(long handle,byte[] rgb,int width,int height,byte[] question,byte[] grammar,
                                          int maxTokens,int context,int threads,int timeout);
    private static native void nativeClose(long handle);
}
