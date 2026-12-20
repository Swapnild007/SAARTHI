package io.saarthi.operator;

import java.util.*;
import java.util.regex.Pattern;
import static io.saarthi.brain.PhoneBrain.Mode;

/** Conservative final-transcript resolution; no inference, fuzzy matching, or arbitrary actions. */
final class VoiceCommands {
    private static final float MIN_CONFIDENCE=.70f;
    record Decision(String transcript,Commands.Command command,boolean quickLaunch,String reason){}
    private static final Pattern SPOKEN_LAUNCH=Pattern.compile("(?i)^(?:open|launch|start)\\s+(.+)$");
    private static final Pattern CALENDAR=Pattern.compile("(?is)^draft (?:a )?calendar event (?:called|named|titled|with title)\\s+(.+)$");
    private static final Pattern SPOKEN_FILE=Pattern.compile("(?is)^((?:create|write) (?:a )?text file (?:named )?)([A-Za-z0-9][A-Za-z0-9_. -]{0,59})\\s+dot\\s+txt\\s+containing\\s+(.+)$");
    // An unparseable alternative can still change whether or what the user wants to run.
    private static final Pattern ALTERNATE_ACTION=Pattern.compile(
            "(?i)\\b(?:open|launch|start|draft|create|write|cancel|stop|don't|don’t|do\\s+not)\\b");
    static Commands.Command resolve(String raw,List<Commands.AppTarget> installed){
        if(raw==null||raw.length()>Commands.MAX_BODY+100)throw new IllegalArgumentException("No supported command heard");
        String text=raw.strip().replaceFirst("(?i)^(?:hey\\s+)?saarthi(?:[,:]\\s*|\\s+)","")
            .replaceFirst("(?i)^(?:please\\s+)?(?:can you\\s+|could you\\s+)?(?:please\\s+)?","");
        try{return Commands.parse(text,installed);}catch(IllegalArgumentException original){
            // Only deterministic variants of the explicitly supported commands.
            var cal=CALENDAR.matcher(text);
            if(cal.matches())return Commands.parse("draft calendar event: "+cal.group(1),installed);
            var file=SPOKEN_FILE.matcher(text);
            if(file.matches())return Commands.parse(file.group(1)+file.group(2)+".txt: "+file.group(3),installed);
            var launch=SPOKEN_LAUNCH.matcher(text);
            if(!launch.matches())throw original;
            String label=launch.group(1).strip().replaceFirst("[.!?]+$","").strip()
                .replaceFirst("(?i)\\s+please$","").strip();
            // Try the exact name, then limited natural-language decoration; ambiguity still refuses.
            try{return Commands.parse("open "+label,installed);}catch(IllegalArgumentException e){
                if(installed.stream().anyMatch(a->a.label().equalsIgnoreCase(label)||a.pickerLabel().equalsIgnoreCase(label)))throw e;
                return Commands.parse("open "+label.replaceFirst("(?i)^the\\s+","")
                    .replaceFirst("(?i)\\s+app$","").strip(),installed);
            }
        }
    }
    static Decision fromFinalResults(List<String> alternatives,float[] confidence,List<Commands.AppTarget> installed){
        if(alternatives==null||alternatives.isEmpty()||alternatives.get(0)==null||alternatives.get(0).isBlank())
            return new Decision("",null,false,"No speech was recognized. Try again or type.");
        String top=alternatives.get(0).strip();Commands.Command command;
        try{command=resolve(top,installed);}catch(IllegalArgumentException e){
            return new Decision(top,null,false,"Command not recognized uniquely. Edit it or try again.");
        }
        boolean conflict=false;
        for(int i=1;i<Math.min(alternatives.size(),5);i++){
            try{if(!resolve(alternatives.get(i),installed).equals(command))conflict=true;}
            catch(IllegalArgumentException ignored){
                String alternative=alternatives.get(i);
                if(alternative!=null&&ALTERNATE_ACTION.matcher(alternative).find())conflict=true;
            }
        }
        float score=confidence!=null&&confidence.length>0?confidence[0]:-1;
        boolean confidenceOkay=score==-1f||Float.isFinite(score)&&score>=MIN_CONFIDENCE&&score<=1f;
        boolean quick=command.kind()==Commands.Kind.OPEN_APP&&!conflict&&confidenceOkay;
        String reason=conflict?"Speech alternatives disagree. Review the exact command.":
            !confidenceOkay?"Low speech confidence. Review the exact command.":
            quick?"Unique app launch recognized.":"This action requires review.";
        return new Decision(top,command,quick,reason);
    }
    static boolean shouldQuickLaunch(Commands.Command command,Mode mode,boolean allowed,boolean reviewAll){
        return command!=null&&command.kind()==Commands.Kind.OPEN_APP&&mode==Mode.ACT&&allowed&&!reviewAll;
    }
}
