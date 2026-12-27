package com.nstut.economybounties.client;

import com.nstut.economy.client.EconomyUiThemeMode;
import com.nstut.economy.client.EconomyUiComponents;
import com.nstut.economy.client.MarketClientPreferences;
import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardCodec;
import com.nstut.economybounties.board.BoardBrowserLayout;
import com.nstut.economybounties.board.BoardSnapshot;
import com.nstut.economybounties.network.BountyNetwork;
import com.nstut.openui.api.ButtonWidget;
import com.nstut.openui.api.HStack;
import com.nstut.openui.controls.Badge;
import com.nstut.openui.controls.Dialog;
import com.nstut.openui.overlay.OverlayHandle;
import com.nstut.economybounties.board.TargetSearch;
import com.nstut.openui.api.UIComponent;
import com.nstut.openui.api.Ui;
import com.nstut.openui.layout.Alignment;
import com.nstut.openui.layout.Justification;
import com.nstut.openui.state.Computed;
import com.nstut.openui.state.Signal;
import com.nstut.openui.state.Signals;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;

import com.nstut.economybounties.board.BoardQuery;
import com.nstut.economybounties.client.BoardUi.Mark;
import static com.nstut.economybounties.client.BoardUi.mark;
import static com.nstut.economybounties.board.BoardQuery.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Client-only OpenUI board. It displays server snapshots and sends intent packets only. */
public final class BountyBoardClient {
    public static void registerHint() {
        dev.architectury.event.events.client.ClientTickEvent.CLIENT_POST.register(BountyBoardClient::hint);
    }

    private static boolean lookingAtBoard;
    private static void hint(Minecraft mc) {
        boolean targeted = mc.level != null && mc.player != null && !mc.options.hideGui
                && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && mc.level.getBlockState(hit.getBlockPos()).getBlock()
                    instanceof com.nstut.economybounties.minecraft.BountyBoardBlock;
        if (targeted && !lookingAtBoard && mc.screen == null) {
            mc.gui.setOverlayMessage(Component.literal("[").append(mc.options.keyUse.getTranslatedKeyMessage())
                    .append("] Open bounty board"), false);
        }
        lookingAtBoard = targeted;
    }

    private BountyBoardClient() { }

    public static void receive(BoardSnapshot snapshot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (snapshot.opening()) minecraft.setScreen(new BountyBoardScreen(snapshot));
        else if (minecraft.screen instanceof BountyBoardScreen board
                && board.session.equals(snapshot.session())) board.apply(snapshot);
    }

    private static final class BountyBoardScreen extends BoardScreen {
        private static final int MAX_OBJECTIVES = 16;

        private static String tr(String key) {
            return Component.translatable("economy_bounties.board." + key).getString();
        }

        private final Signal<String> tab = Signals.of("Orders");
        private final Signal<List<BoardSnapshot.OrderEntry>> orders = Signals.of(List.of());

        private final Signal<String> orderSearch = Signals.of("");
        private final Signal<String> orderScope = Signals.of("All");
        private final Signal<String> orderType = Signals.of("All");
        private final Signal<String> orderStatus = Signals.of("All");
        private final Signal<String> orderSort = Signals.of("Ready");
        private final Signal<String> orderView = Signals.of("Grid");
        private final Computed<List<BoardSnapshot.OrderEntry>> visibleOrders =
                Signals.computed(() -> query("Orders").orders(orders.get()));
        private final Signal<String> selectedOrderKey = Signals.of("");
        private final Computed<List<BoardSnapshot.OrderEntry>> selectedOrder = Signals.computed(() -> {
            List<BoardSnapshot.OrderEntry> choices = visibleOrders.get();
            if (choices.isEmpty()) return List.of();
            String selected = selectedOrderKey.get();
            return choices.stream().filter(order -> orderKey(order).equals(selected)).toList();
        });
        /** Selected styling is part of the item snapshot so VirtualList repaints on selection. */
        private record OrderRow(BoardSnapshot.OrderEntry order, boolean selected) { }
        private final Computed<List<OrderRow>> orderRows = Signals.computed(() -> {
            String selection = selectedOrderKey.get();
            return visibleOrders.get().stream()
                    .map(order -> new OrderRow(order, orderKey(order).equals(selection))).toList();
        });
        private final Signal<List<BoardSnapshot.BountyEntry>> generated = Signals.of(List.of());
        private final Signal<List<BoardSnapshot.BountyEntry>> posted = Signals.of(List.of());
        private final Signal<String> contractSearch = Signals.of("");
        private final Signal<String> contractStatus = Signals.of("All");
        private final Signal<String> contractSort = Signals.of("Expiry");
        private final Signal<String> contractView = Signals.of("List");
        private final Signal<String> contractSelection = Signals.of("");
        private final Signal<String> postedSearch = Signals.of("");
        private final Signal<String> postedStatus = Signals.of("All");
        private final Signal<String> postedSort = Signals.of("Expiry");
        private final Signal<String> postedView = Signals.of("List");
        private final Signal<String> postedSelection = Signals.of("");
        private final Signal<Boolean> advancedCreate = Signals.of(false);
        private final Signal<Boolean> customIconEditor = Signals.of(false);
        private final Signal<Integer> editingTask = Signals.of(0);
        private record FieldError(Signal<String> field, String value, String message) {}
        private final Signal<java.util.Optional<FieldError>> error = Signals.of(java.util.Optional.empty());

        private final Computed<List<BoardSnapshot.BountyEntry>> visibleContracts =
                Signals.computed(() -> query("Generated").jobs(generated.get()));
        private final Computed<List<BoardSnapshot.BountyEntry>> visiblePosted =
                Signals.computed(() -> query("Posted").jobs(posted.get()));
        private record BountyRow(BoardSnapshot.BountyEntry bounty, boolean selected) { }
        private final Computed<List<BountyRow>> contractRows = Signals.computed(() -> {
            String selected = contractSelection.get();
            return visibleContracts.get().stream()
                    .map(b -> new BountyRow(b, b.id().equals(selected))).toList();
        });
        private final Computed<List<BountyRow>> postedRows = Signals.computed(() -> {
            String selected = postedSelection.get();
            return visiblePosted.get().stream()
                    .map(b -> new BountyRow(b, b.id().equals(selected))).toList();
        });
        private final java.util.UUID session;
        private java.util.UUID submission;
        private BoardRequest.CreateDraft lastDraft;
        private final Signal<Boolean> posting = Signals.of(false);
        private int page;
        private int pages;
        private final Signal<String> pageLabel = Signals.of("");
        private final Signal<Long> clock = Signals.of(Instant.now().getEpochSecond());
        private final Signal<Integer> jobCount = Signals.of(0), postCount = Signals.of(0), offerCount = Signals.of(0);
        private final Signal<String> notice = Signals.of("");

        private final Signal<String> title = Signals.of("");
        private final Signal<String> description = Signals.of("");
        private final Signal<String> icon = Signals.of("minecraft:paper");
        private final Signal<String> reward = Signals.of("100");
        private final Signal<String> lifetime = Signals.of("1440");
        private final Signal<Boolean> publicAccess = Signals.of(true);
        private final Signal<String> allowedPlayers = Signals.of("");
        private final Signal<String> allowedGroups = Signals.of("");
        private final Signal<String> deniedPlayers = Signals.of("");
        private final Signal<String> progressionGroup = Signals.of("");
        private final Signal<String> minLevel = Signals.of("0");
        private final Signal<String> maxLevel = Signals.of(String.valueOf(Integer.MAX_VALUE));
        private final Signal<List<ObjectiveForm>> objectiveForms = Signals.of(List.of(
                new ObjectiveForm("economy_bounties:deliver_item", "minecraft:iron_ingot", "16")));

        private final Signal<String> balance = Signals.of("—");
        private final String initialDraft;
        private record PendingPost(java.util.UUID id, BoardRequest.CreateDraft draft) { }
        private static final java.util.Map<net.minecraft.client.multiplayer.ClientPacketListener, PendingPost> unresolved = new java.util.WeakHashMap<>();
        private final Signal<Boolean> detail = Signals.of(false);
        private final Signal<java.util.Optional<BoardQuery>> remote = Signals.of(java.util.Optional.empty());
        private BoardQuery lastQuery;
        private long anchor, anchorTime;
        private int changedAt, pendingAt, confirmUntil;
        private String pendingTab, confirmation = "";

        private BountyBoardScreen(BoardSnapshot snapshot) {
            super(Component.translatable("block.economy_bounties.bounty_board"));
            initialDraft = editorKey();
            session = snapshot.session();
            apply(snapshot);
            PendingPost saved = unresolved.get(Minecraft.getInstance().getConnection());
            if (saved != null) {
                submission = saved.id();
                lastDraft = saved.draft();
                fillEditor(lastDraft);
                switchTab("Create");
                notice.set(tr("review_your_previous_payment_before_posting_again"));
            }
        }

        private BoardQuery query(String destination) {
            boolean order = destination.equals("Orders"), post = destination.equals("Posted");
            String search = order ? orderSearch.get() : post ? postedSearch.get() : contractSearch.get();
            return new BoardQuery(destination, search.substring(0, Math.min(128, search.length())),
                    order ? orderScope.get() : "All", order ? orderType.get() : "All",
                    order ? orderStatus.get() : post ? postedStatus.get() : contractStatus.get(),
                    order ? orderSort.get() : post ? postedSort.get() : contractSort.get());
        }

        private void switchTab(String destination) {
            detail.set(false);
            confirmation = "";
            notice.set("");
            tab.set(destination);
        }

        // Funding packets use a stable envelope independent of search text or the last page visited.
        private BoardRequest packet(BoardRequest request) {
            return request.action() == BoardRequest.Action.CREATE_POSTED
                    ? request.forSession(session, 0) : request.forSession(session, page).withQuery(query(tab.get()));
        }

        private void send(BoardRequest request) {
            if (request.action() == BoardRequest.Action.REFRESH && posting.get()) return;
            if (pendingTab != null) {
                if (request.action() == BoardRequest.Action.CREATE_POSTED) posting.set(false);
                return;
            }
            var action = request.action();
            if (action == BoardRequest.Action.CANCEL_GENERATED || action == BoardRequest.Action.CANCEL_POSTED
                    || action == BoardRequest.Action.DISCARD_ORDER) {
                String key = action + ":" + request.bountySource() + ":" + request.bountyId();
                if (!confirmation.equals(key) || refreshTicks > confirmUntil) {
                    confirmation = key;
                    confirmUntil = refreshTicks + 100;
                    notice.set(action == BoardRequest.Action.DISCARD_ORDER
                            ? tr("click_discard_again_to_remove_this_offer")
                            : tr("cancel_again_to_confirm_deliveries_are_final"));
                    return;
                }
            }
            confirmation = "";
            BoardQuery q = query(tab.get());
            if (!q.equals(remote.get().orElse(null))) page = 0;
            var packet = packet(request);
            try {
                BoardCodec.encodeRequest(packet);
                BountyNetwork.sendRequest(packet);
            } catch (RuntimeException error) {
                posting.set(false);
                changedAt = refreshTicks + 196;
                notice.set("Could not send. " + error.getMessage());
                return;
            }
            if (action == BoardRequest.Action.CREATE_POSTED)
                unresolved.put(Minecraft.getInstance().getConnection(), new PendingPost(submission, lastDraft));
            pendingAt = refreshTicks;
            pendingTab = tab.get();
            notice.set(action == BoardRequest.Action.REFRESH ? tr("updating") : tr("waiting_for_server"));
        }

        private void turn(int direction) {
            if (!query(tab.get()).equals(remote.get().orElse(null)) || pendingTab != null || page + direction < 0 || page + direction >= pages) return;
            page += direction;
            send(BoardRequest.refresh());
        }

        private void resetFilters() {
            Signals.batch(() -> {
                if (tab.get().equals("Orders")) {
                    orderSearch.set("");
                    orderScope.set("All");
                    orderType.set("All");
                    orderStatus.set("All");
                } else if (tab.get().equals("Posted")) {
                    postedSearch.set("");
                    postedStatus.set("All");
                } else {
                    contractSearch.set("");
                    contractStatus.set("All");
                }
            });
        }

        private boolean loading() {
            return remote.get().isPresent() && !remote.get().get().equals(query(tab.get()));
        }

        private UIComponent empty(int height) {
            BoardQuery q = query(tab.get());
            boolean filtered = !q.search().isBlank() || !q.scope().equals("All")
                    || !q.type().equals("All") || !q.status().equals("All");
            boolean postsTab = tab.get().equals("Posted");
            String msg = switch (tab.get()) {
                case "Orders" -> tr("no_orders_available");
                case "Generated" -> tr("no_accepted_jobs");
                default -> tr("no_player_jobs");
            };
            return Ui.card(Ui.column(centeredRow(
                    Ui.icon(new ItemStack(filtered ? Items.SPYGLASS : postsTab ? Items.WRITABLE_BOOK
                            : tab.get().equals("Orders") ? Items.CLOCK : Items.MAP)).size(16),
                    heading(filtered ? tr("no_matches") : msg).flex()).gap(5),
                    centeredRow(filtered ? BoardUi.button(tr("clear_filters"), this::resetFilters).small()
                    : postsTab ? BoardUi.button(tr("post_job"), () -> switchTab("Create")).small()
                    : tab.get().equals("Orders") ? Ui.text(tr("check_back_later"))
                    : BoardUi.button(tr("browse_orders"), () -> switchTab("Orders")).small())).gap(6))
                    .padding(7).height(height);
        }

        private void apply(BoardSnapshot snapshot) {
            if (snapshot == null) return;
            Signals.batch(() -> {
                boolean relevant = pendingTab == null || pendingTab.equals(tab.get());
                pendingTab = null;
                anchor = System.nanoTime();
                anchorTime = snapshot.serverTime() > 0 ? snapshot.serverTime() : Instant.now().getEpochSecond();
                clock.set(anchorTime);
                remote.set(java.util.Optional.ofNullable(snapshot.query()));
                orders.set(snapshot.orders());
                generated.set(remote.get().isEmpty() ? java.util.stream.Stream.concat(snapshot.generated().stream(),
                        snapshot.posted().stream().filter(BoardCodec::myPostedJob)).toList() : snapshot.generated());
                page = snapshot.page();
                pages = snapshot.pages();
                pageLabel.set(pages > 1 ? (page + 1) + "/" + pages : "");
                balance.set(snapshot.balance() == null ? "—" : snapshot.balance());
                jobCount.set(snapshot.jobs());
                postCount.set(snapshot.posts());
                offerCount.set(snapshot.available());
                posted.set(snapshot.posted());
                if (relevant) notice.set(snapshot.notice());
                if (submission != null && submission.toString().equals(snapshot.submission())) {
                    posting.set(false);
                    if (snapshot.accepted()) {
                        unresolved.remove(Minecraft.getInstance().getConnection());
                        postedSuccessfully();
                    } else if (snapshot.rejected()) {
                        unresolved.remove(Minecraft.getInstance().getConnection());
                        submission = null;
                        lastDraft = null;
                        submittedFields = null;
                        editDraft();
                        notice.set(snapshot.notice());
                    }
                }
            });
        }

        @Override protected int uiLeft() { return Math.max(6, (width - uiWidth()) / 2); }
        @Override protected int uiTop() { return Math.max(6, (height - uiHeight()) / 2); }
        @Override protected int uiWidth() { return Math.min(660, Math.max(145, width - 12)); }
        @Override protected int uiHeight() { return Math.min(390, Math.max(130, height - 12)); }

        private int sideWidth() { return uiWidth() >= 410 ? 84 : 73; }
        private boolean compact() { return BoardBrowserLayout.compact(mainWidth(), contentHeight()); }

        @Override public void onClose() {
            if (detail.get()) {
                detail.set(false);
                confirmation = "";
                notice.set("");
                return;
            }
            if (submission == null && !editorKey().equals(initialDraft)
                    && (!"close".equals(confirmation) || refreshTicks > confirmUntil)) {
                confirmation = "close";
                confirmUntil = refreshTicks + 100;
                notice.set(tr("close_again_to_discard_your_draft"));
                return;
            }
            super.onClose();
        }

        private int mainWidth() { return Math.max(130, uiWidth() - sideWidth() - 26); }
        private int mainHeight() { return Math.max(110, uiHeight() - 21); }
        // The switchers need explicit heights even when their first child is a virtual grid.
        private int contentHeight() { return mainHeight() - 22; }
        private int orderBrowserHeight() { return contentHeight() - (mainWidth() < 340 ? 66 : 44); }
        private int bountyBrowserHeight() { return contentHeight() - (BoardBrowserLayout.wrapJobs(mainWidth()) ? 44 : 22); }

        @Override boolean boardShortcut(int key, int modifiers) {
            var runtime = uiRuntime();
            if (runtime == null || runtime.hasTextInputFocus() || runtime.overlays().hasBlockingOverlay()
                    || modifiers != 0) return false;
            if (key >= 49 && key <= 52) {
                switchTab(List.of("Orders", "Generated", "Posted", "Create").get(key - 49));
                return true;
            }
            if (detail.get() || tab.get().equals("Create")) return false;
            if (key == 266 || key == 267) {
                turn(key == 266 ? -1 : 1);
                return true;
            }
            if (key != 264 && key != 265) return false;
            int delta = key == 264 ? 1 : -1;
            boolean ordersTab = tab.get().equals("Orders"), postsTab = tab.get().equals("Posted");
            Signal<String> selection = ordersTab ? selectedOrderKey : postsTab ? postedSelection : contractSelection;
            List<String> keys = ordersTab
                    ? visibleOrders.get().stream().map(BountyBoardScreen::orderKey).toList()
                    : (postsTab ? visiblePosted.get() : visibleContracts.get()).stream()
                            .map(BoardSnapshot.BountyEntry::id).toList();
            if (keys.isEmpty()) return false;
            int old = keys.indexOf(selection.get());
            selection.set(keys.get(Math.max(0, Math.min(keys.size() - 1, old + delta))));
            confirmation = "";
            notice.set("");
            detail.set(compact());
            return true;
        }

        private UIComponent themeButton() {
            var button = new ButtonWidget("").secondary().height(16);
            Runnable update = () -> {
                var mode = MarketClientPreferences.getThemeMode();
                uiRuntime().theme(mode.toOpenUiTheme());
                button.setLabel(Component.translatable(mode == EconomyUiThemeMode.DARK
                        ? "ui.economy.theme.light_label" : "ui.economy.theme.dark_label"));
            };
            update.run();
            return button.onPress(() -> {
                MarketClientPreferences.setThemeMode(MarketClientPreferences.getThemeMode().next());
                update.run();
            });
        }

        private UIComponent header() {
            // Share one line so notices never move the search field or reset editor focus.
            return centeredRow(
                    Ui.component(() -> {
                        String message = notice.get();
                        if (message.isBlank()) {
                            String current = tab.get();
                            String heading = switch (current) {
                                case "Generated" -> tr("my_jobs");
                                case "Posted" -> tr("player_jobs");
                                case "Create" -> tr("post_job");
                                default -> tr("orders");
                            };
                            return List.of(Ui.node("heading", current,
                                    () -> heading(heading).tooltip(heading)));
                        }
                        return List.of(Ui.node("notice", message, () -> {
                            int marker = message.indexOf('\uE000');
                            if (marker < 0) return Ui.text(message).nowrap().marquee().tooltip(message);
                            return centeredRow(Ui.text(message.substring(0, marker)).nowrap().marquee()
                                            .maxWidth(mainWidth() / 3), BoardUi.coin(9),
                                    Ui.text(message.substring(marker + 1)).nowrap().marquee().flex())
                                    .gap(2).tooltip(message.replace("\uE000", ""));
                        }));
                    }).flex(),
                    Ui.component(() -> {
                        if (detail.get()) return List.of(Ui.node("back", "true",
                                () -> BoardUi.button(tr("back"), this::onClose).small()));
                        String label = pageLabel.get();
                        if (label.isEmpty() || !query(tab.get()).equals(remote.get().orElse(null))) return List.of();
                        return List.of(Ui.node("pager", label, () -> centeredRow(
                                BoardUi.button("<", () -> turn(-1)).small().enabled(page > 0).width(20),
                                Ui.text(label).nowrap().marquee().tooltip(label).flex(),
                                BoardUi.button(">", () -> turn(1)).small().enabled(page + 1 < pages).width(20)).gap(3)));
                    }).maxWidth(94),
                    BoardUi.tool(tr("refresh"), Mark.REFRESH, () -> send(BoardRequest.refresh()), false).width(22)
            ).gap(4).height(18);
        }

        @Override protected UIComponent buildUI() {
            int side = sideWidth(), contentWidth = mainWidth(), height = mainHeight();
            UIComponent sidebar = Ui.column(
                    centeredRow(heading(tr("bounties")).flex()
                            .tooltip(tr("1_4_tabs_arrows_select_page_up_down"))).height(18),
                    Ui.divider(),
                    Ui.component(() -> {
                        String amount = balance.get();
                        return List.of(Ui.node("wallet", amount, () -> EconomyUiComponents.balancePill(balance)
                                .tooltip("—".equals(amount) ? "Personal balance unavailable" : "Personal balance · " + amount)));
                    }).height(19),
                    navButton(tr("orders"), "Orders"),
                    navButton(tr("my_jobs"), "Generated"),
                    navButton(tr("player_jobs"), "Posted"),
                    navButton(tr("post_job"), "Create"),
                    Ui.divider(),
                    Ui.spacer(), themeButton()
            ).gap(3).width(side).height(height);
            UIComponent main = Ui.column(
                    header(),
                    Ui.switcher(detail)
                            .when(true, this::compactDetails)
                            .when(false, () -> Ui.switcher(tab)
                                    .when("Orders", this::ordersPanel)
                                    .when("Generated", this::generatedPanel)
                                    .when("Posted", this::postedPanel)
                                    .when("Create", this::createPanel).height(contentHeight()))
                            .height(contentHeight())
            ).gap(4).width(contentWidth).height(height);
            return Ui.card(centeredRow(sidebar, main).gap(7))
                    .padding(7).elevated(true).height(uiHeight());
        }

        private UIComponent compactDetails() {
            return Ui.component(() -> {
                if ("Orders".equals(tab.get())) {
                    for (var order : selectedOrder.get())
                        return List.of(Ui.node("offer", order.toString(), () -> orderDetails(order, contentHeight())));
                } else {
                    boolean post = "Posted".equals(tab.get());
                    String id = post ? postedSelection.get() : contractSelection.get();
                    for (var job : post ? visiblePosted.get() : visibleContracts.get())
                        if (job.id().equals(id))
                            return List.of(Ui.node("job", job.toString(), () -> bountyDetailPanel(job, contentHeight())));
                }
                return List.of(Ui.node("gone", "true", () -> centeredRow(mark(Mark.ALERT), Ui.text(tr("this_entry_is_no_longer_available")).flex()).gap(4)));
            }).height(contentHeight()).fillWidth();
        }

        private UIComponent navButton(String caption, String destination) {
            return Ui.component(() -> {
                String selected = tab.get();
                int count = switch (destination) {
                    case "Orders" -> offerCount.get();
                    case "Generated" -> jobCount.get();
                    case "Posted" -> postCount.get();
                    default -> -1;
                };
                return List.of(Ui.node("nav", destination + selected + count, () -> {
                    var row = centeredRow(Ui.spacer().width(3),
                            Ui.text(caption).nowrap().marquee().flex()).gap(2);
                    String value = String.valueOf(count);
                    var font = Minecraft.getInstance().font;
                    if (count >= 0 && font.width(caption) + font.width(value) + 17 <= sideWidth())
                        row.child(Ui.text(value).nowrap().marquee());
                    var button = BoardUi.button(caption, () -> switchTab(destination))
                            .content(row).activeIndicator().height(18);
                    button.setActive(destination.equals(selected));
                    return button.tooltip(count < 0 ? caption : caption + " · " + value);
                }));
            }).width(sideWidth()).height(18);
        }

        /**
         * Automatic orders are a curated, server-owned storefront. No manual Roll
         * button is needed. A slot is locked on acceptance before a bounty grant.
         */
        private UIComponent ordersPanel() {
            int panelHeight = orderBrowserHeight();
            // The entire browser/detail split reacts when Grid/List changes.
            // A VirtualGrid inside an unchanged 54% list pane can only fit one
            // tile at high GUI scale, despite the button saying "Grid".
            UIComponent body = Ui.component(() -> {
                String mode = orderView.get();
                if (loading()) return List.of(Ui.node("loading", "orders", () -> centeredRow(mark(Mark.REFRESH), Ui.text(tr("updating"))).gap(4)));
                if (visibleOrders.get().isEmpty())
                    return List.of(Ui.node("empty", query("Orders").toString(), () -> empty(panelHeight)));
                return List.of(Ui.node("orders-browser-layout", mode,
                        () -> orderBrowser(mode, panelHeight)));
            }).height(panelHeight).fillWidth();

            if (mainWidth() < 340) {
                int half = (mainWidth() - 3) / 2;
                return Ui.column(
                        centeredRow(searchField(orderSearch, tr("search")), viewToggle(orderView)).gap(3).height(18),
                        centeredRow(Ui.select(orderScope).option(tr("all"), "All").option(tr("personal"), "Personal")
                                .option(tr("global"), "Global").width(half),
                                Ui.select(orderType).option(tr("all_types"), "All").option(tr("normal"),"Normal")
                                .option(tr("special"),"Special").width(half)).gap(3).height(18),
                        centeredRow(Ui.select(orderStatus).option(tr("all"),"All").option(tr("ready"),"Ready")
                                .option(tr("available"),"Available").option(tr("taken"),"Taken")
                                .option(tr("restocking"),"Restocking").width(half),
                                Ui.select(orderSort).option(tr("ready_first"),"Ready").option(tr("reward"),"Reward")
                                .option(tr("soonest"),"Time").option(tr("item"),"Item").width(half)).gap(3).height(18),
                        body).gap(4).height(contentHeight());
            }
            return Ui.column(
                    centeredRow(
                            searchField(orderSearch, tr("search_item_or_order")),
                            Ui.select(orderScope).option(tr("all_scopes"), "All").option(tr("personal"), "Personal")
                                    .option(tr("global"), "Global").width(92),
                            Ui.select(orderType).option(tr("all_types"), "All").option(tr("normal"), "Normal")
                                    .option(tr("special"), "Special").width(92)
                    ).gap(4).height(18),
                    centeredRow(
                            Ui.select(orderStatus).option(tr("any_status"), "All").option(tr("ready"), "Ready")
                                    .option(tr("available"), "Available").option(tr("taken"), "Taken")
                                    .option(tr("restocking"), "Restocking").flex(),
                            Ui.select(orderSort).option(tr("ready_first"), "Ready").option(tr("reward"), "Reward")
                                    .option(tr("soonest"), "Time").option(tr("item_a_z"), "Item").flex(),
                            viewToggle(orderView)
                    ).gap(3).height(18),
                    body
            ).gap(4).height(contentHeight());
        }

        private UIComponent orderBrowser(String mode, int panelHeight) {
            int availableWidth = mainWidth();
            boolean grid = "Grid".equals(mode);
            int browserWidth = compact() ? availableWidth
                    : BoardBrowserLayout.browserWidth(availableWidth, grid);
            int detailWidth = compact() ? availableWidth : availableWidth - browserWidth - 6;

            UIComponent browser = grid
                    ? Ui.virtualGrid(orderRows, this::orderGridCard)
                            .key(row -> orderKey(row.order()))
                            .minCellWidth(BoardBrowserLayout.gridCellMinWidth(browserWidth))
                            .cellHeight(88).gap(4)
                            .height(panelHeight).width(browserWidth)
                    : Ui.list(orderRows, this::orderListRow)
                            .key(row -> orderKey(row.order()))
                            .itemHeight(48).gap(4)
                            .height(panelHeight).width(browserWidth);

            UIComponent details = Ui.component(() -> {
                List<BoardSnapshot.OrderEntry> selection = selectedOrder.get();
                if (selection.isEmpty()) return List.of(Ui.node("orders-empty", "empty",
                        () -> Ui.card(Ui.text(tr("select_an_order_to_see_details"))).padding(7).height(panelHeight)));
                BoardSnapshot.OrderEntry order = selection.get(0);
                return List.of(Ui.node("order-detail", orderKey(order) + "@" + order.hashCode(),
                        () -> orderDetails(order, panelHeight)));
            }).width(detailWidth).height(panelHeight);

            UIComponent browserPane = Ui.card(browser).padding(2)
                    .width(browserWidth).height(panelHeight);
            return compact() ? browserPane : centeredRow(browserPane, details).gap(6).height(panelHeight);
        }

        private void chooseOrder(BoardSnapshot.OrderEntry order) {
            selectedOrderKey.set(orderKey(order));
            confirmation = "";
            notice.set("");
            detail.set(compact());
        }

        // OpenUI scrolls only when the rendered line exceeds its actual layout width.
        // Keep body copy wrapping in scroll panes and editable text under cursor control.
        private static UIComponent heading(String text) {
            return Ui.heading(text).nowrap().marquee();
        }

        private static UIComponent line(String text) {
            return Ui.text(text).nowrap().marquee().tooltip(text);
        }

        private static UIComponent scope(BoardSnapshot.OrderEntry o) {
            return mark(o.scope().equals("SHARED") ? Mark.GLOBE : Mark.PERSON)
                    .tooltip(compactScope(o.scope()));
        }

        private UIComponent orderGridCard(OrderRow row) {
            var o = row.order();
            String name = readableItem(o.item());
            String stock = "Inventory " + o.inInventory() + "/" + o.quantity();
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(o.item()).tooltip(name), line("×" + o.quantity()).flex(),
                            scope(o), o.special() ? mark(Mark.STAR).tooltip("Special") : Ui.spacer().width(0)).gap(2),
                    line(name),
                    centeredRow(mark(Mark.ARROW), BoardUi.money(o.reward()).flex()).gap(3),
                    o.canAccept() ? BoardUi.meter(o.inInventory(), o.quantity()) : Ui.divider(),
                    centeredRow(mark(isReady(o) ? Mark.CHECK : o.canAccept() ? Mark.SEARCH : Mark.LOCK),
                            line(o.canAccept() ? stock : shortStatus(o.status())).flex()).gap(3),
                    orderClock(o)
            ).gap(2)).padding(4).selected(row.selected()).elevated(false)
                    .onClick(() -> chooseOrder(o));
        }

        private UIComponent orderClock(BoardSnapshot.OrderEntry o) {
            return centeredRow(mark(Mark.CLOCK), Ui.text(Signals.computed(() -> shortOrderTime(o)))
                    .nowrap().marquee().flex()).gap(3);
        }

        private UIComponent orderListRow(OrderRow row) {
            var o = row.order();
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(o.item()), line(o.quantity() + " × " + readableItem(o.item())).flex(),
                            mark(Mark.ARROW), BoardUi.money(o.reward()).width(65)).gap(3),
                    centeredRow(scope(o), o.special() ? mark(Mark.STAR).tooltip("Special") : Ui.spacer().width(0),
                            line(o.canAccept() ? o.inInventory() + "/" + o.quantity() + " in inventory"
                                    : shortStatus(o.status())).flex(), orderClock(o).width(90)).gap(3),
                    o.canAccept() ? BoardUi.meter(o.inInventory(), o.quantity()) : Ui.divider()
            ).gap(3)).padding(4).selected(row.selected()).elevated(false)
                    .onClick(() -> chooseOrder(o));
        }

        private static String orderKey(BoardSnapshot.OrderEntry order) {
            return order.board() + "#" + order.slot() + "#" + order.offerId();
        }

        private static String compactScope(String value) {
            return "SHARED".equals(value) ? tr("global") : tr("personal");
        }

        private static String compactRarity(String rarity) {
            return rarity == null || rarity.isBlank() ? "Standard" : rarity;
        }

        private static String shortStatus(String status) {
            return switch (status) {
                case "TAKEN" -> tr("accepted");
                case "CLAIMED" -> tr("taken");
                case "RESTOCKING" -> tr("restocking");
                default -> status.startsWith("LEVEL ") ? status : "Available";
            };
        }

        private static Badge.Variant rarityColor(String rarity) {
            if (rarity == null) return Badge.Variant.NEUTRAL;
            return switch (rarity.toLowerCase(Locale.ROOT)) {
                case "rare", "epic", "event" -> Badge.Variant.WARNING;
                case "uncommon" -> Badge.Variant.PRIMARY;
                default -> Badge.Variant.NEUTRAL;
            };
        }

        private String shortOrderTime(BoardSnapshot.OrderEntry order) {
            if ("RESTOCKING".equals(order.status())) return "Refill " + countdown(order.restocksAt());
            if (!order.canAccept()) return "Unavailable";
            if (order.expiresAt() <= 0 || order.expiresAt() == Long.MAX_VALUE) return "No deadline";
            return ("OFFER".equals(order.timer()) ? "Rush " : "Ends ") + countdown(order.expiresAt());
        }

        private UIComponent orderDetails(BoardSnapshot.OrderEntry order, int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(heading(order.title()).tooltip(order.title()));
            content.add(centeredRow(scope(order), line(compactScope(order.scope())).flex(),
                    order.special() ? mark(Mark.STAR).tooltip("Special") : Ui.spacer().width(0),
                    Ui.badge(Component.literal(compactRarity(order.rarity())),
                            rarityColor(order.rarity()))).gap(4));
            content.add(Ui.divider());
            content.add(centeredRow(OrderItemIcons.icon(order.item()),
                    line(order.quantity() + " × " + readableItem(order.item())).flex(),
                    mark(Mark.ARROW), BoardUi.money(order.reward()).width(68)).gap(3));
            if (order.canAccept()) {
                content.add(BoardUi.meter(order.inInventory(), order.quantity()));
                content.add(centeredRow(mark(isReady(order) ? Mark.CHECK : Mark.SEARCH),
                        line(order.inInventory() + " in inventory").flex(),
                        line(isReady(order) ? "Ready" : (order.quantity() - order.inInventory()) + " missing").flex()).gap(4));
                if (isReady(order)) content.add(Ui.text("Deliver spends " + order.quantity()
                        + " plain items now. Accept saves the order for later."));
            }
            content.add(centeredRow(mark(Mark.CLOCK),
                    Ui.text(Signals.computed(() -> orderTime(order))).flex()).gap(4));
            if (order.canAccept() && order.canDiscard()) content.add(centeredRow(
                    destructive(tr("discard"), BoardRequest.order(BoardRequest.Action.DISCARD_ORDER,
                            order.board(), order.slot(), order.offerId()), "Remove this offer?")));

            List<UIComponent> actions = new ArrayList<>();
            if (order.canAccept()) {
                if (isReady(order)) actions.add(BoardUi.button("Deliver now", () ->
                        send(BoardRequest.order(
                                BoardRequest.Action.FULFILL_ORDER, order.board(), order.slot(),
                                order.offerId()))).success().small());
                actions.add(BoardUi.button(isReady(order) ? "Accept later" : tr("accept"), () -> send(BoardRequest.order(
                        BoardRequest.Action.ACCEPT_ORDER, order.board(), order.slot(), order.offerId())))
                        .primary().small());
            } else if ("TAKEN".equals(order.status())) {
                actions.add(BoardUi.button(tr("my_jobs"), () -> switchTab("Generated")).primary().small());
            }
            UIComponent footer = actions.isEmpty() ? Ui.text(shortStatus(order.status()))
                    : centeredRow(actions.toArray(UIComponent[]::new))
                            .gap(3).justify(Justification.END);
            // Flex consumes only the space above the footer, placing actions
            // against the actual bottom of this card at every GUI scale.
            return Ui.card(Ui.column(
                    Ui.scroll(Ui.column(content.toArray(UIComponent[]::new)).gap(4)).flex(),
                    Ui.divider(),
                    footer
            ).gap(4)).padding(5).height(height);
        }

        private static String readableItem(String id) {
            if (id == null || id.isBlank()) return "items";
            if (OrderItemIcons.known(id)) return OrderItemIcons.name(id);
            String value = id.substring(id.indexOf(':') + 1).replace('_', ' ').trim();
            if (value.isEmpty()) return id;
            return Character.toUpperCase(value.charAt(0)) + value.substring(1);
        }

        private String orderTime(BoardSnapshot.OrderEntry order) {
            if (order.status().startsWith("LEVEL ")) return "Requires " + order.status().toLowerCase(Locale.ROOT);
            long remaining = order.expiresAt() - clock.get();
            if ("TAKEN".equals(order.status())) {
                return "Accepted. Finish and claim it under My Jobs.";
            }
            if ("CLAIMED".equals(order.status())) {
                return "Another player is fulfilling this order.";
            }
            if ("RESTOCKING".equals(order.status())) {
                long restock = Math.max(0, order.restocksAt() - clock.get());
                return "Next order in " + formatTime(restock);
            }
            return switch (order.timer()) {
                case "NONE" -> order.expiresAt() == Long.MAX_VALUE || order.expiresAt() <= 0 ? "No deadline"
                        : "Refresh in " + formatTime(Math.max(0, remaining)) + " · No delivery limit";
                case "ACCEPT" -> "Accept in " + formatTime(Math.max(0, remaining))
                        + " | Deliver within " + formatTime(order.deadlineSeconds());
                default -> remaining > 0 ? "Rush: " + formatTime(remaining) + " left"
                        : "Rush order expired";
            };
        }

        private static String formatTime(long seconds) {
            if (seconds >= 86400) return (seconds / 86400) + "d " + ((seconds % 86400) / 3600) + "h";
            if (seconds >= 3600) return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }

        private int refreshTicks;
        @Override
        public void tick() {
            super.tick();
            long previous = clock.get();
            long now = anchorTime + (System.nanoTime() - anchor) / 1_000_000_000L;
            clock.set(now);
            refreshTicks++;
            if (!confirmation.isEmpty() && refreshTicks > confirmUntil) {
                confirmation = "";
                notice.set("");
            }
            if (pendingTab != null && refreshTicks - pendingAt > 200) {
                pendingTab = null;
                changedAt = refreshTicks + 196;
                notice.set(posting.get() ? tr("no_reply_retry_the_same_draft_to_check")
                        : tr("no_reply_refresh_to_check_progress"));
                posting.set(false);
            }
            BoardQuery current = query(tab.get());
            if (!current.equals(lastQuery)) {
                changedAt = refreshTicks;
                lastQuery = current;
            }
            if (pendingTab != null || !confirmation.isEmpty() || Minecraft.getInstance().player == null
                    || posting.get()) return;
            if ("Create".equals(tab.get())) {
                // Keep the wallet current while composing, without interrupting a confirmation
                // or overwriting a validation message, funding result or recovery notice.
                if (refreshTicks % 400 == 0 && "edit".equals(composerStep.get())
                        && submission == null && notice.get().isEmpty() && !uiRuntime().overlays().hasBlockingOverlay())
                    send(BoardRequest.refresh());
                return;
            }
            boolean expired = now > previous && (orders.get().stream().anyMatch(o -> {
                long end = "RESTOCKING".equals(o.status()) ? o.restocksAt() : o.expiresAt();
                return end > previous && end <= now;
            }) || java.util.stream.Stream.concat(generated.get().stream(), posted.get().stream())
                    .anyMatch(b -> b.expiresAtEpochSecond() > previous && b.expiresAtEpochSecond() <= now));
            if (expired || refreshTicks % 400 == 0
                    || remote.get().isPresent() && !remote.get().get().equals(current) && refreshTicks - changedAt >= 4)
                send(BoardRequest.refresh());
        }

        /** Personal jobs include accepted player-funded work. */
        private UIComponent generatedPanel() {
            int panelHeight = bountyBrowserHeight();
            return Ui.column(
                    bountyToolbar(false),
                    bountyBrowser(visibleContracts, contractRows,
                            contractSelection, contractView, panelHeight, false)
            ).gap(4).height(contentHeight());
        }

        private UIComponent postedPanel() {
            int panelHeight = bountyBrowserHeight();
            return Ui.column(
                    bountyToolbar(true),
                    bountyBrowser(visiblePosted, postedRows,
                            postedSelection, postedView, panelHeight, true)
            ).gap(4).height(contentHeight());
        }

        private UIComponent bountyToolbar(boolean postedTab) {
            Signal<String> search = postedTab ? postedSearch : contractSearch;
            Signal<String> status = postedTab ? postedStatus : contractStatus;
            Signal<String> sort = postedTab ? postedSort : contractSort;
            Signal<String> view = postedTab ? postedView : contractView;
            UIComponent statusFilter = postedTab
                    ? Ui.select(status).option(tr("all"), "All").option(tr("open"), "Open")
                            .option(tr("active"), "Active").option(tr("completed"), "Completed")
                            .option(tr("expired"), "Expired").option(tr("created"), "Mine").width(75)
                    : Ui.select(status).option(tr("all"), "All").option(tr("active"), "Active")
                            .option(tr("claimable"), "Claimable").option(tr("completed"), "Completed")
                            .option(tr("expired"), "Expired").width(75);
            UIComponent sortFilter = Ui.select(sort).option(tr("expiry"), "Expiry")
                    .option(tr("reward"), "Reward").option(tr("progress"), "Progress").width(70);
            boolean wrap = BoardBrowserLayout.wrapJobs(mainWidth());
            UIComponent field = searchField(search,
                    mainWidth() < 400 ? tr("search") : postedTab
                            ? tr("search_player_bounties") : tr("search_accepted_jobs"));
            HStack row = wrap ? centeredRow(field, viewToggle(view))
                    : centeredRow(field, statusFilter, sortFilter, viewToggle(view));
            if (postedTab) row.child(BoardUi.tool(tr("post_job"), Mark.PLUS, () -> switchTab("Create"), false)
                    .width(BoardBrowserLayout.ADD_WIDTH).tooltip(tr("post_job")));
            row.gap(4).height(18);
            if (!wrap) return row;
            return Ui.column(row, centeredRow(statusFilter.flex(), sortFilter.flex()).gap(4).height(18))
                    .gap(4).height(40);
        }

        private UIComponent viewToggle(Signal<String> view) {
            return Ui.component(() -> {
                String selected = view.get();
                return List.of(Ui.node("display", selected, () -> centeredRow(
                        BoardUi.tool(tr("grid"), Mark.GRID, () -> view.set("Grid"), selected.equals("Grid")).width(22),
                        BoardUi.tool(tr("list"), Mark.LIST, () -> view.set("List"), selected.equals("List")).width(22)
                ).gap(2)));
            }).width(BoardBrowserLayout.VIEW_WIDTH).height(18);
        }

        private UIComponent searchField(Signal<String> search, String hint) {
            return centeredRow(mark(Mark.SEARCH), Ui.textField(search).maxLength(128).placeholder(hint).flex(),
                    Ui.component(() -> {
                        boolean active = !search.get().isBlank();
                        return List.of(Ui.node("reset", String.valueOf(active), () -> active
                                ? BoardUi.tool(tr("clear_filters"), Mark.CLOSE, this::resetFilters, false)
                                : Ui.spacer().width(0)));
                    }).maxWidth(18)).gap(2).flex();
        }

        private UIComponent bountyBrowser(
                Computed<List<BoardSnapshot.BountyEntry>> filtered,
                Computed<List<BountyRow>> rows,
                Signal<String> selectedId, Signal<String> view,
                int height, boolean postedTab) {
            return Ui.component(() -> {
                if (loading()) return List.of(Ui.node("loading", "jobs", () -> centeredRow(mark(Mark.REFRESH), Ui.text(tr("updating"))).gap(4)));
                if (filtered.get().isEmpty())
                    return List.of(Ui.node("empty", query(tab.get()).toString(), () -> empty(height)));
                return List.of(Ui.node("browser", tab.get(), () ->
                        jobLayout(filtered, rows, selectedId, view, height)));
            }).height(height).fillWidth();
        }

        private UIComponent jobLayout(Computed<List<BoardSnapshot.BountyEntry>> filtered,
                                      Computed<List<BountyRow>> rows, Signal<String> selectedId,
                                      Signal<String> view, int height) {
            int availableWidth = mainWidth();
            int browserWidth = compact() ? availableWidth : (availableWidth * 51) / 100;
            int detailWidth = compact() ? availableWidth : availableWidth - browserWidth - 6;
            UIComponent browse = Ui.switcher(view)
                    .when("Grid", () -> Ui.virtualGrid(rows, this::bountyGridCard)
                            .key(row -> row.bounty().id()).minCellWidth(96)
                            .cellHeight(89).gap(4).height(height).width(browserWidth))
                    .when("List", () -> Ui.list(rows, this::bountyListRow)
                            .key(row -> row.bounty().id()).itemHeight(60).gap(4)
                            .height(height).width(browserWidth));

            UIComponent detail = Ui.component(() -> {
                List<BoardSnapshot.BountyEntry> filteredItems = filtered.get();
                String chosen = selectedId.get();
                BoardSnapshot.BountyEntry b = filteredItems.stream()
                        .filter(entry -> entry.id().equals(chosen)).findFirst().orElse(null);
                if (b == null) return List.of(Ui.node("bounty-empty", "empty",
                        () -> Ui.card(Ui.text(tr("select_a_job_to_see_details"))).padding(7).height(height)));
                return List.of(Ui.node("bounty-detail", b.id() + ":" + b.hashCode(),
                        () -> bountyDetailPanel(b, height)));
            }).height(height).width(detailWidth);
            UIComponent pane = Ui.card(browse).padding(2).width(browserWidth).height(height);
            return compact() ? pane : centeredRow(pane, detail).gap(6).height(height);
        }

        private UIComponent taskArt(BoardSnapshot.BountyEntry job) {
            var task = job.nextTask();
            return task == null ? OrderItemIcons.icon(job.icon()) : objectiveIcon(task.type(), task.target());
        }

        private static String jobState(BoardSnapshot.BountyEntry job) {
            if (job.canClaim()) return "Claim";
            if (job.ownedByPlayer()) return "Mine · " + job.status().toLowerCase(Locale.ROOT);
            return job.pinned() ? "Pinned" : job.status().toLowerCase(Locale.ROOT);
        }

        private static UIComponent jobMeter(BoardSnapshot.BountyEntry job) {
            var task = job.nextTask();
            return task != null && job.objectives().size() == 1
                    ? BoardUi.meter(task.progress(), task.targetAmount())
                    : BoardUi.meter(job.completedTasks(), job.objectives().size());
        }

        private String jobStep(BoardSnapshot.BountyEntry job) {
            var t = job.nextTask();
            if (t == null) return jobState(job);
            return (job.objectives().size() > 1 ? job.completedTasks() + "/" + job.objectives().size() + " tasks"
                    : t.progress() + "/" + t.targetAmount()) + " · " + targetName(t.type(), t.target());
        }

        private UIComponent jobTime(BoardSnapshot.BountyEntry job) {
            if (!job.hasDeadline()) return Ui.spacer().height(0);
            return centeredRow(mark(Mark.CLOCK), Ui.text(Signals.computed(() ->
                    countdown(job.expiresAtEpochSecond()))).nowrap().marquee().flex()).gap(3);
        }

        private UIComponent bountyGridCard(BountyRow row) {
            var b = row.bounty();
            return Ui.card(Ui.column(
                    centeredRow(taskArt(b), line(b.title()).flex()).gap(3),
                    centeredRow(mark(b.canClaim() ? Mark.CHECK : b.pinned() ? Mark.PIN : Mark.PERSON),
                            line(jobState(b)).flex()).gap(3),
                    line(jobStep(b)), jobMeter(b),
                    BoardUi.money(b.reward()), jobTime(b)
            ).gap(2)).padding(4).elevated(false).selected(row.selected()).onClick(() -> selectBounty(b));
        }

        private UIComponent bountyListRow(BountyRow row) {
            var b = row.bounty();
            return Ui.card(Ui.column(
                    centeredRow(taskArt(b), line(b.title()).flex(), BoardUi.money(b.reward()).width(64)).gap(4),
                    centeredRow(line(jobStep(b)).flex(), jobTime(b).width(63)).gap(4),
                    jobMeter(b),
                    centeredRow(mark(b.canClaim() ? Mark.CHECK : b.pinned() ? Mark.PIN : Mark.PERSON),
                            line(jobState(b)).maxWidth(75),
                            b.subtitle().isBlank() ? Ui.spacer().width(0) : Ui.text("·"),
                            line(b.subtitle()).flex()).gap(3)
            ).gap(2)).padding(4).elevated(false).selected(row.selected()).onClick(() -> selectBounty(b));
        }

        private void selectBounty(BoardSnapshot.BountyEntry bounty) {
            if ("Posted".equals(tab.get())) postedSelection.set(bounty.id());
            else contractSelection.set(bounty.id());
            confirmation = "";
            notice.set("");
            detail.set(compact());
        }

        private UIComponent bountyDetailPanel(BoardSnapshot.BountyEntry bounty, int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(centeredRow(
                    "generated".equals(bounty.source()) ? taskArt(bounty) : OrderItemIcons.icon(bounty.icon()),
                    heading(bounty.title()).tooltip(bounty.title()).flex(),
                    Ui.badge(Component.literal(bounty.status()),
                            bounty.canClaim() ? Badge.Variant.SUCCESS : Badge.Variant.NEUTRAL)
            ).gap(4));
            content.add(centeredRow(
                    BoardUi.money(bounty.reward()).flex(), jobTime(bounty).width(63)
            ).gap(4));
            String source = bounty.ownedByPlayer() ? "My post"
                    : "posted".equals(bounty.source()) ? "Player-funded" : "System order";
            var identity = centeredRow(line(bounty.subtitle().isBlank() ? source
                    : source + " · " + bounty.subtitle()).flex()).gap(3);
            if ("ACTIVE".equals(bounty.status()) && !bounty.ownedByPlayer()) {
                identity.child(mark(Mark.PIN)).child(
                        BoardUi.button(bounty.pinned() ? "Unpin" : "Pin", () -> send(
                                new BoardRequest(bounty.pinned() ? BoardRequest.Action.UNPIN : BoardRequest.Action.PIN,
                                        bounty.id(), bounty.source(), "", "", "", -1, null))).small()
                                .tooltip("Show progress above the hotbar when it changes"));
            }
            content.add(identity);
            content.add(Ui.divider());
            content.add(centeredRow(Ui.icon(new ItemStack(Items.CHEST)).size(18),
                    heading(tr("objectives")), Ui.spacer(),
                    Ui.badge(Component.literal(String.valueOf(bounty.objectives().size())),
                            Badge.Variant.NEUTRAL)).gap(4));
            for (BoardSnapshot.ObjectiveEntry objective : bounty.objectives()) {
                List<UIComponent> pieces = new ArrayList<>();
                pieces.add(centeredRow(
                        objectiveIcon(objective.type(), objective.target()),
                        Ui.text(objectiveLabel(objective.type()) + " " + targetName(objective.type(), objective.target()) + " "
                                + objective.progress() + "/" + objective.targetAmount()).flex()
                ).gap(5));
                long remaining = Math.max(0, objective.targetAmount() - objective.progress());
                if (remaining > 0 && objective.type().endsWith(":deliver_fluid"))
                    pieces.add(Ui.text("Bring " + remaining / 1000 + " more full buckets. Empty buckets are returned."));
                pieces.add(BoardUi.meter(objective.progress(), objective.targetAmount()));
                if (objective.inBag() != null && objective.deliverable()) {
                    String unit = objective.type().endsWith(":deliver_fluid") ? " mB" : "";
                    pieces.add(centeredRow(Ui.icon(new ItemStack(Items.CHEST)).size(16),
                            Ui.text(objective.inBag() + unit + " in inventory · " + objective.progress() + unit
                                    + " delivered").flex()).gap(3));
                }
                if (objective.deliverable())
                    pieces.add(Ui.text("Uses plain stacks only · partial delivery OK")
                            .tooltip(tr("deliver_uses_up_to_the_remaining_amount_from")));
                if (objective.complete()) pieces.add(centeredRow(mark(Mark.CHECK), Ui.text("Complete")).gap(3));
                if (objective.deliverable() && bounty.objectives().size() > 1) {
                    pieces.add(BoardUi.button(tr("deliver_this"), () -> deliverObjective(bounty, objective))
                            .success().small());
                }
                content.add(Ui.card(Ui.column(pieces.toArray(UIComponent[]::new))
                        .gap(3)).padding(5));
            }
            if (!bounty.description().isBlank()) {
                var expanded = Signals.of(false);
                content.add(Ui.switcher(expanded)
                        .when(false, () -> BoardUi.button("Show details", () -> expanded.set(true)))
                        .when(true, () -> Ui.column(BoardUi.button("Hide details", () -> expanded.set(false)),
                                Ui.text(bounty.description())).gap(4)));
            }
            List<UIComponent> actions = new ArrayList<>();
            if (bounty.objectives().size() == 1 && bounty.objectives().get(0).deliverable()) {
                BoardSnapshot.ObjectiveEntry objective = bounty.objectives().get(0);
                actions.add(BoardUi.button(tr("deliver"), () -> deliverObjective(bounty, objective))
                        .success().small());
            }
            if (bounty.canAccept()) actions.add(BoardUi.button(tr("accept"), () ->
                    sendBountyAction(bounty, true, false, false)).primary().small());
            if (bounty.canClaim()) actions.add(BoardUi.button(tr("claim"), () ->
                    sendBountyAction(bounty, false, false, true)).success().small());
            if (bounty.canCancel()) actions.add(destructive(tr("cancel"),
                    BoardRequest.bounty(bounty.source().equals("posted") ? BoardRequest.Action.CANCEL_POSTED
                            : BoardRequest.Action.CANCEL_GENERATED, bounty.id()), "Deliveries are final"));
            UIComponent footer = actions.isEmpty() ? Ui.text(tr("no_actions_available"))
                    : centeredRow(actions.toArray(UIComponent[]::new))
                            .gap(4).justify(Justification.END);
            return Ui.card(Ui.column(
                    Ui.scroll(Ui.column(content.toArray(UIComponent[]::new)).gap(5)).flex(),
                    Ui.divider(),
                    footer
            ).gap(4)).padding(5).height(height);
        }

        private UIComponent destructive(String label, BoardRequest request, String warning) {
            return Ui.component(() -> {
                boolean armed = notice.get().equals(request.action() == BoardRequest.Action.DISCARD_ORDER
                        ? tr("click_discard_again_to_remove_this_offer") : tr("cancel_again_to_confirm_deliveries_are_final"))
                        && confirmation.endsWith(":" + request.bountyId());
                return List.of(Ui.node("destructive", String.valueOf(armed),
                        () -> BoardUi.button(armed ? "Confirm" : label, () -> send(request))
                                .danger().small().tooltip(warning)));
            }).height(16);
        }

        private void deliverObjective(BoardSnapshot.BountyEntry b, BoardSnapshot.ObjectiveEntry objective) {
            send(BoardRequest.deliver(b.source(), b.id(),
                    objective.index(), objective.type(), objective.target()));
        }

        private String countdown(long epochSeconds) {
            return formatTime(Math.max(0, epochSeconds - clock.get()));
        }

        private void sendBountyAction(BoardSnapshot.BountyEntry bounty, boolean accept, boolean cancel, boolean claim) {
            boolean postedSource = "posted".equals(bounty.source());
            BoardRequest.Action action;
            if (accept) action = postedSource ? BoardRequest.Action.ACCEPT_POSTED : BoardRequest.Action.ACCEPT_GENERATED;
            else if (cancel) action = postedSource ? BoardRequest.Action.CANCEL_POSTED : BoardRequest.Action.CANCEL_GENERATED;
            else if (claim) action = postedSource ? BoardRequest.Action.CLAIM_POSTED : BoardRequest.Action.CLAIM_GENERATED;
            else return;
            send(BoardRequest.bounty(action, bounty.id()));
        }

        private UIComponent createPanel() {
            int width = mainWidth();
            int height = contentHeight();
            int body = height - 24;
            boolean compact = width < 335;
            int left = BoardBrowserLayout.editorWidth(width);
            int right = width - left - 6;
            if (submission != null && lastDraft != null && !composerStep.get().equals("pending"))
                composerStep.set("pending");
            return Ui.column(
                    Ui.switcher(composerStep)
                            .when("edit", () -> compact ? createEditor(left, body)
                                    : centeredRow(createEditor(left, body), livePreview(right, body))
                                            .gap(6).height(body).width(width))
                            .when("preview", () -> livePreview(width, body))
                            .when("review", () -> paymentPanel(reviewDraft, width, body, false))
                            .when("pending", () -> paymentPanel(lastDraft, width, body, true))
                            .when("recover", () -> scrollCard(List.of(centeredRow(mark(Mark.ALERT), heading(tr("new_payment"))).gap(4),
                                    Ui.text(tr("this_does_not_cancel_your_previous_job_a")),
                                    Ui.text(tr("only_continue_after_you_have_confirmed_the_previous"))), width, body))
                            .when("funded", () -> fundedPanel(width, body))
                            .height(body).width(width),
                    Ui.component(() -> {
                        String step = composerStep.get();
                        boolean waiting = posting.get();
                        String key = step + "/" + waiting + "/" + submission;
                        return List.of(Ui.node("create-actions", key,
                                () -> createActions(step, compact, waiting, width)));
                    }).height(20).width(width)
            ).gap(4).height(height).width(width);
        }

        private final Signal<String> composerStep = Signals.of("edit");
        private BoardRequest.CreateDraft reviewDraft, fundedDraft;
        private String submittedFields, reviewedFields;
        private boolean keptEdits;
        private final java.util.Map<Signal<String>, UIComponent> editorFields = new java.util.IdentityHashMap<>();
        private Signal<String> revealField;

        private UIComponent createActions(String step, boolean compact, boolean waiting, int width) {
            List<UIComponent> buttons = new ArrayList<>();
            if ("funded".equals(step)) {
                buttons.add(BoardUi.button(keptEdits ? "Edit draft" : "New", this::editDraft).small());
                if (!keptEdits && fundedDraft != null)
                    buttons.add(BoardUi.button(width < 246 ? "Copy draft" : tr("duplicate_as_draft"), this::duplicateFunded).small()
                            .tooltip(tr("copy_this_job_to_a_new_draft_this")));
                buttons.add(BoardUi.button(width < 246 ? "Jobs" : tr("view_jobs"), () -> {
                    editDraft();
                    switchTab("Posted");
                }).primary().small());
            } else if ("recover".equals(step)) {
                buttons.add(BoardUi.button(tr("start_over"), this::startOver).danger().small());
                buttons.add(Ui.spacer());
                buttons.add(BoardUi.button(tr("back"), () -> composerStep.set("pending")).small());
            } else if ("review".equals(step)) {
                buttons.add(BoardUi.button("Reserve & post", this::confirmFunding).primary().small()
                        .tooltip(tr("reserve_the_displayed_amount_and_post_this_job")));
                buttons.add(Ui.spacer());
                buttons.add(BoardUi.button(tr("back"), this::editDraft).small());
            } else if ("pending".equals(step)) {
                buttons.add(BoardUi.button(tr("edit"), this::editDraft).small().tooltip(tr("keep_editing_separately")));
                buttons.add(waiting ? Ui.text(tr("waiting")) :
                        BoardUi.button(tr("retry"), this::retryPayment).primary().small()
                                .tooltip(tr("send_the_original_job_with_the_same_payment")));
            } else {
                if (compact || "preview".equals(step)) {
                    boolean preview = "preview".equals(step);
                    buttons.add(BoardUi.button(preview ? "Edit" : width < 165 ? "View" : tr("preview"),
                            () -> composerStep.set(preview ? "edit" : "preview")).small());
                }
                buttons.add(BoardUi.button(tr("check"), this::validateCreateDraft).small().tooltip(tr("check_the_draft")));
                if (submission != null) {
                    buttons.add(BoardUi.button(width < 165 ? "Funds" : "Payment", () -> composerStep.set("pending"))
                            .primary().small().tooltip(tr("review_your_previous_payment_before_posting_another_job")));
                } else {
                    buttons.add(BoardUi.button("Review", this::submitCreate).primary().small()
                            .tooltip(tr("review_the_reward_and_audience_before_confirming")));
                }
            }
            return centeredRow(buttons.toArray(UIComponent[]::new)).gap(2)
                    .justify(Justification.END).width(width).height(20);
        }

        private void editDraft() {
            reviewDraft = null;
            reviewedFields = null;
            composerStep.set("edit");
        }

        private UIComponent createEditor(int width, int height) {
            editorFields.clear();
            int input = width - 18;
            List<UIComponent> fields = new ArrayList<>();
            fields.add(centeredRow(Ui.icon(new ItemStack(Items.WRITABLE_BOOK)).size(17),
                    heading(tr("job_details"))).gap(4));
            fields.add(textInput(title, tr("job_title"), BoardRequest.MAX_TITLE_CHARS, input));
            fields.add(textInput(description, tr("optional_details"), BoardRequest.MAX_DESCRIPTION_CHARS, input));
            fields.add(jobIconPicker(input));
            fields.add(centeredRow(BoardUi.coin(16), Ui.text(tr("reward")),
                    numberInput(reward, input, BoardRequest.MAX_REWARD_CHARS, "0.01 – 1B").flex()).gap(4)
                    .tooltip(tr("up_to_two_decimal_places")));
            fields.add(centeredRow(mark(Mark.CLOCK), Ui.text("Minutes"),
                    numberInput(lifetime, input, 5, "1 – 43200").flex()).gap(4));
            fields.add(centeredRow(duration("1h", 60), duration("1d", 1440),
                    duration("7d", 10080), duration("30d", 43200)).gap(2));
            fields.add(Ui.divider());
            fields.add(centeredRow(heading(tr("objectives")).flex(),
                    BoardUi.button(tr("add_objective"), this::addObjectiveForm).small()).gap(3));
            fields.add(Ui.component(() -> {
                List<ObjectiveForm> forms = objectiveForms.get();
                int active = editingTask.get();
                return List.of(Ui.node("objective-builder", System.identityHashCode(forms) + "/" + active,
                        () -> {
                            var tasks = Ui.column().gap(4);
                            for (int i = 0; i < forms.size(); i++) {
                                var f = forms.get(i);
                                int index = i;
                                if (index == active) tasks.child(objectiveRow(f, input - 10));
                                else tasks.child(BoardUi.button("Edit task " + (i + 1), () -> {
                                    revealField = f.quantity();
                                    editingTask.set(index);
                                }).content(centeredRow(objectiveIcon(f.type.get(), f.target.get()),
                                        line(f.quantity().get() + " × " + targetName(f.type.get(), f.target.get())).flex(),
                                        mark(Mark.ARROW)).gap(3)).height(26)
                                        .tooltip(objectiveLabel(f.type.get()) + " · " + f.target.get()));
                            }
                            return tasks;
                        }));
            }));
            fields.add(Ui.divider());
            fields.add(Ui.checkbox(tr("public_job"), publicAccess));
            fields.add(Ui.text(Signals.computed(() -> publicAccess.get()
                    ? tr("public_rules") : tr("restricted_rules"))));
            fields.add(Ui.switcher(advancedCreate)
                    .when(true, () -> BoardUi.button(tr("hide_access_rules"), () -> advancedCreate.set(false)).small())
                    .when(false, () -> BoardUi.button(tr("access_rules"), () -> advancedCreate.set(true)).small()));
            fields.add(Ui.switcher(advancedCreate)
                    .when(true, () -> advancedAudienceForm(input))
                    .when(false, () -> Ui.spacer().height(1)));
            // Resolve after expansion and layout so an invalid field in a previously
            // collapsed section is a mounted descendant of this exact viewport.
            var scroll = new com.nstut.openui.controls.ScrollView(Ui.column(fields.toArray(UIComponent[]::new)).gap(5)) {
                @Override public void layout(int x, int y, int w, int h) {
                    UIComponent target = editorFields.get(revealField);
                    for (UIComponent cursor = target; cursor != null; cursor = cursor.parent()) {
                        if (cursor == this) {
                            reveal(target);
                            revealField = null;
                            break;
                        }
                    }
                    super.layout(x, y, w, h);
                }
            };
            return Ui.card(scroll.height(height - 8)).padding(4).height(height).width(width);
        }

        private UIComponent textInput(Signal<String> value, String hint, int max, int width) {
            var field = Ui.textField(value).placeholder(hint).maxLength(max);
            editorFields.put(value, field);
            return checkedField(value, field.width(width), width);
        }

        private UIComponent numberInput(Signal<String> value, int width, int max, String hint) {
            Signal<String> display = value;
            if (value == maxLevel) {
                display = Signals.of(value.get().equals(Integer.toString(Integer.MAX_VALUE)) ? "" : value.get());
                display.subscribe(v -> value.set(v.isBlank() ? Integer.toString(Integer.MAX_VALUE) : v));
            }
            var field = Ui.textField(display).placeholder(hint).maxLength(max);
            // Reject the edit itself, including pastes. A responder-only validator
            // can otherwise leave invalid visible text backed by an older value.
            field.getEditBox().setFilter(s -> value == reward
                    ? s.matches("[0-9]{0,10}(\\.[0-9]{0,2})?") : s.matches("[0-9]*"));
            editorFields.put(value, field);
            return checkedField(value, field.width(width), width);
        }

        private UIComponent checkedField(Signal<String> value, UIComponent input, int width) {
            var warning = Ui.component(() -> {
                var problem = error.get().filter(e -> e.field() == value && e.value().equals(value.get()));
                if (problem.isEmpty()) return List.of();
                var message = problem.get().message();
                return List.of(Ui.node("invalid", message, () -> centeredRow(mark(Mark.ALERT),
                        line(message).flex()).gap(3).tooltip(message)));
            });
            return Ui.column(input, warning).width(width);
        }

        private UIComponent duration(String label, int minutes) {
            return BoardUi.button(label, () -> lifetime.set(Integer.toString(minutes))).small().flex();
        }

        private UIComponent jobIconPicker(int width) {
            return Ui.column(
                    centeredRow(Ui.text(tr("icon")).flex(), held(icon),
                            BoardUi.button(tr("id"), () -> customIconEditor.set(!customIconEditor.get()))
                                    .small().width(28).tooltip(tr("edit_the_item_id"))).gap(3),
                    picker(icon, Task.GIVE.id, "Job icon"),
                    Ui.switcher(customIconEditor)
                            .when(true, () -> textInput(icon, "namespace:id", BoardRequest.MAX_IDENTIFIER_CHARS, width))
                            .when(false, () -> Ui.spacer().height(0))
            ).gap(2);
        }

        private UIComponent held(Signal<String> target) {
            var player = Minecraft.getInstance().player;
            var item = player == null ? ItemStack.EMPTY : player.getMainHandItem();
            var button = BoardUi.button(tr("held"), () -> useHeldItem(target)).small();
            if (item.isEmpty()) return button.enabled(false).tooltip(tr("hold_an_item_first"));
            button.content(centeredRow(Ui.icon(item.copy()).size(16), Ui.text(tr("held"))).gap(3)).height(24);
            return button.tooltip(tr("use_your_main_hand_item") + " · " + item.getHoverName().getString());
        }

        private final TargetCatalog catalog = new TargetCatalog();

        private UIComponent picker(Signal<String> target, String type, String label) {
            return Ui.component(() -> {
                String id = target.get();
                return List.of(Ui.node("selected-target", type + "/" + id, () -> {
                    String name = id.isBlank() ? "Choose " + label.toLowerCase(Locale.ROOT) : targetName(type, id);
                    return BoardUi.button("Search " + label, () -> browse(type, label, id, target::set))
                            .content(centeredRow(id.isBlank() ? mark(Mark.SEARCH) : objectiveIcon(type, id),
                                    line(name).flex(), id.isBlank() ? Ui.spacer().width(0) : mark(Mark.SEARCH)).gap(5))
                            .height(26).tooltip(id.isBlank() ? "Search " + label : "Change · " + id);
                }));
            }).height(26);
        }

        private void browse(String type, String label, String selected, java.util.function.Consumer<String> choose) {
            TargetSearch index = catalog.forType(type);
            var query = Signals.of("");
            var field = Ui.textField(query).placeholder("Search name or ID").maxLength(BoardRequest.MAX_IDENTIFIER_CHARS);
            var handle = new OverlayHandle[1];
            // Fit whole 30px results with 2px gaps below the search controls.
            int visibleRows = Math.max(1, Math.min(7, (uiHeight() - 80) / 32));
            int panelHeight = 72 + visibleRows * 32;
            int resultsHeight = panelHeight - 60;
            // Rebuild only the result viewport on a query change, resetting its scroll position.
            var results = Ui.component(() -> {
                String text = query.get();
                return List.of(Ui.node("results", text, () -> {
                    var matches = index.find(text);
                    if (matches.isEmpty()) return Ui.text(text.isBlank() ? "No entries available" : "No matches");
                    var list = Ui.list(Signals.of(matches), entry -> {
                        var art = OrderItemIcons.known(entry.sprite()) ? OrderItemIcons.icon(entry.sprite())
                                : objectiveIcon(type, entry.id());
                        var button = BoardUi.button(entry.name(), () -> {
                            choose.accept(entry.id());
                            handle[0].close();
                        }).content(centeredRow(art, ("players".equals(type) ? line(entry.name())
                                        : Ui.column(line(entry.name()), line(entry.id())).gap(2)).flex(),
                                selected.equals(entry.id()) ? mark(Mark.CHECK) : Ui.spacer().width(0)).gap(6))
                                .height(30).activeIndicator();
                        button.setActive(selected.equals(entry.id()));
                        return button.tooltip(entry.id());
                    }).key(TargetSearch.Entry::id).itemHeight(30).gap(2);
                    return Ui.column(line(matches.size() + " / " + index.find("").size()),
                            list.height(resultsHeight - 14)).gap(3);
                }));
            }).height(resultsHeight);
            var body = Ui.column(
                    centeredRow(heading(label).flex(), BoardUi.tool("Close", Mark.CLOSE,
                            () -> handle[0].close(), false).width(20)).gap(4).height(18),
                    centeredRow(mark(Mark.SEARCH), field.flex(), BoardUi.tool("Clear search", Mark.CLOSE, () -> {
                        query.set("");
                        field.requestFocus();
                    }, false).width(20)).gap(4).height(18),
                    results).gap(4);
            var card = Ui.card(body).padding(8).width(Math.min(330, uiWidth() - 8)).height(panelHeight);
            handle[0] = Dialog.show(uiRuntime().overlays(), card);
            field.requestFocus();
        }

        private void useHeldItem(Signal<String> target) {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getMainHandItem().isEmpty()) {
                notice.set(tr("hold_an_item_first"));
                return;
            }
            target.set(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString());
        }

        private UIComponent entries(Signal<String> field, String label, int limit, int width, Mark shape) {
            var header = centeredRow(mark(shape), line(label).flex()).gap(4);
            boolean teams = field == allowedGroups;
            header.child(BoardUi.tool(teams ? "Find team" : "Find online player", Mark.SEARCH, () ->
                    browse(teams ? "teams" : "players", label, "", name -> {
                        var names = new ArrayList<>(split(field.get()));
                        if (teams ? names.contains(name) : names.stream().anyMatch(name::equalsIgnoreCase)) return;
                        if (names.size() >= BoardRequest.MAX_AUDIENCE_ENTRIES) {
                            invalidField(field, "Audience list is full");
                            return;
                        }
                        names.add(name);
                        field.set(String.join(", ", names));
                    }), false).width(22));
            return Ui.column(header,
                    textInput(field, teams ? "team:name, tag:name" : "Names or UUIDs", limit, width),
                    Ui.component(() -> {
                        String raw = field.get();
                        if (raw.isBlank()) return List.of();
                        return List.of(Ui.node("entries", raw, () -> {
                            var chips = Ui.column().gap(2);
                            var values = split(raw);
                            for (int i = 0; i < Math.min(values.size(), BoardRequest.MAX_AUDIENCE_ENTRIES); i++) {
                                int index = i;
                                String name = values.get(i);
                                chips.child(centeredRow(line(name).flex(), BoardUi.tool("Remove " + name,
                                        Mark.CLOSE, () -> {
                                            var kept = new ArrayList<>(values);
                                            kept.remove(index);
                                            field.set(String.join(",", kept));
                                        }, false).width(18)).gap(3));
                            }
                            return chips;
                        }));
                    })).gap(2);
        }

        private UIComponent advancedAudienceForm(int width) {
            int limit = (BoardRequest.MAX_AUDIENCE_VALUE_CHARS + 1) * BoardRequest.MAX_AUDIENCE_ENTRIES - 1;
            return Ui.column(
                    Ui.text(tr("separate_entries_with_commas_use_online_names_or")),
                    Ui.switcher(publicAccess)
                            .when(true, () -> centeredRow(mark(Mark.TEAM), Ui.text("Allowlists inactive").flex()).gap(4))
                            .when(false, () -> Ui.column(
                                    entries(allowedPlayers, tr("allowed_players"), limit, width, Mark.PERSON),
                                    entries(allowedGroups, tr("allowed_groups"), limit, width, Mark.TEAM)).gap(4)),
                    entries(deniedPlayers, tr("denied_players"), limit, width, Mark.LOCK),
                    Ui.text(tr("progression_group")), textInput(progressionGroup, "namespace:group", BoardRequest.MAX_IDENTIFIER_CHARS, width),
                    Ui.text(tr("minimum_level")), numberInput(minLevel, width, 10, "0"),
                    Ui.text(tr("maximum_level")), numberInput(maxLevel, width, 10, "No limit")
            ).gap(4);
        }

        private static String friendlyLifetime(String value) {
            long minutes = parseLong(value, 0);
            if (minutes <= 0 || minutes > 43200) return "1 to 43200 min";
            if (minutes % 1440 == 0) return (minutes / 1440) + "d";
            if (minutes >= 60) return (minutes / 60) + "h " + (minutes % 60) + "m";
            return minutes + "m";
        }

        private static String objectiveLabel(String type) {
            if (type == null) return tr("objective");
            return switch (type.substring(type.indexOf(':') + 1)) {
                case "deliver_item" -> tr("deliver_items");
                case "deliver_fluid" -> tr("deliver_fluid");
                case "kill_entity" -> tr("defeat_mobs");
                case "craft_item" -> tr("craft_items");
                case "mine_block" -> tr("mine_blocks");
                case "visit_location" -> tr("visit_dimension");
                default -> readableItem(type);
            };
        }

        private String targetName(String type, String id) {
            if (id.isBlank()) return "Choose target";
            var entry = catalog.lookup(type, id);
            return entry == null ? readableItem(id) : entry.name();
        }

        private UIComponent objectiveIcon(String type, String target) {
            var entry = catalog.lookup(type, target);
            if (entry != null && OrderItemIcons.known(entry.sprite()))
                return OrderItemIcons.icon(entry.sprite()).tooltip(target);
            String sprite = switch (type) {
                case "economy_bounties:deliver_fluid" -> target + "_bucket";
                case "economy_bounties:kill_entity" -> target + "_spawn_egg";
                case "economy_bounties:visit_location" -> switch (target) {
                    case "minecraft:overworld" -> "minecraft:grass_block";
                    case "minecraft:the_nether" -> "minecraft:netherrack";
                    case "minecraft:the_end" -> "minecraft:end_stone";
                    default -> "minecraft:compass";
                };
                default -> target;
            };
            if (OrderItemIcons.known(sprite)) return OrderItemIcons.icon(sprite).tooltip(target);
            return Ui.icon(new ItemStack(switch (type) {
                case "economy_bounties:deliver_fluid" -> Items.BUCKET;
                case "economy_bounties:kill_entity" -> Items.IRON_SWORD;
                case "economy_bounties:mine_block" -> Items.IRON_PICKAXE;
                case "economy_bounties:craft_item" -> Items.CRAFTING_TABLE;
                default -> Items.CHEST;
            })).size(16).tooltip(target);
        }

        private enum Task {
            GIVE("deliver_item", "Deliver", Items.CHEST),
            FLUID("deliver_fluid", "Fluid", Items.BUCKET),
            DEFEAT("kill_entity", "Defeat", Items.IRON_SWORD),
            CRAFT("craft_item", "Craft", Items.CRAFTING_TABLE),
            MINE("mine_block", "Mine", Items.IRON_PICKAXE),
            VISIT("visit_location", "Visit", Items.COMPASS);

            final String id, label;
            final net.minecraft.world.item.Item icon;
            Task(String type, String label, net.minecraft.world.item.Item icon) {
                this.id = "economy_bounties:" + type;
                this.label = label;
                this.icon = icon;
            }
        }

        private UIComponent typePicker(ObjectiveForm form) {
            return Ui.component(() -> {
                String selected = form.type.get();
                return List.of(Ui.node("types", selected, () -> {
                    var rows = Ui.column().gap(2);
                    HStack row = centeredRow();
                    for (var task : Task.values()) {
                        if (task.ordinal() % 3 == 0) {
                            row = centeredRow().gap(2);
                            rows.child(row.height(38));
                        }
                        var tile = BoardUi.button(task.label, () -> {
                            if (task.id.equals(form.type.get())) return;
                            Signals.batch(() -> {
                                form.target.set("");
                                form.amount.set("1");
                                form.buckets.set("1");
                                form.customTarget.set(false);
                                form.type.set(task.id);
                            });
                        }).content(Ui.column(Ui.icon(new ItemStack(task.icon)).size(16),
                                Ui.text(task.label).nowrap().marquee()).align(Alignment.CENTER).gap(2))
                                .activeIndicator().height(38);
                        tile.setActive(task.id.equals(selected));
                        row.child(tile.tooltip(objectiveLabel(task.id)).flex());
                    }
                    return rows;
                }));
            }).height(78);
        }

        private static void step(Signal<String> value, int delta, boolean fluid) {
            long max = fluid ? Long.MAX_VALUE / 1000 : Long.MAX_VALUE;
            long n = Math.min(max, Math.max(0, parseLong(value.get(), 0)));
            value.set(Long.toString(delta > 0 && n == max ? max : Math.max(1, n + delta)));
        }

        private UIComponent objectiveRow(ObjectiveForm form, int rowWidth) {
            return Ui.card(Ui.column(
                    centeredRow(Ui.text(Signals.computed(() -> objectiveLabel(form.type.get()))).flex(),
                            BoardUi.tool(tr("remove_this_objective"), Mark.CLOSE,
                                    () -> removeObjectiveForm(form), false).width(20)).gap(2),
                    typePicker(form),
                    Ui.component(() -> {
                        String type = form.type.get();
                        return List.of(Ui.node("task-fields", type, () -> {
                            var row = centeredRow(line("Target").flex()).gap(3);
                            if (type.endsWith(":deliver_item") || type.endsWith(":craft_item")) row.child(held(form.target));
                            row.child(BoardUi.button(tr("id"), () -> form.customTarget.set(!form.customTarget.get()))
                                    .small().width(26).tooltip(tr("edit_target_id")));
                            var count = form.quantity();
                            var selected = picker(form.target, type, objectiveLabel(type));
                            editorFields.put(form.target, selected);
                            return Ui.column(row,
                                    selected,
                                    Ui.switcher(form.customTarget)
                                            .when(true, () -> textInput(form.target, "namespace:id",
                                                    BoardRequest.MAX_IDENTIFIER_CHARS, rowWidth))
                                            .when(false, () -> Ui.spacer().height(0)),
                                    Ui.text(form.fluid() ? "Whole buckets · 1000 mB" : "Quantity"),
                                    centeredRow(BoardUi.button("-", () -> step(count, -1, form.fluid())).width(20),
                                            numberInput(count, rowWidth - 46, form.fluid() ? 16 : 19, "1").flex(),
                                            BoardUi.button("+", () -> step(count, 1, form.fluid())).width(20)).gap(3)
                            ).gap(3);
                        }));
                    })
            ).gap(3)).padding(4).width(rowWidth + 8);
        }

        private void addObjectiveForm() {
            List<ObjectiveForm> current = objectiveForms.get();
            if (current.size() >= MAX_OBJECTIVES) {
                notice.set("A posted bounty can have at most " + MAX_OBJECTIVES + " objectives");
                return;
            }
            List<ObjectiveForm> next = new ArrayList<>(current);
            ObjectiveForm added = new ObjectiveForm("economy_bounties:deliver_item", "minecraft:paper", "1");
            next.add(added);
            revealField = added.amount;
            editingTask.set(next.size() - 1);
            objectiveForms.set(List.copyOf(next));
        }

        private void removeObjectiveForm(ObjectiveForm form) {
            List<ObjectiveForm> current = objectiveForms.get();
            if (current.size() <= 1) {
                notice.set(tr("a_posted_bounty_needs_at_least_one_objective"));
                return;
            }
            List<ObjectiveForm> next = new ArrayList<>(current);
            next.remove(form);
            editingTask.set(Math.min(editingTask.get(), next.size() - 1));
            editorFields.remove(form.amount);
            editorFields.remove(form.buckets);
            editorFields.remove(form.target);
            objectiveForms.set(List.copyOf(next));
        }

        /**
         * Center the cross-axis of every board row. OpenUI rows default to STRETCH:
         * text labels otherwise render at the top of a taller input or button.
         */
        private static HStack centeredRow(UIComponent... children) {
            return Ui.row(children).align(Alignment.CENTER);
        }

        private String editorKey() {
            var key = new StringBuilder();
            for (String value : List.of(title.get(), description.get(), icon.get(), reward.get(), lifetime.get(),
                    Boolean.toString(publicAccess.get()), allowedPlayers.get(), allowedGroups.get(), deniedPlayers.get(),
                    progressionGroup.get(), minLevel.get(), maxLevel.get()))
                key.append(value.length()).append(':').append(value);
            for (ObjectiveForm f : objectiveForms.get())
                for (String value : List.of(f.type.get(), f.target.get(), f.quantity().get()))
                    key.append(value.length()).append(':').append(value);
            return key.toString();
        }

        private UIComponent livePreview(int width, int height) {
            return Ui.component(() -> {
                String key = editorKey();
                return List.of(Ui.node("create-preview", key, () -> {
                    List<UIComponent> rows = new ArrayList<>();
                    rows.add(heading(tr("job_preview")));
                    rows.add(centeredRow(OrderItemIcons.icon(icon.get()).size(19),
                            Ui.text(title.get().isBlank() ? tr("untitled_job") : title.get())
                                    .nowrap().marquee().flex().tooltip(title.get())).gap(4));
                    rows.add(centeredRow(paymentLine(reward.get()).flex(),
                            mark(Mark.CLOCK), line(friendlyLifetime(lifetime.get()))).gap(4));
                    rows.add(Ui.divider());
                    rows.add(centeredRow(heading(tr("objectives")).flex(),
                            Ui.badge(Component.literal(String.valueOf(objectiveForms.get().size())), Badge.Variant.NEUTRAL)));
                    for (ObjectiveForm f : objectiveForms.get())
                        rows.add(objectiveSummary(f.type.get(), f.target.get(), f.quantity().get()));
                    addAudience(rows, publicAccess.get(), split(allowedPlayers.get()), split(allowedGroups.get()),
                            split(deniedPlayers.get()), progressionGroup.get(), minLevel.get(), maxLevel.get());
                    if (!description.get().isBlank()) {
                        rows.add(Ui.divider());
                        rows.add(Ui.text(description.get()));
                    }
                    return scrollCard(rows, width, height);
                }));
            }).width(width).height(height);
        }

        private UIComponent paymentLine(String amount) {
            return centeredRow(BoardUi.coin(16), Ui.text(amount.isBlank() ? "Set reward" : amount)
                    .nowrap().marquee().flex().tooltip(amount)).gap(4).height(18);
        }

        private UIComponent objectiveSummary(String type, String target, String count) {
            String units = type.endsWith(":deliver_fluid") ? " buckets" : "";
            String name = targetName(type, target);
            String detail = objectiveLabel(type) + " · " + count + units + " · " + name + " (" + target + ")";
            return centeredRow(objectiveIcon(type, target), Ui.column(
                    line(name), line(objectiveLabel(type) + " × " + count + units)).gap(2).flex())
                    .gap(4).tooltip(detail);
        }

        private static UIComponent scrollCard(List<UIComponent> rows, int width, int height) {
            return Ui.card(Ui.scroll(Ui.column(rows.toArray(UIComponent[]::new)).gap(5))
                    .height(Math.max(8, height - 8))).padding(4).width(width).height(height);
        }

        private static void addAudience(List<UIComponent> rows, boolean open, List<String> players,
                                        List<String> groups, List<String> denied, String progression,
                                        String min, String max) {
            rows.add(Ui.divider());
            rows.add(centeredRow(mark(open ? Mark.TEAM : Mark.LOCK),
                    heading(open ? "Public" : "Restricted").flex()).gap(4));
            boolean listed = !players.isEmpty() || !groups.isEmpty();
            if (open) {
                if (listed) rows.add(Ui.text(tr("public_player_and_group_allowlists_are_ignored")));
            } else if (listed) {

                if (!players.isEmpty()) rows.add(Ui.text("Players: " + String.join(", ", players)));
                if (!groups.isEmpty()) rows.add(Ui.text("Groups: " + String.join(", ", groups)));
            } else {
                rows.add(Ui.text(progression.isBlank() ? tr("choose_an_audience") : tr("only_players_in_this_level_range")));
            }
            if (!denied.isEmpty()) rows.add(centeredRow(mark(Mark.LOCK), Ui.text("Excluded · " + String.join(", ", denied)).flex()).gap(4));
            String ceiling = max.isBlank() || max.equals(Integer.toString(Integer.MAX_VALUE)) ? "No limit" : max;
            if (!progression.isBlank()) rows.add(Ui.text("Required: " + progression + " · levels " + min + " to " + ceiling));
            else if (!min.equals("0") || !ceiling.equals("No limit")) rows.add(Ui.text(tr("a_level_range_needs_a_progression_group")));
            rows.add(Ui.text(tr("you_cannot_claim_your_own_job")));
            if (listed || !denied.isEmpty()) rows.add(Ui.text(tr("the_server_checks_names_and_memberships_use_uuids")));
        }

        private UIComponent paymentPanel(BoardRequest.CreateDraft job, int width, int height, boolean pending) {
            if (job == null) return Ui.text(tr("no_payment_selected"));
            List<UIComponent> rows = new ArrayList<>();
            rows.add(centeredRow(mark(pending ? Mark.CLOCK : Mark.LOCK),
                    heading(pending ? "Payment unconfirmed" : tr("confirm_payment")).flex()).gap(4));
            rows.add(centeredRow(OrderItemIcons.icon(job.icon()), line(job.title()).flex()).gap(4));
            if (!job.description().isBlank()) rows.add(Ui.text(job.description()));
            rows.add(Ui.text(pending
                    ? tr("retry_checks_the_original_job_using_the_same")
                    : tr("confirm_to_reserve_this_reward_from_your_economy")));
            rows.add(centeredRow(mark(Mark.CLOCK), Ui.text(friendlyLifetime(Long.toString(job.lifetimeMinutes())))).gap(4));
            rows.add(heading(tr("objectives")));
            for (var objective : job.objectives()) {
                boolean fluid = objective.type().endsWith(":deliver_fluid");
                rows.add(objectiveSummary(objective.type(), objective.target(),
                        Long.toString(fluid ? objective.amount() / 1000 : objective.amount())));
            }
            var a = job.audience();
            addAudience(rows, a.publicAccess(), a.allowedPlayers(), a.allowedGroups(), a.deniedPlayers(),
                    a.progressionGroup(), Integer.toString(a.minLevel()), Integer.toString(a.maxLevel()));
            if (pending) {
                rows.add(Ui.divider());
                rows.add(Ui.text(tr("only_start_over_after_checking_your_jobs_and")));
                rows.add(BoardUi.button(tr("start_over_prompt"), () -> {
                    if (!posting.get() && submission != null) composerStep.set("recover");
                }).small());
            }
            var transfer = centeredRow(BoardUi.coin(16), line(job.reward()).flex(), mark(Mark.ARROW),
                    Ui.icon(new ItemStack(Items.CHEST)).size(16), line(pending ? "Checking" : "Reserve").flex()).gap(4);
            return Ui.column(transfer.height(18), scrollCard(rows, width, height - 21)).gap(3)
                    .height(height).width(width);
        }

        private UIComponent fundedPanel(int width, int height) {
            List<UIComponent> rows = new ArrayList<>();
            rows.add(centeredRow(mark(Mark.CHECK), heading(tr("job_funded"))).gap(4));
            if (fundedDraft != null) {
                rows.add(centeredRow(OrderItemIcons.icon(fundedDraft.icon()), line(fundedDraft.title()).flex()).gap(4));
                rows.add(paymentLine(fundedDraft.reward()));
            }
            rows.add(Ui.text(keptEdits ? tr("your_newer_edits_are_saved_in_the_editor") : tr("your_reward_is_reserved")));
            return scrollCard(rows, width, height);
        }

        private void validateCreateDraft() {
            if (validateDraftFields()) notice.set(tr("draft_ready_the_server_verifies_players_targets_and"));
        }

        private boolean invalidField(Signal<String> field, String message) {
            error.set(java.util.Optional.of(new FieldError(field, field.get(), message)));
            for (var task : objectiveForms.get()) {
                if (field == task.target || field == task.quantity()) {
                    editingTask.set(objectiveForms.get().indexOf(task));
                    if (field == task.target && !task.target.get().isBlank()) task.customTarget.set(true);
                }
            }
            if (field == icon) customIconEditor.set(true);
            if (field == allowedPlayers || field == allowedGroups) advancedCreate.set(true);
            if (field == deniedPlayers ||
                    field == progressionGroup || field == minLevel || field == maxLevel) advancedCreate.set(true);
            revealField = field;
            editDraft();
            // Also schedule layout when the user was already on the editor.
            UIComponent input = editorFields.get(field);
            for (UIComponent p = input; p != null; p = p.parent()) {
                if (p instanceof com.nstut.openui.controls.ScrollView scroll) {
                    scroll.reveal(input);
                    break;
                }
            }
            notice.set(message);
            return false;
        }

        private boolean validateDraftFields() {
            error.set(java.util.Optional.empty());
            Signal<String> field = title;
            try {
                if (title.get().isBlank()) return invalidField(title, tr("enter_a_job_title"));
                field = icon;
                if (!icon.get().isBlank()) com.nstut.economybounties.api.NamespacedId.parse(icon.get());
                if (!icon.get().isBlank() && !OrderItemIcons.known(icon.get()))
                    return invalidField(icon, "Unknown cover item");
                field = reward;
                BoardRequest.rewardValue(reward.get());
                long minutes = parseLong(lifetime.get(), 0);
                if (minutes < 1 || minutes > 43200) return invalidField(lifetime, tr("lifetime_must_be_1_to_43200_minutes"));
                for (ObjectiveForm f : objectiveForms.get()) {
                    field = f.target;
                    if (f.target.get().isBlank()) return invalidField(field, "Select a target from the search list");
                    try { com.nstut.economybounties.api.NamespacedId.parse(f.target.get()); }
                    catch (IllegalArgumentException invalid) {
                        f.customTarget.set(true);
                        return invalidField(field, tr("enter_a_target_id_like_minecraft_stone"));
                    }
                    long count = parseLong(f.quantity().get(), 0);
                    if (count <= 0 || (f.fluid() && count > Long.MAX_VALUE / 1000))
                        return invalidField(f.quantity(), f.fluid() ? "Enter a valid whole bucket count" : "Enter a positive whole number");
                }
                for (Signal<String> list : List.of(allowedPlayers, allowedGroups, deniedPlayers)) {
                    if (list.get().isBlank() || (publicAccess.get() && list != deniedPlayers)) continue;
                    String[] entries = list.get().split(",", -1);
                    if (entries.length > BoardRequest.MAX_AUDIENCE_ENTRIES)
                        return invalidField(list, "Use at most " + BoardRequest.MAX_AUDIENCE_ENTRIES + " entries");
                    for (String entry : entries) {
                        if (entry.isBlank() || entry.trim().length() > BoardRequest.MAX_AUDIENCE_VALUE_CHARS)
                            return invalidField(list, tr("each_comma_separated_entry_needs_1_to_128"));
                    }
                }
                if (!publicAccess.get() && allowedPlayers.get().isBlank() && allowedGroups.get().isBlank()
                        && progressionGroup.get().isBlank()) return invalidField(allowedPlayers, tr("choose_who_can_accept"));
                field = progressionGroup;
                if (!progressionGroup.get().isBlank()) com.nstut.economybounties.api.NamespacedId.parse(progressionGroup.get());
                int min = parseInt(minLevel.get(), -1);
                int max = maximumLevel();
                if (min < 0) return invalidField(minLevel, tr("enter_a_minimum_level_from_0_to_2147483647"));
                if (max < min) return invalidField(maxLevel, tr("maximum_level_must_be_at_least_the_minimum"));
                BoardCodec.encodeRequest(packet(BoardRequest.create(draft())));
                return true;
            } catch (IllegalArgumentException error) {
                return invalidField(field, error.getMessage());
            }
        }

        private int maximumLevel() {
            return maxLevel.get().isBlank() ? Integer.MAX_VALUE : parseInt(maxLevel.get(), -1);
        }

        private BoardRequest.CreateDraft draft() {
            List<BoardRequest.ObjectiveDraft> objectives = new ArrayList<>();
            for (ObjectiveForm f : objectiveForms.get()) {
                long count = parseLong(f.quantity().get(), 0);
                if (f.fluid()) count = count > 0 && count <= Long.MAX_VALUE / 1000 ? count * 1000 : 0;
                objectives.add(new BoardRequest.ObjectiveDraft(f.type.get(), f.target.get(), count));
            }
            var audience = new BoardRequest.AudienceDraft(publicAccess.get(),
                    publicAccess.get() ? List.of() : split(allowedPlayers.get()),
                    publicAccess.get() ? List.of() : split(allowedGroups.get()), split(deniedPlayers.get()), progressionGroup.get(),
                    parseInt(minLevel.get(), -1), maximumLevel());
            return new BoardRequest.CreateDraft(title.get(), description.get(), icon.get(), reward.get(),
                    parseLong(lifetime.get(), 0), objectives, audience);
        }

        private void submitCreate() {
            if (submission != null || posting.get()) {
                composerStep.set("pending");
                return;
            }
            if (!validateDraftFields()) return;
            reviewDraft = draft();
            reviewedFields = editorKey();
            composerStep.set("review");
        }

        private void confirmFunding() {
            if (!"review".equals(composerStep.get()) || posting.get() || submission != null || reviewDraft == null) return;
            if (pendingTab != null) {
                notice.set(tr("wait_for_the_server_before_confirming"));
                return;
            }
            if (!editorKey().equals(reviewedFields)) {
                editDraft();
                notice.set(tr("draft_changed_review_it_again"));
                return;
            }
            if (!validateDraftFields()) return;
            submission = java.util.UUID.randomUUID();
            lastDraft = reviewDraft;
            submittedFields = reviewedFields;
            reviewDraft = null;
            reviewedFields = null;
            composerStep.set("pending");
            retryPayment();
        }

        private void retryPayment() {
            if (posting.get() || submission == null || lastDraft == null || !"pending".equals(composerStep.get())) return;
            try {
                var request = BoardRequest.create(lastDraft, submission);
                BoardCodec.encodeRequest(packet(request));
                posting.set(true);
                notice.set(tr("checking_payment"));
                send(request);
            } catch (RuntimeException error) {
                posting.set(false);
                notice.set(tr("payment_unconfirmed_retry_with_the_same_id"));
            }
        }

        private void startOver() {
            if (posting.get() || submission == null || !"recover".equals(composerStep.get())) return;
            unresolved.remove(Minecraft.getInstance().getConnection());
            submission = null;
            lastDraft = null;
            submittedFields = null;
            editDraft();
            notice.set(tr("review_your_draft_before_starting_a_new_payment"));
        }

        private void postedSuccessfully() {
            fundedDraft = lastDraft;
            keptEdits = submittedFields != null && !submittedFields.equals(editorKey());
            if (submittedFields == null && lastDraft != null) {
                try { keptEdits = !lastDraft.equals(draft()); }
                catch (IllegalArgumentException invalidEdit) { keptEdits = true; }
            }
            submission = null;
            lastDraft = null;
            submittedFields = null;
            reviewedFields = null;
            reviewDraft = null;
            if (!keptEdits) fillEditor(null);
            composerStep.set("funded");
        }

        private void duplicateFunded() {
            if (keptEdits || fundedDraft == null || submission != null || !"funded".equals(composerStep.get())) return;
            fillEditor(fundedDraft);
            editDraft();
            notice.set(tr("copied_as_a_draft_posting_again_reserves_a"));
        }

        private void fillEditor(BoardRequest.CreateDraft job) {
            var a = job == null ? BoardRequest.AudienceDraft.publicAudience() : job.audience();
            Signals.batch(() -> {
                title.set(job == null ? "" : job.title());
                description.set(job == null ? "" : job.description());
                icon.set(job == null ? "minecraft:paper" : job.icon());
                editingTask.set(0);
                error.set(java.util.Optional.empty());
                reward.set(job == null ? "100" : job.reward());
                lifetime.set(job == null ? "1440" : Long.toString(job.lifetimeMinutes()));
                publicAccess.set(a.publicAccess());
                allowedPlayers.set(String.join(", ", a.allowedPlayers()));
                allowedGroups.set(String.join(", ", a.allowedGroups()));
                deniedPlayers.set(String.join(", ", a.deniedPlayers()));
                progressionGroup.set(a.progressionGroup());
                minLevel.set(Integer.toString(a.minLevel()));
                maxLevel.set(Integer.toString(a.maxLevel()));
                advancedCreate.set(false);
                customIconEditor.set(false);
                objectiveForms.set(job == null
                        ? List.of(new ObjectiveForm("economy_bounties:deliver_item", "minecraft:iron_ingot", "16"))
                        : job.objectives().stream().map(o -> new ObjectiveForm(o.type(), o.target(),
                                Long.toString(o.amount()))).toList());
                revealField = null;
            });
        }

        private static List<String> split(String value) {
            if (value == null || value.isBlank()) return List.of();
            return Arrays.stream(value.split(",")).map(String::trim).filter(part -> !part.isBlank()).toList();
        }

        private static long parseLong(String value, long fallback) {
            try { return Long.parseLong(value == null ? "" : value.trim()); }
            catch (NumberFormatException error) { return fallback; }
        }

        private static int parseInt(String value, int fallback) {
            try { return Integer.parseInt(value == null ? "" : value.trim()); }
            catch (NumberFormatException error) { return fallback; }
        }

        private static final class ObjectiveForm {
            private final Signal<String> type;
            private final Signal<String> target;
            private final Signal<String> amount;
            private final Signal<String> buckets;
            private final Signal<Boolean> customTarget = Signals.of(false);

            private ObjectiveForm(String type, String target, String amount) {
                this.type = Signals.of(type);
                this.target = Signals.of(target);
                this.amount = Signals.of(amount);
                this.buckets = Signals.of(fluid() ? Long.toString(parseLong(amount, 0) / 1000) : "1");
            }

            private boolean fluid() { return type.get().endsWith(":deliver_fluid"); }
            private Signal<String> quantity() { return fluid() ? buckets : amount; }
        }
    }
}
