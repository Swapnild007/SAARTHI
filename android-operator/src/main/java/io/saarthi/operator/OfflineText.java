package io.saarthi.operator;

import io.saarthi.brain.LanguageModel;
import io.saarthi.brain.LocalGgufModel;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.function.BooleanSupplier;

/** The answer path can produce only text. It never receives an Android action gateway. */
final class OfflineText {
    static final String MODEL_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf";
    static final String MODEL_SHA = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db";
    static final int MAX_QUESTION = 1000;
    private static final byte[] GGUF = {'G','G','U','F'};
    private final Path file;

    OfflineText(Path directory){file=directory.resolve(MODEL_NAME);}
    boolean ready(){return Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS);}
    void importModel(InputStream in,BooleanSupplier active)throws IOException{
        try(in){copyVerified(in,file,MODEL_SHA,520_000_000L,active);}
    }
    void remove()throws IOException{Files.deleteIfExists(file);}
    String ask(String question)throws IOException{
        var request=request(question);
        // The app-private file was checksum-verified during import. Do not re-read 491 MB for every question.
        try(var model=new LocalGgufModel(file,null,new LocalGgufModel.Config(1536,2,45000))){
            String answer=model.generate(request).strip();
            if(answer.isEmpty())throw new IOException("The model returned no text.");
            return answer;
        }
    }
    static LanguageModel.Request request(String question){
        if(question==null||question.isBlank()||question.length()>MAX_QUESTION)
            throw new IllegalArgumentException("Enter a question up to 1,000 characters.");
        return new LanguageModel.Request("You are SAARTHI. Give a concise, honest answer. You cannot run apps, tools, or web searches.",
            question.strip(),128,"",true);
    }
    private static String hex(byte[] bytes){
        var result=new StringBuilder(bytes.length*2);
        for(byte b:bytes)result.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
        return result.toString();
    }
    static void copyVerified(InputStream in,Path target,String sha,long limit,BooleanSupplier active)throws IOException{
        Files.createDirectories(target.getParent());
        Path temporary=Files.createTempFile(target.getParent(),"text-model-",".partial");
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=Files.newOutputStream(temporary)){
                byte[] header=in.readNBytes(GGUF.length);
                if(!java.util.Arrays.equals(GGUF,header))throw new IOException("This is not a GGUF model.");
                out.write(header);digest.update(header);
                long size=header.length;byte[] buf=new byte[65536];int count;
                while(active.getAsBoolean()&&(count=in.read(buf))!=-1){
                    size+=count;
                    if(size>limit)throw new IOException("This model is larger than the supported file.");
                    out.write(buf,0,count);digest.update(buf,0,count);
                }
            }
            if(!active.getAsBoolean())throw new InterruptedIOException("Model import cancelled.");
            if(!hex(digest.digest()).equals(sha))
                throw new IOException("This file does not match the supported Qwen model.");
            if(!active.getAsBoolean())throw new InterruptedIOException("Model import cancelled.");
            Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(NoSuchAlgorithmException e){throw new IOException("Model verification unavailable.",e);}
        finally{Files.deleteIfExists(temporary);}
    }
}
