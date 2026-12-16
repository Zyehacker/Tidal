/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

final class TidalSetting {
    enum Type {
        TOGGLE, SLIDER, CHOICE, COLOR, KEYBIND, NUMBER, TEXT
    }

    final String id;
    final String label;
    final Type type;
    final double minimum;
    final double maximum;
    final double step;
    final String unit;
    final List<String> choices;

    private final Object defaultValue;
    private final Supplier<Object> getter;
    private final Consumer<Object> setter;
    private final Predicate<String> validator;
    private boolean readByBehavior;

    private TidalSetting(String id, String label, Type type, Object defaultValue,
                         Supplier<Object> getter, Consumer<Object> setter,
                         double minimum, double maximum, double step, String unit,
                         List<String> choices, Predicate<String> validator) {
        this.id = id;
        this.label = label;
        this.type = type;
        this.defaultValue = defaultValue;
        this.getter = getter;
        this.setter = setter;
        this.minimum = minimum;
        this.maximum = maximum;
        this.step = step;
        this.unit = unit;
        this.choices = choices;
        this.validator = validator;
    }

    static TidalSetting toggle(String id, String label, boolean initial,
                               Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return new TidalSetting(id, label, Type.TOGGLE, initial, getter::get,
                value -> setter.accept((Boolean) value), 0, 0, 0, "", List.of(), null);
    }

    static TidalSetting slider(String id, String label, double initial, double minimum,
                               double maximum, double step, String unit,
                               Supplier<Double> getter, Consumer<Double> setter) {
        return new TidalSetting(id, label, Type.SLIDER, initial, getter::get,
                value -> setter.accept((Double) value), minimum, maximum, step, unit,
                List.of(), null);
    }

    static TidalSetting choice(String id, String label, String initial, List<String> choices,
                               Supplier<String> getter, Consumer<String> setter) {
        return new TidalSetting(id, label, Type.CHOICE, initial, getter::get,
                value -> setter.accept((String) value), 0, 0, 0, "", List.copyOf(choices), null);
    }

    static TidalSetting color(String id, String label, int initial,
                              Supplier<Integer> getter, Consumer<Integer> setter) {
        return new TidalSetting(id, label, Type.COLOR, initial, getter::get,
                value -> setter.accept((Integer) value), 0, 0, 0, "", List.of(), null);
    }

    static TidalSetting keybind(String id, String label, int initial,
                                Supplier<Integer> getter, Consumer<Integer> setter) {
        return new TidalSetting(id, label, Type.KEYBIND, initial, getter::get,
                value -> setter.accept((Integer) value), 0, 0, 0, "", List.of(), null);
    }

    static TidalSetting number(String id, String label, double initial, double minimum,
                               double maximum, double step, String unit,
                               Supplier<Double> getter, Consumer<Double> setter) {
        return new TidalSetting(id, label, Type.NUMBER, initial, getter::get,
                value -> setter.accept((Double) value), minimum, maximum, step, unit,
                List.of(), null);
    }

    static TidalSetting text(String id, String label, String initial,
                             Supplier<String> getter, Consumer<String> setter,
                             Predicate<String> validator) {
        return new TidalSetting(id, label, Type.TEXT, initial, getter::get,
                value -> setter.accept((String) value), 0, 0, 0, "", List.of(), validator);
    }

    Object value() {
        return getter.get();
    }

    Object behaviorValue() {
        readByBehavior = true;
        return getter.get();
    }

    boolean wasReadByBehavior() {
        return readByBehavior;
    }

    void reset() {
        setter.accept(defaultValue);
    }

    boolean set(Object candidate) {
        Object normalized;
        switch (type) {
            case TOGGLE -> {
                if (!(candidate instanceof Boolean)) return false;
                normalized = candidate;
            }
            case SLIDER, NUMBER -> {
                if (!(candidate instanceof Number number)) return false;
                double raw = Math.max(minimum, Math.min(maximum, number.doubleValue()));
                double snapped = minimum + Math.round((raw - minimum) / step) * step;
                normalized = Math.max(minimum, Math.min(maximum, snapped));
            }
            case CHOICE -> {
                if (!(candidate instanceof String choice) || !choices.contains(choice)) return false;
                normalized = choice;
            }
            case COLOR, KEYBIND -> {
                if (!(candidate instanceof Number number)) return false;
                normalized = number.intValue();
            }
            case TEXT -> {
                if (!(candidate instanceof String text) || !validator.test(text)) return false;
                normalized = text;
            }
            default -> throw new IllegalStateException("Unsupported setting type: " + type);
        }
        setter.accept(normalized);
        return true;
    }

    boolean read(JsonElement value) {
        if (value == null || value.isJsonNull()) return false;
        try {
            return switch (type) {
                case TOGGLE -> value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isBoolean()
                        && set(value.getAsBoolean());
                case SLIDER, NUMBER -> value.isJsonPrimitive()
                            && value.getAsJsonPrimitive().isNumber()
                            && value.getAsDouble() >= minimum
                            && value.getAsDouble() <= maximum
                            && set(value.getAsDouble());
                case CHOICE, TEXT -> value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isString()
                        && set(value.getAsString());
                case COLOR, KEYBIND -> value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isNumber()
                        && set(value.getAsInt());
            };
        } catch (RuntimeException exception) {
            return false;
        }
    }

    JsonElement jsonValue() {
        Object current = value();
        if (current instanceof Boolean booleanValue) return new JsonPrimitive(booleanValue);
        if (current instanceof Number number) return new JsonPrimitive(number);
        return new JsonPrimitive((String) current);
    }

    Object adjusted(int direction) {
        Object current = value();
        return switch (type) {
            case TOGGLE -> !((Boolean) current);
            case SLIDER, NUMBER -> ((Number) current).doubleValue() + direction * step;
            case CHOICE -> {
                int index = choices.indexOf(current);
                yield choices.get(Math.floorMod(index + direction, choices.size()));
            }
            case COLOR -> {
                int[] palette = {0xFFFFFFFF, 0xFFFF5555, 0xFFFFAA00, 0xFFFFFF55,
                        0xFF55FF55, 0xFF55FFFF, 0xFF5555FF, 0xFFFF55FF};
                int index = 0;
                int alpha = (Integer) current & 0xFF000000;
                while (index < palette.length
                        && (palette[index] & 0x00FFFFFF) != ((Integer) current & 0x00FFFFFF)) {
                    index++;
                }
                yield alpha | (palette[(index + direction + palette.length) % palette.length]
                        & 0x00FFFFFF);
            }
            case TEXT -> {
                List<String> presets = List.of("20,40", "30,60", "60,120", "90,144");
                int index = presets.indexOf(current);
                yield presets.get(Math.floorMod(index + direction, presets.size()));
            }
            case KEYBIND -> current;
        };
    }

    Object adjustedAlpha(int direction) {
        int alpha = ((Integer) value() >>> 24) & 0xFF;
        int next = Math.max(0, Math.min(255, alpha + direction * 26));
        return (next << 24) | ((Integer) value() & 0x00FFFFFF);
    }

    String displayValue() {
        Object current = value();
        return switch (type) {
            case TOGGLE -> (Boolean) current ? "On" : "Off";
            case SLIDER, NUMBER -> formatNumber(((Number) current).doubleValue())
                    + unit;
            case CHOICE -> TidalUi.displayWords((String) current);
            case COLOR -> String.format(Locale.ROOT, "#%08X", (Integer) current);
            case KEYBIND -> TidalKeybinds.displayName((Integer) current);
            case TEXT -> (String) current;
        };
    }

    private String formatNumber(double value) {
        return value == Math.rint(value) ? Long.toString(Math.round(value))
                : String.format(Locale.ROOT, "%.1f", value);
    }
}
