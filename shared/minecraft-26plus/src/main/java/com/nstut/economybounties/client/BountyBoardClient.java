package com.nstut.economybounties.client;

import com.nstut.economy.client.EconomyUiThemeMode;
import com.nstut.economy.client.MarketClientPreferences;
import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardCodec;
import com.nstut.economybounties.board.BoardBrowserLayout;
import com.nstut.economybounties.board.BoardScreenKeyPolicy;
import com.nstut.economybounties.board.BoardSnapshot;
import com.nstut.economybounties.network.BountyNetwork;
import com.nstut.openui.api.ButtonWidget;
import com.nstut.openui.api.HStack;
import com.nstut.openui.controls.Badge;
import com.nstut.openui.api.UIComponent;
import com.nstut.openui.api.Ui;
import com.nstut.openui.minecraft.UiScreen;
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
import static com.nstut.economybounties.board.BoardQuery.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Client-only OpenUI board. It displays server snapshots and sends intent packets only. */
public final class BountyBoardClient {
    private BountyBoardClient() { }

    public static void receive(BoardSnapshot snapshot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (snapshot.opening()) minecraft.setScreen(new BountyBoardScreen(snapshot));
        else if (minecraft.screen instanceof BountyBoardScreen board
                && board.session.equals(snapshot.session())) board.apply(snapshot);
    }

    private static final class BountyBoardScreen extends UiScreen {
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
        private final Signal<String> quickIcon = Signals.of("");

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

        private final String initialDraft;
        private record PendingPost(java.util.UUID id, BoardRequest.CreateDraft draft) { }
        private static final java.util.Map<Object, PendingPost> unresolved = new java.util.WeakHashMap<>();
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
            PendingPost saved = unresolved.get(Minecraft.getInstance().player);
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

        private void send(BoardRequest request) {
            if (request.action() == BoardRequest.Action.REFRESH && posting.get()) return;
            if (pendingTab != null) {
                if (request.action() == BoardRequest.Action.CREATE_POSTED) posting.set(false);
                return;
            }
            var action = request.action();
            if (action == BoardRequest.Action.CANCEL_GENERATED || action == BoardRequest.Action.CANCEL_POSTED
                    || action == BoardRequest.Action.DISCARD_ORDER) {
                String key = action + ":" + request.bountyId();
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
            var packet = request.forSession(session, page).withQuery(q);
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
                unresolved.put(Minecraft.getInstance().player, new PendingPost(submission, lastDraft));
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
            return Ui.card(Ui.column(Ui.heading(filtered ? tr("no_matches") : msg),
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
                jobCount.set(snapshot.jobs());
                postCount.set(snapshot.posts());
                offerCount.set(snapshot.available());
                posted.set(snapshot.posted());
                if (relevant) notice.set(snapshot.notice());
                if (submission != null && submission.toString().equals(snapshot.submission())) {
                    posting.set(false);
                    if (snapshot.accepted()) {
                        unresolved.remove(Minecraft.getInstance().player);
                        postedSuccessfully();
                    } else if (snapshot.rejected()) {
                        unresolved.remove(Minecraft.getInstance().player);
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

        /**
         * UiScreen has no inventory menu, so it does not close on the inventory
         * key by default. Mirror Economy Market's focus/overlay ownership rule:
         * E closes the board only when no text editor or modal owns the key.
         * Escape continues through OpenUI's normal dismiss/close pipeline.
         */
        @Override
        public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
            boolean inventoryKey = Minecraft.getInstance().options.keyInventory.matches(event);
            if (!inventoryKey && boardShortcut(event.key(), event.modifiers())) return true;
            if (!inventoryKey) return super.keyPressed(event);
            var ui = uiRuntime();
            boolean typing = ui != null && ui.hasTextInputFocus();
            boolean blocking = ui != null && ui.overlays().hasBlockingOverlay();
            if (BoardScreenKeyPolicy.closeOnInventoryKey(inventoryKey, typing, blocking)) {
                onClose();
                return true;
            }
            if (ui != null) ui.keyPressed(event.key(), event.scancode(), event.modifiers());
            return true;
        }



        private boolean boardShortcut(int key, int modifiers) {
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
                                    () -> Ui.heading(heading).nowrap().ellipsis(true).tooltip(heading)));
                        }
                        return List.of(Ui.node("notice", message, () -> {
                            int marker = message.indexOf('\uE000');
                            if (marker < 0) return Ui.text(message).nowrap().ellipsis(true).tooltip(message);
                            return centeredRow(Ui.text(message.substring(0, marker)).nowrap().ellipsis(true)
                                            .maxWidth(mainWidth() / 3), BoardUi.coin(9),
                                    Ui.text(message.substring(marker + 1)).nowrap().ellipsis(true).flex())
                                    .gap(2).tooltip(message.replace("\uE000", ""));
                        }));
                    }).flex(),
                    Ui.component(() -> {
                        if (detail.get()) return List.of(Ui.node("back", "true",
                                () -> BoardUi.button(tr("back"), this::onClose).small()));
                        String label = pageLabel.get();
                        if (label.isEmpty() || !query(tab.get()).equals(remote.get().orElse(null))) return List.of();
                        return List.of(Ui.node("pager", label, () -> centeredRow(
                                BoardUi.button("<", () -> turn(-1)).small().width(20),
                                Ui.text(label).nowrap().ellipsis(true).tooltip(label).flex(),
                                BoardUi.button(">", () -> turn(1)).small().width(20)).gap(3)));
                    }).maxWidth(94),
                    BoardUi.button(tr("refresh"), () -> send(BoardRequest.refresh())).small()
            ).gap(4).height(18);
        }

        @Override protected UIComponent buildUI() {
            int side = sideWidth(), contentWidth = mainWidth(), height = mainHeight();
            UIComponent sidebar = Ui.column(
                    centeredRow(Ui.heading(tr("bounties")).nowrap().ellipsis(true).flex()
                            .tooltip(tr("1_4_tabs_arrows_select_page_up_down"))).height(18),
                    Ui.divider(),
                    navButton(tr("orders"), "Orders"),
                    navButton(tr("my_jobs"), "Generated"),
                    navButton(tr("player_jobs"), "Posted"),
                    navButton(tr("post_job"), "Create"),
                    height >= 218 ? sidebarOverview() : Ui.spacer().height(0),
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
                return List.of(Ui.node("gone", "true", () -> Ui.text(tr("this_entry_is_no_longer_available"))));
            }).height(contentHeight()).fillWidth();
        }

        private UIComponent navButton(String caption, String destination) {
            return Ui.component(() -> {
                String selected = tab.get();
                return List.of(Ui.node("nav", destination + selected, () -> {
                    var button = BoardUi.button(caption, () -> switchTab(destination))
                            .secondary().alignLeft().activeIndicator().height(18);
                    button.setActive(destination.equals(selected));
                    return button;
                }));
            }).width(sideWidth()).height(18);
        }

        private UIComponent sidebarOverview() {
            return Ui.component(() -> {
                long available = offerCount.get();
                int jobs = jobCount.get(), community = postCount.get();
                return List.of(Ui.node("sidebar-overview",
                        available + ":" + jobs + ":" + community,
                        () -> Ui.card(Ui.column(
                                centeredRow(Ui.icon(new ItemStack(Items.MAP)).size(16),
                                        Ui.text(tr("board")).nowrap()).gap(3),
                                Ui.divider(),
                                overviewCount(tr("offers"), available),
                                overviewCount(tr("jobs"), jobs),
                                overviewCount(tr("posts"), community)
                        ).gap(3)).padding(4).elevated(false)));
            }).height(76).width(sideWidth());
        }

        private UIComponent overviewCount(String label, long value) {
            return centeredRow(Ui.text(label).nowrap().ellipsis(true).flex(),
                    Ui.badge(Component.literal(String.valueOf(value)),
                            Badge.Variant.NEUTRAL)).gap(3);
        }

        private static String bountyIcon(BoardSnapshot.BountyEntry b) {
            if (b.icon() != null && !b.icon().isBlank()
                    && !b.icon().equals("minecraft:paper")) return b.icon();
            if (b.objectives().isEmpty()) return "minecraft:paper";
            BoardSnapshot.ObjectiveEntry task = b.objectives().get(0);
            if (task.type().endsWith(":kill_entity")) return "minecraft:iron_sword";
            if (task.type().endsWith(":visit_location")) return "minecraft:compass";
            if (task.type().endsWith(":deliver_fluid")) return "minecraft:bucket";
            if (task.type().endsWith(":craft_item")) return "minecraft:crafting_table";
            if (task.type().endsWith(":mine_block")) return "minecraft:iron_pickaxe";
            return task.target();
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
                if (loading()) return List.of(Ui.node("loading", "orders", () -> Ui.text(tr("updating"))));
                if (visibleOrders.get().isEmpty())
                    return List.of(Ui.node("empty", query("Orders").toString(), () -> empty(panelHeight)));
                return List.of(Ui.node("orders-browser-layout", mode,
                        () -> orderBrowser(mode, panelHeight)));
            }).height(panelHeight).fillWidth();

            if (mainWidth() < 340) {
                int half = (mainWidth() - 3) / 2;
                return Ui.column(
                        centeredRow(Ui.textField(orderSearch).maxLength(128).placeholder(tr("search")).flex(), viewToggle(orderView)).gap(3).height(18),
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
                            Ui.textField(orderSearch).maxLength(128).placeholder(tr("search_item_or_order"))
                                    .flex(),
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
                            .cellHeight(72).gap(4)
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

        /** Genuine compact grid tile. Expanded text/actions stay in details. */
        private UIComponent orderGridCard(OrderRow row) {
            BoardSnapshot.OrderEntry o = row.order();
            double ratio = o.quantity() <= 0 ? 0
                    : Math.min(1.0, o.inInventory() / (double) o.quantity());
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(o.item()),
                            Ui.text(o.quantity() + " " + readableItem(o.item()))
                                    .nowrap().ellipsis(true).tooltip(o.title()).flex()).gap(3),
                    centeredRow(BoardUi.money(o.reward()).flex(),
                            Ui.text(compactRarity(o.rarity())).nowrap().ellipsis(true)
                                    .maxWidth(46).tooltip(compactRarity(o.rarity()))).gap(2),
                    centeredRow(Ui.text(compactScope(o.scope()) + (o.special() ? " ★" : ""))
                                    .nowrap().ellipsis(true).flex(),
                            Ui.text(o.inInventory() + "/" + o.quantity())
                                    .nowrap().ellipsis(true).tooltip(o.inInventory() + "/" + o.quantity())).gap(2),
                    Ui.progress(Signals.of(ratio)).height(5),
                    Ui.text(Signals.computed(() -> shortOrderTime(o))).nowrap().ellipsis(true)
            ).gap(2)).padding(3).selected(row.selected()).elevated(false)
                    .onClick(() -> chooseOrder(o));
        }

        private UIComponent orderListRow(OrderRow row) {
            BoardSnapshot.OrderEntry o = row.order();
            return Ui.card(centeredRow(OrderItemIcons.icon(o.item()),
                    Ui.column(
                            Ui.text(o.quantity() + " " + readableItem(o.item())).nowrap().ellipsis(true).tooltip(o.title()),
                            centeredRow(BoardUi.money(o.reward()).flex(),
                                    Ui.text(compactScope(o.scope()) + (o.special() ? " *" : ""))).gap(3),
                            Ui.text(Signals.computed(() -> shortOrderTime(o))).nowrap().ellipsis(true)
                    ).gap(3).flex()
            ).gap(5)).padding(4).selected(row.selected()).elevated(false)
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
            if (!order.canAccept()) return shortStatus(order.status());
            return (isReady(order) ? "Ready " : "Open ") + countdown(order.expiresAt());
        }

        private UIComponent orderDetails(BoardSnapshot.OrderEntry order, int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(centeredRow(
                    OrderItemIcons.icon(order.item()).size(25),
                    Ui.column(
                            Ui.heading(order.title()).nowrap().ellipsis(true).tooltip(order.title()),
                            Ui.text(readableItem(order.item())).nowrap().ellipsis(true)
                    ).gap(3).flex()
            ).gap(6));
            content.add(Ui.text(compactScope(order.scope()) + " · "
                    + compactRarity(order.rarity()) + (order.special() ? " ★ Special" : ""))
                    .nowrap().ellipsis(true));
            if (order.canAccept()) {
                content.add(Ui.divider());
                content.add(centeredRow(
                        OrderItemIcons.icon(order.item()),
                        Ui.heading("Need " + order.quantity()).nowrap().ellipsis(true).flex(),
                        Ui.badge(Component.literal(order.inInventory() + "/" + order.quantity()),
                                isReady(order) ? Badge.Variant.SUCCESS : Badge.Variant.NEUTRAL)
                ).gap(3));
                double ratio = order.quantity() <= 0 ? 0
                        : Math.max(0, Math.min(1, order.inInventory() / (double) order.quantity()));
                content.add(Ui.progress(Signals.of(ratio)).height(7).fillWidth());
                content.add(Ui.text(isReady(order) ? tr("ready_to_deliver")
                        : "Missing " + Math.max(0, order.quantity() - order.inInventory()) + " items"));
            } else {
                content.add(Ui.text(shortStatus(order.status())));
            }
            content.add(Ui.divider());
            content.add(BoardUi.money(order.reward()));
            if (isReady(order)) content.add(Ui.text(tr("fulfill_uses_plain_items_and_pays_now_accept")));
            content.add(Ui.text(Signals.computed(() -> { clock.get(); return orderTime(order); })));

            List<UIComponent> actions = new ArrayList<>();
            if (order.canAccept()) {
                if (isReady(order)) actions.add(BoardUi.button(tr("fulfill"), () ->
                        send(BoardRequest.order(
                                BoardRequest.Action.FULFILL_ORDER, order.board(), order.slot(),
                                order.offerId()))).success().small());
                actions.add(BoardUi.button(tr("accept"), () -> send(BoardRequest.order(
                        BoardRequest.Action.ACCEPT_ORDER, order.board(), order.slot(), order.offerId())))
                        .primary().small());
                if (order.canDiscard()) actions.add(BoardUi.button(tr("discard"), () ->
                        send(BoardRequest.order(
                                BoardRequest.Action.DISCARD_ORDER, order.board(), order.slot(),
                                order.offerId()))).secondary().small());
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
                case "NONE" -> "Refreshes in " + formatTime(Math.max(0, remaining)) + " | No delivery deadline";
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
                    || "Create".equals(tab.get()) || posting.get()) return;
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
            UIComponent field = Ui.textField(search).maxLength(128).placeholder(
                    mainWidth() < 400 ? tr("search") : postedTab
                            ? tr("search_player_bounties") : tr("search_accepted_jobs")).flex();
            HStack row = wrap ? centeredRow(field, viewToggle(view))
                    : centeredRow(field, statusFilter, sortFilter, viewToggle(view));
            if (postedTab) row.child(BoardUi.button("+", () -> switchTab("Create")).primary().small()
                    .width(BoardBrowserLayout.ADD_WIDTH).tooltip(tr("post_job")));
            row.gap(4).height(18);
            if (!wrap) return row;
            return Ui.column(row, centeredRow(statusFilter.flex(), sortFilter.flex()).gap(4).height(18))
                    .gap(4).height(40);
        }

        private UIComponent viewToggle(Signal<String> view) {
            return Ui.switcher(view)
                    .when("Grid", () -> centeredRow(
                            BoardUi.button(tr("grid"), () -> view.set("Grid")).primary().small().width(40),
                            BoardUi.button(tr("list"), () -> view.set("List")).small().width(40)
                    ).gap(2))
                    .when("List", () -> centeredRow(
                            BoardUi.button(tr("grid"), () -> view.set("Grid")).small().width(40),
                            BoardUi.button(tr("list"), () -> view.set("List")).primary().small().width(40)
                    ).gap(2)).width(BoardBrowserLayout.VIEW_WIDTH).height(16);
        }

        private UIComponent bountyBrowser(
                Computed<List<BoardSnapshot.BountyEntry>> filtered,
                Computed<List<BountyRow>> rows,
                Signal<String> selectedId, Signal<String> view,
                int height, boolean postedTab) {
            return Ui.component(() -> {
                if (loading()) return List.of(Ui.node("loading", "jobs", () -> Ui.text(tr("updating"))));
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
                            .cellHeight(79).gap(4).height(height).width(browserWidth))
                    .when("List", () -> Ui.list(rows, this::bountyListRow)
                            .key(row -> row.bounty().id()).itemHeight(47).gap(4)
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

        private UIComponent bountyGridCard(BountyRow row) {
            BoardSnapshot.BountyEntry b = row.bounty();
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(bountyIcon(b)),
                            Ui.text(b.title()).nowrap().ellipsis(true).tooltip(b.title()).flex()).gap(4),
                    BoardUi.money(b.reward()),
                    centeredRow(
                            Ui.text(b.status()).nowrap().ellipsis(true).flex().tooltip(b.status()),
                            Ui.text(b.ownedByPlayer() ? "Mine" : " ").nowrap()
                    ).gap(2),
                    Ui.progress(Signals.of(bountyProgress(b))).height(6),
                    Ui.text(Signals.computed(() -> { clock.get(); return "Due " + countdown(b.expiresAtEpochSecond()); }))
                            .nowrap().ellipsis(true)
            ).gap(3)).padding(4).elevated(false).selected(row.selected())
                    .onClick(() -> selectBounty(b));
        }

        private UIComponent bountyListRow(BountyRow row) {
            BoardSnapshot.BountyEntry b = row.bounty();
            return Ui.card(centeredRow(
                    OrderItemIcons.icon(bountyIcon(b)),
                    Ui.column(
                            Ui.text(b.title()).nowrap().ellipsis(true).tooltip(b.title()),
                            centeredRow(BoardUi.money(b.reward()).flex(),
                                    Ui.text(b.status()).nowrap().ellipsis(true)).gap(4),
                            Ui.text(Signals.computed(() -> countdown(b.expiresAtEpochSecond()))).nowrap().ellipsis(true)
                    ).gap(4).flex()
            ).gap(5)).padding(4).elevated(false).selected(row.selected())
                    .onClick(() -> selectBounty(b));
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
                    OrderItemIcons.icon(bountyIcon(bounty)).size(25),
                    Ui.column(
                            Ui.heading(bounty.title()).nowrap().ellipsis(true).tooltip(bounty.title()),
                            Ui.text(bounty.source().equals("posted")
                                    ? "Player-funded" : "System order").nowrap()
                    ).gap(3).flex()
            ).gap(6));
            content.add(centeredRow(
                    Ui.badge(Component.literal(bounty.status()),
                            bounty.canClaim() ? Badge.Variant.SUCCESS : Badge.Variant.NEUTRAL),
                    bounty.ownedByPlayer()
                            ? Ui.badge(Component.literal("Mine"), Badge.Variant.PRIMARY)
                            : Ui.spacer()
            ).gap(3));
            content.add(centeredRow(
                    BoardUi.money(bounty.reward()).flex(), Ui.icon(new ItemStack(Items.CLOCK)).size(16),
                    Ui.text(Signals.computed(() -> { clock.get(); return countdown(bounty.expiresAtEpochSecond()); })).nowrap().ellipsis(true)
            ).gap(4));
            if (!bounty.subtitle().isBlank()) content.add(
                    Ui.text(bounty.subtitle()).nowrap().ellipsis(true).tooltip(bounty.subtitle()));
            if (!bounty.description().isBlank()) content.add(
                    Ui.text(bounty.description()));
            content.add(Ui.divider());
            content.add(centeredRow(Ui.icon(new ItemStack(Items.CHEST)).size(18),
                    Ui.heading(tr("objectives")), Ui.spacer(),
                    Ui.badge(Component.literal(String.valueOf(bounty.objectives().size())),
                            Badge.Variant.NEUTRAL)).gap(4));
            for (BoardSnapshot.ObjectiveEntry objective : bounty.objectives()) {
                List<UIComponent> pieces = new ArrayList<>();
                pieces.add(centeredRow(
                        objectiveIcon(objective.type(), objective.target()),
                        Ui.text(objectiveLabel(objective.type()) + " " + readableItem(objective.target()) + " "
                                + objective.progress() + "/" + objective.targetAmount()).flex()
                ).gap(5));
                long remaining = Math.max(0, objective.targetAmount() - objective.progress());
                if (remaining > 0 && objective.type().endsWith(":deliver_fluid"))
                    pieces.add(Ui.text("Bring " + remaining / 1000 + " more full buckets. Empty buckets are returned."));
                if (objective.deliverable())
                    pieces.add(Ui.text(tr("deliver_uses_up_to_the_remaining_amount_from")));
                double ratio = objective.targetAmount() <= 0 ? 0
                        : Math.max(0, Math.min(1, objective.progress() /
                                (double) objective.targetAmount()));
                pieces.add(Ui.progress(Signals.of(ratio)).height(6));
                if (objective.deliverable() && bounty.objectives().size() > 1) {
                    pieces.add(BoardUi.button(tr("deliver_this"), () -> deliverObjective(bounty, objective))
                            .success().small());
                }
                content.add(Ui.card(Ui.column(pieces.toArray(UIComponent[]::new))
                        .gap(3)).padding(5));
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
            if (bounty.canCancel()) actions.add(BoardUi.button(tr("cancel"), () ->
                    sendBountyAction(bounty, false, true, false)).danger().small());
            UIComponent footer = actions.isEmpty() ? Ui.text(tr("no_actions_available"))
                    : centeredRow(actions.toArray(UIComponent[]::new))
                            .gap(4).justify(Justification.END);
            return Ui.card(Ui.column(
                    Ui.scroll(Ui.column(content.toArray(UIComponent[]::new)).gap(5)).flex(),
                    Ui.divider(),
                    footer
            ).gap(4)).padding(5).height(height);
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
                            .when("recover", () -> scrollCard(List.of(Ui.heading(tr("new_payment")),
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
                    buttons.add(BoardUi.button(width < 246 ? "Copy" : tr("duplicate_as_draft"), this::duplicateFunded).small()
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
                buttons.add(BoardUi.button(tr("confirm"), this::confirmFunding).primary().small()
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
                    buttons.add(BoardUi.button(tr("post"), this::submitCreate).primary().small()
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
                    Ui.heading(tr("job_details"))).gap(4));
            fields.add(textInput(title, tr("job_title"), BoardRequest.MAX_TITLE_CHARS, input));
            fields.add(textInput(description, tr("optional_details"), BoardRequest.MAX_DESCRIPTION_CHARS, input));
            fields.add(jobIconPicker(input));
            fields.add(centeredRow(BoardUi.coin(16), Ui.text(tr("reward"))).gap(4));
            fields.add(numberInput(reward, input, BoardRequest.MAX_REWARD_CHARS, "0.01 to 1000000000"));
            fields.add(Ui.text(tr("up_to_two_decimal_places")).tooltip(tr("from_0_01_to_1_000_000_000")));
            fields.add(centeredRow(Ui.icon(new ItemStack(Items.CLOCK)).size(16), Ui.text(tr("lifetime_minutes"))).gap(3));
            fields.add(numberInput(lifetime, input, 5, "1 to 43200"));
            fields.add(Ui.component(() -> {
                String value = lifetime.get();
                return List.of(Ui.node("duration", value, () -> Ui.text(friendlyLifetime(value) + " / up to 30 days")));
            }));
            fields.add(Ui.divider());
            fields.add(centeredRow(Ui.heading(tr("objectives")).nowrap().ellipsis(true).flex(),
                    BoardUi.button(tr("add_objective"), this::addObjectiveForm).small()).gap(3));
            fields.add(Ui.component(() -> {
                List<ObjectiveForm> forms = objectiveForms.get();
                return List.of(Ui.node("objective-builder", Integer.toString(System.identityHashCode(forms)),
                        () -> Ui.column(forms.stream().map(f -> objectiveRow(f, input - 10))
                                .toArray(UIComponent[]::new)).gap(4)));
            }));
            fields.add(Ui.divider());
            fields.add(Ui.checkbox(tr("public_job"), publicAccess));
            fields.add(Ui.component(() -> {
                boolean open = publicAccess.get();
                return List.of(Ui.node("public-help", Boolean.toString(open), () -> Ui.text(open
                        ? "Public ignores allowlists. Denials and level limits still apply."
                        : "Choose players, groups or a progression group.")));
            }));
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
            return field.width(width);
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
            return field.width(width);
        }

        private UIComponent jobIconPicker(int width) {
            return Ui.column(
                    centeredRow(Ui.component(() -> {
                        String id = icon.get();
                        return List.of(Ui.node("draft-icon", id, () -> OrderItemIcons.icon(id).size(18)));
                    }).width(18).height(18), Ui.text(tr("icon")).flex(),
                            BoardUi.button(tr("held"), () -> useHeldItem(icon)).small().tooltip(tr("use_your_main_hand_item")),
                            BoardUi.button(tr("id"), () -> customIconEditor.set(!customIconEditor.get())).small().width(28)
                                    .tooltip(tr("edit_the_item_id"))).gap(2),
                    Ui.component(() -> {
                        String id = icon.get();
                        return List.of(Ui.node("icon-picker", id, () -> {
                            var choice = Ui.select(icon);
                            if (!List.of("minecraft:iron_ingot","minecraft:oak_log","minecraft:paper","minecraft:emerald").contains(id))
                                choice.option(id.isBlank() ? "Default" : readableItem(id), id);
                            return choice.option(tr("paper"), "minecraft:paper").option(tr("iron_ingot"), "minecraft:iron_ingot")
                                    .option(tr("oak_log"), "minecraft:oak_log").option(tr("emerald"), "minecraft:emerald")
                                    .width(width).tooltip(id);
                        }));
                    }),
                    Ui.switcher(customIconEditor)
                            .when(true, () -> textInput(icon, "minecraft:paper", BoardRequest.MAX_IDENTIFIER_CHARS, width))
                            .when(false, () -> Ui.spacer().height(1))
            ).gap(3);
        }

        private void useHeldItem(Signal<String> target) {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getMainHandItem().isEmpty()) {
                notice.set(tr("hold_an_item_first"));
                return;
            }
            target.set(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString());
        }

        private UIComponent advancedAudienceForm(int width) {
            int limit = (BoardRequest.MAX_AUDIENCE_VALUE_CHARS + 1) * BoardRequest.MAX_AUDIENCE_ENTRIES - 1;
            return Ui.column(
                    Ui.text(tr("separate_entries_with_commas_use_online_names_or")),
                    Ui.text(tr("allowed_players")), textInput(allowedPlayers, "Names or UUIDs", limit, width),
                    Ui.text(tr("allowed_groups")), textInput(allowedGroups, "Group names", limit, width),
                    Ui.text(tr("denied_players")), textInput(deniedPlayers, "Names or UUIDs", limit, width),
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

        private static UIComponent objectiveIcon(String type, String target) {
            String action = type == null ? "" : type.substring(type.indexOf(':') + 1);
            ItemStack sprite = switch (action) {
                case "deliver_fluid" -> new ItemStack(Items.BUCKET);
                case "kill_entity" -> new ItemStack(Items.IRON_SWORD);
                case "craft_item" -> new ItemStack(Items.CRAFTING_TABLE);
                case "mine_block" -> new ItemStack(Items.IRON_PICKAXE);
                case "visit_location" -> new ItemStack(Items.COMPASS);
                default -> null;
            };
            return sprite == null ? OrderItemIcons.icon(target).size(18)
                    : Ui.icon(sprite).size(18);
        }

        private UIComponent objectiveRow(ObjectiveForm form, int rowWidth) {
            return Ui.card(Ui.column(
                    centeredRow(
                            Ui.select(form.type)
                                    .option(Component.literal("Deliver"), "economy_bounties:deliver_item",
                                            Ui.icon(new ItemStack(Items.CHEST)))
                                    .option(Component.literal("Fluid"), "economy_bounties:deliver_fluid",
                                            Ui.icon(new ItemStack(Items.BUCKET)))
                                    .option(Component.literal("Defeat"), "economy_bounties:kill_entity",
                                            Ui.icon(new ItemStack(Items.IRON_SWORD)))
                                    .option(Component.literal("Craft"), "economy_bounties:craft_item",
                                            Ui.icon(new ItemStack(Items.CRAFTING_TABLE)))
                                    .option(Component.literal("Mine"), "economy_bounties:mine_block",
                                            Ui.icon(new ItemStack(Items.IRON_PICKAXE)))
                                    .option(Component.literal("Visit"), "economy_bounties:visit_location",
                                            Ui.icon(new ItemStack(Items.COMPASS)))
                                    .onChange(type -> {
                                        form.target.set(defaultObjectiveTarget(type));
                                        form.amount.set(type.endsWith(":deliver_fluid") ? "1000" : "1");
                                        form.buckets.set("1");
                                        form.customTarget.set(false);
                                    }).width(rowWidth)
                    ),
                    centeredRow(
                            BoardUi.button(tr("id"), () -> form.customTarget.set(!form.customTarget.get()))
                                    .small().width(28).tooltip(tr("edit_target_id")),
                            Ui.component(() -> {
                                String type = form.type.get();
                                boolean held = type.endsWith(":deliver_item") || type.endsWith(":craft_item");
                                return List.of(Ui.node("held-selector", type, () -> held
                                        ? BoardUi.button(tr("held"), () -> useHeldItem(form.target)).small()
                                                .tooltip(tr("use_your_main_hand_item"))
                                        : Ui.spacer().height(1)));
                            }).flex(),
                            BoardUi.button(tr("x"), () -> removeObjectiveForm(form)).danger().small().width(22)
                                    .tooltip(tr("remove_this_objective"))
                    ).gap(2),
                    Ui.component(() -> {
                        String type = form.type.get(), target = form.target.get();
                        return List.of(Ui.node("objective-options", type + "/" + target,
                                () -> quickObjectivePicker(form, type, rowWidth)));
                    }),
                    Ui.switcher(form.customTarget)
                            .when(true, () -> textInput(form.target, "namespace:id", BoardRequest.MAX_IDENTIFIER_CHARS, rowWidth))
                            .when(false, () -> Ui.spacer().height(1)),
                    Ui.component(() -> {
                        boolean fluid = form.fluid();
                        return List.of(Ui.node("objective-count", Boolean.toString(fluid),
                                () -> Ui.column(Ui.text(fluid ? "Whole buckets" : "Quantity"),
                                        numberInput(fluid ? form.buckets : form.amount,
                                                rowWidth, fluid ? 16 : 19, "At least 1"))
                                        .gap(3).tooltip(fluid ? "One bucket is 1000 mB" : "Whole numbers only")));
                    })
            ).gap(3)).padding(4).width(rowWidth + 8);
        }

        private static boolean isPreset(String type, String id) {
            return switch (type.substring(type.indexOf(':') + 1)) {
                case "deliver_item" -> List.of("minecraft:iron_ingot", "minecraft:oak_log", "minecraft:wheat",
                        "minecraft:carrot", "minecraft:potato").contains(id);
                case "craft_item" -> List.of("minecraft:bread", "minecraft:torch", "minecraft:oak_planks").contains(id);
                case "mine_block" -> List.of("minecraft:stone", "minecraft:oak_log", "minecraft:iron_ore").contains(id);
                case "deliver_fluid" -> List.of("minecraft:water", "minecraft:lava").contains(id);
                case "kill_entity" -> List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:creeper").contains(id);
                case "visit_location" -> List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(id);
                default -> false;
            };
        }

        private UIComponent quickObjectivePicker(ObjectiveForm form, String type, int width) {
            var choice = Ui.select(form.target);
            String id = form.target.get();
            if (!isPreset(type, id)) choice.option(id.isBlank() ? "Custom ID" : readableItem(id), id);
            switch (type.substring(type.indexOf(':') + 1)) {
                case "deliver_item" -> {
                    choice.option(Component.literal("Iron Ingot"), "minecraft:iron_ingot",
                                    OrderItemIcons.icon("minecraft:iron_ingot"))
                            .option(Component.literal("Oak Log"), "minecraft:oak_log",
                                    OrderItemIcons.icon("minecraft:oak_log"))
                            .option(Component.literal("Wheat"), "minecraft:wheat",
                                    OrderItemIcons.icon("minecraft:wheat"))
                            .option(Component.literal("Carrot"), "minecraft:carrot",
                                    OrderItemIcons.icon("minecraft:carrot"))
                            .option(Component.literal("Potato"), "minecraft:potato",
                                    OrderItemIcons.icon("minecraft:potato"));
                }
                case "craft_item" -> choice
                        .option(Component.literal("Bread"), "minecraft:bread",
                                OrderItemIcons.icon("minecraft:bread"))
                        .option(Component.literal("Torch"), "minecraft:torch",
                                OrderItemIcons.icon("minecraft:torch"))
                        .option(Component.literal("Oak Planks"), "minecraft:oak_planks",
                                OrderItemIcons.icon("minecraft:oak_planks"));
                case "mine_block" -> choice
                        .option(Component.literal("Stone"), "minecraft:stone",
                                OrderItemIcons.icon("minecraft:stone"))
                        .option(Component.literal("Oak Log"), "minecraft:oak_log",
                                OrderItemIcons.icon("minecraft:oak_log"))
                        .option(Component.literal("Iron Ore"), "minecraft:iron_ore",
                                OrderItemIcons.icon("minecraft:iron_ore"));
                case "deliver_fluid" -> choice
                        .option(Component.literal("Water"), "minecraft:water",
                                Ui.icon(new ItemStack(Items.WATER_BUCKET)))
                        .option(Component.literal("Lava"), "minecraft:lava",
                                Ui.icon(new ItemStack(Items.LAVA_BUCKET)));
                case "kill_entity" -> choice
                        .option(Component.literal("Zombie"), "minecraft:zombie",
                                Ui.icon(new ItemStack(Items.ZOMBIE_HEAD)))
                        .option(Component.literal("Skeleton"), "minecraft:skeleton",
                                Ui.icon(new ItemStack(Items.SKELETON_SKULL)))
                        .option(Component.literal("Creeper"), "minecraft:creeper",
                                Ui.icon(new ItemStack(Items.CREEPER_HEAD)));
                case "visit_location" -> choice
                        .option(Component.literal("Overworld"), "minecraft:overworld",
                                Ui.icon(new ItemStack(Items.GRASS_BLOCK)))
                        .option(Component.literal("Nether"), "minecraft:the_nether",
                                Ui.icon(new ItemStack(Items.NETHERRACK)))
                        .option(Component.literal("End"), "minecraft:the_end",
                                Ui.icon(new ItemStack(Items.END_STONE)));
                default -> { }
            }
            return choice.width(width).tooltip(id);
        }

        private static String defaultObjectiveTarget(String type) {
            return switch (type.substring(type.indexOf(':') + 1)) {
                case "craft_item" -> "minecraft:bread";
                case "mine_block" -> "minecraft:stone";
                case "deliver_fluid" -> "minecraft:water";
                case "kill_entity" -> "minecraft:zombie";
                case "visit_location" -> "minecraft:overworld";
                default -> "minecraft:iron_ingot";
            };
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
                    rows.add(Ui.heading(tr("job_preview")));
                    rows.add(centeredRow(OrderItemIcons.icon(icon.get()).size(19),
                            Ui.text(title.get().isBlank() ? tr("untitled_job") : title.get())
                                    .nowrap().ellipsis(true).flex().tooltip(title.get())).gap(4));
                    rows.add(paymentLine(reward.get()));
                    rows.add(Ui.text("Lasts " + friendlyLifetime(lifetime.get())));
                    if (!description.get().isBlank()) rows.add(Ui.text(description.get()));
                    rows.add(Ui.divider());
                    rows.add(Ui.heading(tr("objectives")));
                    for (ObjectiveForm f : objectiveForms.get())
                        rows.add(objectiveSummary(f.type.get(), f.target.get(), f.quantity().get()));
                    addAudience(rows, publicAccess.get(), split(allowedPlayers.get()), split(allowedGroups.get()),
                            split(deniedPlayers.get()), progressionGroup.get(), minLevel.get(), maxLevel.get());
                    return scrollCard(rows, width, height);
                }));
            }).width(width).height(height);
        }

        private UIComponent paymentLine(String amount) {
            return centeredRow(BoardUi.coin(16), Ui.text(amount.isBlank() ? "Set reward" : amount)
                    .nowrap().ellipsis(true).flex().tooltip(amount)).gap(4).height(18);
        }

        private static UIComponent objectiveSummary(String type, String target, String count) {
            String units = type.endsWith(":deliver_fluid") ? " buckets of " : " x ";
            String label = objectiveLabel(type) + " · " + count + units + readableItem(target);
            return centeredRow(objectiveIcon(type, target), Ui.text(label).flex()).gap(4)
                    .tooltip(label + " (" + target + ")");
        }

        private static UIComponent scrollCard(List<UIComponent> rows, int width, int height) {
            return Ui.card(Ui.scroll(Ui.column(rows.toArray(UIComponent[]::new)).gap(5))
                    .height(Math.max(8, height - 8))).padding(4).width(width).height(height);
        }

        private static void addAudience(List<UIComponent> rows, boolean open, List<String> players,
                                        List<String> groups, List<String> denied, String progression,
                                        String min, String max) {
            rows.add(Ui.divider());
            rows.add(Ui.heading(tr("who_can_accept")));
            boolean listed = !players.isEmpty() || !groups.isEmpty();
            if (open) {
                rows.add(Ui.text(listed ? tr("public_player_and_group_allowlists_are_ignored")
                        : tr("public_anyone_meeting_the_rules_below")));
            } else if (listed) {
                rows.add(Ui.text(tr("only_named_players_or_group_members")));
                if (!players.isEmpty()) rows.add(Ui.text("Players: " + String.join(", ", players)));
                if (!groups.isEmpty()) rows.add(Ui.text("Groups: " + String.join(", ", groups)));
            } else {
                rows.add(Ui.text(progression.isBlank() ? tr("choose_an_audience") : tr("only_players_in_this_level_range")));
            }
            if (!denied.isEmpty()) rows.add(Ui.text("Always excluded: " + String.join(", ", denied)));
            String ceiling = max.isBlank() || max.equals(Integer.toString(Integer.MAX_VALUE)) ? "No limit" : max;
            if (!progression.isBlank()) rows.add(Ui.text("Required: " + progression + " · levels " + min + " to " + ceiling));
            else if (!min.equals("0") || !ceiling.equals("No limit")) rows.add(Ui.text(tr("a_level_range_needs_a_progression_group")));
            rows.add(Ui.text(tr("you_cannot_claim_your_own_job")));
            if (listed || !denied.isEmpty()) rows.add(Ui.text(tr("the_server_checks_names_and_memberships_use_uuids")));
        }

        private UIComponent paymentPanel(BoardRequest.CreateDraft job, int width, int height, boolean pending) {
            if (job == null) return Ui.text(tr("no_payment_selected"));
            List<UIComponent> rows = new ArrayList<>();
            rows.add(Ui.heading(pending ? tr("previous_payment") : tr("confirm_payment")));
            rows.add(Ui.text(job.title()));
            rows.add(Ui.text(pending
                    ? tr("retry_checks_the_original_job_using_the_same")
                    : tr("confirm_to_reserve_this_reward_from_your_economy")));
            rows.add(Ui.text("Duration: " + friendlyLifetime(Long.toString(job.lifetimeMinutes()))));
            rows.add(Ui.heading(tr("objectives")));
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
            return Ui.column(paymentLine(job.reward()), scrollCard(rows, width, height - 21)).gap(3)
                    .height(height).width(width);
        }

        private UIComponent fundedPanel(int width, int height) {
            List<UIComponent> rows = new ArrayList<>();
            rows.add(Ui.heading(tr("job_funded")));
            if (fundedDraft != null) {
                rows.add(Ui.text(fundedDraft.title()));
                rows.add(paymentLine(fundedDraft.reward()));
            }
            rows.add(Ui.text(keptEdits ? tr("your_newer_edits_are_saved_in_the_editor") : tr("your_reward_is_reserved")));
            return scrollCard(rows, width, height);
        }

        private void validateCreateDraft() {
            if (validateDraftFields()) notice.set(tr("draft_ready_the_server_verifies_players_targets_and"));
        }

        private boolean invalidField(Signal<String> field, String message) {
            if (field == icon) customIconEditor.set(true);
            if (field == allowedPlayers || field == allowedGroups || field == deniedPlayers ||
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
            Signal<String> field = title;
            try {
                if (title.get().isBlank()) return invalidField(title, tr("enter_a_job_title"));
                field = icon;
                if (!icon.get().isBlank()) com.nstut.economybounties.api.NamespacedId.parse(icon.get());
                field = reward;
                BoardRequest.rewardValue(reward.get());
                long minutes = parseLong(lifetime.get(), 0);
                if (minutes < 1 || minutes > 43200) return invalidField(lifetime, tr("lifetime_must_be_1_to_43200_minutes"));
                for (ObjectiveForm f : objectiveForms.get()) {
                    field = f.target;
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
                    if (list.get().isBlank()) continue;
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
                BoardCodec.encodeRequest(BoardRequest.create(draft()).forSession(session, page));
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
            var audience = new BoardRequest.AudienceDraft(publicAccess.get(), split(allowedPlayers.get()),
                    split(allowedGroups.get()), split(deniedPlayers.get()), progressionGroup.get(),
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
                BoardCodec.encodeRequest(request.forSession(session, page));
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
            unresolved.remove(Minecraft.getInstance().player);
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
                quickIcon.set(icon.get());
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
