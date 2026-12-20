package io.saarthi.operator;

import java.util.*;
import java.util.regex.*;
import io.saarthi.brain.PhoneBrain;

/** Bounded, deterministic command grammar. This is not a general language model. */
final class Commands {
    static final String APP="io.saarthi.operator";
    static final int MAX_BODY=4000;
    record AppTarget(String label,String pkg,String activity) {
        AppTarget {
            if(label==null||label.isBlank()||label.length()>120||label.codePoints().anyMatch(Character::isISOControl)
                ||PhoneBrain.restricted(pkg)||APP.equals(pkg)||(APP+".preview").equals(pkg)||"io.saarthi.unified.preview".equals(pkg)
                ||activity==null||!activity.matches("[A-Za-z0-9_.$]+")||activity.length()>240)
                throw new IllegalArgumentException("Invalid launch target");
        }
        String pickerLabel(){return label+" ["+pkg+"/"+activity+"]";}
    }
    enum Kind { OPEN_APP, NOTE_EDITOR, CALENDAR_DRAFT, TEXT_FILE }
    record Command(Kind kind,AppTarget app,String title,String body) {
        Command {
            Objects.requireNonNull(kind);title=title==null?"":title;body=body==null?"":body;
            if(kind==Kind.OPEN_APP){
                Objects.requireNonNull(app);
                if(!title.isEmpty()||!body.isEmpty())throw new IllegalArgumentException("Open app takes no content");
            }else if(app!=null)throw new IllegalArgumentException("Only launch commands have an app");
            switch(kind){
                case NOTE_EDITOR -> {if(!title.isEmpty()||!body.isEmpty())throw new IllegalArgumentException("Note editor takes no content");}
                case CALENDAR_DRAFT -> {
                    if(title.isBlank()||title.length()>160||title.codePoints().anyMatch(Character::isISOControl)||!body.isEmpty())
                        throw new IllegalArgumentException("Invalid calendar title");
                }
                case TEXT_FILE -> {
                    if(!title.matches("[A-Za-z0-9][A-Za-z0-9_. -]{0,59}\\.txt")||title.contains("..")
                        ||body.isBlank()||body.length()>MAX_BODY||body.indexOf(0)>=0)
                        throw new IllegalArgumentException("Use a plain .txt filename and nonempty text (max 4000 characters)");
                }
                default -> {}
            }
        }
        String summary(){return switch(kind){
            case OPEN_APP -> "Open "+app.pickerLabel();
            case NOTE_EDITOR -> "Open an Android-compatible note editor";
            case CALENDAR_DRAFT -> "Open calendar event editor";
            case TEXT_FILE -> "Create a text document";
        };}
        String review(){return switch(kind){
            case OPEN_APP -> summary()+"\nOnly the app's launcher will be opened. SAARTHI cannot read or operate its screen.";
            case NOTE_EDITOR -> summary()+"\nYou will create and save the note yourself in the editor.";
            case CALENDAR_DRAFT -> summary()+"\nTitle: "+title+"\nYou choose date, time and Save in the calendar. No event is saved automatically.";
            case TEXT_FILE -> summary()+"\nFilename: "+title+"\nExact file contents:\n"+body+"\nChoose a new document in Android's picker; cancel if asked to replace an existing file. SAARTHI writes only this text to that chosen document.";
        };}
        String guide(){return switch(kind){
            case OPEN_APP -> "Open "+app.label()+" yourself from the launcher, then return here.";
            case NOTE_EDITOR -> "Open a notes app yourself and create the desired note.";
            case CALENDAR_DRAFT -> "Open your calendar and create a draft titled: "+title;
            case TEXT_FILE -> "Use a text editor or file manager to create "+title+" with the reviewed content.";
        };}
    }
    private static final Pattern FILE=Pattern.compile("(?is)^(?:create|write) (?:a )?text file (?:named )?([A-Za-z0-9][A-Za-z0-9_. -]{0,59}\\.txt)(?:\\s*:\\s*|\\s+containing\\s+)(.+)$");
    private static final Pattern EVENT=Pattern.compile("(?is)^draft (?:a )?calendar event\\s*:\\s*(.+)$");
    static Command parse(String input,List<AppTarget> installed){
        if(input==null||input.isBlank()||input.length()>MAX_BODY+100)throw new IllegalArgumentException("Enter one supported task");
        String text=input.strip(),lower=text.toLowerCase(Locale.ROOT);
        Matcher f=FILE.matcher(text);
        if(f.matches())return new Command(Kind.TEXT_FILE,null,f.group(1),f.group(2));
        Matcher ev=EVENT.matcher(text);
        if(ev.matches())return new Command(Kind.CALENDAR_DRAFT,null,ev.group(1),"");
        if(lower.equals("open note editor"))return new Command(Kind.NOTE_EDITOR,null,"","");
        if(lower.startsWith("open ")){
            String query=text.substring(5).strip();
            var matches=installed.stream().filter(a->a.label().equalsIgnoreCase(query)||a.pickerLabel().equalsIgnoreCase(query)).distinct().toList();
            if(matches.size()!=1)throw new IllegalArgumentException(matches.isEmpty()?"No matching app. Select an installed app from the list.":"Multiple matching apps. Select the exact app from the list.");
            return new Command(Kind.OPEN_APP,matches.get(0),"","");
        }
        throw new IllegalArgumentException("Unsupported task. Try Open Calculator, Open note editor, Draft calendar event: Review, or Create text file test.txt: Hello");
    }
}
