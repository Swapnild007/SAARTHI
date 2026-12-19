package io.saarthi.operator;

import java.io.*;
import java.nio.file.*;

public final class OfflineTextContractTest {
    private static int checks;
    private static void check(boolean result)throws IOException{
        checks++;if(!result)throw new IOException("Check "+checks+" failed.");
    }
    private static void rejects(Throwing call)throws IOException{
        try{call.run();}catch(IOException|IllegalArgumentException expected){checks++;return;}
        throw new IOException("Operation should have failed.");
    }
    private interface Throwing{void run()throws IOException;}
    public static void main(String[] args)throws Exception{
        var request=OfflineText.request("  Explain fractions. ");
        check(request.chat());check(request.maxTokens()==128);check(request.grammar().isEmpty());
        check(request.prompt().equals("Explain fractions."));
        rejects(()->OfflineText.request("  "));rejects(()->OfflineText.request("x".repeat(1001)));
        Path dir=Files.createTempDirectory("saarthi-text-test");
        try{
            Path file=dir.resolve(OfflineText.MODEL_NAME);
            byte[] fixture={'G','G','U','F','x'};
            String sha=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(fixture));
            var text=new OfflineText(dir);
            check(!text.ready());
            rejects(()->text.importModel(new ByteArrayInputStream(fixture),()->true));
            check(!text.ready());
            OfflineText.copyVerified(new ByteArrayInputStream(fixture),file,sha,5,()->true);
            check(text.ready());
            rejects(()->OfflineText.copyVerified(new ByteArrayInputStream(fixture),file,sha,4,()->true));
            rejects(()->OfflineText.copyVerified(new ByteArrayInputStream(fixture),file,sha,5,()->false));
            rejects(()->OfflineText.copyVerified(new ByteArrayInputStream(new byte[]{0,0,0,0}),file,sha,5,()->true));
            check(java.util.Arrays.equals(Files.readAllBytes(file),fixture));
            try(var children=Files.list(dir)){check(children.count()==1);}
            text.remove();check(!text.ready());
        }finally{
            try(var children=Files.list(dir)){for(Path child:children.toList())Files.deleteIfExists(child);}
            Files.deleteIfExists(dir);
        }
        System.out.println("Offline text contracts passed: "+checks);
    }
}
