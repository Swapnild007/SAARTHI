package io.saarthi.brain;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Opt-in local memory. Only explicit user notes, not screenshots, passwords, prompts, or action traces. */
public final class NoteMemory {
    private final Path file;
    public NoteMemory(Path file){this.file=file.toAbsolutePath().normalize();}
    public synchronized List<String> read() throws IOException{
        if(!Files.exists(file)) return List.of();
        if(Files.size(file)>65536)throw new IOException("Memory file too large");
        List<String> result=new ArrayList<>();
        for(String line:Files.readAllLines(file,StandardCharsets.UTF_8)){
            if(result.size()>=50)throw new IOException("Too many stored notes");
            try{String note=new String(Base64.getDecoder().decode(line),StandardCharsets.UTF_8);
                if(note.isBlank()||note.length()>600)throw new IOException("Invalid note");result.add(note);
            }catch(IllegalArgumentException e){throw new IOException("Invalid memory file",e);}
        }
        return List.copyOf(result);
    }
    public synchronized void remember(String note)throws IOException{
        if(note==null||note.isBlank()||note.length()>600)throw new IllegalArgumentException("Note length");
        List<String> notes=new ArrayList<>(read());
        if(notes.size()>=50)throw new IOException("Memory full; clear or remove notes first");
        notes.add(note);write(notes);
    }
    public synchronized List<String> search(String query)throws IOException{
        if(query==null||query.isBlank())return List.of();
        String q=query.toLowerCase(Locale.ROOT);
        return read().stream().filter(n->n.toLowerCase(Locale.ROOT).contains(q)).limit(5).toList();
    }
    public synchronized void clear()throws IOException{Files.deleteIfExists(file);}
    private void write(List<String> notes)throws IOException{
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),".notes-",".tmp");
        try{
            List<String> encoded=notes.stream().map(n->Base64.getEncoder().encodeToString(n.getBytes(StandardCharsets.UTF_8))).toList();
            Files.write(tmp,encoded,StandardCharsets.UTF_8);
            try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
