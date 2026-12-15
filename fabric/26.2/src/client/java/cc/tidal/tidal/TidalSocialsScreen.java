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

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

final class TidalSocialsScreen extends Screen {
    private static final System.Logger LOGGER =
            System.getLogger(TidalSocialsScreen.class.getName());
    private enum Section {
        FRIENDS("Friends"), REQUESTS("Requests"), MESSAGES("Messages");

        private final String label;

        Section(String label) {
            this.label = label;
        }
    }

    private static final DateTimeFormatter MESSAGE_TIME =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter MESSAGE_DAY =
            DateTimeFormatter.ofPattern("MMMM d, yyyy").withZone(ZoneId.systemDefault());
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final int MESSAGE_HISTORY_TOP_INSET = 90;
    private static final int SIDEBAR_CONTENT_INSET = TidalTheme.Spacing.LG;
    private record MessageRender(TidalSocialsClient.DirectMessage message,
                                List<String> lines, String header, int headerWidth,
                                boolean own, int height, boolean showSender,
                                String daySeparator) {}
    private final Screen returnScreen;
    private TidalScreen host;
    private boolean embedded;
    private final StringBuilder messageDraft = new StringBuilder();
    private final java.util.Map<UUID, TidalUi.HitTarget> friendRows =
            new java.util.HashMap<>();
    private final java.util.Map<UUID, TidalUi.HitTarget> conversationRows =
            new java.util.HashMap<>();
    private final java.util.Map<UUID, String> conversationUnreadLabels =
            new java.util.HashMap<>();
    private final Set<CompletableFuture<?>> activeLoads = ConcurrentHashMap.newKeySet();
    private final java.util.Map<UUID, Identifier> avatarIds = new java.util.HashMap<>();
    private final java.util.Map<UUID, SocialAvatarTexture> avatarTextures = new java.util.HashMap<>();
    private final Set<UUID> avatarLoads = ConcurrentHashMap.newKeySet();
    private TidalUi.SearchField usernameField;
    private TidalUi.SearchField friendFilterField;
    private TidalUi.ActionButton addFriendButton;
    private TidalUi.ActionButton friendStatusButton;
    private TidalUi.ActionButton sendButton;
    private TidalUi.ActionButton signInButton;
    private TidalUi.ActionButton closeButton;
    private TidalUi.ActionButton refreshButton;
    private TidalUi.ActionButton olderButton;
    private Section section = Section.FRIENDS;
    private TidalSocialsClient.SocialSnapshot snapshot;
    private TidalSocialsClient.Profile ownProfile;
    private List<TidalSocialsClient.DirectConversation> conversations = List.of();
    private List<TidalSocialsClient.DirectMessage> messages = List.of();
    private List<MessageRender> messageRenderCache = List.of();
    private int messageCacheWidth = -1;
    private int messageContentHeight;
    private int messageScrollOffset;
    private TidalSocialsClient.Friend selectedFriend;
    private TidalSocialsClient.DirectConversation selectedConversation;
    private String errorMessage = "";
    private boolean loading;
    private boolean loadingMessages;
    private boolean loadingOlderMessages;
    private boolean sending;
    private boolean inputFocused;
    private boolean chatActionsOpen;
    private boolean actionSucceeded;
    private boolean friendsLoaded;
    private boolean requestsLoaded;
    private boolean blockedLoaded;
    private boolean loadHadError;
    private String friendFilter = "";
    private int friendStatusFilter;
    private int messageCursor;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int listScroll;
    private int pendingLoads;
    private int loadGeneration;
    private int refreshFailures;
    private long nextSocialRefreshMillis;
    private long nextMessageRefreshMillis;

    TidalSocialsScreen(Screen returnScreen) {
        super(Component.literal("Tidal Socials"));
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
            panelWidth = Math.min(TidalUi.windowWidth(width), Math.max(1, width - 48));
            panelHeight = Math.min(TidalUi.windowHeight(height), Math.max(1, height - 48));
            panelX = (width - panelWidth) / 2;
            panelY = (height - panelHeight) / 2;
        }
        rebuildControls();
        if (TidalClient.aquaAuthenticated() && snapshot == null && !loading) refreshSocials();
    }

    private boolean isSocialsAuthenticated() {
        return TidalClient.aquaAuthenticated()
                || (TidalUiTestRunner.isActive() && snapshot != null);
    }

    void configureForUiTest(String sectionName) {
        if (!TidalUiTestRunner.isActive()) return;
        UUID selfId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID friend1Id = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID friend2Id = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID reqInId = UUID.fromString("00000000-0000-0000-0000-000000000004");
        UUID reqOutId = UUID.fromString("00000000-0000-0000-0000-000000000005");
        ownProfile = new TidalSocialsClient.Profile(selfId, "Tester", "Tester", "");
        TidalSocialsClient.Profile f1 = new TidalSocialsClient.Profile(
                friend1Id, "AquaFriend", "AquaFriend", "");
        TidalSocialsClient.Profile f2 = new TidalSocialsClient.Profile(
                friend2Id, "TidalMate", "TidalMate", "");
        TidalSocialsClient.Friend friend1 = new TidalSocialsClient.Friend(
                f1, "online", "Playing Survival", "Singleplayer");
        TidalSocialsClient.Friend friend2 = new TidalSocialsClient.Friend(
                f2, "idle", "In Menus", "");
        snapshot = new TidalSocialsClient.SocialSnapshot(
                List.of(friend1, friend2),
                List.of(new TidalSocialsClient.FriendRequest(
                        UUID.randomUUID(),
                        new TidalSocialsClient.Profile(reqInId, "IncomingUser", "IncomingUser", ""),
                        "2026-12-14T10:00:00Z")),
                List.of(new TidalSocialsClient.FriendRequest(
                        UUID.randomUUID(),
                        new TidalSocialsClient.Profile(reqOutId, "OutgoingUser", "OutgoingUser", ""),
                        "2026-12-14T10:05:00Z")),
                List.of());
        selectedFriend = friend1;
        TidalSocialsClient.DirectConversation conv = new TidalSocialsClient.DirectConversation(
                UUID.fromString("00000000-0000-0000-0000-000000000010"),
                f1, 0, "OOH NICE");
        conversations = List.of(conv);
        selectedConversation = conv;
        messages = List.of(
                new TidalSocialsClient.DirectMessage(
                        UUID.randomUUID(), friend1Id,
                        "Hey! Testing the new Tidal Socials layout.", false,
                        "2026-12-14T12:00:00Z"),
                new TidalSocialsClient.DirectMessage(
                        UUID.randomUUID(), selfId,
                        "OOH NICE", false,
                        "2026-12-14T12:01:00Z"),
                new TidalSocialsClient.DirectMessage(
                        UUID.randomUUID(), friend1Id,
                        "Checking bubble padding and clipping across all scales.", false,
                        "2026-12-14T12:02:00Z")
        );
        friendsLoaded = true;
        requestsLoaded = true;
        blockedLoaded = true;
        loading = false;
        loadingMessages = false;
        loadingOlderMessages = false;
        errorMessage = "";
        messageCacheWidth = -1;
        messageScrollOffset = 0;
        section = Section.valueOf(sectionName);
        rebuildControls();
    }

    void initEmbedded(TidalScreen host) {
        this.host = host;
        embedded = true;
        init(host.hubScreenWidth(), host.hubScreenHeight());
    }

    void disposeEmbedded() {
        if (embedded) removed();
    }

    private Screen profileReturnScreen() {
        return embedded ? host : this;
    }

    void setHubSearch(String value) {
        String filter = value.strip().toLowerCase(java.util.Locale.ROOT);
        if (filter.equals(friendFilter)) return;
        friendFilter = filter;
        listScroll = 0;
        if (friendFilterField != null && !friendFilterField.getValue().equals(value)) {
            friendFilterField.setValue(value);
        } else {
            updateFriendRows();
        }
    }

    private int sidebarX() { return panelX + (embedded ? 8 : 18); }
    private int sidebarWidth() {
        int maxW = Math.max(100, panelWidth / 2 - 20);
        return Math.min(maxW, Math.max(110, Math.min(260, panelWidth * 34 / 100)));
    }
    private int detailX() { return sidebarX() + sidebarWidth() + (embedded ? 10 : 16); }
    private int detailWidth() {
        return Math.max(1, panelX + panelWidth - (embedded ? 8 : 18) - detailX());
    }
    private int contentTop() { return panelY + (embedded ? 70 : 94); }
    private int contentBottom() { return panelY + panelHeight - 18; }

    private void rebuildControls() {
        clearWidgets();
        friendRows.clear();
        conversationRows.clear();
        conversationUnreadLabels.clear();
        usernameField = null;
        friendFilterField = null;
        addFriendButton = null;
        friendStatusButton = null;
        sendButton = null;
        olderButton = null;
        queueVisibleAvatars();
        int closeX = panelX + panelWidth - 48;
        closeButton = addRenderableWidget(new TidalUi.ActionButton(closeX, panelY + 12,
                36, 36, "×", TidalUi.ActionButton.Style.ICON, this::closeScreen));
        refreshButton = addRenderableWidget(new TidalUi.ActionButton(
                closeX - 92, panelY + (embedded ? 8 : 16), 80, 28,
                errorMessage.isBlank() ? "Refresh" : "Retry",
                TidalUi.ActionButton.Style.SECONDARY, this::refreshSocials));
        closeButton.visible = !embedded;
        int leftX = sidebarX();
        int leftWidth = sidebarWidth();
        for (int i = 0; i < Section.values().length; i++) {
            Section target = Section.values()[i];
            String label = target == Section.MESSAGES
                    ? "Messages" + unreadBadge() : target.label;
            int tabWidth = leftWidth / Section.values().length;
            String fitted = TidalUi.fitText(font, label, Math.max(12, tabWidth - 10));
            TidalUi.ActionButton button = addRenderableWidget(new TidalUi.ActionButton(
                    leftX + i * tabWidth, panelY + (embedded ? 38 : 58),
                    tabWidth - 4, 28, fitted,
                    TidalUi.ActionButton.Style.TAB, () -> changeSection(target)));
            button.highlighted = section == target;
        }

        boolean authenticated = isSocialsAuthenticated();
        refreshButton.visible = authenticated;
        int bodyTop = contentTop();
        int bodyBottom = contentBottom();
        if (!authenticated) {
            signInButton = addRenderableWidget(new TidalUi.ActionButton(
                    leftX + 12, bodyTop + 12, leftWidth - 24, 34, "Sign in to Aqua",
                    TidalUi.ActionButton.Style.PRIMARY,
                    () -> Minecraft.getInstance().gui.setScreen(
                            new TidalProfileScreen(profileReturnScreen()))));
            return;
        }

        if (section == Section.FRIENDS) {
            int innerX = leftX + SIDEBAR_CONTENT_INSET;
            int innerWidth = leftWidth - 2 * SIDEBAR_CONTENT_INSET;
            int rowGap = 6;
            int addButtonWidth = Math.min(50, Math.max(36, innerWidth / 4));
            usernameField = addRenderableWidget(new TidalUi.SearchField(font,
                    innerX, bodyTop + 12,
                    Math.max(24, innerWidth - addButtonWidth - rowGap), 32,
                    Component.literal("Exact username")));
            usernameField.setHint(Component.literal("Add by username"));
            usernameField.setMaxLength(64);
            addFriendButton = addRenderableWidget(new TidalUi.ActionButton(
                    innerX + innerWidth - addButtonWidth, bodyTop + 12,
                    addButtonWidth, 32, "Add",
                    TidalUi.ActionButton.Style.PRIMARY, this::addFriend));
            int statusButtonWidth = Math.min(88, Math.max(52, innerWidth / 3));
            friendFilterField = addRenderableWidget(new TidalUi.SearchField(font,
                    innerX, bodyTop + 52,
                    Math.max(24, innerWidth - statusButtonWidth - rowGap), 32,
                    Component.literal("Filter friends by name")));
            friendFilterField.setHint(Component.literal("Filter friends"));
            friendFilterField.setMaxLength(64);
            friendFilterField.setValue(friendFilter);
            friendFilterField.setResponder(value -> {
                friendFilter = value.strip().toLowerCase(java.util.Locale.ROOT);
                listScroll = 0;
                updateFriendRows();
            });
            friendStatusButton = addRenderableWidget(new TidalUi.ActionButton(
                    innerX + innerWidth - statusButtonWidth, bodyTop + 52,
                    statusButtonWidth, 32,
                    statusFilterLabel(), TidalUi.ActionButton.Style.SECONDARY,
                    this::cycleFriendStatusFilter));
            List<TidalSocialsClient.Friend> friends = snapshot == null
                    ? List.of() : snapshot.friends();
            for (TidalSocialsClient.Friend friend : friends) {
                TidalUi.HitTarget button = addRenderableWidget(new TidalUi.HitTarget(
                        innerX, bodyTop + 92, innerWidth, 48,
                        friend.profile().username(), () -> selectFriend(friend)));
                friendRows.put(friend.profile().id(), button);
            }
            updateFriendRows();
            if (selectedFriend != null) {
                int detailX = detailX();
                int detailWidth = detailWidth();
                int detailY = bodyTop + 12;
                int actionX = detailX + 12;
                int destructiveY = Math.min(detailY + 134, bodyBottom - 34);
                int actionY = Math.min(detailY + 96, destructiveY - 36);
                addRenderableWidget(new TidalUi.ActionButton(actionX, actionY,
                        Math.max(1, detailWidth - 24), 30, "Message",
                        TidalUi.ActionButton.Style.PRIMARY,
                        () -> openMessage(selectedFriend)));
                int destructiveWidth = Math.max(1, (detailWidth - 32) / 2);
                addRenderableWidget(TidalUi.Confirm.button(actionX, destructiveY,
                        destructiveWidth, 30, "Remove friend",
                        TidalUi.ActionButton.Style.DESTRUCTIVE, this::removeSelectedFriend));
                addRenderableWidget(TidalUi.Confirm.button(
                        actionX + destructiveWidth + 8, destructiveY, destructiveWidth, 30,
                        "Block", TidalUi.ActionButton.Style.DESTRUCTIVE,
                        this::blockSelectedFriend));
            }
        } else if (section == Section.REQUESTS) {
            int requestY = bodyTop + 36;
            if (snapshot != null) {
                for (TidalSocialsClient.FriendRequest request : snapshot.incoming()) {
                    if (requestY + 28 > bodyBottom) break;
                    addRequestRow(request, requestY,
                            leftX + SIDEBAR_CONTENT_INSET,
                            leftWidth - 2 * SIDEBAR_CONTENT_INSET, true);
                    requestY += 34;
                }
                requestY += 8;
                for (TidalSocialsClient.FriendRequest request : snapshot.outgoing()) {
                    if (requestY + 28 > bodyBottom) break;
                    addRequestRow(request, requestY,
                            leftX + SIDEBAR_CONTENT_INSET,
                            leftWidth - 2 * SIDEBAR_CONTENT_INSET, false);
                    requestY += 34;
                }
                int blockedX = detailX() + 12;
                int blockedWidth = detailWidth() - 24;
                int blockedY = bodyTop + 48;
                for (TidalSocialsClient.Profile profile : snapshot.blocked()) {
                    if (blockedY + 30 > bodyBottom) break;
                    int actionWidth = Math.min(80, blockedWidth);
                    addRenderableWidget(new TidalUi.ActionButton(blockedX, blockedY,
                            Math.max(1, blockedWidth - actionWidth - 8), 30,
                            profile.username(), TidalUi.ActionButton.Style.QUIET, () -> {}));
                    addRenderableWidget(new TidalUi.ActionButton(blockedX + blockedWidth
                            - actionWidth, blockedY, actionWidth, 30, "Unblock",
                            TidalUi.ActionButton.Style.SECONDARY,
                            () -> unblock(profile.id())));
                    blockedY += 38;
                }
            }
        } else {
            friendFilterField = addRenderableWidget(new TidalUi.SearchField(font,
                    leftX + SIDEBAR_CONTENT_INSET, bodyTop + 12,
                    leftWidth - 2 * SIDEBAR_CONTENT_INSET, 32,
                    Component.literal("Filter conversations")));
            friendFilterField.setHint(Component.literal("Filter conversations"));
            friendFilterField.setMaxLength(64);
            friendFilterField.setValue(friendFilter);
            friendFilterField.setResponder(value -> {
                friendFilter = value.strip().toLowerCase(java.util.Locale.ROOT);
                listScroll = 0;
                updateConversationRows();
            });
            for (TidalSocialsClient.DirectConversation conversation : conversations) {
                TidalUi.HitTarget button = addRenderableWidget(new TidalUi.HitTarget(
                        leftX + SIDEBAR_CONTENT_INSET, bodyTop + 56,
                        leftWidth - 2 * SIDEBAR_CONTENT_INSET, 54,
                        conversation.friend().username(),
                        () -> selectConversation(conversation)));
                conversationRows.put(conversation.id(), button);
                if (conversation.unreadCount() > 0) {
                    conversationUnreadLabels.put(conversation.id(),
                            Integer.toString(Math.min(99, conversation.unreadCount())));
                }
            }
            updateConversationRows();
            if (selectedConversation != null) {
                int chatX = detailX();
                int chatWidth = detailWidth();
                String name = selectedConversation.friend().username();
                int actionX = Math.min(chatX + chatWidth - 84,
                        chatX + 60 + TidalUi.textWidth(font, name) + 10);
                int headerY = bodyTop + 12;
                addRenderableWidget(new TidalUi.ActionButton(actionX, headerY,
                        76, 26, "Actions", TidalUi.ActionButton.Style.SECONDARY,
                        () -> { chatActionsOpen = !chatActionsOpen; rebuildControls(); }));
                if (chatActionsOpen) {
                    int menuY = headerY + 30;
                    addRenderableWidget(TidalUi.Confirm.button(actionX, menuY, 136, 28,
                            "Remove friend", TidalUi.ActionButton.Style.DESTRUCTIVE,
                            this::removeChatFriend));
                    addRenderableWidget(TidalUi.Confirm.button(actionX, menuY + 32, 136, 28,
                            "Block user", TidalUi.ActionButton.Style.DESTRUCTIVE,
                            this::blockChatFriend));
                }
                int composerHeight = messageComposerHeight(bodyTop, bodyBottom);
                int composerY = bodyBottom - composerHeight - 4;
                int composerX = chatX + 12;
                int composerWidth = chatWidth - 24;
                sendButton = addRenderableWidget(new TidalUi.ActionButton(
                        composerX + composerWidth - 80,
                        composerY + Math.max(4, composerHeight - 32),
                        68, 28, sending ? "Sending…" : "Send",
                        TidalUi.ActionButton.Style.PRIMARY, this::sendMessage));
                sendButton.active = !sending && !messageDraft.toString().isBlank()
                        && messageCharCount() <= MAX_MESSAGE_LENGTH;
                int historyTop = messageHistoryTop(bodyTop, bodyBottom);
                olderButton = addRenderableWidget(new TidalUi.ActionButton(
                        chatX + 16, historyTop + 4, 108, 24, "Load older",
                        TidalUi.ActionButton.Style.SECONDARY, this::loadOlderMessages));
            }
        }
    }

    private void addRequestRow(TidalSocialsClient.FriendRequest request, int y, int x,
                               int width, boolean incoming) {
        int buttonsWidth = incoming ? 126 : 76;
        int labelWidth = Math.max(1, width - buttonsWidth - 6);
        String label = TidalUi.fitText(font,
                (incoming ? "From " : "To ") + request.profile().username(),
                Math.max(12, labelWidth - 12));
        addRenderableWidget(new TidalUi.ActionButton(x, y, labelWidth,
                28, label,
                TidalUi.ActionButton.Style.SECONDARY, () -> {}));
        if (incoming) {
            addRenderableWidget(new TidalUi.ActionButton(x + width - 122, y, 56, 28,
                    "Accept", TidalUi.ActionButton.Style.PRIMARY,
                    () -> respond(request.id(), true)));
            addRenderableWidget(new TidalUi.ActionButton(x + width - 60, y, 60, 28,
                    "Decline", TidalUi.ActionButton.Style.SECONDARY,
                    () -> respond(request.id(), false)));
        } else {
            addRenderableWidget(new TidalUi.ActionButton(x + width - 72, y, 72, 28,
                    "Cancel", TidalUi.ActionButton.Style.SECONDARY,
                    () -> cancelRequest(request.id())));
        }
    }

    private void changeSection(Section target) {
        if (section == target) return;
        section = target;
        listScroll = 0;
        errorMessage = "";
        actionSucceeded = false;
        rebuildControls();
        if (target == Section.MESSAGES) refreshConversations();
    }

    private List<TidalSocialsClient.Friend> filteredFriends() {
        if (snapshot == null) return List.of();
        return snapshot.friends().stream()
                .filter(friend -> friend.profile().username().toLowerCase(
                        java.util.Locale.ROOT).contains(friendFilter))
                .filter(friend -> friendStatusFilter == 0
                        || friendStatusFilter == 1 && !friend.status().equals("offline")
                        || friendStatusFilter == 2 && friend.status().equals("offline"))
                .toList();
    }

    private void updateFriendRows() {
        if (snapshot == null || friendRows.isEmpty()) return;
        List<TidalSocialsClient.Friend> filtered = filteredFriends();
        int leftX = sidebarX() + SIDEBAR_CONTENT_INSET;
        int leftWidth = sidebarWidth() - 2 * SIDEBAR_CONTENT_INSET;
        int rowY = contentTop() + 92;
        int rowPitch = 52;
        int availableRows = Math.max(0,
                (contentBottom() - rowY - 8) / rowPitch);
        int start = Math.min(listScroll, Math.max(0, filtered.size() - availableRows));
        for (TidalSocialsClient.Friend friend : snapshot.friends()) {
            TidalUi.HitTarget button = friendRows.get(friend.profile().id());
            if (button == null) continue;
            int index = filtered.indexOf(friend);
            boolean visible = index >= start && index < start + availableRows;
            button.visible = visible;
            if (visible) {
                button.setPosition(leftX, rowY + (index - start) * rowPitch);
                button.setWidth(leftWidth);
            }
        }
    }

    private void updateConversationRows() {
        if (conversationRows.isEmpty()) return;
        int leftX = sidebarX() + SIDEBAR_CONTENT_INSET;
        int leftWidth = sidebarWidth() - 2 * SIDEBAR_CONTENT_INSET;
        int rowY = contentTop() + 56;
        int rowPitch = 58;
        List<TidalSocialsClient.DirectConversation> filtered = conversations.stream()
                .filter(conversation -> conversation.friend().username().toLowerCase(
                        java.util.Locale.ROOT).contains(friendFilter))
                .toList();
        int availableRows = Math.max(0, (contentBottom() - rowY - 8) / rowPitch);
        int start = Math.min(listScroll, Math.max(0, filtered.size() - availableRows));
        for (TidalSocialsClient.DirectConversation conversation : conversations) {
            TidalUi.HitTarget button = conversationRows.get(conversation.id());
            if (button == null) continue;
            int index = filtered.indexOf(conversation);
            boolean visible = index >= start && index < start + availableRows;
            button.visible = visible;
            if (visible) {
                button.setPosition(leftX, rowY + (index - start) * rowPitch);
                button.setWidth(leftWidth);
            }
        }
    }

    private String statusFilterLabel() {
        return switch (friendStatusFilter) {
            case 1 -> "Status: Online";
            case 2 -> "Status: Offline";
            default -> "Status: All";
        };
    }

    private void cycleFriendStatusFilter() {
        friendStatusFilter = (friendStatusFilter + 1) % 3;
        listScroll = 0;
        if (friendStatusButton != null) {
            friendStatusButton.setMessage(Component.literal(statusFilterLabel()));
        }
        updateFriendRows();
    }

    private void refreshSocials() {
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (loading) return;
        if (api == null) {
            errorMessage = "Social services are unavailable in this client.";
            actionSucceeded = false;
            rebuildControls();
            return;
        }
        if (!isSocialsAuthenticated()) {
            errorMessage = "Sign in to Aqua to load Socials.";
            actionSucceeded = false;
            rebuildControls();
            return;
        }
        cancelActiveLoads();
        int generation = ++loadGeneration;
        pendingLoads = 0;
        loadHadError = false;
        loading = true;
        errorMessage = "";
        actionSucceeded = false;
        updateActions();
        trackLoad(api.loadOwnProfile(), generation, (profile, failure) -> {
            if (failure != null) {
                recordLoadError("Unable to load your Aqua profile", failure);
            } else {
                ownProfile = profile;
            }
        });
        trackLoad(api.loadFriends(), generation, (friends, failure) -> {
            if (failure != null) {
                recordLoadError("Unable to load friends", failure);
                return;
            }
            friendsLoaded = true;
            trackLoad(api.loadFriendPresence(friends), generation, (withPresence, presenceFailure) -> {
                if (presenceFailure != null) {
                    recordLoadError("Unable to load friend presence", presenceFailure);
                    return;
                }
                replaceSnapshot(withPresence, null, null, null);
                if (selectedFriend != null) {
                    selectedFriend = withPresence.stream()
                            .filter(friend -> friend.profile().id()
                                    .equals(selectedFriend.profile().id()))
                            .findFirst().orElse(null);
                }
            });
        });
        trackLoad(api.loadFriendRequests(), generation, (requests, failure) -> {
            if (failure != null) {
                recordLoadError("Unable to load friend requests", failure);
                return;
            }
            requestsLoaded = true;
            replaceSnapshot(null, requests.incoming(), requests.outgoing(), null);
        });
        trackLoad(api.loadBlockedUsers(), generation, (blocked, failure) -> {
            if (failure != null) {
                recordLoadError("Unable to load blocked users", failure);
                return;
            }
            blockedLoaded = true;
            replaceSnapshot(null, null, null, blocked);
        });
        rebuildControls();
    }

    private <T> void trackLoad(CompletableFuture<T> request, int generation,
                               BiConsumer<T, Throwable> completion) {
        CompletableFuture<T> bounded = trackRequest(request, 15);
        pendingLoads++;
        bounded.whenComplete((result, failure) -> {
            Minecraft.getInstance().execute(() -> {
                if (generation != loadGeneration) return;
                Throwable cause = failure == null ? null : rootCause(failure);
                if (cause != null) loadHadError = true;
                try {
                    completion.accept(result, cause);
                } catch (RuntimeException exception) {
                    loadHadError = true;
                    errorMessage = errorMessage.isBlank()
                            ? "Unable to update Socials data."
                            : errorMessage + " · Unable to update Socials data.";
                    actionSucceeded = false;
                    LOGGER.log(System.Logger.Level.ERROR,
                            "Socials load callback failed: {0}",
                            exception.getClass().getSimpleName());
                } finally {
                    pendingLoads = Math.max(0, pendingLoads - 1);
                    loading = pendingLoads > 0;
                    if (!loading) {
                        refreshFailures = loadHadError ? Math.min(refreshFailures + 1, 5) : 0;
                        long delay = loadHadError
                                ? Math.min(TimeUnit.MINUTES.toMillis(5),
                                TimeUnit.SECONDS.toMillis(8) << refreshFailures)
                                : TimeUnit.SECONDS.toMillis(8);
                        nextSocialRefreshMillis = System.currentTimeMillis() + delay;
                        if (section == Section.MESSAGES && !loadHadError) refreshConversations();
                    }
                }
                updateActions();
                rebuildControls();
            });
        });
    }

    private <T> CompletableFuture<T> trackRequest(CompletableFuture<T> request,
                                                  long timeoutSeconds) {
        CompletableFuture<T> bounded = request.orTimeout(timeoutSeconds, TimeUnit.SECONDS);
        activeLoads.add(bounded);
        bounded.whenComplete((unused, failure) -> activeLoads.remove(bounded));
        return bounded;
    }

    private void replaceSnapshot(List<TidalSocialsClient.Friend> friends,
                                 List<TidalSocialsClient.FriendRequest> incoming,
                                 List<TidalSocialsClient.FriendRequest> outgoing,
                                 List<TidalSocialsClient.Profile> blocked) {
        TidalSocialsClient.SocialSnapshot previous = snapshot;
        snapshot = new TidalSocialsClient.SocialSnapshot(
                friends != null ? friends : previous == null ? List.of() : previous.friends(),
                incoming != null ? incoming : previous == null ? List.of() : previous.incoming(),
                outgoing != null ? outgoing : previous == null ? List.of() : previous.outgoing(),
                blocked != null ? blocked : previous == null ? List.of() : previous.blocked());
    }

    private void recordLoadError(String context, Throwable failure) {
        String message = context + ": " + userFacingError(failure);
        errorMessage = errorMessage.isBlank() ? message : errorMessage + " · " + message;
        actionSucceeded = false;
    }

    private void cancelActiveLoads() {
        for (CompletableFuture<?> request : activeLoads) request.cancel(true);
        activeLoads.clear();
        avatarLoads.clear();
    }

    private void queueVisibleAvatars() {
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) return;
        int visibleLimit = Math.max(1,
                Math.min(16, (contentBottom() - contentTop() - 112) / 58));
        if (section == Section.FRIENDS && snapshot != null) {
            List<TidalSocialsClient.Friend> visibleFriends = filteredFriends();
            int start = Math.min(listScroll, Math.max(0, visibleFriends.size() - 1));
            for (int i = start; i < Math.min(visibleFriends.size(), start + visibleLimit); i++) {
                queueAvatar(api, visibleFriends.get(i).profile());
            }
        }
        if (section == Section.MESSAGES) {
            List<TidalSocialsClient.DirectConversation> filtered = conversations.stream()
                    .filter(conversation -> conversation.friend().username().toLowerCase(
                            java.util.Locale.ROOT).contains(friendFilter)).toList();
            int start = Math.min(listScroll, Math.max(0, filtered.size() - 1));
            for (int i = start; i < Math.min(filtered.size(), start + visibleLimit); i++) {
                queueAvatar(api, filtered.get(i).friend());
            }
        }
        if (selectedFriend != null) queueAvatar(api, selectedFriend.profile());
        if (selectedConversation != null) queueAvatar(api, selectedConversation.friend());
    }

    private void queueAvatar(TidalSocialsClient api, TidalSocialsClient.Profile profile) {
        if (profile == null || profile.avatarUrl().isBlank()
                || avatarIds.containsKey(profile.id()) || !avatarLoads.add(profile.id())) return;
        int generation = loadGeneration;
        CompletableFuture<byte[]> request = trackRequest(
                api.downloadImageAsset(profile.avatarUrl()), 20);
        request.whenComplete((bytes, failure) -> Minecraft.getInstance().execute(() -> {
            activeLoads.remove(request);
            avatarLoads.remove(profile.id());
            if (generation != loadGeneration || failure != null
                    || bytes == null || bytes.length == 0) return;
            NativeImage image = null;
            Identifier id = Identifier.fromNamespaceAndPath("tidal",
                    "social/avatar/" + profile.id().toString().replace('-', '_'));
            try {
                image = NativeImage.read(new ByteArrayInputStream(bytes));
                if (image.getWidth() <= 0 || image.getHeight() <= 0
                        || image.getWidth() > 512 || image.getHeight() > 512) {
                    throw new IOException("avatar dimensions out of bounds");
                }
                SocialAvatarTexture texture = new SocialAvatarTexture(image);
                image = null;
                Minecraft.getInstance().getTextureManager().register(id, texture);
                avatarIds.put(profile.id(), id);
                avatarTextures.put(profile.id(), texture);
            } catch (IOException | RuntimeException exception) {
                if (image != null) image.close();
                LOGGER.log(System.Logger.Level.WARNING,
                        "Social avatar could not be decoded for user {0}: {1}",
                        profile.id(), exception.getClass().getSimpleName());
            }
        }));
    }

    private void refreshConversations() {
        if (section != Section.MESSAGES || snapshot == null || loading) return;
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) return;
        int generation = loadGeneration;
        loading = true;
        updateActions();
        trackRequest(api.loadConversations(snapshot.friends()), 15)
                .whenComplete((result, failure) ->
                Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration) return;
                    loading = false;
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                    } else {
                        conversations = result;
                        if (selectedConversation != null) {
                            selectedConversation = result.stream()
                                    .filter(conversation -> conversation.id()
                                            .equals(selectedConversation.id()))
                                    .findFirst().orElse(null);
                        }
                    }
                    rebuildControls();
                    if (selectedConversation != null) refreshMessages(false);
                }));
    }

    private void refreshMessages(boolean markRead) {
        if (selectedConversation == null || loadingMessages) return;
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) return;
        UUID id = selectedConversation.id();
        int generation = loadGeneration;
        loadingMessages = true;
        trackRequest(api.loadMessages(id, null), 20).whenComplete((result, failure) ->
                Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration) return;
                    loadingMessages = false;
                    if (selectedConversation == null) return;
                    if (!selectedConversation.id().equals(id)) {
                        refreshMessages(false);
                        return;
                    }
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                    } else {
                        messages = result;
                        updateConversationPreview();
                        messageCacheWidth = -1;
                        messageScrollOffset = 0;
                        errorMessage = "";
                    }
                    if (markRead && failure == null) trackRequest(api.markRead(id), 20);
                    nextMessageRefreshMillis = System.currentTimeMillis() + 5000;
                    rebuildControls();
                }));
    }

    private void loadOlderMessages() {
        if (loadingOlderMessages || selectedConversation == null || messages.isEmpty()) return;
        TidalSocialsClient api = TidalClient.onlineFeatures();
        if (api == null) {
            errorMessage = "Social services are unavailable in this client.";
            actionSucceeded = false;
            rebuildControls();
            return;
        }
        String before = messages.get(0).createdAt();
        UUID conversationId = selectedConversation.id();
        int generation = loadGeneration;
        loadingOlderMessages = true;
        updateActions();
        trackRequest(api.loadMessages(conversationId, before), 20)
                .whenComplete((older, failure) -> Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration) return;
                    loadingOlderMessages = false;
                    if (selectedConversation == null
                            || !selectedConversation.id().equals(conversationId)) return;
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                    } else {
                        int previousContentHeight = messageContentHeight;
                        List<TidalSocialsClient.DirectMessage> merged = new ArrayList<>(older);
                        merged.addAll(messages);
                        messages = merged.stream().distinct().toList();
                        messageCacheWidth = -1;
                        ensureMessageRenderCache(messageWrapWidth());
                        messageScrollOffset += Math.max(0,
                                messageContentHeight - previousContentHeight);
                    }
                    rebuildControls();
                }));
    }

    private void selectFriend(TidalSocialsClient.Friend friend) {
        selectedFriend = friend;
        errorMessage = "";
        actionSucceeded = false;
        rebuildControls();
    }

    private void openMessage(TidalSocialsClient.Friend friend) {
        section = Section.MESSAGES;
        messageDraft.setLength(0);
        inputFocused = true;
        int generation = loadGeneration;
        trackRequest(TidalClient.onlineFeatures().openConversation(friend.profile().id()), 20)
                .whenComplete((id, failure) -> Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration) return;
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                        rebuildControls();
                        return;
                    }
                    TidalSocialsClient.DirectConversation conversation =
                            new TidalSocialsClient.DirectConversation(id, friend.profile(), 0);
                    selectedConversation = conversation;
                    if (conversations.stream().noneMatch(entry -> entry.id().equals(id))) {
                        List<TidalSocialsClient.DirectConversation> next =
                                new ArrayList<>(conversations);
                        next.add(conversation);
                        conversations = List.copyOf(next);
                    }
                    refreshMessages(true);
                    rebuildControls();
                }));
        rebuildControls();
    }

    private void selectConversation(TidalSocialsClient.DirectConversation conversation) {
        selectedConversation = conversation;
        inputFocused = false;
        messageDraft.setLength(0);
        messageCursor = 0;
        messages = List.of();
        messageCacheWidth = -1;
        messageScrollOffset = 0;
        errorMessage = "";
        actionSucceeded = false;
        rebuildControls();
        refreshMessages(true);
    }

    private void addFriend() {
        if (loading || usernameField == null) return;
        String username = usernameField.getValue().strip();
        if (username.isEmpty()) {
            errorMessage = "Enter an exact username.";
            actionSucceeded = false;
            rebuildControls();
            return;
        }
        loading = true;
        errorMessage = "";
        actionSucceeded = false;
        updateActions();
        int generation = loadGeneration;
        trackRequest(TidalClient.onlineFeatures().sendFriendRequest(username), 20)
                .whenComplete((unused, failure) -> Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration) return;
                    loading = false;
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                        updateActions();
                    } else {
                        if (usernameField != null) usernameField.setValue("");
                        refreshSocials();
                        errorMessage = "Friend request sent.";
                        actionSucceeded = true;
                    }
                }));
    }

    private void respond(UUID requestId, boolean accept) {
        runAction(TidalClient.onlineFeatures().respondFriendRequest(requestId, accept));
    }

    private void cancelRequest(UUID requestId) {
        runAction(TidalClient.onlineFeatures().cancelFriendRequest(requestId));
    }

    private void removeSelectedFriend() {
        if (selectedFriend == null) return;
        UUID id = selectedFriend.profile().id();
        runAction(TidalClient.onlineFeatures().removeFriend(id), () -> {
            selectedFriend = null;
            conversations = conversations.stream()
                    .filter(conversation -> !conversation.friend().id().equals(id)).toList();
        });
    }

    private void blockSelectedFriend() {
        if (selectedFriend == null) return;
        UUID id = selectedFriend.profile().id();
        runAction(TidalClient.onlineFeatures().blockUser(id), () -> selectedFriend = null);
    }

    private void removeChatFriend() {
        if (selectedConversation == null) return;
        UUID id = selectedConversation.friend().id();
        runAction(TidalClient.onlineFeatures().removeFriend(id), () -> {
            conversations = conversations.stream()
                    .filter(conversation -> !conversation.friend().id().equals(id)).toList();
            selectedConversation = null;
            messages = List.of();
            messageCacheWidth = -1;
            chatActionsOpen = false;
        });
    }

    private void blockChatFriend() {
        if (selectedConversation == null) return;
        UUID id = selectedConversation.friend().id();
        runAction(TidalClient.onlineFeatures().blockUser(id), () -> {
            conversations = conversations.stream()
                    .filter(conversation -> !conversation.friend().id().equals(id)).toList();
            selectedConversation = null;
            messages = List.of();
            messageCacheWidth = -1;
            chatActionsOpen = false;
        });
    }

    private void unblock(UUID userId) {
        runAction(TidalClient.onlineFeatures().unblockUser(userId));
    }

    private void runAction(java.util.concurrent.CompletableFuture<Void> action) {
        runAction(action, () -> {});
    }

    private void runAction(java.util.concurrent.CompletableFuture<Void> action, Runnable success) {
        if (loading) {
            action.cancel(true);
            return;
        }
        loading = true;
        errorMessage = "";
        actionSucceeded = false;
        updateActions();
        int generation = loadGeneration;
        trackRequest(action, 20).whenComplete((unused, failure) -> Minecraft.getInstance().execute(() -> {
            if (generation != loadGeneration) return;
            loading = false;
            if (failure != null) {
                errorMessage = userFacingError(failure);
                actionSucceeded = false;
                rebuildControls();
            } else {
                success.run();
                refreshSocials();
                errorMessage = "Updated.";
                actionSucceeded = true;
            }
        }));
    }

    private void sendMessage() {
        if (sending || selectedConversation == null) return;
        String body = messageDraft.toString().strip();
        if (body.isEmpty()) {
            errorMessage = "Write a message before sending.";
            actionSucceeded = false;
            return;
        }
        if (body.codePointCount(0, body.length()) > MAX_MESSAGE_LENGTH) {
            errorMessage = "Messages are limited to 2000 characters.";
            actionSucceeded = false;
            return;
        }
        sending = true;
        errorMessage = "";
        actionSucceeded = false;
        updateActions();
        UUID conversationId = selectedConversation.id();
        int generation = loadGeneration;
        trackRequest(TidalClient.onlineFeatures().sendMessage(conversationId, body), 20)
                .whenComplete((unused, failure) -> Minecraft.getInstance().execute(() -> {
                    if (generation != loadGeneration
                            || selectedConversation == null
                            || !selectedConversation.id().equals(conversationId)) return;
                    sending = false;
                    if (failure != null) {
                        errorMessage = userFacingError(failure);
                        actionSucceeded = false;
                    } else {
                        messageDraft.setLength(0);
                        messageCursor = 0;
                        inputFocused = true;
                        refreshMessages(false);
                    }
                    rebuildControls();
                }));
    }

    private void updateActions() {
        if (refreshButton != null) refreshButton.active = !loading;
        if (addFriendButton != null) addFriendButton.active = !loading;
        if (sendButton != null) sendButton.active = !sending && !loading
                && !messageDraft.toString().isBlank()
                && messageCharCount() <= MAX_MESSAGE_LENGTH;
        if (olderButton != null) {
            olderButton.active = !loadingOlderMessages;
            olderButton.setMessage(Component.literal(
                    loadingOlderMessages ? "Loading…" : "Load older"));
        }
    }

    private void updateConversationPreview() {
        if (selectedConversation == null || messages.isEmpty()) return;
        TidalSocialsClient.DirectMessage latest = messages.getLast();
        String preview = latest.encrypted() ? "Encrypted message" : latest.body();
        TidalSocialsClient.DirectConversation selected =
                new TidalSocialsClient.DirectConversation(selectedConversation.id(),
                        selectedConversation.friend(), selectedConversation.unreadCount(),
                        preview);
        conversations = conversations.stream().map(conversation ->
                conversation.id().equals(selected.id()) ? selected : conversation).toList();
        selectedConversation = selected;
    }

    private String conversationPreview(TidalSocialsClient.DirectConversation conversation) {
        if (selectedConversation != null
                && selectedConversation.id().equals(conversation.id())) {
            if (!messages.isEmpty()) {
                TidalSocialsClient.DirectMessage latest = messages.getLast();
                return latest.encrypted() ? "Encrypted message" : latest.body();
            }
            if (loadingMessages) return "Loading messages…";
            return "No messages yet";
        }
        return conversation.lastMessage().isBlank()
                ? "Open conversation" : conversation.lastMessage();
    }

    private String unreadBadge() {
        int count = conversations.stream()
                .mapToInt(TidalSocialsClient.DirectConversation::unreadCount).sum();
        return count == 0 ? "" : " (" + Math.min(99, count) + ")";
    }

    private static String presenceLabel(String status) {
        return switch (status) {
            case "in_game" -> "In game";
            case "online" -> "Online";
            default -> "Offline";
        };
    }

    private static String userFacingError(Throwable failure) {
        Throwable cause = rootCause(failure);
        if (cause instanceof TidalSocialsClient.BackendException backend) {
            return switch (backend.code()) {
                case "auth_required" -> "Unable to authenticate with Supabase. Sign in again.";
                case "permission_denied" -> "Supabase denied access to this data.";
                case "request_timeout" -> "The Supabase request timed out. Check your connection and retry.";
                case "network_unavailable" -> "Network connection unavailable.";
                case "profile_unavailable" -> "Unable to load your Aqua profile.";
                default -> backend.getMessage();
            };
        }
        if (cause instanceof java.util.concurrent.TimeoutException) {
            return "The Socials request timed out. Check your connection and retry.";
        }
        if (cause instanceof IllegalArgumentException) return cause.getMessage();
        return "Aqua services are unavailable right now. Check your connection and retry.";
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    private void closeScreen() {
        if (embedded && host != null) host.closeHubScreen();
        else Minecraft.getInstance().gui.setScreen(returnScreen);
    }

    @Override
    public void tick() {
        super.tick();
        if (TidalClient.aquaAuthenticated()
                && System.currentTimeMillis() >= nextSocialRefreshMillis && !loading) {
            refreshSocials();
        }
        if (section == Section.MESSAGES && selectedConversation != null
                && System.currentTimeMillis() >= nextMessageRefreshMillis) {
            refreshMessages(false);
        }
        updateActions();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            closeScreen();
            return true;
        }
        if (section == Section.MESSAGES && inputFocused && selectedConversation != null) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                if ((event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0) {
                    insertCharacter('\n');
                } else {
                    sendMessage();
                }
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
                if (messageCursor > 0) {
                    int previous = Character.offsetByCodePoints(messageDraft,
                            messageCursor, -1);
                    messageDraft.delete(previous, messageCursor);
                    messageCursor = previous;
                    updateActions();
                }
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_DELETE) {
                if (messageCursor < messageDraft.length()) {
                    int next = Character.offsetByCodePoints(messageDraft,
                            messageCursor, 1);
                    messageDraft.delete(messageCursor, next);
                    updateActions();
                }
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_LEFT) {
                messageCursor = Character.offsetByCodePoints(messageDraft,
                        messageCursor, -1);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_RIGHT) {
                messageCursor = Character.offsetByCodePoints(messageDraft,
                        messageCursor, 1);
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_HOME) {
                messageCursor = 0;
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_END) {
                messageCursor = messageDraft.length();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void insertCharacter(char character) {
        if (messageCharCount() >= MAX_MESSAGE_LENGTH) return;
        messageDraft.insert(messageCursor++, character);
        updateActions();
    }

    private void insertCharacter(int codePoint) {
        if (messageCharCount() >= MAX_MESSAGE_LENGTH) return;
        String value = new String(Character.toChars(codePoint));
        messageDraft.insert(messageCursor, value);
        messageCursor += value.length();
        updateActions();
    }

    private int messageCharCount() {
        return messageDraft.codePointCount(0, messageDraft.length());
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (section == Section.MESSAGES && inputFocused && selectedConversation != null
                && !Character.isISOControl(event.codepoint())
                && Character.isValidCodePoint(event.codepoint())) {
            insertCharacter(event.codepoint());
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        inputFocused = false;
        if (super.mouseClicked(event, doubleClick)) return true;
        int composerX = detailX() + 12;
        int composerY = contentBottom() - 82;
        int composerWidth = detailWidth() - 24;
        boolean inMessageInput = section == Section.MESSAGES && selectedConversation != null
                && event.x() >= composerX && event.x() < composerX + composerWidth - 80
                && event.y() >= composerY && event.y() < composerY + 72;
        inputFocused = inMessageInput;
        if (inMessageInput) {
            messageCursor = messageDraft.length();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        int historyTop = contentTop() + MESSAGE_HISTORY_TOP_INSET;
        int historyBottom = contentBottom() - 90;
        if (section == Section.MESSAGES && selectedConversation != null
                && mouseX >= detailX() + 12 && mouseX < detailX() + detailWidth() - 12
                && mouseY >= historyTop && mouseY < historyBottom) {
            ensureMessageRenderCache(messageWrapWidth());
            int maxScroll = Math.max(0, messageContentHeight - (historyBottom - historyTop));
            messageScrollOffset = Math.max(0, Math.min(maxScroll,
                    messageScrollOffset + (int) Math.round(verticalAmount * 48)));
            return true;
        }
        if (mouseX >= sidebarX() && mouseX < sidebarX() + sidebarWidth()
                && mouseY >= contentTop() && mouseY < contentBottom()) {
            int count = section == Section.FRIENDS
                    ? filteredFriends().size() : section == Section.MESSAGES
                    ? (int) conversations.stream().filter(conversation ->
                    conversation.friend().username().toLowerCase(
                            java.util.Locale.ROOT).contains(friendFilter)).count()
                    : 0;
            listScroll = Math.max(0, Math.min(Math.max(0, count - 1),
                    listScroll + (verticalAmount < 0 ? 1 : -1)));
            rebuildControls();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float delta) {
        if (embedded) {
            extractEmbeddedRenderState(graphics, mouseX, mouseY, delta);
            return;
        }
        TidalUi.drawBackdropDim(graphics, width, height);
        String identity = TidalClient.aquaAuthenticated()
                ? "Signed in as @" + (ownProfile == null ? "…" : ownProfile.username())
                : "Signed out of Aqua";
        TidalUi.windowShell(graphics, font, panelX, panelY, panelWidth, panelHeight,
                "SOCIALS", identity);
        drawSocialsContent(graphics, mouseX, mouseY, delta);
    }

    void extractEmbeddedRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                    float delta) {
        if (!embedded) return;
        TidalUi.titleLabel(graphics, font, "SOCIALS", panelX + 8, panelY + 2,
                TidalUi.PRIMARY);
        String identity = TidalClient.aquaAuthenticated()
                ? "Signed in as @" + (ownProfile == null ? "…" : ownProfile.username())
                : "Signed out of Aqua";
        TidalUi.captionLabel(graphics, font, identity, panelX + 8, panelY + 24,
                TidalUi.SECONDARY);
        drawSocialsContent(graphics, mouseX, mouseY, delta);
    }

    private void drawSocialsContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                    float delta) {
        TidalUi.surface(graphics, sidebarX(), contentTop() - 6, sidebarWidth(),
                contentBottom() - contentTop() + 6, TidalTheme.Surface.PANEL);
        TidalUi.surface(graphics, detailX(), contentTop() - 6, detailWidth(),
                contentBottom() - contentTop() + 6, TidalTheme.Surface.PANEL);
        if (!isSocialsAuthenticated()) {
            TidalUi.label(graphics, font, "Sign in to Aqua to use Socials.",
                    sidebarX() + 12, contentTop() + 60, TidalUi.SECONDARY);
        } else if (loading && snapshot == null) {
            TidalUi.label(graphics, font, "Loading socials...",
                    sidebarX() + 12, contentTop() + 24, TidalUi.SECONDARY);
        }
        if (!errorMessage.isBlank()) {
            TidalUi.wrappedLabel(graphics, font, errorMessage, sidebarX() + 12,
                    contentBottom() - 28, sidebarWidth() - 24,
                    actionSucceeded ? TidalUi.SUCCESS : TidalUi.ERROR);
        }
        if (isSocialsAuthenticated() && snapshot != null) {
            if (section == Section.FRIENDS && friendsLoaded) drawFriends(graphics);
            else if (section == Section.REQUESTS) drawRequests(graphics);
            else if (section == Section.MESSAGES && friendsLoaded) drawMessages(graphics);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        drawRowAvatars(graphics, mouseX, mouseY);
    }

    private void drawRowAvatars(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (section == Section.FRIENDS && snapshot != null) {
            for (TidalSocialsClient.Friend friend : snapshot.friends()) {
                TidalUi.HitTarget row = friendRows.get(friend.profile().id());
                if (row == null || !row.visible) continue;
                boolean selected = selectedFriend != null
                        && selectedFriend.profile().id().equals(friend.profile().id());
                TidalUi.card(graphics, row.getX(), row.getY(), row.getWidth(), row.getHeight(),
                        selected || row.isMouseOver(mouseX, mouseY));
                if (selected) TidalUi.outline(graphics, row.getX(), row.getY(),
                        row.getWidth(), row.getHeight(),
                        TidalUi.withAlpha(TidalUi.ACCENT, 0xA0), 10);
                drawAvatar(graphics, row.getX() + 8, row.getY() + 9,
                        friend.profile().id(), friend.status());
                String name = friend.profile().displayName().isBlank()
                        ? friend.profile().username() : friend.profile().displayName();
                TidalUi.strongLabel(graphics, font, TidalUi.fitText(font, name,
                        row.getWidth() - 54), row.getX() + 48, row.getY() + 8,
                        TidalUi.PRIMARY);
                TidalUi.label(graphics, font, presenceLabel(friend.status()),
                        row.getX() + 48, row.getY() + 27, statusColor(friend.status()));
            }
        } else if (section == Section.MESSAGES) {
            for (TidalSocialsClient.DirectConversation conversation : conversations) {
                TidalUi.HitTarget row = conversationRows.get(conversation.id());
                if (row == null || !row.visible) continue;
                boolean selected = selectedConversation != null
                        && selectedConversation.id().equals(conversation.id());
                TidalUi.card(graphics, row.getX(), row.getY(), row.getWidth(), row.getHeight(),
                        selected || row.isMouseOver(mouseX, mouseY));
                if (selected) TidalUi.outline(graphics, row.getX(), row.getY(),
                        row.getWidth(), row.getHeight(),
                        TidalUi.withAlpha(TidalUi.ACCENT, 0xA0), 10);
                drawAvatar(graphics, row.getX() + 8, row.getY() + 12,
                        conversation.friend().id(), friendStatus(conversation.friend().id()));
                TidalUi.strongLabel(graphics, font, TidalUi.fitText(font,
                        conversation.friend().username(), row.getWidth() - 72),
                        row.getX() + 48, row.getY() + 7, TidalUi.PRIMARY);
                String preview = conversationPreview(conversation);
                int badgeReserve = conversation.unreadCount() > 0 ? 34 : 8;
                TidalUi.label(graphics, font, TidalUi.fitText(font, preview,
                                row.getWidth() - 56 - badgeReserve),
                        row.getX() + 48, row.getY() + 29, TidalUi.SECONDARY);
                if (conversation.unreadCount() > 0) {
                    String badge = conversationUnreadLabels.get(conversation.id());
                    if (badge == null) continue;
                    int badgeWidth = Math.max(16, TidalUi.textWidth(font, badge) + 8);
                    int badgeX = row.getX() + row.getWidth() - badgeWidth - 6;
                    TidalUi.roundedRect(graphics, badgeX, row.getY() + 7,
                            badgeWidth, 18, 0xFF52D995, 0xFF2C9F69, 9);
                    TidalUi.centeredLabel(graphics, font, badge,
                            badgeX + badgeWidth / 2, row.getY() + 11, 0xFFFFFFFF);
                }
            }
        }
    }

    private void drawAvatar(GuiGraphicsExtractor graphics, int x, int y,
                            UUID profileId, String status) {
        Identifier texture = profileId == null ? null : avatarIds.get(profileId);
        if (texture != null) {
            SocialAvatarTexture image = avatarTextures.get(profileId);
            int imageWidth = image == null ? 18 : image.imageWidth;
            int imageHeight = image == null ? 18 : image.imageHeight;
            graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, 30, 30,
                    imageWidth, imageHeight, 0xFFFFFFFF);
        } else {
            Minecraft client = Minecraft.getInstance();
            Identifier skin = client.player != null && client.player.getUUID().equals(profileId)
                    ? client.player.getSkin().body().texturePath()
                    : DefaultPlayerSkin.getDefaultSkin().body().texturePath();
            drawSkinHead(graphics, skin, x, y, 30);
        }
        boolean online = "online".equals(status) || "in_game".equals(status);
        TidalUi.roundedRect(graphics, x + 21, y + 21, 9, 9,
                0xFF121212, online ? 0xFF44CE7A : 0xFF767D87, 5);
    }

    private static void drawSkinHead(GuiGraphicsExtractor graphics, Identifier texture,
                                     int x, int y, int size) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 8, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 40, 8,
                size, size, 8, 8, 64, 64, 0xFFFFFFFF);
    }

    private void drawFriends(GuiGraphicsExtractor graphics) {
        int leftX = sidebarX() + 12;
        if (snapshot.friends().isEmpty() || filteredFriends().isEmpty()) {
            String empty = snapshot.friends().isEmpty()
                    ? "No friends yet. Add one by exact username."
                    : "No friends match this filter.";
            TidalUi.wrappedLabel(graphics, font, empty, leftX, contentTop() + 104,
                    sidebarWidth() - 24, TidalUi.SECONDARY);
        }
        if (selectedFriend == null) {
            TidalUi.label(graphics, font, "Select a friend to see their profile.",
                    detailX() + 16, contentTop() + 24, TidalUi.SECONDARY);
            return;
        }
        int x = detailX() + 16;
        int y = contentTop() + 16;
        TidalSocialsClient.Profile profile = selectedFriend.profile();
        drawAvatar(graphics, x, y, profile.id(), selectedFriend.status());

        String name = profile.displayName().isBlank()
                ? profile.username() : profile.displayName();
        TidalUi.strongLabel(graphics, font, name, x + 42, y + 3, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, "@" + profile.username(),
                x + 42, y + 21, TidalUi.SECONDARY);
        String state = presenceLabel(selectedFriend.status());
        TidalUi.label(graphics, font, state, x, y + 44,
                statusColor(selectedFriend.status()));
        int destructiveY = Math.min(contentTop() + 12 + 134, contentBottom() - 34);
        int actionY = Math.min(contentTop() + 12 + 96, destructiveY - 36);
        if (y + 72 < actionY) {
            TidalUi.label(graphics, font, "Friends since you connected on Aqua.",
                    x, y + 60, TidalUi.SECONDARY);
        }
        if (!selectedFriend.activity().isBlank() && y + 88 < actionY) {
            TidalUi.label(graphics, font, TidalUi.fitText(font,
                            selectedFriend.activity(), detailWidth() - 32),
                    x, y + 76, TidalUi.SECONDARY);
        }
    }

    private void drawRequests(GuiGraphicsExtractor graphics) {
        int x = sidebarX() + 12;
        int y = contentTop() + 12;
        TidalUi.strongLabel(graphics, font, "Incoming requests", x, y, TidalUi.PRIMARY);
        if (!requestsLoaded) {
            TidalUi.label(graphics, font, loading ? "Loading requests…" : "Requests unavailable.",
                    x, y + 24, TidalUi.SECONDARY);
        } else if (snapshot.incoming().isEmpty()) {
            TidalUi.label(graphics, font, "No incoming requests.",
                    x, y + 22, TidalUi.SECONDARY);
        }
        int incomingCount = Math.min(snapshot.incoming().size(),
                Math.max(0, (contentBottom() - (y + 22) - 48) / 34));
        int outgoingY = y + 30 + incomingCount * 34;
        TidalUi.strongLabel(graphics, font, "Outgoing requests", x, outgoingY,
                TidalUi.PRIMARY);
        if (requestsLoaded && snapshot.outgoing().isEmpty()) {
            TidalUi.label(graphics, font, "No outgoing requests.",
                    x, outgoingY + 22, TidalUi.SECONDARY);
        }
        int blockedX = detailX() + 16;
        TidalUi.strongLabel(graphics, font, "Blocked users",
                blockedX, y, TidalUi.PRIMARY);
        if (!blockedLoaded) {
            TidalUi.label(graphics, font, loading ? "Loading blocked users…" : "Blocked list unavailable.",
                    blockedX, y + 24, TidalUi.SECONDARY);
        } else if (snapshot.blocked().isEmpty()) {
            TidalUi.label(graphics, font, "No blocked users.", blockedX, y + 24,
                    TidalUi.SECONDARY);
        }
    }

    private void drawMessages(GuiGraphicsExtractor graphics) {
        if (conversations.isEmpty() && !loading) {
            String empty = snapshot == null || snapshot.friends().isEmpty()
                    ? "Add a friend to start a conversation."
                    : "No conversations yet.";
            TidalUi.wrappedLabel(graphics, font, empty, sidebarX() + 12,
                    contentTop() + 72, sidebarWidth() - 24, TidalUi.SECONDARY);
        }
        if (selectedConversation == null) {
            TidalUi.label(graphics, font, "Select a conversation to view messages.",
                    detailX() + 16, contentTop() + 24, TidalUi.SECONDARY);
            return;
        }
        TidalSocialsClient.Profile friendProfile = selectedConversation.friend();
        int chatX = detailX();
        int chatWidth = detailWidth();
        int bodyTop = contentTop();
        int bodyBottom = contentBottom();
        int composerHeight = messageComposerHeight(bodyTop, bodyBottom);
        int composerX = chatX + 12;
        int composerY = bodyBottom - composerHeight - 4;
        int composerWidth = chatWidth - 24;
        int historyTop = messageHistoryTop(bodyTop, bodyBottom);
        int historyBottom = Math.max(historyTop + 28, composerY - 6);
        int messageTop = historyTop + 32;
        int messageBottom = Math.max(messageTop + 12, historyBottom - 6);
        int historyWidth = chatWidth - 24;

        drawAvatar(graphics, chatX + 12, bodyTop + 10, friendProfile.id(),
                friendStatus(friendProfile.id()));
        TidalUi.strongLabel(graphics, font, friendProfile.username(),
                chatX + 54, bodyTop + 11, TidalUi.PRIMARY);
        TidalUi.label(graphics, font, presenceLabel(friendStatus(friendProfile.id())),
                chatX + 54, bodyTop + 29, statusColor(friendStatus(friendProfile.id())));
        graphics.fill(chatX + 12, bodyTop + 52, chatX + chatWidth - 12,
                bodyTop + 53, TidalUi.withAlpha(TidalUi.PRIMARY, 0x24));
        TidalUi.surface(graphics, chatX + 12, historyTop, historyWidth,
                Math.max(1, historyBottom - historyTop), TidalTheme.Surface.PANEL_INSET);
        if (messages.isEmpty()) {
            int stateX = chatX + 20;
            int stateY = historyTop + 10;
            int stateWidth = Math.max(1, historyWidth - 16);
            int stateHeight = Math.max(48, historyBottom - historyTop - 20);
            if (loadingMessages) {
                TidalUi.skeleton(graphics, stateX + 12, stateY + 10,
                        Math.max(1, stateWidth - 24), 14, TidalTheme.Radius.CONTROL);
                TidalUi.skeleton(graphics, stateX + 12, stateY + 32,
                        Math.max(1, stateWidth / 2), 12, TidalTheme.Radius.CONTROL);
            } else {
                TidalUi.emptyState(graphics, font,
                        errorMessage.isBlank() ? "No messages yet" : "Messages unavailable",
                        errorMessage.isBlank() ? "Send the first message in this conversation."
                                : "Select this conversation again to retry.",
                        stateX, stateY, stateWidth, stateHeight);
            }
        }
        ensureMessageRenderCache(messageWrapWidth());
        int messageAreaHeight = Math.max(1, messageBottom - messageTop);
        int maxScroll = Math.max(0, messageContentHeight - messageAreaHeight);
        messageScrollOffset = Math.max(0, Math.min(messageScrollOffset, maxScroll));
        TidalUiValidator.recordClip(chatX + 12, messageTop, chatX + chatWidth - 12,
                historyBottom);
        graphics.enableScissor(chatX + 12, messageTop, chatX + chatWidth - 12,
                historyBottom);
        int y = messageBottom - messageContentHeight - messageScrollOffset;
        for (MessageRender entry : messageRenderCache) {
            int entryHeight = (!entry.daySeparator().isBlank() ? 22 : 0)
                    + (entry.showSender() ? font.lineHeight + 4 : 0)
                    + entry.lines().size() * font.lineHeight + 12 + 7;
            if (y + entryHeight <= messageTop || y >= historyBottom) {
                y += entryHeight;
                continue;
            }
            if (!entry.daySeparator().isBlank()) {
                int separatorY = y + 4;
                if (separatorY >= messageTop && separatorY + font.lineHeight <= historyBottom) {
                    graphics.fill(chatX + 30, separatorY + 7, chatX + chatWidth - 30,
                            separatorY + 8, TidalUi.withAlpha(TidalUi.PRIMARY, 0x20));
                    TidalUi.centeredLabel(graphics, font, entry.daySeparator(),
                            chatX + chatWidth / 2, separatorY, TidalUi.MUTED);
                }
                y += 22;
            }
            if (entry.showSender()) {
                if (y >= messageTop && y + font.lineHeight <= historyBottom) {
                    TidalUi.label(graphics, font, entry.header(),
                            entry.own() ? chatX + chatWidth - 20 - entry.headerWidth()
                                    : chatX + 20,
                            y, TidalUi.SECONDARY);
                }
                y += font.lineHeight + 4;
            }
            int bubbleWidth = 24;
            for (String line : entry.lines()) {
                bubbleWidth = Math.max(bubbleWidth, TidalUi.textWidth(font, line) + 20);
            }
            bubbleWidth = Math.min(Math.max(24, historyWidth - 24), bubbleWidth);
            int bubbleX = entry.own()
                    ? chatX + chatWidth - 20 - bubbleWidth : chatX + 20;
            int bubbleHeight = entry.lines().size() * font.lineHeight + 12;
            if (y >= messageTop && y + bubbleHeight <= historyBottom) {
                TidalUi.surface(graphics, bubbleX, y, bubbleWidth, bubbleHeight,
                        entry.own() ? TidalTheme.Surface.CONTROL : TidalTheme.Surface.PANEL_INSET);
                int textX = bubbleX + 8;
                int textY = y + 6;
                for (String line : entry.lines()) {
                    TidalUi.label(graphics, font, line, textX, textY, TidalUi.PRIMARY);
                    textY += font.lineHeight;
                }
            }
            y += bubbleHeight + 7;
        }
        graphics.disableScissor();
        TidalUi.surface(graphics, composerX, composerY, composerWidth, composerHeight,
                TidalTheme.Surface.CONTROL);
        int draftWidth = Math.max(1, composerWidth - 104);
        List<String> draftLines = TidalUi.wrapText(font, messageDraft.toString(),
                draftWidth);
        int lineY = composerY + 8;
        int firstLine = Math.max(0, draftLines.size() - 2);
        for (int i = firstLine; i < draftLines.size(); i++) {
            TidalUi.label(graphics, font, draftLines.get(i), composerX + 12, lineY,
                    TidalUi.PRIMARY);
            lineY += font.lineHeight;
        }
        if (messageDraft.isEmpty()) {
            TidalUi.label(graphics, font,
                    TidalUi.fitText(font, "Message (Enter sends, Shift+Enter new line)",
                            draftWidth),
                    composerX + 12, composerY + 8, TidalUi.SECONDARY);
        }
        TidalUi.label(graphics, font,
                messageCharCount() + " / " + MAX_MESSAGE_LENGTH,
                composerX + 12, composerY + Math.max(24, composerHeight - 18), TidalUi.MUTED);
    }

    private static int messageComposerHeight(int bodyTop, int bodyBottom) {
        return Math.max(44, Math.min(72, Math.max(44, (bodyBottom - bodyTop) / 3)));
    }

    private static int messageHistoryTop(int bodyTop, int bodyBottom) {
        return bodyTop + Math.min(MESSAGE_HISTORY_TOP_INSET,
                Math.max(40, (bodyBottom - bodyTop) / 4));
    }

    private int messageWrapWidth() {
        return Math.max(1, Math.round((detailWidth() - 24) * 0.64f) - 16);
    }

    private static int statusColor(String status) {
        return "online".equals(status) || "in_game".equals(status)
                ? TidalUi.SUCCESS : TidalUi.MUTED;
    }

    private void ensureMessageRenderCache(int wrapWidth) {
        if (messageCacheWidth == wrapWidth) return;
        messageCacheWidth = wrapWidth;
        messageContentHeight = 0;
        List<MessageRender> cached = new ArrayList<>(messages.size());
        UUID selfId = currentUserId();
        UUID previousSender = null;
        LocalDate previousDay = null;
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        for (TidalSocialsClient.DirectMessage message : messages) {
            UUID sender = message.senderId();
            Instant timestamp;
            try { timestamp = Instant.parse(message.createdAt()); }
            catch (RuntimeException ignored) { timestamp = Instant.EPOCH; }
            LocalDate day = timestamp.atZone(ZoneId.systemDefault()).toLocalDate();
            boolean newDay = !day.equals(previousDay);
            boolean showSender = newDay || !sender.equals(previousSender);
            String separator = newDay ? dayLabel(day, today) : "";
            String body = message.encrypted() ? "Encrypted message" : message.body();
            List<String> lines = TidalUi.wrapText(font, body, wrapWidth);
            int height = (newDay ? 22 : 0)
                    + (showSender ? font.lineHeight + 4 : 0)
                    + lines.size() * font.lineHeight + 19;
            boolean own = selfId != null && sender.equals(selfId);
            String header = showSender
                    ? (own ? "You" : selectedConversation.friend().username())
                    + " · " + formatTime(message.createdAt()) : "";
            cached.add(new MessageRender(message, lines, header,
                    showSender ? TidalUi.textWidth(font, header) : 0,
                    own, height, showSender, separator));
            messageContentHeight += height;
            previousSender = sender;
            previousDay = day;
        }
        messageRenderCache = List.copyOf(cached);
    }

    private static String dayLabel(LocalDate day, LocalDate today) {
        if (day.equals(today)) return "Today";
        if (day.equals(today.minusDays(1))) return "Yesterday";
        return MESSAGE_DAY.format(day.atStartOfDay(ZoneId.systemDefault()));
    }
    private static UUID currentUserId() {
        return TidalClient.onlineFeatures() == null ? null
                : TidalClient.onlineFeatures().currentUserId();
    }

    private String friendStatus(UUID id) {
        if (snapshot == null || id == null) return "offline";
        for (TidalSocialsClient.Friend friend : snapshot.friends()) {
            if (id.equals(friend.profile().id())) return friend.status();
        }
        return "offline";
    }

    private static String formatTime(String value) {
        try {
            return MESSAGE_TIME.format(Instant.parse(value));
        } catch (RuntimeException exception) {
            return "";
        }
    }

    @Override
    public void removed() {
        loadGeneration++;
        cancelActiveLoads();
        for (Identifier id : avatarIds.values()) {
            Minecraft.getInstance().getTextureManager().release(id);
        }
        avatarIds.clear();
        avatarTextures.clear();
        loading = false;
        loadingMessages = false;
        loadingOlderMessages = false;
        sending = false;
        pendingLoads = 0;
        super.removed();
    }

    @Override
    public void onClose() {
        closeScreen();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class SocialAvatarTexture extends DynamicTexture {
        private final int imageWidth;
        private final int imageHeight;

        private SocialAvatarTexture(NativeImage image) {
            super(() -> "Tidal Social avatar", image);
            imageWidth = image.getWidth();
            imageHeight = image.getHeight();
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
