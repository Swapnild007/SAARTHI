package io.saarthi.operator;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Separate installed package used only to verify real launcher handoff in CI. */
public final class OperatorFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        TextView v=new TextView(this);v.setText("SAARTHI Android QA target opened");setContentView(v);
    }
}
