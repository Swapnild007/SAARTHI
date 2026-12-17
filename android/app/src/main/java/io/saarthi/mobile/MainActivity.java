package io.saarthi.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class MainActivity extends Activity {
    private final int BG = 0xff061419, INK = 0xffe6f5f3, MUTED = 0xffa8bfbb, GOLD = 0xffe7c578, TEAL = 0xff8bdbc7;
    private Spinner apps;
    private RadioGroup mode;
    private EditText task;
    private TextView status, output;
    private final List<Target> targets = new ArrayList<>();
    private record Target(String label, String pkg, String activity) {
        @Override public String toString() { return label + "  ·  " + pkg; }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(22);
        layout.setPadding(pad, dp(28), pad, dp(32));
        scroll.addView(layout);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            layout.setPadding(pad + bars.left, dp(28) + bars.top, pad + bars.right, dp(32) + bars.bottom);
            return insets;
        });
        setContentView(scroll);
        TextView wordmark = text("SAARTHI", 16, GOLD);
        wordmark.setTypeface(null, Typeface.BOLD);
        wordmark.setLetterSpacing(.23f);
        layout.addView(wordmark);
        layout.addView(text("Phone Control", 32, INK));
        layout.addView(text("Local Android execution · Offline command mode", 13, MUTED));
        status = text("", 14, TEAL);
        margin(layout, status, 20);
        Button enable = button("Enable phone control");
        enable.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle("Accessibility access")
            .setMessage("SAARTHI uses Android Accessibility only when you start a single-app task. It reads visible labels and performs approved controls. Do not use it with private or financial apps. No Internet permission, screenshots or background monitoring are included. Disable access when you finish.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Android settings", (dialog, which) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
            .show());
        layout.addView(enable);

        margin(layout, text("Target application", 17, INK), 22);
        apps = new Spinner(this);
        layout.addView(apps, new LinearLayout.LayoutParams(-1, dp(52)));
        refreshApps();
        margin(layout, text("Task instructions", 17, INK), 18);
        task = new EditText(this);
        task.setTextColor(INK); task.setHintTextColor(MUTED);
        task.setHint("inspect\nscroll down\ntap Exact label");
        task.setMinLines(4);
        task.setMaxLines(8);
        task.setGravity(android.view.Gravity.TOP);
        task.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        task.setPadding(dp(12),dp(12),dp(12),dp(12));
        task.setBackgroundColor(0xff0d272b);
        layout.addView(task,new LinearLayout.LayoutParams(-1,-2));
        layout.addView(text("One command per line: inspect, tap LABEL, type TEXT, scroll up/down, back.", 12, MUTED));

        margin(layout, text("Operating mode", 17, INK), 16);
        mode = new RadioGroup(this);
        for (String label : List.of("Dry run — preview only", "Guide — act manually", "Act — approve each step")) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId()); radio.setText(label); radio.setTextColor(INK);
            mode.addView(radio);
        }
        mode.check(mode.getChildAt(0).getId());
        layout.addView(mode);
        Button start = button("Start task");
        start.setOnClickListener(v -> startTask());
        margin(layout, start, 16);
        Button stop = button("Stop current task");
        stop.setOnClickListener(v -> {PhoneUseService service=PhoneUseService.connected(); if(service!=null) service.stop(); output.setText("Stopped. Changes already made are not undone.");});
        layout.addView(stop);
        output = text("No task started. Dry run works without accessibility access.", 14, MUTED);
        margin(layout, output, 14);
    }

    @Override protected void onResume() {
        super.onResume();
        if (status != null) status.setText(PhoneUseService.connected() != null
            ? "Phone control connected — explicit approval required" : "Phone control disabled — Dry run is available");
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size, int color) {
        TextView v = new TextView(this); v.setText(s); v.setTextColor(color); v.setTextSize(size); return v;
    }
    private Button button(String str) { Button b = new Button(this); b.setText(str); return b; }
    private void margin(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(top);
        parent.addView(view,lp);
    }

    private void refreshApps() {
        Intent all = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list=getPackageManager().queryIntentActivities(all,0);
        for (ResolveInfo info : list) {
            String pkg=info.activityInfo.packageName;
            if (!TaskPlan.restrictedPackage(pkg) && targets.stream().noneMatch(t -> t.pkg().equals(pkg)))
                targets.add(new Target(info.loadLabel(getPackageManager()).toString(),pkg,info.activityInfo.name));
        }
        targets.sort(Comparator.comparing(Target::label,String.CASE_INSENSITIVE_ORDER));
        ArrayAdapter<Target> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, targets);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        apps.setAdapter(a);
    }
    private TaskPlan.Mode selectedMode() {
        int selected=mode.getCheckedRadioButtonId();
        if(selected==mode.getChildAt(1).getId()) return TaskPlan.Mode.GUIDE;
        if(selected==mode.getChildAt(2).getId()) return TaskPlan.Mode.ACT;
        return TaskPlan.Mode.DRY;
    }
    private void startTask() {
        List<TaskPlan.Step> steps;
        try { steps=TaskPlan.compile(task.getText().toString()); }
        catch(IllegalArgumentException e) { output.setText(e.getMessage()); return; }
        TaskPlan.Mode m=selectedMode();
        StringBuilder preview=new StringBuilder("Plan:\n");
        for(int i=0;i<steps.size();i++)preview.append(i+1).append(". ").append(steps.get(i).title()).append("\n");
        if(m==TaskPlan.Mode.DRY) { output.setText(preview+"\nDry run only — nothing was opened, read or executed."); return; }
        Target target=(Target) apps.getSelectedItem();
        if(target==null){output.setText("No supported target application available.");return;}
        PhoneUseService service=PhoneUseService.connected();
        if(service==null){output.setText("Enable SAARTHI Phone Control in Accessibility settings first.");return;}
        new AlertDialog.Builder(this)
            .setTitle("Start "+m+" in "+target.label())
            .setMessage(preview+"\nStay within the selected application. Each action requires a separate approval. Use STOP to cancel.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Start", (dialog, which) -> {
                try {
                    TaskPlan.Session session=new TaskPlan.Session(target.pkg(),m,steps);
                    service.start(session);
                    Intent launch=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(new ComponentName(target.pkg(),target.activity()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    output.setText("Task submitted to the local overlay. Check its status.");
                }catch(RuntimeException e){service.stop();output.setText("Could not open the selected application or task overlay.");}
            }).show();
    }
}
