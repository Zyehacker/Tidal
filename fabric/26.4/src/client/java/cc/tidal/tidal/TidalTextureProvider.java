package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

class TidalTextureProvider implements
        TextureProvider<TidalTextureProvider.Resources, TidalTextureProvider.Handle>,
        AutoCloseable {
    private static final ConcurrentMap<Identifier, TidalTextureProvider> PROVIDERS =
            new ConcurrentHashMap<>();

    private final String label;
    private final NativeImage pixels;
    protected GpuSampler sampler;
    private volatile Handle currentHandle;
    private Identifier id;

    TidalTextureProvider(String label, NativeImage pixels, FilterMode filter) {
        this.label = Objects.requireNonNull(label);
        this.pixels = Objects.requireNonNull(pixels);
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(Objects.requireNonNull(filter));
    }

    TidalTextureProvider(Supplier<String> label, NativeImage pixels) {
        this(label.get(), pixels, FilterMode.LINEAR);
    }

    static TidalTextureProvider register(Identifier id, String label, NativeImage pixels,
                                         FilterMode filter) {
        return new TidalTextureProvider(label, pixels, filter).register(id);
    }

    TidalTextureProvider register(Identifier id) {
        this.id = Objects.requireNonNull(id);
        Minecraft.getInstance().getTextureManager().registerProvider(id, this);
        TidalTextureProvider previous = PROVIDERS.put(id, this);
        if (previous != null && previous != this) {
            previous.close();
        }
        return this;
    }

    static void release(Identifier id) {
        Minecraft.getInstance().getTextureManager().release(id);
        TidalTextureProvider provider = PROVIDERS.remove(id);
        if (provider != null) {
            provider.close();
        }
    }

    NativeImage getPixels() {
        return pixels;
    }

    void upload() {
        RenderSystem.assertOnRenderThread();
        Handle handle = currentHandle;
        if (handle != null) {
            handle.upload(pixels);
        }
    }

    GpuTexture getTexture() {
        Handle handle = currentHandle;
        if (handle == null && id != null) {
            Minecraft.getInstance().getTextureManager().getTexture(id);
            handle = currentHandle;
        }
        return handle == null ? null : handle.texture();
    }

    @Override
    public Resources prepareState(net.minecraft.server.packs.resources.ResourceManager manager,
                                  Identifier identifier) {
        return new Resources(copyPixels());
    }

    @Override
    public Resources missingState() {
        return new Resources(copyPixels());
    }

    @Override
    public Handle createTexture(Resources resources, Identifier identifier) {
        RenderSystem.assertOnRenderThread();
        Handle handle = new Handle(label, sampler);
        handle.upload(resources.pixels);
        currentHandle = handle;
        return handle;
    }

    @Override
    public void dumpContents(Identifier identifier, Path path, Handle handle) {
        handle.dump(path);
    }

    @Override
    public void releaseTexture(Handle handle) {
        if (currentHandle == handle) {
            currentHandle = null;
        }
        handle.close();
    }

    @Override
    public void close() {
        Handle handle = currentHandle;
        currentHandle = null;
        if (handle != null) {
            handle.close();
        }
        if (!pixels.isClosed()) {
            pixels.close();
        }
    }

    private synchronized NativeImage copyPixels() {
        NativeImage copy = new NativeImage(pixels.format(), pixels.getWidth(), pixels.getHeight(), false);
        copy.copyFrom(pixels);
        return copy;
    }

    static final class Resources implements TextureProvider.IntermediaryResources {
        private final NativeImage pixels;

        private Resources(NativeImage pixels) {
            this.pixels = pixels;
        }

        @Override
        public void close() {
            pixels.close();
        }
    }

    static final class Handle implements TextureHandle, AutoCloseable {
        private final String label;
        private final GpuSampler sampler;
        private GpuTexture texture;
        private GpuTextureView view;
        private int width;
        private int height;
        private NativeImage lastPixels;

        private Handle(String label, GpuSampler sampler) {
            this.label = label;
            this.sampler = sampler;
        }

        private void upload(NativeImage image) {
            if (texture == null || width != image.getWidth() || height != image.getHeight()) {
                closeTexture();
                width = image.getWidth();
                height = image.getHeight();
                GpuDevice device = RenderSystem.getDevice();
                texture = device.createTexture((Supplier<String>) () -> label,
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                        GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                view = device.createTextureView(texture);
            }
            image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
            if (lastPixels != null && !lastPixels.isClosed()) {
                lastPixels.close();
            }
            lastPixels = new NativeImage(image.format(), image.getWidth(), image.getHeight(), false);
            lastPixels.copyFrom(image);
        }

        private void dump(Path path) {
            if (lastPixels != null && !lastPixels.isClosed()) {
                try {
                    lastPixels.writeToFile(path);
                } catch (IOException exception) {
                    throw new IllegalStateException("Could not dump Tidal texture " + label, exception);
                }
            }
        }

        @Override
        public GpuTextureView textureView() {
            return view;
        }

        @Override
        public GpuSampler sampler() {
            return sampler;
        }

        GpuTexture texture() {
            return texture;
        }

        @Override
        public void close() {
            closeTexture();
            if (lastPixels != null && !lastPixels.isClosed()) {
                lastPixels.close();
                lastPixels = null;
            }
        }

        private void closeTexture() {
            if (view != null) {
                view.close();
                view = null;
            }
            if (texture != null) {
                texture.close();
                texture = null;
            }
        }
    }
}
