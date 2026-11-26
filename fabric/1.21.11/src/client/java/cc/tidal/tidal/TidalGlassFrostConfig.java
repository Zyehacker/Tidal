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

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class TidalGlassFrostConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Glass Frost");
    private static final int MAX_PASSES = 8;
    private static final int MAX_STOPS = 8;
    private static volatile Settings settings = defaults();
    private static volatile boolean initialized;

    private TidalGlassFrostConfig() {}

    static Settings settings() {
        return settings;
    }

    static void reloadForThemeChange() {
        if (initialized) reload();
    }

    static synchronized void reload() {
        Path file = null;
        try {
            file = FabricLoader.getInstance().getConfigDir().resolve("tidal-glass-frost.xml");
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                try (InputStream resource = TidalGlassFrostConfig.class
                        .getResourceAsStream("/tidal-glass-frost.xml")) {
                    if (resource == null) {
                        throw new IOException("Packaged tidal-glass-frost.xml is missing");
                    }
                    Files.copy(resource, file);
                }
            }
            try (InputStream input = Files.newInputStream(file)) {
                settings = parse(input);
            }
            initialized = true;
            LOGGER.info("Loaded glass frost settings from {}", file);
        } catch (IOException | RuntimeException | javax.xml.parsers.ParserConfigurationException
                 | org.xml.sax.SAXException exception) {
            LOGGER.warn("Could not load glass frost settings from {}; retaining previous values",
                    file == null ? "the Fabric config directory" : file, exception);
        }
    }

    static Settings parse(InputStream input)
            throws javax.xml.parsers.ParserConfigurationException,
            org.xml.sax.SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        Document document = factory.newDocumentBuilder().parse(input);
        Element root = document.getDocumentElement();
        if (!"TidalGlassFrost".equals(root.getTagName())) {
            throw new IllegalArgumentException("Expected <TidalGlassFrost> root element");
        }

        Element backdrop = requiredChild(root, "BackdropPass");
        requireFalse(backdrop, "blurForeground");
        requireFalse(backdrop, "blurSvg");
        requireFalse(backdrop, "blurBorders");
        requireFalse(backdrop, "blurText");
        String algorithm = attribute(backdrop, "algorithm", "dual-kawase");
        if (!"dual-kawase".equals(algorithm)) {
            throw new IllegalArgumentException("Unsupported glass blur algorithm: " + algorithm);
        }
        int frostPx = boundedInt(backdrop, "frostPx", 20, 8, 40);
        int passes = boundedInt(backdrop, "passes", 4, 1, MAX_PASSES);
        Element dim = requiredChild(backdrop, "BackgroundDim");
        float dimOpacity = boundedFloat(dim, "opacity", 0.36f, 0.0f, 1.0f);
        int dimColor = color(dim, "tintColor", 0x0B0F19);

        Element glass = requiredChild(root, "GlassSurfaceStyle");
        Element clip = requiredChild(glass, "ClipShape");
        if (!"rounded-rect".equals(attribute(clip, "type", "rounded-rect"))
                || !Boolean.parseBoolean(attribute(clip, "antialias", "true"))) {
            throw new IllegalArgumentException(
                    "Glass blur requires antialiased rounded-rect clipping");
        }
        List<Stop> fills = parseStops(requiredChild(glass, "SurfaceFill"));
        Rim rim = parseRim(requiredChild(glass, "RimHighlight"));
        Bend bend = parseBend(requiredChild(glass, "BendDispersion"));
        Map<String, Binding> bindings = parseBindings(requiredChild(root, "ComponentBindings"),
                fills, rim, bend, frostPx);
        for (String id : List.of("main-window", "sidebar-panel", "module-card",
                "hud-inspector-drawer", "pill-control")) {
            if (!bindings.containsKey(id)) {
                throw new IllegalArgumentException("Missing glass component binding: " + id);
            }
        }
        return new Settings(frostPx, passes, dimOpacity, dimColor, bindings);
    }

    private static Map<String, Binding> parseBindings(Element parent, List<Stop> fills,
                                                       Rim rim, Bend bend, int defaultFrost) {
        Map<String, Binding> bindings = new LinkedHashMap<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Component".equals(element.getTagName())) {
                continue;
            }
            String id = attribute(element, "id", "");
            if (id.isBlank() || bindings.containsKey(id)) {
                throw new IllegalArgumentException("Missing or duplicate glass component id");
            }
            Set<String> assets = new LinkedHashSet<>();
            for (String asset : attribute(element, "asset", "").split(",")) {
                if (!asset.isBlank()) assets.add(asset.trim());
            }
            if (assets.isEmpty()) {
                throw new IllegalArgumentException("Component " + id + " has no asset binding");
            }
            int frost = boundedInt(element, "frostOverridePx", defaultFrost, 8, 40);
            int defaultRadius = switch (id) {
                case "main-window" -> 22;
                case "hud-inspector-drawer" -> 18;
                case "pill-control" -> 999;
                default -> 16;
            };
            int radius = boundedInt(element, "radius", defaultRadius, 1, 999);
            int minWidth = boundedInt(element, "minWidth", 0, 0, Integer.MAX_VALUE);
            int minHeight = boundedInt(element, "minHeight", 0, 0, Integer.MAX_VALUE);
            int maxHeight = boundedInt(element, "maxHeight", Integer.MAX_VALUE,
                    1, Integer.MAX_VALUE);
            Element componentFill = optionalChild(element, "SurfaceFill");
            List<Stop> componentFills = componentFill == null ? fills : parseStops(componentFill);
            Element componentRim = optionalChild(element, "RimHighlight");
            Element componentBend = optionalChild(element, "BendDispersion");
            bindings.put(id, new Binding(id, assets, minWidth, minHeight, maxHeight,
                    new Style(frost, radius, componentFills,
                            componentRim == null ? rim : parseRim(componentRim),
                            componentBend == null ? bend : parseBend(componentBend))));
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
    }

    private static List<Stop> parseStops(Element fill) {
        List<Stop> stops = new ArrayList<>();
        NodeList children = fill.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Stop".equals(element.getTagName())) {
                continue;
            }
            float offset = boundedFloat(element, "offset", -1.0f, 0.0f, 1.0f);
            if (offset < 0.0f) {
                throw new IllegalArgumentException("SurfaceFill Stop requires offset");
            }
            int color = color(element, "color", 0xFFFFFF);
            float opacity = boundedFloat(element, "opacity", 0.0f, 0.0f, 1.0f);
            if (!stops.isEmpty() && offset < stops.get(stops.size() - 1).offset()) {
                throw new IllegalArgumentException("SurfaceFill offsets must be ordered");
            }
            stops.add(new Stop(offset, color, opacity));
            if (stops.size() > MAX_STOPS) {
                throw new IllegalArgumentException("SurfaceFill supports at most " + MAX_STOPS
                        + " gradient stops");
            }
        }
        if (stops.size() < 2) {
            throw new IllegalArgumentException("SurfaceFill requires at least two gradient stops");
        }
        return List.copyOf(stops);
    }

    private static Rim parseRim(Element element) {
        return new Rim(boundedFloat(element, "intensity", 0.16f, 0.0f, 1.0f),
                boundedFloat(element, "topAlpha", 0.32f, 0.0f, 1.0f),
                boundedFloat(element, "bottomAlpha", 0.07f, 0.0f, 1.0f),
                color(element, "accentColor", 0x2B52FB),
                boundedFloat(element, "accentAlpha", 0.45f, 0.0f, 1.0f));
    }

    private static Bend parseBend(Element element) {
        return new Bend(boundedFloat(element, "bend", 0.45f, 0.0f, 1.0f),
                boundedFloat(element, "dispersion", 0.40f, 0.0f, 1.0f),
                boundedFloat(element, "rim", 0.16f, 0.0f, 1.0f));
    }

    private static void requireFalse(Element element, String name) {
        String value = element.getAttribute(name);
        if (!value.isEmpty() && !"false".equalsIgnoreCase(value)) {
            throw new IllegalArgumentException(name + " must be false for crisp foreground UI");
        }
    }

    private static Element requiredChild(Element parent, String name) {
        Element child = optionalChild(parent, name);
        if (child == null) throw new IllegalArgumentException("Missing <" + name + ">");
        return child;
    }

    private static Element optionalChild(Element parent, String name) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element element && name.equals(element.getTagName())) return element;
        }
        return null;
    }

    private static String attribute(Element element, String name, String fallback) {
        String value = element.getAttribute(name);
        return value.isEmpty() ? fallback : value;
    }

    private static int boundedInt(Element element, String name, int fallback,
                                  int minimum, int maximum) {
        String value = attribute(element, name, "");
        if (value.isEmpty()) return fallback;
        int parsed = Integer.parseInt(value);
        if (parsed < minimum || parsed > maximum) {
            throw new IllegalArgumentException(name + " must be between " + minimum + " and "
                    + maximum);
        }
        return parsed;
    }

    private static float boundedFloat(Element element, String name, float fallback,
                                      float minimum, float maximum) {
        String value = attribute(element, name, "");
        if (value.isEmpty()) return fallback;
        float parsed = Float.parseFloat(value);
        if (!Float.isFinite(parsed) || parsed < minimum || parsed > maximum) {
            throw new IllegalArgumentException(name + " must be between " + minimum + " and "
                    + maximum);
        }
        return parsed;
    }

    private static int color(Element element, String name, int fallback) {
        String value = attribute(element, name, "");
        if (value.isEmpty()) return fallback;
        if (value.startsWith("#")) value = value.substring(1);
        if (value.length() != 6) {
            throw new IllegalArgumentException(name + " must be a #RRGGBB color");
        }
        return Integer.parseInt(value, 16);
    }

    private static Settings defaults() {
        List<Stop> fills = List.of(new Stop(0, 0xFFFFFF, 0.10f),
                new Stop(1, 0xFFFFFF, 0.02f));
        Rim rim = new Rim(0.16f, 0.32f, 0.07f, 0x2B52FB, 0.45f);
        Bend bend = new Bend(0.45f, 0.40f, 0.16f);
        Map<String, Binding> bindings = new LinkedHashMap<>();
        addDefault(bindings, "main-window", Set.of("tidal/ui/polyglass_window_frame"),
                0, 0, Integer.MAX_VALUE, new Style(20, 22, fills, rim, bend));
        addDefault(bindings, "sidebar-panel",
                Set.of("tidal/ui/polyglass_card", "tidal/ui/polyglass_card_hover"),
                120, 64, Integer.MAX_VALUE, new Style(20, 16, fills, rim, bend));
        addDefault(bindings, "module-card",
                Set.of("tidal/ui/polyglass_module_card",
                        "tidal/ui/polyglass_module_card_hover"),
                0, 0, Integer.MAX_VALUE, new Style(20, 16, fills, rim, bend));
        addDefault(bindings, "hud-inspector-drawer",
                Set.of("tidal/ui/polyglass_hud_studio_drawer"),
                0, 0, Integer.MAX_VALUE, new Style(20, 18, fills, rim, bend));
        addDefault(bindings, "pill-control",
                Set.of("tidal/ui/polyglass_card", "tidal/ui/polyglass_card_hover",
                        "components/field_default", "components/field_focus"),
                0, 0, 48, new Style(20, 999, fills, rim, bend));
        return new Settings(20, 4, 0.36f, 0x0B0F19, bindings);
    }

    private static void addDefault(Map<String, Binding> bindings, String id, Set<String> assets,
                                   int minWidth, int minHeight, int maxHeight, Style style) {
        bindings.put(id, new Binding(id, assets, minWidth, minHeight, maxHeight, style));
    }

    record Settings(int frostPx, int passes, float dimOpacity, int dimColor,
                    Map<String, Binding> bindings) {
        Style styleFor(String assetPath, int width, int height) {
            for (Binding binding : bindings.values()) {
                if (binding.assets().contains(assetPath) && width >= binding.minWidth()
                        && height >= binding.minHeight() && height <= binding.maxHeight()) {
                    return binding.style();
                }
            }
            return null;
        }
    }

    record Binding(String id, Set<String> assets, int minWidth, int minHeight, int maxHeight,
                   Style style) {}
    record Style(int frostPx, int radius, List<Stop> fills, Rim rim, Bend bend) {}
    record Stop(float offset, int color, float opacity) {}
    record Rim(float intensity, float topAlpha, float bottomAlpha, int accentColor,
               float accentAlpha) {}
    record Bend(float bend, float dispersion, float rim) {}
}
