package io.saarthi.brain;

import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/** Local, CPU-only GGUF inference. No server, network calls, shell or cloud fallback. */
public final class LocalGgufModel implements LanguageModel {
    private static final byte[] MAGIC = {'G','G','U','F'};
    private long handle;
    private final int context, threads, timeoutMs;

    public record Config(int contextTokens, int threads, int timeoutMs) {
        public Config {
            if (contextTokens < 256 || contextTokens > 4096 || threads < 1 || threads > 4
                    || timeoutMs < 1000 || timeoutMs > 180000) throw new IllegalArgumentException("Invalid inference resource limits");
        }
        public static Config mobile() { return new Config(2048, 2, 90000); }
    }

    public LocalGgufModel(Path path, String expectedSha256, Config config) throws IOException {
        Path source = path.toRealPath();
        if (!Files.isRegularFile(source)) throw new IOException("Model is not a regular file");
        try (InputStream in=Files.newInputStream(source)) {
            if (!java.util.Arrays.equals(in.readNBytes(4), MAGIC)) throw new IOException("Not a GGUF model");
        }
        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            if (!expectedSha256.matches("[a-fA-F0-9]{64}")) throw new IOException("Invalid model SHA-256");
            try {
                MessageDigest dig=MessageDigest.getInstance("SHA-256");
                try(InputStream in=Files.newInputStream(source)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)dig.update(buf,0,n);}
                if (!hex(dig.digest()).equalsIgnoreCase(expectedSha256)) throw new IOException("Model checksum mismatch");
            } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
        }
        System.loadLibrary("saarthi_inference");
        context=config.contextTokens(); threads=config.threads(); timeoutMs=config.timeoutMs();
        handle=nativeOpen(bytes(source.toString()));
        if(handle==0) throw new IllegalStateException("Native model load failed");
    }
    private static String hex(byte[] value) { StringBuilder out=new StringBuilder(); for(byte b:value)out.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16)); return out.toString(); }
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    @Override public synchronized String generate(Request req) {
        if(handle==0) throw new IllegalStateException("Model closed");
        byte[] result=nativeGenerate(handle, bytes(req.system()), bytes(req.prompt()), req.maxTokens(),
                bytes(req.grammar()), req.chat(), context, threads, timeoutMs);
        if(result==null) throw new IllegalStateException("Native inference returned no result");
        return new String(result, StandardCharsets.UTF_8);
    }
    @Override public synchronized void close(){ if(handle!=0){nativeClose(handle);handle=0;} }
    private static native long nativeOpen(byte[] path);
    private static native byte[] nativeGenerate(long model,byte[] system,byte[] prompt,int maxTokens,
        byte[] grammar,boolean chat,int context,int threads,int timeoutMs);
    private static native void nativeClose(long model);
}
