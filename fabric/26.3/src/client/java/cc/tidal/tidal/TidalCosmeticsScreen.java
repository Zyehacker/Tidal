/*
 * tidal �?" proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */
package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

final class TidalCosmeticsScreen extends Screen implements TidalScreenMarker {
    private static final System.Logger LOGGER =
            System.getLogger(TidalCosmeticsScreen.class.getName());
    private static final int PAGE_SIZE = 3;
    private static final long CATALOGUE_CACHE_TTL_MILLIS = TimeUnit.MINUTES.toMillis(5);
    private static UUID cachedUserId;
    private static List<TidalSocialsClient.Cosmetic> cachedCatalogue = List.of();
    private static Set<String> cachedOwnedItemIds = Set.of();
    private static String cachedEquippedCapeId;
    private static long cachedAtMillis;
    private final Screen returnScreen;
    private TidalScreen host;
    private boolean embedded;
    private final Map<String, Preview> previews = new HashMap<>();
    private final Set<String> loadingPreviews = new HashSet<>();
    private final Set<String> failedPreviews = new HashSet<>();
    private int previewEpoch;
    private final Set<CompletableFuture<?>> activeLoads = ConcurrentHashMap.newKeySet();
    private final List<TidalUi.ActionButton> cosmeticActionButtons = new ArrayList<>();
    private TidalUi.ActionButton signInButton;
    private TidalUi.ActionButton refreshButton;
    private TidalUi.ActionButton previousButton;
    private TidalUi.ActionButton nextButton;
    private List<TidalSocialsClient.Cosmetic> catalogue = List.of();
    private Set<String> ownedItemIds = Set.of();
    private List<TidalSocialsClient.Cosmetic> ownedCapes = List.of();
    private String equippedCapeId;
    private String catalogueError = "";
    private String ownershipError = "";
    private String equipmentError = "";
    private String actionError = "";
    private String searchFilter = "";
    private String selectedCapeId;
    private boolean loading;
    private boolean catalogueLoaded;
    private boolean ownershipLoaded;
    private boolean equippedLoaded;
    private boolean submitting;
    private UUID loadedUserId;
    private int loadGeneration;
    private int pendingLoads;
    private int page;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int pointerX;
    private int pointerY;
    private float previewRotation = 205.0f;
    private boolean draggingPlayerPreview;
    private int previewCardX;
    private int previewCardY;
    private int previewCardWidth;
    private int previewCardHeight;
    private long collectionReadyAtNanos;
    private UUID offlineSkinProfileId;
    private PlayerSkin offlinePlayerSkin;

    TidalCosmeticsScreen(Screen returnScreen) {
        super(Component.literal("Closet"));
        this.returnScreen = returnScreen;
    }

    @Override
    protected void init() {
        if (embedded && host != null) {
            panelX = host.hubPageX();
            panelY = host.hubPageY();
            panelWidth = host.hubPageWidth();
            panelHeight = host.hubPageHeight();
        } else {
            panelWidth = Math.min(720, Math.max(520, width - 80));
            panelHeight = Math.min(380, Math.max(300, height - 80));
            panelX = (width - panelWidth) / 2;
            panelY = (height - panelHeight) / 2;
        }
        clearWidgets();
        cosmeticActionButtons.clear();
        TidalUi.ActionButton closeButton = addRenderableWidget(new TidalUi.ActionButton(
                panelX + panelWidth - 30, panelY + 12, 18, 18, "x",
                TidalUi.ActionButton.Style.QUIET, this::closeScreen));
        closeButton.visible = !embedded;
        int rightInset = embedded ? 8 : 24;
        int signInWidth = Math.min(180, Math.max(120, cardAreaWidth() - 32));
        int signInX = cardAreaX() + Math.max(0, (cardAreaWidth() - signInWidth) / 2);
        int signInY = contentTop() + Math.min(cardHeight() - 44, Math.max(76, cardHeight() / 2 + 12));
        signInButton = addRenderableWidget(new TidalUi.ActionButton(signInX,
                signInY, signInWidth, 28, "Sign in to Aqua",
                TidalUi.ActionButton.Style.PRIMARY, () -> Minecraft.getInstance().gui
                .setScreen(new TidalProfileScreen(embedded ? host : this))));
        refreshButton = addRenderableWidget(new TidalUi.ActionButton(
                panelX + panelWidth - rightInset - 80,
                panelY + (embedded ? 6 : 16), 80, 24, "Refresh",
                TidalUi.ActionButton.Style.SECONDARY, this::refresh));
        boolean authed = TidalClient.aquaAuthenticated();
        signInButton.visible = !authed;
        refreshButton.visible = authed;
        rebuildCapeButtons();
        TidalSocialsClient api = TidalClient.onlineFeatures();
        UUID currentUserId = api == null ? null : api.currentUserId();
        if (authed && currentUserId != null
                && (loadedUserId == null || !loadedUserId.equals(currentUserId))) {
            restoreCachedCollection(currentUserId);
        }
        if (authed && (loadedUserId == null || !loadedUserId.equals(currentUserId)
                || !collectionReady() || !equippedLoaded) && !loading) refresh();
        updatePagerButtons();
        if (collectionReady()) loadPagePreviews();
    }

    void initEmbedded(TidalScreen host) {
        this.host = host;
        embedded = true;
        init(host.hubScreenWidth(), host.hubScreenHeight());
    }

    void disposeEmbedded() {
        if (embedded) removed();
    }

    void setHubSearch(String value) {
        String filter = value.strip().toLowerCase(java.util.Locale.ROOT);
        if (filter.equals(searchFilter)) return;
        searchFilter = filter;
        page = 0;
        rebuildCapeButtons();
        updatePagerButtons();
    }

    private void rebuildCapeButtons() {
        for (TidalUi.ActionButton button : cosmeticActionButtons) removeWidget(button);
        cosmeticActionButtons.clear();
        if (!collectionReady() || !TidalClient.aquaAuthenticated()) return;
        List<TidalSocialsClient.Cosmetic> visible = pageItems();
        CapeCardLayout layout = capeCardLayout(visible.size());
        int cardX = layout.startX();
        int cardY = contentTop();
        int cardH = cardHeight();
        for (int i = 0; i < visible.size(); i++) {
            TidalSocialsClient.Cosmetic cape = visible.get(i);
            int x = cardX + i * (layout.cardWidth() + layout.gap());
            boolean equipped = equippedLoaded && cape.id().equals(equippedCapeId);
            int buttonWidth = Math.max(1, layout.cardWidth() - 24);
            TidalUi.ActionButton action = new TidalUi.ActionButton(x + 12,
                    cardY + cardH - 34, buttonWidth, 22,
                    submitting ? "Working…" : !equippedLoaded ? "Checking…"
                            : equipped ? "Unequip" : "Equip",
                    equipped ? TidalUi.ActionButton.Style.SECONDARY
                            : TidalUi.ActionButton.Style.PRIMARY,
                    equipped ? this::unequip : () -> equip(cape));
            action.active = equippedLoaded && !submitting && !loading;
            cosmeticActionButtons.add(addRenderableWidget(action));
        }
    }

    private int contentTop() {
        return panelY + (embedded ? (hasStatusLine() ? 74 : 58)
                : (hasStatusLine() ? 104 : 84));
    }

    private int playerPreviewWidth() {
        return Math.min(340, Math.max(180, panelWidth * 38 / 100));
    }

    private int cardAreaX() {
        return panelX + playerPreviewWidth() + 16;
    }

    private int cardAreaWidth() {
        int inset = embedded ? 8 : 24;
        return Math.max(1, panelX + panelWidth - inset - cardAreaX());
    }
    private int cardHeight() {
        return Math.max(124, Math.min(248, panelHeight - (contentTop() - panelY) - 44));
    }

    private CapeCardLayout capeCardLayout(int itemCount) {
        int areaWidth = cardAreaWidth();
        int count = Math.max(1, itemCount);
        int columns = Math.min(PAGE_SIZE, count);
        int gap = 12;
        for (; columns > 1; columns--) {
            if ((areaWidth - (columns - 1) * gap) / columns >= 96) break;
        }
        if (columns > count) columns = count;
        columns = Math.max(1, columns);
        int cardWidth = Math.min(220,
                Math.max(1, (areaWidth - (columns - 1) * gap) / columns));
        int totalWidth = columns * cardWidth + (columns - 1) * gap;
        return new CapeCardLayout(columns, gap, cardWidth,
                cardAreaX() + Math.max(0, (areaWidth - totalWidth) / 2));
    }

    private record CapeCardLayout(int columns, int gap, int cardWidth, int startX) {}
    private boolean hasStatusLine() { return !statusLine().isBlank(); }

    private List<TidalSocialsClient.Cosmetic> pageItems() {
        if (!collectionReady()) return List.of();
        List<TidalSocialsClient.Cosmetic> filtered = ownedCapes.stream()
                .filter(cape -> cape.name().toLowerCase(java.util.Locale.ROOT)
                        .contains(searchFilter))
                .toList();
        int maxPage = Math.max(0, (filtered.size() - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, maxPage));
        int start = page * PAGE_SIZE;
        return filtered.subList(start, Math.min(filtered.size(), start + PAGE_SIZE));
    }

    private void refresh() {
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (loading || submitting) return;
        actionError = "";
        if (api == null) { catalogueError = "Cape service is unavailable in this client."; updateWidgetState(); return; }
        if (!TidalClient.aquaAuthenticated()) { catalogueError = "Sign in to Aqua to view your capes."; updateWidgetState(); return; }
        UUID userId = api.currentUserId();
        if (userId == null) { catalogueError = "Aqua session is missing. Sign in again."; updateWidgetState(); return; }
        cancelActiveLoads();
        if (!userId.equals(loadedUserId)) clearAccountData();
        loadedUserId = userId;
        int generation = ++loadGeneration;
        pendingLoads = 0;
        collectionReadyAtNanos = 0;
        catalogueLoaded = false;
        ownershipLoaded = false;
        equippedLoaded = false;
        catalogueError = "";
        ownershipError = "";
        equipmentError = "";
        loading = true;
        rebuildCapeButtons();
        updatePagerButtons();
        trackLoad(api.loadCapeCatalogue(), generation, (result, failure) -> { if (failure != null) catalogueError = errorMessage(failure); else { catalogue = result; catalogueLoaded = true; updateCollection(); } });
        trackLoad(api.loadOwnedCapeIds(), generation, (result, failure) -> { if (failure != null) ownershipError = errorMessage(failure); else { ownedItemIds = result; ownershipLoaded = true; updateCollection(); } });
        trackLoad(api.loadEquippedCapeId(), generation, (result, failure) -> { if (failure != null) equipmentError = errorMessage(failure); else { equippedCapeId = result; equippedLoaded = true; if (collectionReady()) { rebuildCapeButtons(); updatePagerButtons(); } } });
        updateWidgetState();
    }

    private boolean restoreCachedCollection(UUID userId) {
        if (!userId.equals(cachedUserId)
                || System.currentTimeMillis() - cachedAtMillis > CATALOGUE_CACHE_TTL_MILLIS) {
            return false;
        }
        loadedUserId = userId;
        catalogue = cachedCatalogue;
        ownedItemIds = cachedOwnedItemIds;
        equippedCapeId = cachedEquippedCapeId;
        catalogueLoaded = true;
        ownershipLoaded = true;
        equippedLoaded = true;
        catalogueError = "";
        ownershipError = "";
        equipmentError = "";
        ownedCapes = catalogue.stream()
                .filter(cape -> ownedItemIds.contains(cape.id())).toList();
        collectionReadyAtNanos = System.nanoTime();
        rebuildCapeButtons();
        updatePagerButtons();
        loadPagePreviews();
        return true;
    }

    private <T> void trackLoad(CompletableFuture<T> request, int generation, BiConsumer<T, Throwable> completion) {
        CompletableFuture<T> bounded = trackRequest(request, 15);
        pendingLoads++;
        bounded.whenComplete((result, failure) -> Minecraft.getInstance().execute(() -> {
            activeLoads.remove(bounded);
            if (generation != loadGeneration) return;
            Throwable cause = failure == null ? null : rootCause(failure);
            try { completion.accept(result, cause); }
            catch (RuntimeException exception) { actionError = "Unable to update cape collection."; LOGGER.log(System.Logger.Level.ERROR, "Cosmetics load callback failed: {0}", rootCause(exception).getClass().getSimpleName()); }
            finally { pendingLoads = Math.max(0, pendingLoads - 1); loading = pendingLoads > 0; }
            cacheLoadedCollection();
            updateWidgetState();
        }));
    }

    private void cacheLoadedCollection() {
        if (!catalogueLoaded || !ownershipLoaded || !equippedLoaded
                || loadedUserId == null || !catalogueError.isBlank()
                || !ownershipError.isBlank() || !equipmentError.isBlank()) return;
        cachedUserId = loadedUserId;
        cachedCatalogue = List.copyOf(catalogue);
        cachedOwnedItemIds = Set.copyOf(ownedItemIds);
        cachedEquippedCapeId = equippedCapeId;
        cachedAtMillis = System.currentTimeMillis();
    }

    private <T> CompletableFuture<T> trackRequest(CompletableFuture<T> request, long timeoutSeconds) {
        CompletableFuture<T> bounded = request.orTimeout(timeoutSeconds, TimeUnit.SECONDS);
        activeLoads.add(bounded);
        bounded.whenComplete((unused, failure) -> activeLoads.remove(bounded));
        return bounded;
    }

    private void updateCollection() {
        if (!collectionReady()) return;
        if (collectionReadyAtNanos == 0) collectionReadyAtNanos = System.nanoTime();
        ownedCapes = catalogue.stream().filter(cape -> ownedItemIds.contains(cape.id())).toList();
        page = Math.min(page, Math.max(0, (ownedCapes.size() - 1) / PAGE_SIZE));
        releasePreviewTextures();
        rebuildCapeButtons();
        updatePagerButtons();
        loadPagePreviews();
    }

    private boolean collectionReady() { return catalogueLoaded && ownershipLoaded; }

    private void clearAccountData() {
        releasePreviewTextures();
        catalogue = List.of();
        ownedItemIds = Set.of();
        ownedCapes = List.of();
        equippedCapeId = null;
        catalogueLoaded = false; ownershipLoaded = false; equippedLoaded = false;
        collectionReadyAtNanos = 0;
        page = 0; catalogueError = ""; ownershipError = ""; equipmentError = ""; actionError = "";
        rebuildCapeButtons(); updatePagerButtons();
    }

    private void cancelActiveLoads() { for (CompletableFuture<?> request : activeLoads) request.cancel(true); activeLoads.clear(); }

    private void loadPagePreviews() {
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null || !collectionReady()) return;
        int generation = loadGeneration;
        int epoch = ++previewEpoch;
        loadingPreviews.clear();
        for (TidalSocialsClient.Cosmetic cape : pageItems()) {
            String id = cape.id();
            if (previews.containsKey(id) || failedPreviews.contains(id)
                    || !loadingPreviews.add(id)) continue;
            String url = cape.assetUrl().isBlank() ? cape.previewUrl() : cape.assetUrl();
            if (url.isBlank()) {
                loadingPreviews.remove(id);
                failedPreviews.add(id);
                LOGGER.log(System.Logger.Level.WARNING, "Cape preview missing URL: capeId={0}", id);
                continue;
            }
            CompletableFuture<byte[]> download = trackRequest(api.downloadImageAsset(url), 20);
            download.whenComplete((bytes, failure) -> {
                activeLoads.remove(download);
                if (failure != null || bytes == null) {
                    Minecraft.getInstance().execute(() -> failPreview(
                            id, generation, epoch, "download", failure));
                    return;
                }
                CapeImages.loadPortrait(bytes).whenComplete((portrait, decodeFailure) ->
                        Minecraft.getInstance().execute(() -> {
                            if (!acceptPreview(id, generation, epoch)) return;
                            if (decodeFailure != null || portrait == null) {
                                failPreview(id, generation, epoch, "decode", decodeFailure);
                                return;
                            }
                            uploadPreview(id, portrait);
                        }));
            });
        }
    }

    private boolean acceptPreview(String id, int generation, int epoch) {
        if (generation == loadGeneration && epoch == previewEpoch) return true;
        loadingPreviews.remove(id);
        return false;
    }

    private void failPreview(String id, int generation, int epoch, String stage,
                             Throwable failure) {
        if (!acceptPreview(id, generation, epoch)) return;
        loadingPreviews.remove(id);
        previews.remove(id);
        failedPreviews.add(id);
        Throwable cause = failure == null ? null : rootCause(failure);
        LOGGER.log(System.Logger.Level.WARNING,
                "Cape preview {0} failed: capeId={1}, causeType={2}", stage, id,
                cause == null ? "empty response" : cause.getClass().getSimpleName());
    }

    private void uploadPreview(String id, CapeImages.Portrait portrait) {
        loadingPreviews.remove(id);
        if (portrait.frames().isEmpty() || portrait.delaysMs().length == 0) {
            failedPreviews.add(id);
            return;
        }
        List<int[]> silhouetteFrames = portrait.frames().stream()
                .map(frame -> capeSilhouette(frame, portrait.width(), portrait.height()))
                .toList();
        Identifier textureId = Identifier.fromNamespaceAndPath("tidal",
                "cosmetic_preview/" + Integer.toUnsignedString(id.hashCode(), 16)
                        + "_" + portrait.width() + "x" + portrait.height());
        NativeImage image = null;
        DynamicTexture texture = null;
        try {
            image = CapeImages.toNativeImage(silhouetteFrames.getFirst(),
                    portrait.width(), portrait.height());
            texture = new TidalPreviewTexture(image);
            image = null;
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
            previews.put(id, new Preview(textureId, texture,
                    silhouetteFrames, portrait.width(), portrait.height(),
                    portrait.delaysMs()));
        } catch (RuntimeException exception) {
            if (image != null) image.close();
            if (texture != null) texture.close();
            previews.remove(id);
            failedPreviews.add(id);
            LOGGER.log(System.Logger.Level.WARNING,
                    "Cape preview upload failed: capeId={0}, error={1}", id,
                    rootCause(exception).getClass().getSimpleName());
        }
    }

    private static int[] capeSilhouette(int[] frame, int width, int height) {
        int[] silhouette = frame.clone();
        int cornerRadius = Math.max(1, width / 6);
        for (int y = Math.max(0, height - cornerRadius); y < height; y++) {
            double distanceFromCenter = cornerRadius - (height - y - 0.5);
            int inset = (int) Math.ceil(cornerRadius - Math.sqrt(Math.max(0,
                    cornerRadius * cornerRadius
                            - distanceFromCenter * distanceFromCenter)));
            for (int x = 0; x < Math.min(width, inset); x++) {
                silhouette[y * width + x] &= 0x00FFFFFF;
                silhouette[y * width + width - 1 - x] &= 0x00FFFFFF;
            }
        }
        return silhouette;
    }

    private void equip(TidalSocialsClient.Cosmetic cape) {
        if (submitting || !collectionReady() || !ownedItemIds.contains(cape.id()) || (equippedLoaded && cape.id().equals(equippedCapeId))) return;
        selectedCapeId = cape.id();
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) { actionError = "Aqua services are unavailable right now."; return; }
        submitting = true; actionError = ""; updateWidgetState();
        int generation = loadGeneration;
        trackRequest(api.equipCosmetic(cape.id()), 20).whenComplete((unused, failure) -> Minecraft.getInstance().execute(() -> {
            if (generation != loadGeneration) return;
            submitting = false;
            if (failure != null) { actionError = errorMessage(failure); updateWidgetState(); }
            else {
                equippedCapeId = cape.id();
                equippedLoaded = true;
                cacheLoadedCollection();
                TidalClient.refreshEquippedCape();
                rebuildCapeButtons();
                updateWidgetState();
            }
        }));
    }

    private void unequip() {
        if (submitting || !collectionReady() || !equippedLoaded || equippedCapeId == null || equippedCapeId.isBlank()) return;
        selectedCapeId = equippedCapeId;
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) return;
        submitting = true; actionError = ""; updateWidgetState();
        int generation = loadGeneration;
        trackRequest(api.unequipCape(), 20).whenComplete((unused, failure) -> Minecraft.getInstance().execute(() -> {
            if (generation != loadGeneration) return;
            submitting = false;
            if (failure != null) { actionError = errorMessage(failure); updateWidgetState(); }
            else {
                equippedCapeId = "";
                cacheLoadedCollection();
                TidalClient.refreshEquippedCape();
                rebuildCapeButtons();
                updateWidgetState();
            }
        }));
    }

    private void updateWidgetState() {
        if (refreshButton != null) {
            boolean retry = !catalogueError.isBlank() || !ownershipError.isBlank()
                    || !equipmentError.isBlank();
            refreshButton.visible = TidalClient.aquaAuthenticated();
            refreshButton.active = !loading && !submitting;
            refreshButton.setMessage(Component.literal(
                    retry ? "Retry" : "Refresh"));
        }
        if (signInButton != null) signInButton.visible = !TidalClient.aquaAuthenticated();
        List<TidalSocialsClient.Cosmetic> visible = pageItems();
        for (int i = 0; i < visible.size() && i < cosmeticActionButtons.size(); i++) {
            boolean equipped = equippedLoaded
                    && visible.get(i).id().equals(equippedCapeId);
            TidalUi.ActionButton action = cosmeticActionButtons.get(i);
            action.setMessage(Component.literal(submitting ? "Working…"
                    : !equippedLoaded ? "Checking…" : equipped ? "Unequip" : "Equip"));
            action.active = equippedLoaded && !loading && !submitting;
        }
        updatePagerButtons();
    }

    private void updatePagerButtons() {
        if (previousButton != null) removeWidget(previousButton);
        if (nextButton != null) removeWidget(nextButton);
        previousButton = null; nextButton = null;
        int pages = Math.max(1, (filteredCapeCount() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (pages <= 1 || !collectionReady()) return;
        int y = panelY + panelHeight - 36;
        previousButton = addRenderableWidget(new TidalUi.ActionButton(panelX + panelWidth / 2 - 76, y, 64, 22, "Prev", TidalUi.ActionButton.Style.SECONDARY, () -> setPage(page - 1)));
        nextButton = addRenderableWidget(new TidalUi.ActionButton(panelX + panelWidth / 2 + 12, y, 64, 22, "Next", TidalUi.ActionButton.Style.SECONDARY, () -> setPage(page + 1)));
        previousButton.active = page > 0;
        nextButton.active = page + 1 < pages;
    }

    private void setPage(int target) {
        int pages = Math.max(1, (filteredCapeCount() + PAGE_SIZE - 1) / PAGE_SIZE);
        int next = Math.max(0, Math.min(pages - 1, target));
        if (next == page) return;
        page = next;
        rebuildCapeButtons();
        updatePagerButtons();
        prunePreviews();
        loadPagePreviews();
    }

    private int filteredCapeCount() {
        return (int) ownedCapes.stream().filter(cape -> cape.name()
                .toLowerCase(java.util.Locale.ROOT).contains(searchFilter)).count();
    }

    private void prunePreviews() {
        Set<String> keep = new HashSet<>();
        for (TidalSocialsClient.Cosmetic cape : pageItems()) keep.add(cape.id());
        previews.entrySet().removeIf(entry -> {
            if (keep.contains(entry.getKey())) return false;
            Minecraft.getInstance().getTextureManager().release(entry.getValue().textureId);
            return true;
        });
    }

    private void releasePreviewTextures() {
        Minecraft client = Minecraft.getInstance();
        for (Preview preview : previews.values()) client.getTextureManager().release(preview.textureId);
        previews.clear();
        loadingPreviews.clear();
        failedPreviews.clear();
        previewEpoch++;
    }

    private static String errorMessage(Throwable failure) {
        return TidalUserError.message(failure);
    }

    private static Throwable rootCause(Throwable failure) { Throwable cause = failure; while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause(); return cause; }
    private void closeScreen() {
        if (embedded && host != null) host.closeHubScreen();
        else Minecraft.getInstance().gui.setScreen(returnScreen);
    }
    @Override public void removed() {
        loadGeneration++;
        cancelActiveLoads();
        loading = false;
        pendingLoads = 0;
        releasePreviewTextures();
        super.removed();
    }
    @Override public boolean keyPressed(KeyEvent event) { if (event.key() == 256) { closeScreen(); return true; } return super.keyPressed(event); }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) { int pages = Math.max(1, (filteredCapeCount() + PAGE_SIZE - 1) / PAGE_SIZE); if (pages <= 1) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount); setPage(page + (verticalAmount < 0 ? 1 : -1)); return true; }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() == 0 && Minecraft.getInstance().player != null
                && event.x() >= previewCardX && event.x() < previewCardX + previewCardWidth
                && event.y() >= previewCardY && event.y() < previewCardY + previewCardHeight) {
            draggingPlayerPreview = true;
            return true;
        }
        if (event.button() != 0 || !collectionReady()) return false;
        List<TidalSocialsClient.Cosmetic> visible = pageItems();
        int top = contentTop();
        int height = cardHeight();
        CapeCardLayout layout = capeCardLayout(visible.size());
        for (int i = 0; i < visible.size(); i++) {
            int left = layout.startX() + i * (layout.cardWidth() + layout.gap());
            if (event.x() >= left && event.x() < left + layout.cardWidth()
                    && event.y() >= top && event.y() < top + height) {
                selectedCapeId = visible.get(i).id();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (draggingPlayerPreview && event.button() == 0) {
            previewRotation = (previewRotation - (float) deltaX * 1.4f) % 360.0f;
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingPlayerPreview && event.button() == 0) {
            draggingPlayerPreview = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        pointerX = mouseX;
        pointerY = mouseY;
        if (embedded) {
            extractEmbeddedRenderState(graphics, mouseX, mouseY, delta);
            return;
        }
        tickPreviews();
        TidalUi.panel(graphics, panelX, panelY, panelWidth, panelHeight, TidalTheme.SURFACE, TidalTheme.Radius.WINDOW);
        TidalUi.titleLabel(graphics, font, "CLOSET", panelX + 24, panelY + 14,
                TidalUi.PRIMARY);
        TidalUi.captionLabel(graphics, font, "Owned capes", panelX + 24, panelY + 36,
                TidalUi.SECONDARY);
        drawCosmeticsContent(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    void extractEmbeddedRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                    float delta) {
        if (!embedded) return;
        pointerX = mouseX;
        pointerY = mouseY;
        tickPreviews();
        TidalUi.titleLabel(graphics, font, "CLOSET", panelX + 8, panelY + 2,
                TidalUi.PRIMARY);
        TidalUi.captionLabel(graphics, font, "Owned capes", panelX + 8, panelY + 24,
                TidalUi.SECONDARY);
        drawCosmeticsContent(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawCosmeticsContent(GuiGraphicsExtractor graphics) {
        String status = statusLine();
        if (!status.isBlank()) {
            int color = actionError.isBlank() && catalogueError.isBlank() && ownershipError.isBlank() && equipmentError.isBlank() ? TidalUi.SECONDARY : 0xFFFF6666;
            int statusX = panelX + (embedded ? 8 : 24);
            int statusY = panelY + (embedded ? 46 : 56);
            int statusWidth = panelWidth - (embedded ? 16 : 48);
            TidalUi.label(graphics, font, TidalUi.fitText(font, status, statusWidth),
                    statusX, statusY, color);
        }
        drawPlayerPreview(graphics);
        if (!TidalClient.aquaAuthenticated()) {
            int areaX = cardAreaX();
            int areaY = contentTop();
            int areaW = cardAreaWidth();
            int areaH = cardHeight();
            TidalUi.cleanCard(graphics, areaX, areaY, areaW, areaH);
            int centerX = areaX + areaW / 2;
            int textY = areaY + Math.max(24, areaH / 2 - 26);
            TidalUi.strongLabel(graphics, font, "AQUA ACCOUNT",
                    Math.round(centerX - TidalTextRenderer.exactWidth(
                            "AQUA ACCOUNT", TidalTheme.TypeScale.SECTION) * 0.5f),
                    textY, TidalUi.PRIMARY);
            TidalUi.centeredLabel(graphics, font,
                    TidalUi.fitText(font, "Sign in to manage your capes.",
                            Math.max(1, areaW - 24)),
                    centerX, textY + 18, TidalUi.SECONDARY);
        } else if (loading && !collectionReady()) {
            drawLoadingState(graphics);
        } else if (!collectionReady()) {
            TidalUi.strongLabel(graphics, font, "Cosmetics unavailable",
                    cardAreaX(), contentTop() + 18, TidalUi.SECONDARY);
            TidalUi.label(graphics, font, "Review the error above, then Retry.",
                    cardAreaX(), contentTop() + 36, TidalUi.MUTED);
        } else if (ownedCapes.isEmpty()) {
            TidalUi.label(graphics, font, "No capes owned on this account.",
                    cardAreaX(), contentTop(), TidalUi.SECONDARY);
        } else if (pageItems().isEmpty()) {
            TidalUi.emptyState(graphics, font, "No capes match this search.",
                    "Try another name or clear the search.", cardAreaX(),
                    contentTop(), cardAreaWidth(), cardHeight());
        } else {
            renderCapeCardsWithReveal(graphics);
        }
    }

    private void drawLoadingState(GuiGraphicsExtractor graphics) {
        drawLoadingState(graphics, true);
    }

    private void drawLoadingState(GuiGraphicsExtractor graphics, boolean includeCaption) {
        int areaX = cardAreaX();
        int count = collectionReady() ? Math.max(1, pageItems().size()) : PAGE_SIZE;
        CapeCardLayout layout = capeCardLayout(count);
        int columns = layout.columns();
        int gap = layout.gap();
        int cardWidth = layout.cardWidth();
        int startX = layout.startX();
        int cardHeight = cardHeight();
        int cardY = contentTop();
        if (includeCaption) {
            TidalUi.label(graphics, font, "Loading your cosmetics",
                    areaX, contentTop() - font.lineHeight - 4, TidalUi.SECONDARY);
        }
        for (int i = 0; i < columns; i++) {
            int x = startX + i * (cardWidth + gap);
            TidalUi.cleanCard(graphics, x, cardY, cardWidth, cardHeight);
            int previewHeight = Math.min(110, Math.max(36, cardHeight - 100));
            int previewWidth = Math.max(30, previewHeight * 10 / 16);
            if (previewWidth > cardWidth - 24) {
                previewWidth = Math.max(20, cardWidth - 24);
                previewHeight = previewWidth * 16 / 10;
            }
            int previewX = x + (cardWidth - previewWidth) / 2;
            TidalUi.skeleton(graphics, previewX, cardY + 12, previewWidth,
                    previewHeight, TidalTheme.Radius.CONTROL);
            TidalUi.skeleton(graphics, x + 12, cardY + 12 + previewHeight + 8,
                    Math.max(1, cardWidth - 24), 8, TidalTheme.Radius.CONTROL);
            TidalUi.skeleton(graphics, x + 12, cardY + cardHeight - 34,
                    Math.max(1, cardWidth - 24), 22, TidalTheme.Radius.CONTROL);
        }
    }

    private void renderCapeCardsWithReveal(GuiGraphicsExtractor graphics) {
        float frameAlpha = TidalUi.frameAlpha();
        float reveal = collectionReadyAtNanos == 0 ? 1.0f
                : Math.min(1.0f, (System.nanoTime() - collectionReadyAtNanos)
                        / 240_000_000.0f);
        try {
            if (reveal < 1.0f) {
                drawLoadingState(graphics, false);
                return;
            }
            TidalUi.setFrameAlpha(frameAlpha * reveal);
            renderCapeCards(graphics);
        } finally {
            TidalUi.setFrameAlpha(frameAlpha);
        }
    }

    private void drawPlayerPreview(GuiGraphicsExtractor graphics) {
        int inset = embedded ? 8 : 24;
        int x = panelX + inset;
        int y = contentTop();
        int width = Math.max(1, playerPreviewWidth() - inset);
        int height = cardHeight();
        previewCardX = x;
        previewCardY = y;
        previewCardWidth = width;
        previewCardHeight = height;
        TidalUi.cleanCard(graphics, x, y, width, height);
        TidalUi.strongLabel(graphics, font, "PLAYER PREVIEW", x + 12, y + 10,
                TidalUi.PRIMARY);
        Minecraft client = Minecraft.getInstance();
        EntityRenderState state;
        PlayerSkin playerSkin;
        String model;
        if (client.player != null) {
            state = client.getEntityRenderDispatcher().extractEntity(client.player, 0.0f);
            playerSkin = client.player.getSkin();
            model = playerSkin == null ? "Default"
                    : TidalUi.displayWords(playerSkin.model().toString());
        } else {
            playerSkin = offlinePlayerSkin(client);
            AvatarRenderState avatar = new AvatarRenderState();
            avatar.skin = playerSkin;
            avatar.showHat = true;
            avatar.showJacket = true;
            avatar.showLeftPants = true;
            avatar.showRightPants = true;
            avatar.showLeftSleeve = true;
            avatar.showRightSleeve = true;
            avatar.showCape = playerSkin.cape() != null;
            avatar.pose = Pose.STANDING;
            avatar.scale = 1.0f;
            avatar.ageScale = 1.0f;
            avatar.boundingBoxWidth = 0.6f;
            avatar.boundingBoxHeight = 1.8f;
            avatar.eyeHeight = 1.62f;
            avatar.shadowRadius = 0.0f;
            state = avatar;
            model = TidalUi.displayWords(playerSkin.model().toString());
        }
        state.shadowPieces.clear();
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180.0f + previewRotation;
            living.yRot = 0.0f;
            living.xRot = 0.0f;
        }
        int modelTop = y + 32;
        int modelBottom = y + height - 38;
        int modelHeight = Math.max(1, modelBottom - modelTop);
        float modelScale = Math.max(40.0f, Math.min(110.0f, modelHeight * 0.48f));
        graphics.entity(state, modelScale,
                new org.joml.Vector3f(0.0f, 0.0f, 0.0f),
                new org.joml.Quaternionf().rotateZ((float) Math.PI),
                new org.joml.Quaternionf(), x + 10, modelTop,
                x + width - 10, Math.max(modelTop + 1, modelBottom));
        String capeName = !equippedLoaded ? loading ? "Checking equipment…"
                : "Equipment unavailable"
                : equippedCapeId == null || equippedCapeId.isBlank() ? "No cape equipped"
                : ownedCapes.stream().filter(cape -> cape.id().equals(equippedCapeId))
                .map(TidalSocialsClient.Cosmetic::name).findFirst()
                .orElse("Equipped cape");
        TidalUi.label(graphics, font, TidalUi.fitText(font, capeName, width - 24),
                x + 12, y + height - 26, TidalUi.SECONDARY);
        TidalUi.captionLabel(graphics, font, "Drag to rotate",
                x + 12, y + height - 14, TidalUi.MUTED);
        TidalUi.captionLabel(graphics, font, model,
                x + width - 12 - font.width(model), y + 10, TidalUi.SECONDARY);
    }

    private PlayerSkin offlinePlayerSkin(Minecraft client) {
        PlayerSkin fallback = DefaultPlayerSkin.getDefaultSkin();
        var profile = client.getGameProfile();
        if (profile == null) return fallback;
        UUID profileId = profile.id();
        if (!profileId.equals(offlineSkinProfileId)) {
            offlineSkinProfileId = profileId;
            offlinePlayerSkin = fallback;
            client.getSkinManager().get(profile).whenComplete((skin, failure) ->
                    client.execute(() -> {
                        if (!profileId.equals(offlineSkinProfileId)) return;
                        if (failure != null) {
                            LOGGER.log(System.Logger.Level.WARNING,
                                    "Could not load the title-screen player skin: {0}",
                                    failure.getClass().getSimpleName());
                            return;
                        }
                        offlinePlayerSkin = skin.orElse(fallback);
                    }));
        }
        PlayerSkin skin = offlinePlayerSkin == null ? fallback : offlinePlayerSkin;
        Identifier cape = CapeBackendBridge.textureForPlayer(profileId);
        if (cape == null || skin.cape() != null
                && cape.equals(skin.cape().texturePath())) return skin;
        return new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape),
                skin.elytra(), skin.model(), skin.secure());
    }

    private void tickPreviews() {
        if (previews.isEmpty()) return;
        long now = System.nanoTime();
        for (Preview preview : previews.values()) {
            if (preview.frames.size() < 2 || now < preview.nextFrameNanos) continue;
            int next = (preview.frameIndex + 1) % preview.frames.size();
            CapeImages.copyInto(preview.texture.getPixels(), preview.frames.get(next));
            preview.texture.upload();
            preview.frameIndex = next;
            preview.nextFrameNanos = now + TimeUnit.MILLISECONDS.toNanos(
                    preview.delaysMs[next]);
        }
    }

    private void renderCapeCards(GuiGraphicsExtractor graphics) {
        List<TidalSocialsClient.Cosmetic> visible = pageItems();
        CapeCardLayout layout = capeCardLayout(visible.size());
        int cardX = layout.startX();
        int cardY = contentTop();
        int cardH = cardHeight();
        for (int i = 0; i < visible.size(); i++) {
            TidalSocialsClient.Cosmetic cape = visible.get(i);
            int x = cardX + i * (layout.cardWidth() + layout.gap());
            int cardWidth = layout.cardWidth();
            boolean equipped = equippedLoaded && cape.id().equals(equippedCapeId);
            boolean selected = cape.id().equals(selectedCapeId);
            boolean hovered = mouseInsideCurrentScreen(x, cardY, cardWidth, cardH);
            TidalUi.cleanCard(graphics, x, cardY, cardWidth, cardH, hovered);
            if (selected) TidalUi.outline(graphics, x, cardY, cardWidth, cardH,
                    TidalTheme.ACCENT);
            else if (equipped) TidalUi.outline(graphics, x, cardY, cardWidth, cardH,
                    TidalUi.SUCCESS);
            int previewHeight = Math.min(110, Math.max(36, cardH - 100));
            int previewWidth = Math.max(30, previewHeight * 10 / 16);
            if (previewWidth > cardWidth - 24) {
                previewWidth = Math.max(20, cardWidth - 24);
                previewHeight = previewWidth * 16 / 10;
            }
            int previewX = x + (cardWidth - previewWidth) / 2;
            int previewY = cardY + 12;
            graphics.fill(previewX, previewY, previewX + previewWidth,
                    previewY + previewHeight, 0x660E1118);
            TidalUi.outline(graphics, previewX, previewY, previewWidth, previewHeight, 0x44FFFFFF);
            Preview preview = previews.get(cape.id());
            if (preview != null) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, preview.textureId,
                        previewX, previewY, 0, 0, previewWidth, previewHeight,
                        preview.width, preview.height, preview.width, preview.height,
                        0xFFFFFFFF);
            } else if (failedPreviews.contains(cape.id())) {
                TidalUi.label(graphics, font, "Preview unavailable", x + 12,
                        previewY + previewHeight / 2 - 8, TidalUi.MUTED);
                TidalUi.label(graphics, font, "Use Refresh to retry", x + 12,
                        previewY + previewHeight / 2 + 4, TidalUi.MUTED);
            } else {
                TidalUi.skeleton(graphics, previewX, previewY, previewWidth, previewHeight,
                        TidalTheme.Radius.CONTROL);
            }
            int textY = previewY + previewHeight + 8;
            TidalUi.strongLabel(graphics, font,
                    TidalUi.fitText(font, cape.name(), cardWidth - 24),
                    x + 12, textY, TidalUi.PRIMARY);
            if (equipped) {
                TidalUi.label(graphics, font, "EQUIPPED", x + 12,
                        cardY + cardH - 47, TidalUi.SUCCESS);
            }
        }
        int pages = Math.max(1, (filteredCapeCount() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (pages > 1) {
            String pageText = "Page " + (page + 1) + "/" + pages;
            int w = font.width(pageText);
            TidalUi.label(graphics, font, pageText, panelX + (panelWidth - w) / 2, panelY + panelHeight - 30, TidalUi.MUTED);
        }
    }

    private boolean mouseInsideCurrentScreen(int x, int y, int width, int height) {
        return pointerX >= x && pointerX < x + width
                && pointerY >= y && pointerY < y + height;
    }

    private String statusLine() {
        if (!actionError.isBlank()) return actionError;
        List<String> parts = new ArrayList<>();
        if (!catalogueError.isBlank()) parts.add(catalogueError);
        if (!ownershipError.isBlank()) parts.add(ownershipError);
        if (!equipmentError.isBlank()) parts.add(equipmentError);
        if (equippedLoaded && equippedCapeId != null && !equippedCapeId.isBlank() && collectionReady() && ownedCapes.stream().noneMatch(c -> c.id().equals(equippedCapeId))) {
            parts.add("Equipped cape is not in your current catalogue. Equip an owned cape to fix it.");
        }
        return String.join(" · ", parts.stream().distinct().toList());
    }

    private static final class Preview {
        final Identifier textureId;
        final DynamicTexture texture;
        final List<int[]> frames;
        final int width;
        final int height;
        final int[] delaysMs;
        int frameIndex;
        long nextFrameNanos;

        Preview(Identifier textureId, DynamicTexture texture, List<int[]> frames,
                int width, int height, int[] delaysMs) {
            this.textureId = textureId;
            this.texture = texture;
            this.frames = frames;
            this.width = width;
            this.height = height;
            this.delaysMs = delaysMs;
            this.nextFrameNanos = System.nanoTime()
                    + TimeUnit.MILLISECONDS.toNanos(delaysMs[0]);
        }
    }

    private static final class TidalPreviewTexture extends DynamicTexture {
        private TidalPreviewTexture(NativeImage image) { super(() -> "Tidal cape preview", image); sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST); }
    }
}
