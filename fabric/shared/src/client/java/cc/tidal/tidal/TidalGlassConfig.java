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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Runtime settings parsed from config/tidal-glass-frost.xml. */
public final class TidalGlassConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Glass Config");
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("tidal-glass-frost.xml");
    private static Settings settings = Settings.defaults();
    private static boolean loaded;

    private TidalGlassConfig() {}

    public static void load() {
        if (loaded) return;
        loaded = true;
        if (!Files.isRegularFile(FILE)) {
            LOGGER.warn("Glass configuration {} is missing; using safe built-in defaults", FILE);
            return;
        }
        try (InputStream input = Files.newInputStream(FILE)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            Document document = factory.newDocumentBuilder().parse(input);
            Element root = document.getDocumentElement();
            if (!"TidalGlassFrost".equals(root.getTagName())) {
                throw new IllegalArgumentException("Unexpected root element " + root.getTagName());
            }
            settings = parse(root);
            LOGGER.info("Loaded glass settings from {}", FILE);
        } catch (java.io.IOException | org.xml.sax.SAXException
                 | javax.xml.parsers.ParserConfigurationException
                 | RuntimeException exception) {
            LOGGER.error("Could not load glass settings from {}; using safe defaults", FILE,
                    exception);
        }
    }

    public static Settings settings() {
        return settings;
    }

    private static Settings parse(Element root) {
        Element glass = requiredChild(root, "GlassParams");
        Element performance = requiredChild(root, "Performance");
        Element backdrop = requiredChild(performance, "Backdrop");
        Element pass = requiredChild(root, "BackdropPass");
        Element grade = requiredChild(pass, "BackdropGrade");
        Element dim = requiredChild(pass, "BackgroundDim");
        Element shapeRules = requiredChild(root, "ShapeRules");
        return new Settings(
                boundedFloat(attribute(glass, "bend"), 0.0f, 0.0f, 4.0f),
                boundedFloat(attribute(glass, "dispersion"), 0.0f, 0.0f, 4.0f),
                boundedFloat(attribute(glass, "frostPx"), 12.0f, 0.0f, 64.0f),
                boundedFloat(attribute(glass, "rimShine"), 1.0f, 0.0f, 4.0f),
                boundedFloat(attribute(pass, "downsample"), 0.5f, 0.125f, 1.0f),
                boundedInt(attribute(pass, "passes"), 3, 1, 4),
                boundedInt(attribute(backdrop, "refreshHz"), 20, 1, 60),
                boundedFloat(attribute(dim, "opacity"), 0.0f, 0.0f, 1.0f),
                boundedFloat(attribute(grade, "saturation"), 1.0f, 0.0f, 3.0f),
                boundedFloat(attribute(grade, "brightness"), 1.0f, 0.0f, 3.0f),
                boundedFloat(attribute(grade, "contrast"), 1.0f, 0.0f, 3.0f),
                boundedInt(attribute(shapeRules, "maxRadius"), 22, 1, 128),
                parseTiers(requiredChild(root, "GlassTiers")));
    }

    private static Map<String, Tier> parseTiers(Element parent) {
        Map<String, Tier> tiers = new LinkedHashMap<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element tierElement)
                    || !"Tier".equals(tierElement.getTagName())) continue;
            String id = attribute(tierElement, "id");
            Tier base = tierElement.hasAttribute("extends")
                    ? tiers.get(tierElement.getAttribute("extends")) : null;
            Element backing = child(tierElement, "Backing");
            Element fill = child(tierElement, "Fill");
            Element rim = child(tierElement, "Rim");
            Element shadow = child(tierElement, "Shadow");
            NodeList stops = fill == null ? null : fill.getElementsByTagName("Stop");
            float firstFill = base == null ? 0.0f : base.firstFillOpacity();
            float lastFill = base == null ? 0.0f : base.lastFillOpacity();
            if (stops != null && stops.getLength() > 0) {
                firstFill = floatAttribute((Element) stops.item(0), "opacity", firstFill);
                lastFill = floatAttribute((Element) stops.item(stops.getLength() - 1),
                        "opacity", firstFill);
            }
            Tier tier = new Tier(
                    backing == null ? base == null ? 0xFF0B1226 : base.tintColor()
                            : colorAttribute(backing, "color", 0xFF0B1226),
                    backing == null ? base == null ? 0.0f : base.backingOpacity()
                            : floatAttribute(backing, "opacity", 0.0f),
                    firstFill,
                    lastFill,
                    rim == null ? base == null ? 0.0f : base.rimAlpha()
                            : Math.max(floatAttribute(rim, "topLeftAlpha", 0.0f),
                                    floatAttribute(rim, "bottomRightAlpha", 0.0f)),
                    shadow == null ? base == null ? 0.0f : base.shadowOpacity()
                            : floatAttribute(shadow, "opacity", 0.0f),
                    shadow == null ? base == null ? 0.0f : base.shadowDy()
                            : floatAttribute(shadow, "dy", 0.0f),
                    shadow == null ? base == null ? 0.0f : base.shadowBlur()
                            : floatAttribute(shadow, "blur", 0.0f));
            tiers.put(id, tier);
        }
        if (!tiers.containsKey("window") || !tiers.containsKey("card")
                || !tiers.containsKey("control") || !tiers.containsKey("hud")) {
            throw new IllegalArgumentException("GlassTiers must define window, card, control and hud");
        }
        if (!tiers.containsKey("selected")) tiers.put("selected", tiers.get("control"));
        return Map.copyOf(tiers);
    }

    private static Element requiredChild(Element parent, String name) {
        Element result = child(parent, name);
        if (result == null) throw new IllegalArgumentException("Missing XML element " + name);
        return result;
    }

    private static Element child(Element parent, String name) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element element && name.equals(element.getTagName())) {
                return element;
            }
        }
        return null;
    }

    private static String attribute(Element element, String name) {
        if (!element.hasAttribute(name)) {
            throw new IllegalArgumentException("Missing XML attribute " + name
                    + " on " + element.getTagName());
        }
        return element.getAttribute(name);
    }

    private static float boundedFloat(String value, float fallback, float min, float max) {
        String input = value == null || value.isBlank()
                ? Float.toString(fallback) : value;
        return Math.max(min, Math.min(max, Float.parseFloat(input)));
    }

    private static int boundedInt(String value, int fallback, int min, int max) {
        return Math.max(min, Math.min(max,
                Integer.parseInt(value == null || value.isBlank()
                        ? Integer.toString(fallback) : value)));
    }

    private static float floatAttribute(Element element, String name, float fallback) {
        return element.hasAttribute(name)
                ? boundedFloat(element.getAttribute(name), fallback, 0.0f, 1.0f) : fallback;
    }

    private static int colorAttribute(Element element, String name, int fallback) {
        if (!element.hasAttribute(name)) return fallback;
        String value = element.getAttribute(name);
        if (!value.matches("#[0-9A-Fa-f]{6}")) {
            throw new IllegalArgumentException("Invalid color " + value);
        }
        return 0xFF000000 | Integer.parseInt(value.substring(1), 16);
    }

    public record Tier(int tintColor, float backingOpacity, float firstFillOpacity,
                       float lastFillOpacity, float rimAlpha, float shadowOpacity,
                       float shadowDy, float shadowBlur) {
        public float tintOpacity() {
            return Math.max(0.0f, Math.min(1.0f,
                    backingOpacity + (firstFillOpacity + lastFillOpacity) * 0.5f));
        }
    }

    public record Settings(float bend, float dispersion, float frostPx, float rimShine,
                          float downsample, int passes, int refreshHz, float backgroundDim,
                          float saturation, float brightness, float contrast, int maxRadius,
                          Map<String, Tier> tiers) {
        static Settings defaults() {
            Map<String, Tier> tiers = new LinkedHashMap<>();
            tiers.put("window", new Tier(0xFF0B1226, 0.04f, 0.03f, 0.01f,
                    0.55f, 0.26f, 14.0f, 40.0f));
            tiers.put("card", new Tier(0xFF0B1226, 0.03f, 0.04f, 0.01f,
                    0.50f, 0.16f, 6.0f, 18.0f));
            tiers.put("control", new Tier(0xFF0B1226, 0.04f, 0.10f, 0.04f,
                    0.55f, 0.0f, 0.0f, 0.0f));
            tiers.put("selected", new Tier(0xFF0B1226, 0.04f, 0.38f, 0.18f,
                    0.75f, 0.0f, 0.0f, 0.0f));
            tiers.put("hud", new Tier(0xFF0B1226, 0.34f, 0.08f, 0.03f,
                    0.30f, 0.0f, 0.0f, 0.0f));
            return new Settings(0.0f, 0.0f, 12.0f, 1.0f, 0.5f, 3, 20,
                    0.0f, 1.0f, 1.0f, 1.0f, 22, Map.copyOf(tiers));
        }
    }
}
