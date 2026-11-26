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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

final class TidalGlassFrostConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Glass Frost");
    private static final int PACKAGED_CONFIG_VERSION = 4;
    private static final int MAX_PASSES = 8;
    private static final int MAX_STOPS = 8;
    private static final int MAX_GLOWS = 8;
    private static final Set<String> KNOWN_TAGS = Set.of(
            "TidalGlassFrost", "BackdropPass", "BackdropGrade", "BackgroundDim",
            "GlassParams", "AmbientGlow", "Radial", "Grain", "GlassTiers", "Tier", "Backing",
            "Fill", "Stop", "Rim", "InnerHighlight", "Shadow", "Hover", "Pressed",
            "Refraction",
            "Typography", "Text", "ComponentBindings", "Component", "Performance",
            "Backdrop", "UiSupersample", "ShadowCache", "Batching", "HudBackdropBlur",
            "ShapeRules", "Screen", "HudDefaults", "Stack");
    private static final Bend DEFAULT_BEND = new Bend(0.45f, 0.40f, 0.16f);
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
        boolean startup = !initialized;
        try {
            file = FabricLoader.getInstance().getConfigDir().resolve("tidal-glass-frost.xml");
            Files.createDirectories(file.getParent());
            int previousVersion = Files.exists(file) ? readVersion(file) : -1;
            boolean migratedV2ToV4 = false;
            if (previousVersion < 0) {
                copyPackagedConfig(file, false);
            } else if (previousVersion < PACKAGED_CONFIG_VERSION) {
                Path backup = file.resolveSibling("tidal-glass-frost.xml.previous");
                if (!Files.exists(backup)) Files.copy(file, backup);
                copyPackagedConfig(file, true);
                migratedV2ToV4 = previousVersion == 2
                        && PACKAGED_CONFIG_VERSION == 4;
                LOGGER.info("Upgraded legacy glass frost config; preserved the previous file at {}",
                        backup);
            }
            int version = readVersion(file);
            try (InputStream input = Files.newInputStream(file)) {
                settings = parse(input);
            }
            initialized = true;
            TidalTheme.applyGlassTypography(settings.typography());
            if (startup) {
                LOGGER.info("GLASS_CONFIG path={} version={} migrationV2toV4={} tiers={} "
                                + "componentRadii={}",
                        file.toAbsolutePath(), version,
                        migratedV2ToV4 && version == PACKAGED_CONFIG_VERSION,
                        summarizeTiers(settings), summarizeComponentRadii(settings));
            } else {
                LOGGER.info("Loaded glass frost settings from {}", file);
            }
        } catch (IOException | RuntimeException | javax.xml.parsers.ParserConfigurationException
                 | org.xml.sax.SAXException exception) {
            LOGGER.warn("Could not load glass frost settings from {}; retaining previous values",
                    file == null ? "the Fabric config directory" : file, exception);
        }
    }

    private static void copyPackagedConfig(Path file, boolean replace) throws IOException {
        try (InputStream resource = TidalGlassFrostConfig.class
                .getResourceAsStream("/tidal-glass-frost.xml")) {
            if (resource == null) {
                throw new IOException("Packaged tidal-glass-frost.xml is missing");
            }
            if (replace) Files.copy(resource, file, StandardCopyOption.REPLACE_EXISTING);
            else Files.copy(resource, file);
        }
    }

    private static int readVersion(Path file)
            throws IOException, javax.xml.parsers.ParserConfigurationException,
            org.xml.sax.SAXException {
        try (InputStream input = Files.newInputStream(file)) {
            Element root = readDocument(input).getDocumentElement();
            if (!"TidalGlassFrost".equals(root.getTagName())) {
                throw new IllegalArgumentException("Expected <TidalGlassFrost> root element");
            }
            return boundedInt(root, "version", 1, 1, Integer.MAX_VALUE);
        }
    }

    private static String summarizeTiers(Settings settings) {
        StringJoiner tiers = new StringJoiner(";");
        for (Tier tier : settings.tiers().values()) {
            StringJoiner fillAlphas = new StringJoiner(",");
            for (Stop stop : tier.fill().stops()) {
                fillAlphas.add(Float.toString(stop.opacity()));
            }
            Rim rim = tier.rim();
            tiers.add(tier.id() + "{fill=[" + fillAlphas + "],backing="
                    + Float.toString(tier.backing().opacity()) + ",rim=[tl="
                    + Float.toString(rim.topLeftAlpha()) + ",br="
                    + Float.toString(rim.bottomRightAlpha()) + ",accent="
                    + Float.toString(rim.accentAlpha()) + ",top="
                    + Float.toString(rim.topAlpha()) + ",bottom="
                    + Float.toString(rim.bottomAlpha()) + "]}");
        }
        return tiers.toString();
    }

    private static String summarizeComponentRadii(Settings settings) {
        StringJoiner radii = new StringJoiner(",");
        for (Binding binding : settings.bindings().values()) {
            radii.add(binding.id() + "=" + binding.radius());
        }
        return radii.toString();
    }

    static Settings parse(InputStream input)
            throws javax.xml.parsers.ParserConfigurationException,
            org.xml.sax.SAXException, IOException {
        Element root = readDocument(input).getDocumentElement();
        if (!"TidalGlassFrost".equals(root.getTagName())) {
            throw new IllegalArgumentException("Expected <TidalGlassFrost> root element");
        }
        int version = boundedInt(root, "version", 0, 0, Integer.MAX_VALUE);
        if (version < 2) throw new IllegalArgumentException("Glass frost schema version 2 is required");
        warnUnknownElements(root);

        Element backdrop = requiredChild(root, "BackdropPass");
        requireFalse(backdrop, "blurForeground");
        requireFalse(backdrop, "blurSvg");
        requireFalse(backdrop, "blurBorders");
        requireFalse(backdrop, "blurText");
        if (!"worldAndBackground".equals(attribute(backdrop, "source",
                "worldAndBackground"))) {
            throw new IllegalArgumentException("BackdropPass source must be worldAndBackground");
        }
        String algorithm = attribute(backdrop, "algorithm", "gaussian");
        if (!"gaussian".equals(algorithm) && !"dual-kawase".equals(algorithm)) {
            throw new IllegalArgumentException("Unsupported glass blur algorithm: " + algorithm);
        }
        if ("dual-kawase".equals(algorithm)) {
            LOGGER.warn("The legacy dual-kawase setting is rendered by the Gaussian backdrop pass");
        }
        Element glassParams = optionalChild(root, "GlassParams");
        int frostPx = glassParams == null
                ? boundedInt(backdrop, "frostPx", 28, 8, 40)
                : boundedInt(glassParams, "frostPx", 12, 8, 40);
        float rimShine = glassParams == null ? 1.0f
                : boundedFloat(glassParams, "rimShine", 1.0f, 0.0f, 2.0f);
        int passes = boundedInt(backdrop, "passes", 4, 1, MAX_PASSES);
        float downsample = boundedFloat(backdrop, "downsample", 0.5f, 0.1f, 1.0f);
        if (version < 3) {
            LOGGER.warn("Migrating glass frost v{} backdrop downsample to 0.25", version);
            downsample = 0.25f;
        }
        boolean shared = booleanAttribute(backdrop, "shared", true);
        if (!shared) {
            LOGGER.warn("BackdropPass shared=false is unsupported; enforcing one shared blur pass");
            shared = true;
        }
        Element dim = requiredChild(backdrop, "BackgroundDim");
        float dimOpacity = boundedFloat(dim, "opacity", 0.20f, 0.0f, 1.0f);
        int dimColor = color(dim, "tintColor", 0x0B1226);
        Element gradeElement = requiredChild(backdrop, "BackdropGrade");
        BackdropGrade grade = new BackdropGrade(
                boundedFloat(gradeElement, "saturation", 1.0f, 0.0f, 3.0f),
                boundedFloat(gradeElement, "brightness", 1.0f, 0.0f, 3.0f),
                boundedFloat(gradeElement, "contrast", 1.0f, 0.0f, 3.0f));
        List<Glow> glows = parseGlows(optionalChild(backdrop, "AmbientGlow"));
        float grainOpacity = boundedFloat(requiredChild(backdrop, "Grain"),
                "opacity", 0.0f, 0.0f, 1.0f);
        Element refraction = optionalChild(root, "Refraction");
        Bend bend = new Bend(boundedFloat(glassParams == null ? refraction : glassParams,
                        "bend", DEFAULT_BEND.bend(),
                        0.0f, 2.0f),
                boundedFloat(glassParams == null ? refraction : glassParams,
                        "dispersion", DEFAULT_BEND.dispersion(),
                        0.0f, 2.0f),
                boundedFloat(refraction, "rim", DEFAULT_BEND.rim(), 0.0f, 1.0f));

        Settings builtInDefaults = defaults();
        Map<String, Tier> parsedTiers = parseTiers(requiredChild(root, "GlassTiers"));
        boolean hasModuleCardTier = parsedTiers.containsKey("module-card");
        Map<String, Tier> tiers = new LinkedHashMap<>(parsedTiers);
        for (Map.Entry<String, Tier> entry : builtInDefaults.tiers().entrySet()) {
            if (!tiers.containsKey(entry.getKey())) {
                LOGGER.info("Glass frost tier {} is not specified; using its built-in default",
                        entry.getKey());
                tiers.put(entry.getKey(), entry.getValue());
            }
        }
        Typography typography = parseTypography(requiredChild(root, "Typography"));
        Map<String, Binding> bindings = new LinkedHashMap<>(parseBindings(
                requiredChild(root, "ComponentBindings"), tiers, frostPx,
                builtInDefaults.bindings()));
        if (version < PACKAGED_CONFIG_VERSION && !hasModuleCardTier
                && bindings.containsKey("module-card")) {
            Binding binding = bindings.get("module-card");
            bindings.put("module-card", new Binding(binding.id(), binding.assets(),
                    builtInDefaults.bindings().get("module-card").tier(),
                    binding.selectedTier(), binding.frostPx(), binding.radius(),
                    binding.minWidth(), binding.minHeight(), binding.maxHeight(),
                    binding.showLabel(), binding.iconTextGap()));
        }
        for (Map.Entry<String, Binding> entry : builtInDefaults.bindings().entrySet()) {
            if (!bindings.containsKey(entry.getKey())) {
                LOGGER.info("Glass component binding {} is not specified; using its built-in default",
                        entry.getKey());
                bindings.put(entry.getKey(), entry.getValue());
            }
        }
        Performance performance = parsePerformance(optionalChild(root, "Performance"));
        ShapeRules shapeRules = parseShapeRules(optionalChild(root, "ShapeRules"));
        boolean hideVanillaCrosshair = booleanAttribute(
                optionalChild(root, "Screen"), "hideVanillaCrosshair", false);
        HudDefaults hudDefaults = parseHudDefaults(optionalChild(root, "HudDefaults"));
        for (String id : List.of("main-window", "sidebar-item",
                "category-tab", "icon-badge", "module-card", "hud-inspector-drawer",
                "hud-inspector-button", "hud-inspector-pill", "pill-control",
                "settings-tab", "segmented-option", "status-box", "page-nav",
                "keystroke-key", "hud-widget")) {
            if (!bindings.containsKey(id)) {
                throw new IllegalArgumentException("Missing glass component binding: " + id);
            }
        }
        return new Settings(frostPx, passes, downsample, shared, dimOpacity, dimColor,
                grade, glows, grainOpacity, Collections.unmodifiableMap(bindings),
                Collections.unmodifiableMap(tiers), typography, performance,
                shapeRules, bend, rimShine, hideVanillaCrosshair, hudDefaults);
    }

    private static Performance parsePerformance(Element element) {
        Element backdrop = optionalChild(element, "Backdrop");
        String cache = attribute(backdrop, "cache", "onOpen");
        if (!"onOpen".equals(cache)) {
            throw new IllegalArgumentException("Performance Backdrop cache must be onOpen");
        }
        Element supersample = optionalChild(element, "UiSupersample");
        String defaultAa = attribute(supersample, "default", "native");
        if (!"native".equalsIgnoreCase(defaultAa)) {
            throw new IllegalArgumentException("UiSupersample default must be native");
        }
        Element shadow = optionalChild(element, "ShadowCache");
        Element batching = optionalChild(element, "Batching");
        Element hudBlur = optionalChild(element, "HudBackdropBlur");
        boolean hudBlurEnabled = booleanAttribute(hudBlur, "enabled", false);
        if (hudBlurEnabled) {
            throw new IllegalArgumentException("HUD backdrop blur must be disabled");
        }
        return new Performance(
                boundedInt(backdrop, "refreshHz", 20, 1, 60),
                booleanAttribute(shadow, "enabled", true),
                booleanAttribute(batching, "enabled", true),
                false);
    }

    private static ShapeRules parseShapeRules(Element element) {
        String type = attribute(element, "type", "rounded-rect");
        String aa = attribute(element, "aa", "sdf");
        if (!"rounded-rect".equals(type) || !"sdf".equals(aa)) {
            throw new IllegalArgumentException("Shapes must use rounded-rect SDF antialiasing");
        }
        if (boundedFloat(element, "cornerSmoothing", 0.0f, 0.0f, 0.0f) != 0.0f) {
            throw new IllegalArgumentException("Rounded-rect corner smoothing must be zero");
        }
        boolean drawAssetsAsShape = booleanAttribute(element, "drawAssetsAsShape", false);
        if (drawAssetsAsShape) {
            throw new IllegalArgumentException("Shape assets must not be drawn as shape fills");
        }
        return new ShapeRules(boundedInt(element, "maxRadius", 22, 1, 64));
    }

    private static HudDefaults parseHudDefaults(Element element) {
        Element stack = optionalChild(element, "Stack");
        String anchor = attribute(stack, "anchor", "top-left");
        String order = attribute(stack, "order", "fps,cps,keystrokes");
        if (!"top-left".equals(anchor) || !"fps,cps,keystrokes".equals(order)) {
            throw new IllegalArgumentException(
                    "HUD default stack must be fps,cps,keystrokes at top-left");
        }
        return new HudDefaults(boundedInt(element, "edgePadding", 10, 0, 64),
                boundedInt(element, "gap", 6, 0, 64),
                booleanAttribute(element, "clampToScreen", true),
                booleanAttribute(element, "resolveOverlaps", true),
                booleanAttribute(element, "newLayoutsOnly", true));
    }

    private static Document readDocument(InputStream input)
            throws javax.xml.parsers.ParserConfigurationException,
            org.xml.sax.SAXException, IOException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(input);
    }

    private static void warnUnknownElements(Element parent) {
        if (!KNOWN_TAGS.contains(parent.getTagName())) {
            LOGGER.warn("Unknown glass frost XML element <{}>", parent.getTagName());
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element element) warnUnknownElements(element);
        }
    }

    private static List<Glow> parseGlows(Element parent) {
        List<Glow> glows = new ArrayList<>();
        if (parent == null) return List.of();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Radial".equals(element.getTagName())) {
                continue;
            }
            glows.add(new Glow(percentage(element, "cx", 0.5f, 0.0f, 1.0f),
                    percentage(element, "cy", 0.5f, 0.0f, 1.0f),
                    percentage(element, "radius", 0.5f, 0.001f, 2.0f),
                    color(element, "color", 0x2B52FB),
                    boundedFloat(element, "opacity", 0.0f, 0.0f, 1.0f)));
            if (glows.size() > MAX_GLOWS) {
                throw new IllegalArgumentException("AmbientGlow supports at most " + MAX_GLOWS
                        + " radial lights");
            }
        }
        return List.copyOf(glows);
    }

    private static Map<String, Tier> parseTiers(Element parent) {
        Map<String, Element> definitions = new LinkedHashMap<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Tier".equals(element.getTagName())) {
                continue;
            }
            String id = attribute(element, "id", "").trim();
            if (id.isEmpty() || definitions.putIfAbsent(id, element) != null) {
                throw new IllegalArgumentException("Missing or duplicate glass tier id");
            }
        }
        Map<String, Tier> resolved = new LinkedHashMap<>();
        Set<String> resolving = new LinkedHashSet<>();
        for (String id : definitions.keySet()) resolveTier(id, definitions, resolved, resolving);
        return Collections.unmodifiableMap(resolved);
    }

    private static Tier resolveTier(String id, Map<String, Element> definitions,
                                    Map<String, Tier> resolved, Set<String> resolving) {
        Tier tier = resolved.get(id);
        if (tier != null) return tier;
        Element definition = definitions.get(id);
        if (definition == null) throw new IllegalArgumentException("Unknown glass tier: " + id);
        if (!resolving.add(id)) throw new IllegalArgumentException("Glass tier inheritance cycle at " + id);
        String parentId = attribute(definition, "extends", "").trim();
        Tier base = parentId.isEmpty() ? defaultTier(id)
                : resolveTier(parentId, definitions, resolved, resolving);
        tier = parseTier(id, definition, base);
        resolving.remove(id);
        resolved.put(id, tier);
        return tier;
    }

    private static Tier parseTier(String id, Element element, Tier base) {
        Element backingElement = optionalChild(element, "Backing");
        Backing backing = backingElement == null ? base.backing()
                : new Backing(color(backingElement, "color", base.backing().color()),
                boundedFloat(backingElement, "opacity", base.backing().opacity(), 0.0f, 1.0f));
        Element fillElement = optionalChild(element, "Fill");
        Fill fill = fillElement == null ? base.fill() : parseFill(fillElement);
        Element rimElement = optionalChild(element, "Rim");
        Rim rim = rimElement == null ? base.rim() : parseRim(rimElement, base.rim());
        Element highlightElement = optionalChild(element, "InnerHighlight");
        InnerHighlight highlight = highlightElement == null ? base.innerHighlight()
                : parseInnerHighlight(highlightElement);
        Element shadowElement = optionalChild(element, "Shadow");
        Shadow shadow = shadowElement == null ? base.shadow() : parseShadow(shadowElement);
        Element hoverElement = optionalChild(element, "Hover");
        Hover hover = hoverElement == null ? base.hover() : new Hover(
                boundedFloat(hoverElement, "fillBoost", base.hover().fillBoost(), -1.0f, 1.0f),
                boundedFloat(hoverElement, "rimBoost", base.hover().rimBoost(), -1.0f, 1.0f));
        Element pressedElement = optionalChild(element, "Pressed");
        Pressed pressed = pressedElement == null ? base.pressed() : new Pressed(
                boundedFloat(pressedElement, "fillBoost", base.pressed().fillBoost(),
                        -1.0f, 1.0f),
                boundedFloat(pressedElement, "rimBoost", base.pressed().rimBoost(),
                        -1.0f, 1.0f));
        return new Tier(id, backing, fill, rim, highlight, shadow, hover, pressed);
    }

    private static Tier defaultTier(String id) {
        return new Tier(id, new Backing(0x0B1226, 0.10f),
                new Fill(List.of(new Stop(0, 0xFFFFFF, 0.13f),
                        new Stop(1, 0xDCE8FF, 0.05f)), 0.0f, 1.0f),
                new Rim(1, 135, 0xFFFFFF, 0.30f, 0xFFFFFF, 0.05f,
                        0x2B52FB, 0.0f, 1.0f, 0.30f, 0.05f),
                null, null, new Hover(0, 0), new Pressed(0, 0));
    }

    private static Fill parseFill(Element fill) {
        List<Stop> stops = new ArrayList<>();
        NodeList children = fill.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Stop".equals(element.getTagName())) {
                continue;
            }
            float offset = boundedFloat(element, "offset", -1.0f, 0.0f, 1.0f);
            if (offset < 0.0f) {
                throw new IllegalArgumentException("Fill Stop requires an offset");
            }
            if (!stops.isEmpty() && offset < stops.get(stops.size() - 1).offset()) {
                throw new IllegalArgumentException("Fill offsets must be ordered");
            }
            stops.add(new Stop(offset, color(element, "color", 0xFFFFFF),
                    boundedFloat(element, "opacity", 0.0f, 0.0f, 1.0f)));
            if (stops.size() > MAX_STOPS) {
                throw new IllegalArgumentException("Fill supports at most " + MAX_STOPS
                        + " gradient stops");
            }
        }
        if (stops.size() < 2) {
            throw new IllegalArgumentException("Fill requires at least two gradient stops");
        }
        return new Fill(List.copyOf(stops), percentage(fill, "y1", 0.0f, 0.0f, 1.0f),
                percentage(fill, "y2", 1.0f, 0.0f, 1.0f));
    }

    private static Rim parseRim(Element element, Rim fallback) {
        float topAlpha = boundedFloat(element, "topLeftAlpha",
                fallback.topLeftAlpha(), 0.0f, 1.0f);
        float bottomAlpha = boundedFloat(element, "bottomRightAlpha",
                fallback.bottomRightAlpha(), 0.0f, 1.0f);
        return new Rim(boundedFloat(element, "width", fallback.width(), 0.25f, 8.0f),
                boundedFloat(element, "angle", fallback.angle(), -360.0f, 360.0f),
                color(element, "topLeft", fallback.topLeftColor()), topAlpha,
                color(element, "bottomRight", fallback.bottomRightColor()), bottomAlpha,
                color(element, "accentColor", fallback.accentColor()),
                boundedFloat(element, "accentAlpha", fallback.accentAlpha(), 0.0f, 1.0f),
                1.0f, topAlpha, bottomAlpha);
    }

    private static InnerHighlight parseInnerHighlight(Element element) {
        String edge = attribute(element, "edge", "top");
        if (!"top".equals(edge)) throw new IllegalArgumentException("Unsupported highlight edge " + edge);
        return new InnerHighlight(boundedFloat(element, "width", 1.0f, 0.25f, 8.0f),
                color(element, "color", 0xFFFFFF),
                boundedFloat(element, "opacity", 0.0f, 0.0f, 1.0f));
    }

    private static Shadow parseShadow(Element element) {
        boolean outsideOnly = booleanAttribute(element, "outsideOnly", true);
        if (!outsideOnly) throw new IllegalArgumentException("Glass shadows must be outside-only");
        return new Shadow(boundedFloat(element, "dx", 0.0f, -128.0f, 128.0f),
                boundedFloat(element, "dy", 0.0f, -128.0f, 128.0f),
                boundedFloat(element, "blur", 0.0f, 0.0f, 64.0f),
                color(element, "color", 0x000000),
                boundedFloat(element, "opacity", 0.0f, 0.0f, 1.0f));
    }

    private static Map<String, Binding> parseBindings(Element parent,
                                                       Map<String, Tier> tiers,
                                                       int defaultFrost,
                                                       Map<String, Binding> defaultBindings) {
        Map<String, Binding> bindings = new LinkedHashMap<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element element) || !"Component".equals(element.getTagName())) {
                continue;
            }
            String id = attribute(element, "id", "").trim();
            if (id.isEmpty() || bindings.containsKey(id)) {
                throw new IllegalArgumentException("Missing or duplicate glass component id");
            }
            if (!defaultBindings.containsKey(id)) {
                LOGGER.warn("Glass component binding {} has no native renderer id", id);
            }
            Set<String> assets = new LinkedHashSet<>();
            for (String asset : attribute(element, "asset", "").split(",")) {
                if (!asset.isBlank()) {
                    String assetId = bindingAssetId(asset);
                    assets.add(assetId);
                    if (!hasBundledGlassAsset(assetId)) {
                        LOGGER.warn("Glass component binding {} references missing SVG asset {}",
                                id, assetId);
                    }
                }
            }
            String tier = attribute(element, "tier", "").trim();
            if (!tiers.containsKey(tier)) throw new IllegalArgumentException(
                    "Component " + id + " references unknown tier " + tier);
            Binding defaultBinding = defaultBindings.get(id);
            String selectedTier = attribute(element, "selectedTier",
                    defaultBinding == null ? "" : defaultBinding.selectedTier()).trim();
            if (!selectedTier.isEmpty() && !tiers.containsKey(selectedTier)) {
                throw new IllegalArgumentException("Component " + id
                        + " references unknown selected tier " + selectedTier);
            }
            int frost = boundedInt(element, "frostOverridePx", defaultFrost, 8, 40);
            int defaultRadius = switch (id) {
                case "main-window" -> 22;
                case "hud-inspector-drawer" -> 18;
                case "settings-tab", "sidebar-item", "category-tab", "icon-badge" -> 12;
                case "segmented-option", "page-nav" -> 10;
                case "keystroke-key" -> 8;
                case "hud-widget" -> 9;
                case "pill-control", "hud-inspector-pill" -> 12;
                default -> 16;
            };
            int radius = boundedInt(element, "radius", defaultRadius, 1, 999);
            int minWidth = boundedInt(element, "minWidth", 0, 0, Integer.MAX_VALUE);
            int minHeight = boundedInt(element, "minHeight", 0, 0, Integer.MAX_VALUE);
            int maxHeight = boundedInt(element, "maxHeight", Integer.MAX_VALUE,
                    1, Integer.MAX_VALUE);
            boolean showLabel = booleanAttribute(element, "showLabel", false);
            int iconTextGap = boundedInt(element, "iconTextGap", 8, 0, 64);
            bindings.put(id, new Binding(id, assets, tier, selectedTier, frost, radius,
                    minWidth, minHeight, maxHeight, showLabel, iconTextGap));
        }
        return Collections.unmodifiableMap(bindings);
    }

    private static String bindingAssetId(String value) {
        String path = value.trim();
        String resourcePrefix = "assets/tidal/textures/gui/liquid-glass/";
        if (path.startsWith(resourcePrefix)) {
            path = path.substring(resourcePrefix.length());
            if (!path.endsWith(".svg")) {
                throw new IllegalArgumentException("Glass asset path must end in .svg: " + value);
            }
            path = path.substring(0, path.length() - ".svg".length());
        } else if (path.startsWith("assets/")) {
            throw new IllegalArgumentException("Unknown glass asset resource root: " + value);
        }
        return path;
    }

    private static boolean hasBundledGlassAsset(String assetId) {
        return TidalGlassFrostConfig.class.getResource(
                "/assets/tidal/textures/gui/liquid-glass/" + assetId + ".svg") != null;
    }

    private static Typography parseTypography(Element parent) {
        Element text = requiredChild(parent, "Text");
        int primary = color(text, "primary", 0xF5F8FF);
        int secondary = color(text, "secondary", primary);
        float secondaryAlpha = boundedFloat(text, "secondaryAlpha", 0.90f, 0.0f, 1.0f);
        String shadowValue = attribute(text, "shadow", "0 1 2 #000000 0.35").trim();
        String[] parts = shadowValue.split("\\s+");
        if (parts.length != 5) {
            throw new IllegalArgumentException(
                    "Typography Text shadow must be 'x y blur #RRGGBB opacity'");
        }
        float x = Float.parseFloat(parts[0]);
        float y = Float.parseFloat(parts[1]);
        float blur = Float.parseFloat(parts[2]);
        int shadowColor = parseColor(parts[3], "shadow");
        float shadowOpacity = Float.parseFloat(parts[4]);
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(blur)
                || !Float.isFinite(shadowOpacity) || Math.abs(x) > 8 || Math.abs(y) > 8
                || blur < 0 || blur > 16 || shadowOpacity < 0 || shadowOpacity > 1) {
            throw new IllegalArgumentException("Typography shadow values are out of range");
        }
        float labelAlpha = boundedFloat(text, "labelAlpha", 0.84f, 0.0f, 1.0f);
        float disabledAlpha = boundedFloat(text, "disabledAlpha", 0.70f, 0.0f, 1.0f);
        return new Typography(primary, secondary, secondaryAlpha, labelAlpha, disabledAlpha,
                new TextShadow(x, y, blur, shadowColor, shadowOpacity));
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
        if (parent == null) return null;
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element element && name.equals(element.getTagName())) return element;
        }
        return null;
    }

    private static String attribute(Element element, String name, String fallback) {
        if (element == null) return fallback;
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

    private static float percentage(Element element, String name, float fallback,
                                    float minimum, float maximum) {
        String value = attribute(element, name, "");
        if (value.isEmpty()) return fallback;
        boolean percent = value.endsWith("%");
        if (percent) value = value.substring(0, value.length() - 1);
        float parsed = Float.parseFloat(value);
        if (percent) parsed /= 100.0f;
        if (!Float.isFinite(parsed) || parsed < minimum || parsed > maximum) {
            throw new IllegalArgumentException(name + " must be between " + minimum + " and "
                    + maximum);
        }
        return parsed;
    }

    private static boolean booleanAttribute(Element element, String name, boolean fallback) {
        String value = attribute(element, name, "");
        if (value.isEmpty()) return fallback;
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException(name + " must be true or false");
    }

    private static int color(Element element, String name, int fallback) {
        String value = attribute(element, name, "");
        return value.isEmpty() ? fallback : parseColor(value, name);
    }

    private static int parseColor(String value, String name) {
        if (value.startsWith("#")) value = value.substring(1);
        if (value.length() != 6) {
            throw new IllegalArgumentException(name + " must be a #RRGGBB color");
        }
        return Integer.parseInt(value, 16);
    }

    private static Settings defaults() {
        Map<String, Tier> tiers = new LinkedHashMap<>();
        Tier control = new Tier("control", new Backing(0x0B1226, 0.08f),
                new Fill(List.of(new Stop(0, 0xFFFFFF, 0.17f),
                        new Stop(1, 0xDCE8FF, 0.07f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.34f, 0xFFFFFF, 0.07f,
                        0x2B52FB, 0, 1, 0.34f, 0.07f),
                null, null, new Hover(0.06f, 0.10f), new Pressed(-0.04f, 0));
        Tier selected = new Tier("selected", new Backing(0x0B1226, 0.0f),
                new Fill(List.of(new Stop(0, 0x2B52FB, 0.34f),
                        new Stop(1, 0x2B52FB, 0.14f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.40f, 0xFFFFFF, 0.07f,
                        0x6F8CFF, 0.65f, 1, 0.40f, 0.07f),
                null, null, control.hover(), control.pressed());
        Tier card = new Tier("card", new Backing(0x0B1226, 0.10f),
                new Fill(List.of(new Stop(0, 0xFFFFFF, 0.13f),
                        new Stop(1, 0xDCE8FF, 0.05f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.30f, 0xFFFFFF, 0.05f,
                        0x2B52FB, 0, 1, 0.30f, 0.05f),
                new InnerHighlight(1, 0xFFFFFF, 0.16f),
                new Shadow(0, 6, 18, 0, 0.22f), new Hover(0.05f, 0.10f),
                new Pressed(0, 0));
        Tier moduleCard = new Tier("module-card", new Backing(0x0B1226, 0.0f),
                card.fill(), card.rim(), card.innerHighlight(), card.shadow(),
                card.hover(), card.pressed());
        Tier hud = new Tier("hud", new Backing(0x0B1226, 0.34f),
                new Fill(List.of(new Stop(0, 0xFFFFFF, 0.08f),
                        new Stop(1, 0xFFFFFF, 0.03f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.22f, 0xFFFFFF, 0.05f,
                        0x2B52FB, 0, 1, 0.22f, 0.05f),
                null, null, new Hover(0, 0), new Pressed(0, 0));
        Tier hudActive = new Tier("hud-active", new Backing(0x0B1226, 0.10f),
                new Fill(List.of(new Stop(0, 0x3D63FF, 0.36f),
                        new Stop(1, 0x2B52FB, 0.20f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.22f, 0xFFFFFF, 0.05f,
                        0x8BA3FF, 0.60f, 1, 0.22f, 0.05f),
                null, null, new Hover(0, 0), new Pressed(0, 0));
        Tier window = new Tier("window", new Backing(0x0B1226, 0.12f),
                new Fill(List.of(new Stop(0, 0xFFFFFF, 0.14f),
                        new Stop(1, 0xDCE8FF, 0.05f)), 0, 1),
                new Rim(1, 135, 0xFFFFFF, 0.38f, 0xFFFFFF, 0.06f,
                        0x2B52FB, 0, 1, 0.38f, 0.06f),
                new InnerHighlight(1, 0xFFFFFF, 0.20f),
                new Shadow(0, 14, 40, 0, 0.30f), new Hover(0, 0), new Pressed(0, 0));
        tiers.put("window", window);
        tiers.put("card", card);
        tiers.put("module-card", moduleCard);
        tiers.put("control", control);
        tiers.put("selected", selected);
        tiers.put("hud", hud);
        tiers.put("hud-active", hudActive);
        Map<String, Binding> bindings = new LinkedHashMap<>();
        addDefault(bindings, "main-window", Set.of("tidal/ui/polyglass_window_frame"),
                "window", null, 22, Integer.MAX_VALUE);
        addDefault(bindings, "sidebar-item", Set.of(), "control", "selected", 12,
                Integer.MAX_VALUE);
        addDefault(bindings, "category-tab", Set.of(), "control", "selected", 12,
                Integer.MAX_VALUE);
        addDefault(bindings, "icon-badge", Set.of(), "control", null, 12,
                Integer.MAX_VALUE);
        addDefault(bindings, "module-card",
                Set.of("tidal/ui/polyglass_module_card", "tidal/ui/polyglass_module_card_hover"),
                "module-card", "selected", 14, Integer.MAX_VALUE);
        addDefault(bindings, "hud-inspector-drawer",
                Set.of("tidal/ui/polyglass_hud_studio_drawer"),
                "window", null, 18, Integer.MAX_VALUE);
        addDefault(bindings, "hud-inspector-button", Set.of(), "control", null, 10, 48);
        addDefault(bindings, "hud-inspector-pill", Set.of(), "control", null, 12, 48);
        addDefault(bindings, "pill-control",
                Set.of("tidal/ui/polyglass_card", "tidal/ui/polyglass_card_hover",
                        "components/field_default", "components/field_focus"),
                "control", "selected", 12, 48);
        addDefault(bindings, "settings-tab", Set.of(), "control", "selected", 12, 48);
        addDefault(bindings, "segmented-option", Set.of(), "control", "selected", 10,
                Integer.MAX_VALUE);
        addDefault(bindings, "status-box", Set.of(), "card", null, 14,
                Integer.MAX_VALUE);
        addDefault(bindings, "page-nav", Set.of(), "control", null, 12,
                Integer.MAX_VALUE);
        addDefault(bindings, "keystroke-key", Set.of(), "hud", "hud-active", 8,
                Integer.MAX_VALUE);
        addDefault(bindings, "hud-widget", Set.of(), "hud", null, 9,
                Integer.MAX_VALUE);
        addDefault(bindings, "tooltip", Set.of("components/tooltip"), "card", null, 8,
                Integer.MAX_VALUE);
        addDefault(bindings, "popover", Set.of("components/panel", "components/card_default"),
                "window", null, 16, Integer.MAX_VALUE);
        addDefault(bindings, "search-field",
                Set.of("components/field_default", "components/field_focus"),
                "control", null, 10, 48);
        addDefault(bindings, "dropdown", Set.of("components/panel", "components/card_default"),
                "window", null, 12, Integer.MAX_VALUE);
        addDefault(bindings, "context-menu",
                Set.of("components/panel", "components/card_default"),
                "window", null, 12, Integer.MAX_VALUE);
        addDefault(bindings, "notification",
                Set.of("components/panel", "components/card_default"),
                "card", null, 12, Integer.MAX_VALUE);
        addDefault(bindings, "first-launch",
                Set.of("tidal/ui/polyglass_card", "tidal/ui/polyglass_card_hover"),
                "card", null, 12, Integer.MAX_VALUE);
        addDefault(bindings, "theme-preview",
                Set.of("tidal/ui/polyglass_module_card_hover"),
                "selected", null, 12, 48);
        addDefault(bindings, "brand-card",
                Set.of("components/menu_card"), "card", null, 16, Integer.MAX_VALUE);
        addDefault(bindings, "title-button",
                Set.of("components/menu_button", "components/menu_button_hover"),
                "control", null, 12, 48);
        addDefault(bindings, "title-icon-button",
                Set.of("components/menu_icon_button", "components/menu_icon_button_hover"),
                "control", null, 12, 48);
        Typography typography = new Typography(0xF5F8FF, 0xF5F8FF, 0.72f, 0.80f, 0.62f,
                new TextShadow(0, 1, 2, 0, 0.35f));
        List<Glow> glows = List.of(new Glow(0.12f, 0.08f, 0.55f, 0x2B52FB, 0.34f),
                new Glow(0.92f, 0.96f, 0.60f, 0x8B5CF6, 0.26f),
                new Glow(0.55f, 0.50f, 0.45f, 0x38BDF8, 0.10f));
        return new Settings(28, 4, 0.5f, true, 0.20f, 0x0B1226,
                new BackdropGrade(1.35f, 1.12f, 0.94f), glows, 0.025f,
                bindings, tiers, typography, new Performance(20, true, true, false),
                new ShapeRules(22), DEFAULT_BEND, 1.0f, false,
                new HudDefaults(10, 6, true, true, true));
    }

    private static void addDefault(Map<String, Binding> bindings, String id, Set<String> assets,
                                   String tier, String selectedTier, int radius, int maxHeight) {
        bindings.put(id, new Binding(id, assets, tier,
                selectedTier == null ? "" : selectedTier, 28, radius,
                0, 0, maxHeight, false, 8));
    }

    record Settings(int frostPx, int passes, float downsample, boolean shared,
                    float dimOpacity, int dimColor, BackdropGrade grade, List<Glow> glows,
                    float grainOpacity, Map<String, Binding> bindings, Map<String, Tier> tiers,
                    Typography typography, Performance performance, ShapeRules shapeRules,
                    Bend bend, float rimShine, boolean hideVanillaCrosshair,
                    HudDefaults hudDefaults) {
        Style styleFor(String assetPath, int width, int height) {
            return styleFor(null, assetPath, width, height, false, false, false);
        }

        Style styleFor(String componentId, String assetPath, int width, int height,
                       boolean selected, boolean hovered, boolean pressed) {
            boolean explicitBinding = componentId != null && !componentId.isBlank();
            Binding binding = explicitBinding ? bindings.get(componentId)
                    : bindingForAsset(assetPath, width, height);
            if (binding == null) {
                if (!explicitBinding) return null;
                String fallbackTierId = "card";
                if (!componentId.startsWith("hud-inspector-")
                        && (componentId.startsWith("hud-")
                        || "keystroke-key".equals(componentId))) {
                    fallbackTierId = "hud";
                }
                Tier fallbackTier = tiers.get(fallbackTierId);
                if (fallbackTier == null) {
                    LOGGER.warn("Glass binding {} is missing and tier {} is unavailable",
                            componentId, fallbackTierId);
                    return null;
                }
                LOGGER.warn("Glass binding {} is missing; using neutral {} tier fallback",
                        componentId, fallbackTierId);
                return new Style(componentId, frostPx,
                        Math.min(12, shapeRules.maxRadius()), fallbackTier,
                        hovered, pressed, fallbackTier.fill().stops(),
                        fallbackTier.rim(), bend);
            }
            if (!explicitBinding && (width < binding.minWidth()
                    || height < binding.minHeight() || height > binding.maxHeight())) return null;
            String selectedTier = binding.selectedTier();
            String tierId = selected && selectedTier != null && !selectedTier.isEmpty()
                    ? selectedTier : binding.tier();
            Tier tier = tiers.get(tierId);
            if (tier == null) throw new IllegalStateException("Missing resolved glass tier " + tierId);
            return new Style(binding.id(), binding.frostPx(),
                    Math.min(binding.radius(), shapeRules.maxRadius()), tier,
                    hovered, pressed, tier.fill().stops(), tier.rim(), bend);
        }

        private Binding bindingForAsset(String assetPath, int width, int height) {
            for (Binding binding : bindings.values()) {
                if (binding.assets().contains(assetPath) && width >= binding.minWidth()
                        && height >= binding.minHeight() && height <= binding.maxHeight()) {
                    return binding;
                }
            }
            return null;
        }
    }

    record Binding(String id, Set<String> assets, String tier, String selectedTier,
                   int frostPx, int radius, int minWidth, int minHeight, int maxHeight,
                   boolean showLabel, int iconTextGap) {}
    record Style(String componentId, int frostPx, int radius, Tier tier,
                 boolean hovered, boolean pressed, List<Stop> fills, Rim rim, Bend bend) {}
    record Tier(String id, Backing backing, Fill fill, Rim rim, InnerHighlight innerHighlight,
                Shadow shadow, Hover hover, Pressed pressed) {}
    record Backing(int color, float opacity) {}
    record Fill(List<Stop> stops, float y1, float y2) {}
    record Stop(float offset, int color, float opacity) {}
    record Rim(float width, float angle, int topLeftColor, float topLeftAlpha,
               int bottomRightColor, float bottomRightAlpha, int accentColor,
               float accentAlpha, float intensity, float topAlpha, float bottomAlpha) {}
    record InnerHighlight(float width, int color, float opacity) {}
    record Shadow(float dx, float dy, float blur, int color, float opacity) {}
    record Hover(float fillBoost, float rimBoost) {}
    record Pressed(float fillBoost, float rimBoost) {}
    record Bend(float bend, float dispersion, float rim) {}
    record BackdropGrade(float saturation, float brightness, float contrast) {}
    record Glow(float cx, float cy, float radius, int color, float opacity) {}
    record TextShadow(float x, float y, float blur, int color, float opacity) {}
    record Typography(int primary, int secondary, float secondaryAlpha,
                      float labelAlpha, float disabledAlpha, TextShadow shadow) {}
    record Performance(int refreshHz, boolean shadowCacheEnabled, boolean batchingEnabled,
                       boolean hudBackdropBlurEnabled) {}
    record ShapeRules(int maxRadius) {}
    record HudDefaults(int edgePadding, int gap, boolean clampToScreen,
                       boolean resolveOverlaps, boolean newLayoutsOnly) {}
}
