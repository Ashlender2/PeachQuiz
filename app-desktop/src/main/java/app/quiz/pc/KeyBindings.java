package app.quiz.pc;

import java.awt.event.KeyEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.prefs.Preferences;
import javax.swing.KeyStroke;

/** Customizable keyboard shortcuts for the PC quiz screen, persisted via Preferences. */
public final class KeyBindings {
    public enum Action {
        PREV("上一题", KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0)),
        NEXT("下一题", KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0)),
        SUBMIT("提交答案", KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0)),
        OPT_A("选择 A", KeyStroke.getKeyStroke(KeyEvent.VK_A, 0)),
        OPT_B("选择 B", KeyStroke.getKeyStroke(KeyEvent.VK_B, 0)),
        OPT_C("选择 C", KeyStroke.getKeyStroke(KeyEvent.VK_C, 0)),
        OPT_D("选择 D", KeyStroke.getKeyStroke(KeyEvent.VK_D, 0)),
        OPT_E("选择 E", KeyStroke.getKeyStroke(KeyEvent.VK_E, 0));

        public final String label;
        public final KeyStroke defaultKey;

        Action(String label, KeyStroke defaultKey) {
            this.label = label;
            this.defaultKey = defaultKey;
        }
    }

    private final Preferences prefs;
    private final Map<Action, KeyStroke> map = new LinkedHashMap<>();

    public KeyBindings(Preferences prefs) {
        this.prefs = prefs;
        for (Action a : Action.values()) {
            String saved = prefs.get(prefKey(a), null);
            KeyStroke ks = saved == null ? a.defaultKey : KeyStroke.getKeyStroke(saved);
            map.put(a, ks == null ? a.defaultKey : ks);
        }
    }

    private static String prefKey(Action a) {
        return "key_" + a.name();
    }

    public KeyStroke get(Action a) {
        return map.get(a);
    }

    public void set(Action a, KeyStroke ks) {
        map.put(a, ks);
        prefs.put(prefKey(a), ks.toString());
    }

    public void resetDefaults() {
        for (Action a : Action.values()) {
            map.put(a, a.defaultKey);
            prefs.remove(prefKey(a));
        }
    }

    public static String display(KeyStroke ks) {
        if (ks == null) return "未绑定";
        String mod = KeyEvent.getModifiersExText(ks.getModifiers());
        String key = KeyEvent.getKeyText(ks.getKeyCode());
        return mod.isEmpty() ? key : mod + "+" + key;
    }
}
