package io.saarthi.operator;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.speech.*;
import java.util.*;

/** Foreground, tap-initiated, on-device recognition only. One session, no audio persistence. */
final class LocalSpeech {
    interface Listener {
        void status(String text);
        void finished(List<String> alternatives,float[] confidence);
        void failed(String reason);
    }
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private Runnable timeout;
    private long generation;
    LocalSpeech(Context context){this.context=context;}
    static boolean available(Context context){
        try{return SpeechRecognizer.isOnDeviceRecognitionAvailable(context);}
        catch(RuntimeException e){return false;}
    }
    boolean listening(){return recognizer!=null;}
    void start(String language,Listener listener){
        cancel();
        if(!available(context)){listener.failed("No on-device speech engine is available. Use typing; no online fallback.");return;}
        long token=++generation;
        try{
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            recognizer.setRecognitionListener(new RecognitionListener(){
                private boolean current(){return generation==token&&recognizer!=null;}
                public void onReadyForSpeech(Bundle p){if(current())listener.status("Listening locally…");}
                public void onBeginningOfSpeech(){if(current())listener.status("Listening locally…");}
                public void onRmsChanged(float rms){}
                public void onBufferReceived(byte[] audio){} // audio is never retained
                public void onEndOfSpeech(){if(current())listener.status("Recognizing speech on device…");}
                public void onPartialResults(Bundle p){} // never execute partial speech
                public void onEvent(int event,Bundle p){}
                public void onError(int error){
                    if(!current())return;
                    cancel();listener.failed(switch(error){
                        case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                            "Offline language unavailable. Choose another English locale in More options, or type.";
                        case SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "No clear command heard. Tap to try again.";
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access is unavailable. Type instead or grant it in Android Settings.";
                        case SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Offline recognition could not complete. No online fallback was used.";
                        default -> "On-device speech stopped (error "+error+"). Tap to retry or type.";
                    });
                }
                public void onResults(Bundle b){
                    if(!current())return;
                    var results=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    float[] confidence=b==null?null:b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
                    var safe=results==null?List.<String>of():new ArrayList<>(results.subList(0,Math.min(5,results.size())));
                    cancel();listener.finished(safe,confidence);
                }
            });
            Intent request=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,5)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            // Only the platform's dedicated on-device service is used, never createSpeechRecognizer().
            timeout=()->{if(generation==token&&recognizer!=null){cancel();listener.failed("Voice session ended. Tap to try again.");}};
            main.postDelayed(timeout,20000);
            listener.status("Starting on-device speech…");
            recognizer.startListening(request);
        }catch(RuntimeException e){cancel();listener.failed("On-device speech could not start. No audio was sent by SAARTHI; type instead.");}
    }
    void cancel(){
        generation++;
        if(timeout!=null){main.removeCallbacks(timeout);timeout=null;}
        SpeechRecognizer old=recognizer;recognizer=null;
        if(old!=null){
            try{old.cancel();}catch(RuntimeException ignored){}
            try{old.destroy();}catch(RuntimeException ignored){}
        }
    }
}
