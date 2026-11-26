package cc.tidal.tidal;

import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.draw.DrawContext;
import dev.tidal.graphine.draw.GlyphLayout;
import dev.tidal.graphine.text.GraphineText;
import dev.tidal.graphine.theme.GraphineMaterial;
import dev.tidal.graphine.ui.Constraints;
import dev.tidal.graphine.ui.GraphineNode;
import dev.tidal.graphine.ui.GraphineWindowFrame;

import java.util.ArrayList;
import java.util.List;

final class TidalGraphineScreenRoot extends GraphineNode {
    private static final int SURFACE = 0;
    private static final int RECT = 1;
    private static final int TEXT = 2;
    private static final int ICON = 3;
    private static final int BORDER = 4;

    private final GraphineWindowFrame frame = new GraphineWindowFrame();
    private final int windowWidth;
    private final int windowHeight;
    private final int screenX;
    private final int screenY;
    private final List<Command> commands = new ArrayList<>();
    private final List<Clip> clipStack = new ArrayList<>();
    private Clip clip;
    private int screenDimColor;
    private int viewportWidth;
    private int viewportHeight;
    private int screenOverlayColor;

    TidalGraphineScreenRoot(int windowWidth, int windowHeight, int screenX, int screenY) {
        this.windowWidth = windowWidth;
        this.windowHeight = windowHeight;
        this.screenX = screenX;
        this.screenY = screenY;
        frame.setWidthSpec(windowWidth);
        frame.setHeightSpec(windowHeight);
        frame.setParent(this);
    }

    void beginFrame() {
        commands.clear();
        clipStack.clear();
        clip = null;
        screenOverlayColor = 0;
    }

    void setScreenDim(int color, int width, int height) {
        screenDimColor = color;
        viewportWidth = width;
        viewportHeight = height;
    }

    void setScreenOverlay(int color) {
        screenOverlayColor = color;
    }

    void queueGlassSurface(String path, int x, int y, int width, int height, int tint) {
        queueAsset(path, x, y, width, height, tint);
    }

    void queueAsset(String path, int x, int y, int width, int height, int tint) {
        if (width <= 0 || height <= 0 || path.endsWith("polyglass_window_frame")) return;
        float alpha = ((tint >>> 24) & 255) / 255f;
        if (path.startsWith("borders/")) {
            int color = path.contains("focus") ? TidalUi.ACCENT
                    : path.contains("selected") ? TidalTheme.BORDER_ELEVATED : TidalUi.PRIMARY;
            commands.add(command(BORDER, x, y, width, height,
                    TidalUi.withOpacity(color, alpha), 0f, 0f, null, null, false));
            return;
        }
        if (isIcon(path)) {
            String assetPath = LiquidGlassAssets.require(path).path();
            commands.add(command(ICON, x, y, width, height, tint, 0f, 0f,
                    null, assetPath, false));
            return;
        }

        boolean selected = path.contains("selected") || path.contains("hover");
        boolean accent = path.contains("button_primary");
        boolean control = path.contains("button") || path.contains("control")
                || path.contains("input") || path.contains("field");
        commands.add(command(SURFACE, x, y, width, height, tint,
                selected ? 1f : control ? 2f : accent ? 3f : 0f,
                alpha, path, null, false));
    }

    void queueRect(int x, int y, int width, int height, int color, float radius) {
        if (width <= 0 || height <= 0) return;
        commands.add(command(RECT, x, y, width, height, color, radius, 0f,
                null, null, false));
    }

    void queueText(String text, int x, int y, float size, int color, boolean bold) {
        if (text == null || text.isEmpty()) return;
        commands.add(command(TEXT, x, y, 0, 0, color, size, 0f, text, null, bold));
    }

    void queueText(String text, int x, int y, float size, int color, boolean bold,
                   int clipX, int clipY, int clipWidth, int clipHeight) {
        pushClip(clipX, clipY, clipWidth, clipHeight);
        queueText(text, x, y, size, color, bold);
        popClip();
    }

    void pushClip(int x, int y, int width, int height) {
        clipStack.add(clip);
        Clip next = new Clip(x - screenX, y - screenY, Math.max(0, width),
                Math.max(0, height), 0f);
        if (clip == null) {
            clip = next;
        } else {
            float left = Math.max(clip.x, next.x);
            float top = Math.max(clip.y, next.y);
            float right = Math.min(clip.x + clip.width, next.x + next.width);
            float bottom = Math.min(clip.y + clip.height, next.y + next.height);
            clip = new Clip(left, top, Math.max(0f, right - left),
                    Math.max(0f, bottom - top), next.radius);
        }
    }

    void popClip() {
        clip = clipStack.remove(clipStack.size() - 1);
    }

    @Override public int childCount() { return 0; }

    @Override
    public GraphineNode childAt(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    @Override
    public void measure(Constraints constraints) {
        setWidth(constraints.constrainW(windowWidth));
        setHeight(constraints.constrainH(windowHeight));
        frame.measure(Constraints.Companion.tight(getWidth(), getHeight()));
    }

    @Override
    public void layout() {
        frame.layout();
    }

    @Override
    public void draw(DrawContext context) {
        if (screenDimColor != 0 && viewportWidth > 0 && viewportHeight > 0) {
            context.push();
            context.translate(-screenX, -screenY);
            fill(context, 0f, 0f, viewportWidth, viewportHeight, screenDimColor, 0f);
            context.pop();
        }
        if (screenOverlayColor != 0 && viewportWidth > 0 && viewportHeight > 0) {
            context.push();
            context.translate(-screenX, -screenY);
            fill(context, 0f, 0f, viewportWidth, viewportHeight, screenOverlayColor, 0f);
            context.pop();
        }
        context.push();
        frame.draw(context);
        context.clipRoundRect(0f, 0f, windowWidth, windowHeight, 16f);
        for (Command command : commands) drawCommand(context, command);
        context.pop();
    }

    private void drawCommand(DrawContext context, Command c) {
        context.push();
        if (c.clip != null) {
            context.clipRoundRect(c.clip.x, c.clip.y, c.clip.width, c.clip.height, c.clip.radius);
        }
        switch (c.kind) {
            case SURFACE -> drawSurface(context, c);
            case RECT -> fill(context, c.x, c.y, c.width, c.height, c.color, c.radius);
            case BORDER -> drawBorder(context, c);
            case TEXT -> drawText(context, c);
            case ICON -> drawIcon(context, c);
            default -> { }
        }
        context.pop();
    }

    private static void drawSurface(DrawContext context, Command c) {
        var theme = Graphine.INSTANCE.getTheme();
        GraphineMaterial material = c.radius == 1f ? theme.getSelected()
                : c.radius == 2f ? theme.getControl()
                : c.radius == 3f ? theme.getRaised() : theme.getPanel();
        context.multiplyAlpha(((c.color >>> 24) & 255) / 255f);
        context.material(material, c.x, c.y, c.width, c.height);
    }

    private static void drawBorder(DrawContext context, Command c) {
        float thickness = Math.min(1.5f, Math.min(c.width, c.height) / 3f);
        int color = c.color;
        fill(context, c.x, c.y, c.width, thickness, color, thickness / 2f);
        fill(context, c.x, c.y + c.height - thickness, c.width, thickness,
                color, thickness / 2f);
        fill(context, c.x, c.y + thickness, thickness, c.height - thickness * 2f,
                color, thickness / 2f);
        fill(context, c.x + c.width - thickness, c.y + thickness, thickness,
                c.height - thickness * 2f, color, thickness / 2f);
    }

    private static void drawText(DrawContext context, Command c) {
        GraphineText.INSTANCE.draw(context, c.text, c.x, c.y, c.radius, c.color);
        if (c.bold) {
            GraphineText.INSTANCE.draw(context, c.text, c.x + 0.35f, c.y, c.radius, c.color);
        }
    }

    private static void drawIcon(DrawContext context, Command c) {
        context.image(c.icon, c.x, c.y, c.width, c.height, c.color);
    }

    private static void fill(DrawContext context, float x, float y, float width,
                             float height, int color, float radius) {
        context.getPaint().reset();
        context.getPaint().radius(radius);
        context.getPaint().fillA = color;
        context.getPaint().fillB = color;
        context.rect(x, y, width, height);
    }

    private Command command(int kind, float x, float y, float width, float height,
                            int color, float radius, float alpha, String text, String icon,
                            boolean bold) {
        return new Command(kind, x - screenX, y - screenY, width, height,
                color, radius, alpha, text, icon, bold, clip);
    }

    private static boolean isIcon(String path) {
        return path.startsWith("icons/") || path.startsWith("tidal/modules/")
                || path.startsWith("tidal/actions/")
                || path.startsWith("controls/")
                || path.startsWith("components/toggle_")
                || path.startsWith("components/slider_")
                || path.startsWith("tidal/ui/") && !path.contains("polyglass")
                && !path.contains("button_");
    }

    private record Clip(float x, float y, float width, float height, float radius) {}

    private record Command(int kind, float x, float y, float width, float height,
                           int color, float radius, float alpha, String text, String icon,
                           boolean bold, Clip clip) {}
}
