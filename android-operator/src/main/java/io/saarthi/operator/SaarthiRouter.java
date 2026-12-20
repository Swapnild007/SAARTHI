package io.saarthi.operator;

import java.util.List;
import java.util.Locale;

/** Routes one conversation input without granting the text model device authority. */
final class SaarthiRouter {
    enum Kind { ANSWER, DEVICE, UNSUPPORTED }
    record Decision(Kind kind,Commands.Command command,String message) {}
    static Decision classify(String raw,List<Commands.AppTarget> apps,Commands.Command speechAction){
        if(raw==null||raw.isBlank()||raw.length()>1000)
            return new Decision(Kind.UNSUPPORTED,null,"Enter a request of at most 1,000 characters.");
        if(speechAction!=null)return new Decision(Kind.DEVICE,speechAction,"");
        String s=raw.strip().toLowerCase(Locale.ROOT)
            .replaceFirst("^(?:hey\\s+)?saarthi(?:[:,]\\s*|\\s+)","")
            .replaceFirst("^(?:please\\s+)?(?:can you\\s+|could you\\s+)?(?:please\\s+)?","");
        // Only explicit bounded commands are passed to the device gateway.
        boolean action=s.matches("(?s)^(open|launch|start|draft\\\\s+(?:a\\\\s+)?calendar|(?:create|write)\\\\s+(?:a\\\\s+)?(?:text\\\\s+)?file|tap|click|scroll|swipe|delete|remove|send|call|type|install|uninstall|control)\\b.*");
        if(!action)return new Decision(Kind.ANSWER,null,"");
        try{
            return new Decision(Kind.DEVICE,VoiceCommands.resolve(raw,apps),"");
        }catch(IllegalArgumentException unsupported){
            return new Decision(Kind.UNSUPPORTED,null,
                "I cannot safely carry out that device action yet. Current tools support opening an exactly matched installed app, opening a note editor, drafting a calendar event, or creating a reviewed text file. I cannot tap inside apps or read their screens.");
        }
    }
}
