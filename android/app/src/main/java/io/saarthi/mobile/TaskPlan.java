package io.saarthi.mobile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Android implementation of openSkydive's user-visible dry/guide/act handoff concept.
 *  This first version is a deterministic task compiler, not a local language model.
 */
public final class TaskPlan {
    public enum Mode { DRY, GUIDE, ACT }
    public enum Kind { INSPECT, TAP, TYPE, SCROLL_FORWARD, SCROLL_BACKWARD, BACK }
    public record Step(Kind kind, String value) {
        public String title() {
            return switch (kind) {
                case INSPECT -> "Read visible control labels";
                case TAP -> "Tap the exact control: " + value;
                case TYPE -> "Enter the provided text in the focused editable field";
                case SCROLL_FORWARD -> "Scroll forward";
                case SCROLL_BACKWARD -> "Scroll backward";
                case BACK -> "Go back";
            };
        }
    }

    // Defense in depth; Android cannot identify every sensitive third-party screen.
    public static boolean restrictedPackage(String name) {
        if (name == null || name.isBlank()) return true;
        String n = name.toLowerCase(Locale.ROOT);
        return n.equals("android") || n.equals("io.saarthi.mobile")
            || n.contains("settings") || n.contains("permissioncontroller")
            || n.contains("packageinstaller") || n.contains("systemui")
            || n.contains("bank") || n.contains("wallet") || n.contains("payment")
            || n.contains("authenticator") || n.contains("password")
            || n.contains("launcher") || n.contains("keyguard");
    }

    public static boolean restrictedLabel(String text) {
        if (text == null) return false;
        String n = text.toLowerCase(Locale.ROOT);
        return n.matches("(?s).*\\b(send|delete|erase|remove|buy|pay|purchase|transfer|submit|publish|post|allow|grant|install|uninstall|password|otp|pin|sign in|log in|confirm|checkout|security|permission|reset|share)\\b.*");
    }

    public static List<Step> compile(String request) {
        if (request == null || request.isBlank() || request.length() > 2000)
            throw new IllegalArgumentException("Enter one or more commands (up to 2,000 characters).");
        List<Step> steps = new ArrayList<>();
        for (String raw : request.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            String lower = line.toLowerCase(Locale.ROOT);
            Step step;
            if (lower.equals("inspect") || lower.equals("read screen") || lower.equals("show screen")) step = new Step(Kind.INSPECT, "");
            else if (lower.equals("scroll down") || lower.equals("scroll forward")) step = new Step(Kind.SCROLL_FORWARD, "");
            else if (lower.equals("scroll up") || lower.equals("scroll backward")) step = new Step(Kind.SCROLL_BACKWARD, "");
            else if (lower.equals("back") || lower.equals("go back")) step = new Step(Kind.BACK, "");
            else if (lower.startsWith("tap ") || lower.startsWith("click ")) {
                String text = line.substring(line.indexOf(' ') + 1).strip();
                if (text.isEmpty() || text.length() > 100 || restrictedLabel(text))
                    throw new IllegalArgumentException("Tap only a non-sensitive exact control label.");
                step = new Step(Kind.TAP, text);
            } else if (lower.startsWith("type ")) {
                String text = line.substring(5).strip();
                if (text.isEmpty() || text.length() > 300)
                    throw new IllegalArgumentException("Type requires non-empty text (up to 300 characters).");
                step = new Step(Kind.TYPE, text);
            } else {
                throw new IllegalArgumentException("Unknown command. Use inspect, tap LABEL, type TEXT, scroll down/up, or back.");
            }
            if (steps.size() >= 12) throw new IllegalArgumentException("At most 12 explicitly approved steps per task.");
            steps.add(step);
        }
        if (steps.isEmpty()) throw new IllegalArgumentException("Enter at least one command.");
        return List.copyOf(steps);
    }

    public static final class Session {
        public final String packageName;
        public final Mode mode;
        public final List<Step> steps;
        private int index = 0;
        private boolean stopped = false;
        public Session(String packageName, Mode mode, List<Step> steps) {
            if (restrictedPackage(packageName) || mode == null || steps == null || steps.isEmpty())
                throw new IllegalArgumentException("Choose a supported target application first.");
            this.packageName = packageName;
            this.mode = mode;
            this.steps = List.copyOf(steps);
        }
        public boolean finished() { return stopped || index >= steps.size(); }
        public boolean stopped() { return stopped; }
        public int number() { return index + 1; }
        public Step current() { if (finished()) throw new IllegalStateException("Task ended."); return steps.get(index); }
        public boolean mayAct(String foreground) { return !finished() && mode == Mode.ACT && packageName.equals(foreground) && !restrictedPackage(foreground); }
        public void advance() { if (!finished()) index++; }
        public void stop() { stopped = true; }
    }
}
