package cc.tidal.tidal.graphine;

import java.util.ArrayDeque;
import java.util.Deque;

public final class GraphineNavigationHistory<T> {
    private final Deque<T> back = new ArrayDeque<>();
    private final Deque<T> forward = new ArrayDeque<>();
    private T current;

    public GraphineNavigationHistory(T initial) {
        current = initial;
    }

    public T current() {
        return current;
    }

    public void navigate(T destination) {
        if (destination == null || destination.equals(current)) return;
        back.push(current);
        forward.clear();
        current = destination;
    }

    public boolean back() {
        if (back.isEmpty()) return false;
        forward.push(current);
        current = back.pop();
        return true;
    }

    public boolean forward() {
        if (forward.isEmpty()) return false;
        back.push(current);
        current = forward.pop();
        return true;
    }

    public boolean canBack() {
        return !back.isEmpty();
    }

    public boolean canForward() {
        return !forward.isEmpty();
    }

    public void clear() {
        back.clear();
        forward.clear();
    }
}
