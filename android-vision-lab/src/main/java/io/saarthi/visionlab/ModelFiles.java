package io.saarthi.visionlab;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Import exactly the already benchmarked model files; no URL loading or executable downloads. */
final class ModelFiles {
    enum Part {
        MODEL("smolvlm.gguf",436806912L,"9d4612de6a42214499e301494a3ecc2be0abdd9de44e663bda63f1152fad1bf4"),
        PROJECTOR("smolvlm-mmproj.gguf",199468800L,"4b2fca922e549e9b9608f4ba56f93565dd5220e935ba5570a2a864a0fcc988a6");
        final String name; final long length; final String sha;
        Part(String name,long length,String sha){this.name=name;this.length=length;this.sha=sha;}
    }
    private final Path directory;
    ModelFiles(Path directory){this.directory=directory;}
    Path path(Part part){return directory.resolve(part.name);}
    boolean present(Part part){try{return Files.isRegularFile(path(part))&&Files.size(path(part))==part.length;}catch(IOException e){return false;}}
    boolean ready(){return present(Part.MODEL)&&present(Part.PROJECTOR);}
    void importFile(Part part,InputStream source,BooleanSupplier active)throws IOException{
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,"import-",".partial");
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(InputStream in=source;OutputStream out=Files.newOutputStream(temp)){
                byte[] header=in.readNBytes(4);
                if(!Arrays.equals(header,new byte[]{'G','G','U','F'}))throw new IOException("Not a GGUF file");
                out.write(header);digest.update(header);
                long total=4;byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1){
                    if(!active.getAsBoolean())throw new IOException("Import cancelled");
                    total+=n;if(total>part.length)throw new IOException("Wrong model size");
                    out.write(buf,0,n);digest.update(buf,0,n);
                }
                if(total!=part.length||!hex(digest.digest()).equals(part.sha))throw new IOException("Wrong model or checksum");
            }
            if(!active.getAsBoolean())throw new IOException("Import cancelled");
            Files.move(temp,path(part),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable",e);}
        finally{Files.deleteIfExists(temp);}
    }
    void clear()throws IOException{for(Part part:Part.values())Files.deleteIfExists(path(part));}
    private static String hex(byte[] data){StringBuilder b=new StringBuilder();for(byte x:data)b.append(Character.forDigit((x>>>4)&15,16)).append(Character.forDigit(x&15,16));return b.toString();}
}
