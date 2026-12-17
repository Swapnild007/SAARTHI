package io.saarthi.mobile;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** No event monitoring/storage or unattended execution. Read the selected app only on an explicit step. */
public final class PhoneUseService extends AccessibilityService {
    private static PhoneUseService connected;
    public static PhoneUseService connected() { return connected; }
    private TaskPlan.Session session;
    private LinearLayout overlay;
    private TextView heading, detail;
    private Button next;
    private WindowManager wm;

    @Override protected void onServiceConnected() { connected = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) { /* Never collect event contents. */ }
    @Override public void onInterrupt() { stop(); }
    @Override public boolean onUnbind(android.content.Intent intent) { stop(); connected = null; return super.onUnbind(intent); }
    @Override public void onDestroy() { stop(); if (connected == this) connected = null; super.onDestroy(); }

    public void start(TaskPlan.Session value) {
        if (value.mode == TaskPlan.Mode.DRY) throw new IllegalArgumentException("Dry run does not use phone control.");
        stop();
        session = value;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(14), dp(10), dp(14), dp(10));
        overlay.setBackgroundColor(Color.rgb(9, 35, 39));
        heading = label(15, 0xff8ce4d5);
        detail = label(13, 0xffe3efed);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(detail);
        overlay.addView(heading);
        overlay.addView(scroll, new LinearLayout.LayoutParams(-1, dp(100)));
        LinearLayout buttons = new LinearLayout(this);
        next = new Button(this);
        next.setOnClickListener(v -> advance());
        Button stop = new Button(this);
        stop.setText("STOP / CLOSE");
        stop.setOnClickListener(v -> stop());
        buttons.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        overlay.addView(buttons);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        try { wm.addView(overlay, p); showStep(""); }
        catch (RuntimeException e) { stop(); throw new IllegalStateException("Android did not permit the task overlay."); }
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(int size, int color) {
        TextView view = new TextView(this);
        view.setTextSize(size); view.setTextColor(color); return view;
    }
    private void showStep(String result) {
        if (session == null || overlay == null) return;
        if (session.finished()) {
            heading.setText("SAARTHI · Task ended");
            next.setEnabled(false);
            detail.setText(result + "\nSteps processed. Confirm the actual result in the selected app.");
            return;
        }
        heading.setText("SAARTHI · " + session.mode + " · Step " + session.number() + "/" + session.steps.size());
        detail.setText((result.isEmpty() ? "" : result + "\n\n") + session.current().title());
        next.setText(session.mode == TaskPlan.Mode.GUIDE ? "MARK DONE" : "APPROVE STEP");
        next.setEnabled(true);
    }

    private void advance() {
        if (session == null || session.finished()) return;
        if (session.mode == TaskPlan.Mode.GUIDE) {
            session.advance(); showStep("Manually marked done by you. No action was executed."); return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        try {
            String foreground = root == null || root.getPackageName() == null ? null : root.getPackageName().toString();
            if (!session.mayAct(foreground)) {
                showStep("Blocked: open the selected app and unlock its normal screen before approving."); return;
            }
            // Reject password-bearing trees before reads or actions; never use images or coordinate fallback.
            List<AccessibilityNodeInfo> nodes = new ArrayList<>();
            try {
                collect(root, nodes, 0);
                for (AccessibilityNodeInfo n : nodes) if (n.isPassword()) {
                    showStep("Blocked: a password field is visible."); return;
                }
                TaskPlan.Step step = session.current();
                String result = execute(step, root, nodes);
                session.advance();
                showStep(result);
            } catch (IllegalStateException e) {
                showStep(e.getMessage());
            } finally {
                for (AccessibilityNodeInfo n : nodes) if (n != root) n.recycle();
            }
        } catch (RuntimeException e) {
            showStep("The screen changed or Android denied access; no completion verified. Review before retrying.");
        } finally { if (root != null) root.recycle(); }
    }

    private void collect(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> nodes, int depth) {
        if (node == null) return;
        // Abort the whole task step instead of acting on a partial screen or ambiguous match.
        if (depth > 40 || nodes.size() >= 500) {
            node.recycle();
            throw new IllegalStateException("Screen is too complex for the first Android engine. Use Guide mode.");
        }
        nodes.add(node);
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), nodes, depth + 1);
    }
    private String displayLabel(AccessibilityNodeInfo n) {
        if (n.isPassword() || n.isEditable() || !n.isVisibleToUser()) return "";
        CharSequence text = n.getText();
        CharSequence desc = n.getContentDescription();
        return (text != null && text.length() > 0 ? text : desc != null ? desc : "").toString().strip();
    }
    private boolean inTarget(AccessibilityNodeInfo n) {
        return n.getPackageName() != null && session.packageName.contentEquals(n.getPackageName());
    }
    private String execute(TaskPlan.Step step, AccessibilityNodeInfo root, List<AccessibilityNodeInfo> nodes) {
        return switch (step.kind()) {
            case INSPECT -> {
                List<String> labels = new ArrayList<>();
                for (AccessibilityNodeInfo n : nodes) {
                    String value = displayLabel(n);
                    if (inTarget(n) && !value.isEmpty() && !TaskPlan.restrictedLabel(value)
                        && !labels.contains(value) && labels.size() < 18) labels.add(value.substring(0, Math.min(100, value.length())));
                }
                yield labels.isEmpty() ? "No readable non-sensitive labels found." : "Visible labels: " + String.join(" · ", labels);
            }
            case TAP -> {
                List<AccessibilityNodeInfo> matches = new ArrayList<>();
                for (AccessibilityNodeInfo n : nodes)
                    if (inTarget(n) && n.isEnabled() && n.isClickable() && displayLabel(n).equalsIgnoreCase(step.value())
                        && !TaskPlan.restrictedLabel(displayLabel(n))) matches.add(n);
                if (matches.size() != 1) throw new IllegalStateException("No unique clickable match. Use Inspect or Guide.");
                if (!matches.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK)) throw new IllegalStateException("Android refused the click.");
                yield "Android accepted the click; verify the visible result.";
            }
            case TYPE -> {
                AccessibilityNodeInfo input = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                try {
                    if (input == null || !inTarget(input) || !input.isEditable() || !input.isEnabled() || input.isPassword() || !input.isVisibleToUser()
                        || (input.getInputType() & 0xff0) == 0x80 || (input.getInputType() & 0xff0) == 0x90 || (input.getInputType() & 0xff0) == 0xe0
                        || (input.getInputType() & 0xff0) == 0x10 || TaskPlan.restrictedLabel(String.valueOf(input.getHintText())) || TaskPlan.restrictedLabel(String.valueOf(input.getContentDescription())))
                        throw new IllegalStateException("Focus a visible, non-sensitive editable text field first.");
                    Bundle args = new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.value());
                    if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) throw new IllegalStateException("Android refused text entry.");
                    yield "Android accepted text entry; verify the field.";
                } finally { if (input != null) input.recycle(); }
            }
            case SCROLL_FORWARD, SCROLL_BACKWARD -> {
                List<AccessibilityNodeInfo> matches = new ArrayList<>();
                for (AccessibilityNodeInfo n : nodes) if (inTarget(n) && n.isVisibleToUser() && n.isScrollable() && n.isEnabled()) matches.add(n);
                if (matches.size() != 1) throw new IllegalStateException("No unique scrollable control. Scroll manually in Guide mode.");
                int action = step.kind() == TaskPlan.Kind.SCROLL_FORWARD ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
                if (!matches.get(0).performAction(action)) throw new IllegalStateException("Android refused the scroll.");
                yield "Android accepted scrolling; verify the visible result.";
            }
            case BACK -> {
                if (!performGlobalAction(GLOBAL_ACTION_BACK)) throw new IllegalStateException("Android refused Back.");
                yield "Android accepted Back; the next step checks app scope again.";
            }
        };
    }
    public void stop() {
        if (session != null) session.stop();
        session = null;
        if (overlay != null && wm != null) {
            try { wm.removeView(overlay); } catch (RuntimeException ignored) { }
        }
        overlay = null; heading = null; detail = null; next = null;
    }
}
