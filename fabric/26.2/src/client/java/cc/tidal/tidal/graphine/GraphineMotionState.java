package cc.tidal.tidal.graphine;

import cc.tidal.tidal.TidalMotion;

public final class GraphineMotionState {
    private float hover;
    private float pressed;
    private float focused;
    private float selected;
    private float compressed;

    public void update(boolean hoverTarget, boolean pressTarget, boolean focusTarget,
                       boolean selectedTarget, boolean directManipulation) {
        hover = TidalMotion.approach(hover, hoverTarget ? 1.0f : 0.0f,
                directManipulation ? 18.0f : 14.0f);
        pressed = TidalMotion.approach(pressed, pressTarget ? 1.0f : 0.0f, 22.0f);
        focused = TidalMotion.approach(focused, focusTarget ? 1.0f : 0.0f, 18.0f);
        selected = TidalMotion.approach(selected, selectedTarget ? 1.0f : 0.0f, 16.0f);
        compressed = TidalMotion.approach(compressed, pressTarget ? 1.0f : 0.0f, 26.0f);
    }

    public float hover() { return hover; }
    public float pressed() { return pressed; }
    public float focused() { return focused; }
    public float selected() { return selected; }
    public float compression() { return compressed; }

    public void snapNeutral() {
        hover = pressed = focused = selected = compressed = 0.0f;
    }
}
