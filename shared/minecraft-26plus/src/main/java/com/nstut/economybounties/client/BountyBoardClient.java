package com.nstut.economybounties.client;

import com.nstut.economybounties.board.BoardRequest;
import com.nstut.economybounties.board.BoardCodec;
import com.nstut.economybounties.board.BoardBrowserLayout;
import com.nstut.economybounties.board.BoardScreenKeyPolicy;
import com.nstut.economybounties.board.BoardSnapshot;
import com.nstut.economybounties.network.BountyNetwork;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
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

        private final Signal<String> tab = Signals.of("Orders");
        private final Signal<List<BoardSnapshot.OrderEntry>> orders = Signals.of(List.of());

        private final Signal<String> orderSearch = Signals.of("");
        private final Signal<String> orderScope = Signals.of("All");
        private final Signal<String> orderType = Signals.of("All");
        private final Signal<String> orderStatus = Signals.of("All");
        private final Signal<String> orderSort = Signals.of("Ready");
        private final Signal<String> orderView = Signals.of("Grid");
        private final Signal<Boolean> readyOnly = Signals.of(false);
        private final Computed<List<BoardSnapshot.OrderEntry>> visibleOrders = Signals.computed(() -> {
            String query = orderSearch.get().trim().toLowerCase(Locale.ROOT);
            String scope = orderScope.get(), type = orderType.get(), status = orderStatus.get();
            String sort = orderSort.get();
            boolean onlyReady = readyOnly.get();
            Comparator<BoardSnapshot.OrderEntry> comparer = switch (sort) {
                case "Reward" -> Comparator.comparing(
                        (BoardSnapshot.OrderEntry o) -> moneyValue(o.reward())).reversed();
                case "Time" -> Comparator.comparingLong(BoardSnapshot.OrderEntry::expiresAt);
                case "Item" -> Comparator.comparing(o -> readableItem(o.item()).toLowerCase(Locale.ROOT));
                default -> Comparator.comparingInt((BoardSnapshot.OrderEntry o) -> isReady(o) ? 0 : 1)
                        .thenComparing(Comparator.comparing(
                                (BoardSnapshot.OrderEntry o) -> moneyValue(o.reward())).reversed());
            };
            return orders.get().stream()
                    .filter(o -> scope.equals("All")
                            || scope.equals("Personal") && "PERSONAL".equals(o.scope())
                            || scope.equals("Global") && "SHARED".equals(o.scope()))
                    .filter(o -> type.equals("All") || (type.equals("Special") == isSpecial(o)))
                    .filter(o -> switch (status) {
                        case "Ready" -> isReady(o);
                        case "Available" -> o.canAccept();
                        case "Taken" -> "TAKEN".equals(o.status()) || "CLAIMED".equals(o.status());
                        case "Restocking" -> "RESTOCKING".equals(o.status());
                        default -> true;
                    })
                    .filter(o -> !onlyReady || isReady(o))
                    .filter(o -> query.isEmpty()
                            || (o.title() + " " + o.item() + " " + o.rarity() + " " + o.board())
                                    .toLowerCase(Locale.ROOT).contains(query))
                    .sorted(comparer)
                    .toList();
        });
        private final Signal<String> selectedOrderKey = Signals.of("");
        private final Computed<List<BoardSnapshot.OrderEntry>> selectedOrder = Signals.computed(() -> {
            List<BoardSnapshot.OrderEntry> choices = visibleOrders.get();
            if (choices.isEmpty()) return List.of();
            String selected = selectedOrderKey.get();
            return List.of(choices.stream()
                    .filter(order -> orderKey(order).equals(selected))
                    .findFirst().orElse(choices.get(0)));
        });
        /** Selected styling is part of the item snapshot so VirtualList repaints on selection. */
        private record OrderRow(BoardSnapshot.OrderEntry order, boolean selected) { }
        private final Computed<List<OrderRow>> orderRows = Signals.computed(() -> {
            String selection = selectedOrderKey.get();
            return visibleOrders.get().stream()
                    .map(order -> new OrderRow(order, orderKey(order).equals(selection))).toList();
        });
        private final Signal<List<BoardSnapshot.PoolEntry>> pools = Signals.of(List.of());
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
                Signals.computed(() -> filterBounties(generated.get(), contractSearch.get(),
                        contractStatus.get(), contractSort.get(), false));
        private final Computed<List<BoardSnapshot.BountyEntry>> visiblePosted =
                Signals.computed(() -> filterBounties(posted.get(), postedSearch.get(),
                        postedStatus.get(), postedSort.get(), true));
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
        private int sentAt;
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

        private BountyBoardScreen(BoardSnapshot snapshot) {
            super(Component.literal("Bounty Board"));
            session = snapshot.session();
            apply(snapshot);
        }

        private void send(BoardRequest request) {
            BountyNetwork.sendRequest(request.forSession(session, page));
        }

        private void turn(int direction) {
            page = Math.max(0, Math.min(pages - 1, page + direction));
            send(BoardRequest.refresh());
        }

        private void apply(BoardSnapshot snapshot) {
            if (snapshot == null) return;
            Signals.batch(() -> {
                pools.set(snapshot.pools());
                orders.set(snapshot.orders() == null ? List.of() : snapshot.orders());
                generated.set(java.util.stream.Stream.concat(snapshot.generated().stream(),
                        snapshot.posted().stream().filter(BoardCodec::myPostedJob)).toList());
                page = snapshot.page();
                pages = snapshot.pages();
                pageLabel.set((page + 1) + "/" + pages);
                jobCount.set(snapshot.jobs());
                postCount.set(snapshot.posts());
                offerCount.set(snapshot.available());
                if (submission != null && submission.toString().equals(snapshot.submission())) {
                    posting.set(false);
                    if (snapshot.accepted()) {
                        submission = null;
                        lastDraft = null;
                        tab.set("Posted");
                    }
                }
                posted.set(snapshot.posted());
                if (!snapshot.notice().isBlank()) notice.set(snapshot.notice());
            });
        }

        @Override protected int uiLeft() { return Math.max(6, (width - uiWidth()) / 2); }
        @Override protected int uiTop() { return Math.max(6, (height - uiHeight()) / 2); }
        @Override protected int uiWidth() { return Math.min(660, Math.max(145, width - 12)); }
        @Override protected int uiHeight() { return Math.min(390, Math.max(130, height - 12)); }

        private int sideWidth() { return uiWidth() >= 410 ? 84 : 62; }
        private int mainWidth() { return Math.max(130, uiWidth() - sideWidth() - 26); }
        private int mainHeight() { return Math.max(110, uiHeight() - 21); }
        // An explicit viewport is essential: OpenUI's VStack measures a
        // SignalSwitcher using preferred (intrinsic) height, which is only one
        // VirtualGrid row. Without a height on the switcher *and* its browser
        // row, the outer card stays tall while all content stops halfway down.
        // Allocate only the actual compact header, not an invisible notice row.
        private int contentHeight() { return Math.max(70, mainHeight() - 44); }
        private int orderBrowserHeight() { return Math.max(50, contentHeight() - (mainWidth() < 340 ? 84 : 56)); }
        private int bountyBrowserHeight() { return Math.max(50, contentHeight() - (mainWidth() < 340 ? 57 : 29)); }

        /**
         * UiScreen has no inventory menu, so it does not close on the inventory
         * key by default. Mirror Economy Market's focus/overlay ownership rule:
         * E closes the board only when no text editor or modal owns the key.
         * Escape continues through OpenUI's normal dismiss/close pipeline.
         */
        @Override
        public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
            boolean inventoryKey = Minecraft.getInstance().options.keyInventory.matches(event);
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

        @Override protected UIComponent buildUI() {
            int side = sideWidth(), contentWidth = mainWidth(), height = mainHeight();
            UIComponent sidebar = Ui.column(
                    Ui.scroll(Ui.column(
                            centeredRow(Ui.icon(new ItemStack(Items.WRITABLE_BOOK)).size(17),
                                    Ui.text("BOUNTIES")).gap(4),
                            Ui.divider(),
                            navButton("Orders", "Orders"),
                            navButton("My Jobs", "Generated"),
                            navButton(uiWidth() >= 410 ? "Player Jobs" : "Posts", "Posted"),
                            navButton("Post Job", "Create")
                    ).gap(5)).flex(),
                    sidebarOverview()
            ).gap(5).width(side).height(height);
            UIComponent main = Ui.column(
                    centeredRow(
                            Ui.component(() -> {
                                String current = tab.get();
                                String heading = switch (current) {
                                    case "Generated" -> "My Accepted Jobs";
                                    case "Posted" -> "Player Bounties";
                                    case "Create" -> "Post a Bounty";
                                    default -> "Available Orders";
                                };
                                return List.of(Ui.node("active-tab-heading", current,
                                        () -> Ui.heading(heading)));
                            }),
                            Ui.spacer(),
                            Ui.button("Refresh", () -> send(BoardRequest.refresh())).small()
                    ).gap(4).height(18),
                    centeredRow(Ui.component(() -> {
                                String message = notice.get();
                                return List.of(Ui.node("notice", message, () ->
                                        Ui.text(message).nowrap().ellipsis(true).tooltip(message)));
                            }).flex(),
                            Ui.button("<", () -> turn(-1)).small(),
                            Ui.text(pageLabel), Ui.button(">", () -> turn(1)).small()
                    ).gap(3).height(16),
                    Ui.switcher(tab)
                            .when("Orders", this::ordersPanel)
                            .when("Generated", this::generatedPanel)
                            .when("Posted", this::postedPanel)
                            .when("Create", this::createPanel)
                            .height(contentHeight())
            ).gap(5).width(contentWidth).height(height);
            return Ui.card(centeredRow(sidebar, main).gap(7))
                    .padding(7).elevated(true).height(uiHeight());
        }

        /** Reactive, narrow, independently scrollable Economy-style navigation. */
        private UIComponent navButton(String caption, String destination) {
            return Ui.component(() -> {
                String selected = tab.get();
                return List.of(Ui.node("nav", destination + selected, () -> {
                    // Text-only navigation: numbered prefixes suggest steps
                    // where none exist and steal space from the actual labels.
                    return Ui.card(Ui.text(caption).nowrap().ellipsis(true))
                            .padding(5).elevated(false)
                            .selected(destination.equals(selected))
                            .onClick(() -> tab.set(destination));
                }));
            }).width(sideWidth() - 7).height(27);
        }

        private UIComponent sidebarOverview() {
            return Ui.component(() -> {
                long available = offerCount.get();
                int jobs = jobCount.get(), community = postCount.get();
                return List.of(Ui.node("sidebar-overview",
                        available + ":" + jobs + ":" + community,
                        () -> Ui.card(Ui.column(
                                centeredRow(Ui.icon(new ItemStack(Items.MAP)).size(16),
                                        Ui.text("Board").nowrap()).gap(3),
                                Ui.divider(),
                                overviewCount("Offers", available),
                                overviewCount("Mine", jobs),
                                overviewCount("Posts", community)
                        ).gap(3)).padding(4).elevated(false)));
            }).height(88).width(sideWidth() - 6);
        }

        private UIComponent overviewCount(String label, long value) {
            return centeredRow(Ui.text(label).nowrap().ellipsis(true).flex(),
                    Ui.badge(Component.literal(String.valueOf(value)),
                            Badge.Variant.NEUTRAL)).gap(3);
        }

        private static java.math.BigDecimal moneyValue(String amount) {
            try { return new java.math.BigDecimal(amount); }
            catch (NumberFormatException error) { return java.math.BigDecimal.ZERO; }
        }
        private static boolean isSpecial(BoardSnapshot.OrderEntry order) {
            String board = order.board().toLowerCase(Locale.ROOT);
            return board.contains("daily") || board.contains("festival") || board.contains("event");
        }
        private static boolean isReady(BoardSnapshot.OrderEntry order) {
            return order.canAccept() && order.inInventory() >= order.quantity();
        }

        private static List<BoardSnapshot.BountyEntry> filterBounties(
                List<BoardSnapshot.BountyEntry> items, String search, String status,
                String sort, boolean postedTab) {
            String query = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
            Comparator<BoardSnapshot.BountyEntry> comparator = switch (sort) {
                case "Reward" -> Comparator.comparing(
                        (BoardSnapshot.BountyEntry b) -> moneyValue(b.reward())).reversed();
                case "Progress" -> Comparator.comparingDouble(
                        (BoardSnapshot.BountyEntry b) -> bountyProgress(b)).reversed();
                default -> Comparator.comparingLong(BoardSnapshot.BountyEntry::expiresAtEpochSecond);
            };
            return items.stream().filter(b -> query.isEmpty()
                    || (b.title() + " " + b.subtitle() + " " + b.description()
                        + " " + b.objectives().stream().map(BoardSnapshot.ObjectiveEntry::target)
                                .reduce("", (a, c) -> a + " " + c))
                            .toLowerCase(Locale.ROOT).contains(query))
                    .filter(b -> switch (status) {
                        case "Active" -> b.status().equals("ACTIVE");
                        case "Claimable" -> b.canClaim();
                        case "Completed" -> b.status().equals("COMPLETED");
                        case "Expired" -> b.status().equals("EXPIRED");
                        case "Open" -> b.status().equals("OPEN") || b.status().equals("OFFERED");
                        case "Mine" -> postedTab && b.ownedByPlayer();
                        default -> true;
                    })
                    .sorted(comparator).toList();
        }

        private static double bountyProgress(BoardSnapshot.BountyEntry b) {
            double need = 0, made = 0;
            for (BoardSnapshot.ObjectiveEntry objective : b.objectives()) {
                need += objective.targetAmount();
                made += Math.min(objective.targetAmount(), objective.progress());
            }
            return need <= 0 ? 0 : made / (double) need;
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
                return List.of(Ui.node("orders-browser-layout", mode,
                        () -> orderBrowser(mode, panelHeight)));
            }).height(panelHeight).fillWidth();

            if (mainWidth() < 340) {
                int half = (mainWidth() - 6) / 2;
                return Ui.column(
                        centeredRow(Ui.textField(orderSearch).placeholder("Search").flex(), viewToggle(orderView)).gap(3).height(24),
                        centeredRow(Ui.select(orderScope).option("All", "All").option("Personal", "Personal")
                                .option("Global", "Global").width(half),
                                Ui.select(orderType).option("All types", "All").option("Normal","Normal")
                                .option("Special","Special").width(half)).gap(3).height(24),
                        centeredRow(Ui.select(orderStatus).option("All","All").option("Ready","Ready")
                                .option("Available","Available").option("Taken","Taken")
                                .option("Restocking","Restocking").width(half),
                                Ui.select(orderSort).option("Ready first","Ready").option("Reward","Reward")
                                .option("Soonest","Time").option("Item","Item").width(half)).gap(3).height(24),
                        body).gap(4).height(contentHeight());
            }
            return Ui.column(
                    centeredRow(
                            Ui.textField(orderSearch).placeholder("Search item or order...")
                                    .width(Math.max(80, mainWidth() - 206)),
                            Ui.select(orderScope).option("All scopes", "All").option("Personal", "Personal")
                                    .option("Global", "Global").width(92),
                            Ui.select(orderType).option("All types", "All").option("Normal", "Normal")
                                    .option("Special", "Special").width(92)
                    ).gap(4).height(24),
                    centeredRow(
                            Ui.select(orderStatus).option("Any status", "All").option("Ready", "Ready")
                                    .option("Available", "Available").option("Taken", "Taken")
                                    .option("Restocking", "Restocking").width(106),
                            Ui.select(orderSort).option("Ready first", "Ready").option("Reward", "Reward")
                                    .option("Soonest", "Time").option("Item A-Z", "Item").width(106),
                            Ui.switcher(readyOnly)
                                    .when(true, () -> Ui.button("Ready ✓",
                                            () -> readyOnly.set(false)).primary().small())
                                    .when(false, () -> Ui.button("Ready",
                                            () -> readyOnly.set(true)).small()),
                            viewToggle(orderView)
                    ).gap(3).height(24),
                    body
            ).gap(4).height(contentHeight());
        }

        private UIComponent orderBrowser(String mode, int panelHeight) {
            int availableWidth = Math.max(145, mainWidth() - 10);
            boolean grid = "Grid".equals(mode);
            int browserWidth = BoardBrowserLayout.browserWidth(availableWidth, grid);
            int detailWidth = Math.max(82, availableWidth - browserWidth - 6);

            UIComponent browser = grid
                    ? Ui.virtualGrid(orderRows, this::orderGridCard)
                            .key(row -> orderKey(row.order()))
                            .minCellWidth(BoardBrowserLayout.gridCellMinWidth(browserWidth))
                            .cellHeight(72).gap(4)
                            .height(panelHeight).width(browserWidth)
                    : Ui.list(orderRows, this::orderListRow)
                            .key(row -> orderKey(row.order()))
                            .itemHeight(39).gap(4)
                            .height(panelHeight).width(browserWidth);

            UIComponent details = Ui.component(() -> {
                List<BoardSnapshot.OrderEntry> selection = selectedOrder.get();
                if (selection.isEmpty()) return List.of(Ui.node("orders-empty", "empty",
                        () -> Ui.card(Ui.column(
                                Ui.heading("No matching orders"),
                                Ui.text("Adjust your search or filters.")
                        ).gap(6)).padding(7).height(panelHeight)));
                BoardSnapshot.OrderEntry order = selection.get(0);
                return List.of(Ui.node("order-detail", orderKey(order) + "@" + order.hashCode(),
                        () -> orderDetails(order, panelHeight)));
            }).width(detailWidth).height(panelHeight);

            UIComponent browserPane = Ui.card(browser).padding(2)
                    .width(browserWidth).height(panelHeight);
            return mainWidth() >= 215
                    ? centeredRow(browserPane, details).gap(6).height(panelHeight)
                    : Ui.scroll(Ui.column(browserPane.height(93), details.height(160)).gap(5))
                            .height(panelHeight);
        }

        /** Genuine compact grid tile. Expanded text/actions stay in details. */
        private UIComponent orderGridCard(OrderRow row) {
            BoardSnapshot.OrderEntry o = row.order();
            double ratio = o.quantity() <= 0 ? 0
                    : Math.min(1.0, o.inInventory() / (double) o.quantity());
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(o.item()),
                            Ui.text(o.quantity() + " " + readableItem(o.item()))
                                    .nowrap().ellipsis(true).flex()).gap(3),
                    centeredRow(Ui.heading("$" + o.reward()).nowrap().ellipsis(true),
                            Ui.spacer(),
                            Ui.text(compactRarity(o.rarity())).nowrap().ellipsis(true)).gap(2),
                    centeredRow(Ui.text(compactScope(o.scope()) + (isSpecial(o) ? " ★" : ""))
                                    .nowrap().ellipsis(true),
                            Ui.spacer(),
                            Ui.text(o.inInventory() + "/" + o.quantity())
                                    .nowrap().ellipsis(true)).gap(2),
                    Ui.progress(Signals.of(ratio)).height(5),
                    Ui.text(Signals.computed(() -> { clock.get(); return shortOrderTime(o); })).nowrap().ellipsis(true)
            ).gap(2)).padding(3).selected(row.selected()).elevated(false)
                    .onClick(() -> selectedOrderKey.set(orderKey(o)));
        }

        private UIComponent orderListRow(OrderRow row) {
            BoardSnapshot.OrderEntry o = row.order();
            return Ui.card(centeredRow(OrderItemIcons.icon(o.item()),
                    Ui.column(
                            Ui.text(o.quantity() + " " + readableItem(o.item())).nowrap().ellipsis(true),
                            Ui.text("$" + o.reward() + " | " + compactScope(o.scope())
                                    + (isSpecial(o) ? " ★" : "")).nowrap().ellipsis(true)
                    ).gap(3).flex()
            ).gap(5)).padding(4).selected(row.selected()).elevated(false)
                    .onClick(() -> selectedOrderKey.set(orderKey(o)));
        }

        private static String orderKey(BoardSnapshot.OrderEntry order) {
            return order.board() + "#" + order.slot();
        }

        private static String compactScope(String value) {
            return "SHARED".equals(value) ? "Global" : "Personal";
        }

        private static String compactRarity(String rarity) {
            return rarity == null || rarity.isBlank() ? "Standard" : rarity;
        }

        private static String shortStatus(String status) {
            return switch (status) {
                case "TAKEN" -> "Accepted";
                case "CLAIMED" -> "Taken";
                case "RESTOCKING" -> "Restocking";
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

        private static String shortOrderTime(BoardSnapshot.OrderEntry order) {
            if (!order.canAccept()) return shortStatus(order.status());
            long seconds = Math.max(0, order.expiresAt() - Instant.now().getEpochSecond());
            return formatTime(seconds);
        }

        private UIComponent orderDetails(BoardSnapshot.OrderEntry order, int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(centeredRow(
                    OrderItemIcons.icon(order.item()).size(25),
                    Ui.column(
                            Ui.heading(order.title()).nowrap().ellipsis(true),
                            Ui.text(readableItem(order.item())).nowrap().ellipsis(true)
                    ).gap(3).flex()
            ).gap(6));
            content.add(Ui.text(compactScope(order.scope()) + " · "
                    + compactRarity(order.rarity()) + (isSpecial(order) ? " ★ Special" : ""))
                    .nowrap().ellipsis(true));
            if (order.canAccept()) {
                content.add(Ui.divider());
                content.add(centeredRow(
                        OrderItemIcons.icon(order.item()),
                        Ui.heading("Need " + order.quantity()),
                        Ui.spacer(),
                        Ui.badge(Component.literal(order.inInventory() + "/" + order.quantity()),
                                isReady(order) ? Badge.Variant.SUCCESS : Badge.Variant.NEUTRAL)
                ).gap(3));
                double ratio = order.quantity() <= 0 ? 0
                        : Math.max(0, Math.min(1, order.inInventory() / (double) order.quantity()));
                content.add(Ui.progress(Signals.of(ratio)).height(7).fillWidth());
                content.add(Ui.text(isReady(order) ? "Ready to deliver"
                        : "Missing " + Math.max(0, order.quantity() - order.inInventory()) + " items"));
            } else {
                content.add(Ui.text(shortStatus(order.status())));
            }
            content.add(Ui.divider());
            content.add(centeredRow(Ui.icon("$", 0x5BE0BC),
                    Ui.heading("$" + order.reward()), Ui.spacer()).gap(4));
            content.add(Ui.text(Signals.computed(() -> { clock.get(); return orderTime(order); })));
            if (order.canAccept()) content.add(Ui.text(switch (order.timer()) {
                case "ACCEPT" -> "Delivery clock begins on acceptance";
                case "OFFER" -> "Rush deadline already active";
                default -> "No delivery deadline";
            }));

            List<UIComponent> actions = new ArrayList<>();
            if (order.canAccept()) {
                if (isReady(order)) actions.add(Ui.button("Deliver", () ->
                        send(BoardRequest.order(
                                BoardRequest.Action.FULFILL_ORDER, order.board(), order.slot(),
                                order.offerId()))).success().small());
                actions.add(Ui.button("Accept", () -> send(BoardRequest.order(
                        BoardRequest.Action.ACCEPT_ORDER, order.board(), order.slot(), order.offerId())))
                        .primary().small());
                if (order.canDiscard()) actions.add(Ui.button("Discard", () ->
                        send(BoardRequest.order(
                                BoardRequest.Action.DISCARD_ORDER, order.board(), order.slot(),
                                order.offerId()))).ghost().small());
            } else if ("TAKEN".equals(order.status())) {
                actions.add(Ui.button("My Jobs", () -> tab.set("Generated")).primary().small());
            }
            UIComponent footer = actions.isEmpty() ? Ui.text("Auto-restocking")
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

        private static String orderTime(BoardSnapshot.OrderEntry order) {
            long remaining = order.expiresAt() - Instant.now().getEpochSecond();
            if ("TAKEN".equals(order.status())) {
                return "Accepted. Finish and claim it under My Jobs.";
            }
            if ("CLAIMED".equals(order.status())) {
                return "Another player is fulfilling this order.";
            }
            if ("RESTOCKING".equals(order.status())) {
                long restock = Math.max(0, order.restocksAt() - Instant.now().getEpochSecond());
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
            // A bounded server refresh keeps time windows and restocks current
            // without a per-frame packet or a client-side claim decision.
            clock.set(Instant.now().getEpochSecond());
            if (posting.get() && refreshTicks - sentAt > 200) {
                posting.set(false);
                notice.set("No reply. Retry the same draft to check payment.");
            }
            if (++refreshTicks % 400 == 0) {
                send(BoardRequest.refresh());
            }
        }

        /** Accepted system orders only; players cannot mint new system offers. */
        private UIComponent generatedPanel() {
            int panelHeight = bountyBrowserHeight();
            return Ui.column(
                    bountyToolbar(false),
                    bountyBrowser(visibleContracts, contractRows,
                            contractSelection, contractView, panelHeight, false)
            ).gap(5).height(contentHeight());
        }

        private UIComponent postedPanel() {
            int panelHeight = bountyBrowserHeight();
            return Ui.column(
                    bountyToolbar(true),
                    bountyBrowser(visiblePosted, postedRows,
                            postedSelection, postedView, panelHeight, true)
            ).gap(5).height(contentHeight());
        }

        private UIComponent bountyToolbar(boolean postedTab) {
            Signal<String> search = postedTab ? postedSearch : contractSearch;
            Signal<String> status = postedTab ? postedStatus : contractStatus;
            Signal<String> sort = postedTab ? postedSort : contractSort;
            Signal<String> view = postedTab ? postedView : contractView;
            UIComponent statusFilter = postedTab
                    ? Ui.select(status).option("All", "All").option("Open", "Open")
                            .option("Active", "Active").option("Completed", "Completed")
                            .option("Expired", "Expired").option("Mine", "Mine").width(75)
                    : Ui.select(status).option("All", "All").option("Active", "Active")
                            .option("Claimable", "Claimable").option("Completed", "Completed")
                            .option("Expired", "Expired").width(75);
            if (mainWidth() < 340) {
                return Ui.column(centeredRow(Ui.textField(search).placeholder("Search").flex(), viewToggle(view))
                                .gap(3).height(24),
                        centeredRow(statusFilter, Ui.select(sort).option("Expiry", "Expiry")
                                .option("Reward","Reward").option("Progress","Progress").flex()).gap(3).height(24)
                ).gap(4).height(52);
            }
            return centeredRow(
                    Ui.textField(search).placeholder(postedTab
                            ? "Search player bounties..." : "Search accepted jobs...")
                            .width(Math.max(87, mainWidth() - 268)),
                    statusFilter,
                    Ui.select(sort).option("Expiry", "Expiry").option("Reward", "Reward")
                            .option("Progress", "Progress").width(70),
                    viewToggle(view),
                    postedTab ? Ui.button("+", () -> tab.set("Create")).primary().small() : Ui.spacer()
            ).gap(4).height(24);
        }

        private UIComponent viewToggle(Signal<String> view) {
            return Ui.switcher(view)
                    .when("Grid", () -> centeredRow(
                            Ui.button("Grid", () -> view.set("Grid")).primary().small(),
                            Ui.button("List", () -> view.set("List")).small()
                    ).gap(2))
                    .when("List", () -> centeredRow(
                            Ui.button("Grid", () -> view.set("Grid")).small(),
                            Ui.button("List", () -> view.set("List")).primary().small()
                    ).gap(2));
        }

        private UIComponent bountyBrowser(
                Computed<List<BoardSnapshot.BountyEntry>> filtered,
                Computed<List<BountyRow>> rows,
                Signal<String> selectedId, Signal<String> view,
                int height, boolean postedTab) {
            int availableWidth = Math.max(142, mainWidth() - 8);
            int browserWidth = Math.max(82, (availableWidth * 51) / 100);
            int detailWidth = Math.max(85, availableWidth - browserWidth - 6);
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
                if (filteredItems.isEmpty()) return List.of(Ui.node("bounty-empty", "empty",
                        () -> Ui.card(Ui.column(
                                Ui.heading(postedTab ? "No player bounties" : "No accepted jobs"),
                                Ui.text(postedTab
                                        ? "Players can post bounties here. Use Post Job to create one."
                                        : "Accept an order from Orders to track it here.")
                        ).gap(5)).padding(7).height(height)));
                BoardSnapshot.BountyEntry b = filteredItems.stream()
                        .filter(entry -> entry.id().equals(chosen))
                        .findFirst().orElse(filteredItems.get(0));
                return List.of(Ui.node("bounty-detail", b.id() + ":" + b.hashCode(),
                        () -> bountyDetailPanel(b, height)));
            }).height(height).width(detailWidth);
            return mainWidth() >= 215
                    ? centeredRow(Ui.card(browse).padding(2).width(browserWidth).height(height),
                            detail).gap(6).height(height)
                    : Ui.scroll(Ui.column(browse.height(98), detail.height(160)).gap(5))
                            .height(height);
        }

        private UIComponent bountyGridCard(BountyRow row) {
            BoardSnapshot.BountyEntry b = row.bounty();
            return Ui.card(Ui.column(
                    centeredRow(OrderItemIcons.icon(bountyIcon(b)),
                            Ui.text(b.title()).nowrap().ellipsis(true).flex()).gap(4),
                    Ui.heading("$" + b.reward()).nowrap().ellipsis(true),
                    centeredRow(
                            Ui.text(b.status()).nowrap().ellipsis(true),
                            Ui.spacer(),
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
                            Ui.text(b.title()).nowrap().ellipsis(true),
                            Ui.text("$" + b.reward() + "  " + b.status())
                                    .nowrap().ellipsis(true)
                    ).gap(4).flex()
            ).gap(5)).padding(4).elevated(false).selected(row.selected())
                    .onClick(() -> selectBounty(b));
        }

        private void selectBounty(BoardSnapshot.BountyEntry bounty) {
            if ("Posted".equals(tab.get())) postedSelection.set(bounty.id());
            else contractSelection.set(bounty.id());
        }

        private UIComponent bountyDetailPanel(BoardSnapshot.BountyEntry bounty, int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(centeredRow(
                    OrderItemIcons.icon(bountyIcon(bounty)).size(25),
                    Ui.column(
                            Ui.heading(bounty.title()).nowrap().ellipsis(true),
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
            if (!bounty.subtitle().isBlank()) content.add(
                    Ui.text(bounty.subtitle()).nowrap().ellipsis(true).tooltip(bounty.subtitle()));
            if (!bounty.description().isBlank()) content.add(
                    Ui.text(bounty.description()).nowrap().ellipsis(true)
                            .tooltip(bounty.description()));
            content.add(Ui.divider());
            content.add(centeredRow(Ui.icon(new ItemStack(Items.CHEST)).size(18),
                    Ui.heading("Objectives"), Ui.spacer(),
                    Ui.badge(Component.literal(String.valueOf(bounty.objectives().size())),
                            Badge.Variant.NEUTRAL)).gap(4));
            for (BoardSnapshot.ObjectiveEntry objective : bounty.objectives()) {
                List<UIComponent> pieces = new ArrayList<>();
                pieces.add(centeredRow(
                        objective.type().contains("kill_entity")
                                ? Ui.icon("☠", 0xE0B3A0)
                                : OrderItemIcons.icon(objective.target()),
                        Ui.text(objectiveLabel(objective.type()) + " " + readableItem(objective.target()) + " "
                                + objective.progress() + "/" + objective.targetAmount()).flex()
                ).gap(5));
                if (objective.type().endsWith(":deliver_fluid"))
                    pieces.add(Ui.text("Bring " + objective.targetAmount() / 1000
                            + " full buckets. Empty buckets are returned."));
                double ratio = objective.targetAmount() <= 0 ? 0
                        : Math.max(0, Math.min(1, objective.progress() /
                                (double) objective.targetAmount()));
                pieces.add(Ui.progress(Signals.of(ratio)).height(6));
                if (objective.deliverable() && bounty.objectives().size() > 1) {
                    pieces.add(Ui.button("Deliver this", () -> deliverObjective(bounty, objective))
                            .success().small());
                }
                content.add(Ui.card(Ui.column(pieces.toArray(UIComponent[]::new))
                        .gap(3)).padding(5));
            }
            content.add(Ui.divider());
            content.add(centeredRow(
                    Ui.icon("$", 0x5BE0BC), Ui.heading("$" + bounty.reward()),
                    Ui.spacer(), Ui.icon(new ItemStack(Items.CLOCK)).size(16),
                    Ui.text(Signals.computed(() -> { clock.get(); return countdown(bounty.expiresAtEpochSecond()); })).nowrap().ellipsis(true)
            ).gap(4));
            List<UIComponent> actions = new ArrayList<>();
            if (bounty.objectives().size() == 1 && bounty.objectives().get(0).deliverable()) {
                BoardSnapshot.ObjectiveEntry objective = bounty.objectives().get(0);
                actions.add(Ui.button("Deliver", () -> deliverObjective(bounty, objective))
                        .success().small());
            }
            if (bounty.canAccept()) actions.add(Ui.button("Accept", () ->
                    sendBountyAction(bounty, true, false, false)).primary().small());
            if (bounty.canClaim()) actions.add(Ui.button("Claim", () ->
                    sendBountyAction(bounty, false, false, true)).success().small());
            if (bounty.canCancel()) actions.add(Ui.button("Cancel", () ->
                    sendBountyAction(bounty, false, true, false)).danger().small());
            UIComponent footer = actions.isEmpty() ? Ui.text("No actions available")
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

        private static String countdown(long epochSeconds) {
            return formatTime(Math.max(0, epochSeconds - Instant.now().getEpochSecond()));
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

        /** The whole builder scrolls; there is no fixed-height objective-list hole. */
        private UIComponent createPanel() {
            int panelHeight = contentHeight();
            int availableWidth = Math.max(145, mainWidth() - 8);
            int editorWidth = BoardBrowserLayout.editorWidth(availableWidth);
            int previewWidth = availableWidth < 335 ? availableWidth : availableWidth - editorWidth - 6;
            int inputWidth = Math.max(74, editorWidth - 22);
            List<UIComponent> editor = new ArrayList<>();
            editor.add(centeredRow(Ui.icon(new ItemStack(Items.WRITABLE_BOOK)).size(20),
                    Ui.heading("Job details")).gap(5));
            editor.add(centeredRow(Ui.icon(new ItemStack(Items.NAME_TAG)).size(17),
                    Ui.textField(title).placeholder("Job title")
                            .maxLength(BoardRequest.MAX_TITLE_CHARS)
                            .width(Math.max(55, inputWidth - 21))).gap(4));
            editor.add(centeredRow(Ui.icon(new ItemStack(Items.PAPER)).size(17),
                    Ui.textField(description).placeholder("Optional details")
                            .maxLength(BoardRequest.MAX_DESCRIPTION_CHARS)
                            .width(Math.max(55, inputWidth - 21))).gap(4));
            editor.add(jobIconPicker(inputWidth));
            editor.add(centeredRow(
                    compactNumericCard(new ItemStack(Items.EMERALD), "Reward $",
                            reward, Math.max(48, inputWidth / 2 - 15)),
                    compactNumericCard(new ItemStack(Items.CLOCK), "Lifetime",
                            lifetime, Math.max(48, inputWidth / 2 - 15))
            ).gap(5));
            editor.add(Ui.divider());
            editor.add(centeredRow(
                    Ui.icon(new ItemStack(Items.CHEST)).size(18),
                    Ui.heading("Objectives"),
                    Ui.spacer(), Ui.button("+ Add", this::addObjectiveForm).small()
            ).gap(4));
            editor.add(Ui.component(() -> {
                List<ObjectiveForm> forms = objectiveForms.get();
                return List.of(Ui.node("objective-builder",
                        Integer.toString(System.identityHashCode(forms)),
                        () -> Ui.column(forms.stream().map(this::objectiveRow)
                                .toArray(UIComponent[]::new)).gap(4)));
            }));
            editor.add(Ui.divider());
            editor.add(centeredRow(
                    Ui.component(() -> {
                        boolean publicJob = publicAccess.get();
                        return List.of(Ui.node("audience-chip", String.valueOf(publicJob),
                                () -> Ui.badge(Component.literal(publicJob ? "PUBLIC" : "RESTRICTED"),
                                        publicJob ? Badge.Variant.SUCCESS : Badge.Variant.WARNING)));
                    }),
                    Ui.spacer(),
                    Ui.switcher(advancedCreate)
                            .when(true, () -> Ui.button("Hide rules",
                                    () -> advancedCreate.set(false)).small())
                            .when(false, () -> Ui.button("Access rules",
                                    () -> advancedCreate.set(true)).small())
            ).gap(4));
            editor.add(Ui.component(() -> {
                boolean expanded = advancedCreate.get();
                return List.of(Ui.node("advanced-create", String.valueOf(expanded), () ->
                        expanded ? advancedAudienceForm(inputWidth) : Ui.spacer().height(1)));
            }));
            UIComponent formPanel = Ui.card(
                    Ui.scroll(Ui.column(editor.toArray(UIComponent[]::new)).gap(5))
                            .height(Math.max(64, panelHeight - 8))
            ).padding(4).height(panelHeight).width(editorWidth);
            UIComponent preview = Ui.component(() -> {
                String name = title.get(), desc = description.get(), item = icon.get(),
                        payment = reward.get(), minutes = lifetime.get();
                boolean isPublic = publicAccess.get();
                List<ObjectiveForm> objectives = objectiveForms.get();
                StringBuilder key = new StringBuilder(name).append('|').append(desc).append('|')
                        .append(item).append('|').append(payment).append('|').append(minutes)
                        .append('|').append(isPublic);
                for (ObjectiveForm objective : objectives) key.append('|')
                        .append(objective.type.get()).append(':').append(objective.target.get())
                        .append(':').append(objective.amount.get());
                return List.of(Ui.node("create-preview", key.toString(),
                        () -> createPreview(panelHeight)));
            }).height(panelHeight).width(previewWidth);
            return availableWidth >= 335
                    ? centeredRow(formPanel, preview).gap(6).height(panelHeight)
                    : Ui.scroll(Ui.column(formPanel.height(170), preview.height(150)).gap(5))
                            .height(panelHeight);
        }

        private UIComponent compactNumericCard(ItemStack sprite, String label,
                                               Signal<String> field, int width) {
            return Ui.card(Ui.column(
                    centeredRow(Ui.icon(sprite).size(16),
                            Ui.text(label).nowrap().ellipsis(true)).gap(3),
                    Ui.textField(field).maxLength(BoardRequest.MAX_REWARD_CHARS).numeric().width(width)
            ).gap(4)).padding(4);
        }

        private UIComponent jobIconPicker(int width) {
            return Ui.column(
                    centeredRow(
                            Ui.icon(new ItemStack(Items.ITEM_FRAME)).size(16),
                            Ui.text("Job icon"), Ui.spacer(),
                            Ui.button("Held", () -> useHeldItem(icon, quickIcon)).small()
                                    .tooltip("Use the item in your main hand"),
                            Ui.button("ID", () -> customIconEditor.set(!customIconEditor.get()))
                                    .ghost().small().tooltip("Enter a custom item ID")
                    ).gap(3),
                    centeredRow(
                            Ui.component(() -> {
                                String target = icon.get();
                                return List.of(Ui.node("draft-icon", target,
                                        () -> OrderItemIcons.icon(target).size(22)));
                            }).width(23).height(23),
                            Ui.select(quickIcon)
                                    .option("Pick icon...", "")
                                    .option(Component.literal("Iron Ingot"), "minecraft:iron_ingot",
                                            OrderItemIcons.icon("minecraft:iron_ingot"))
                                    .option(Component.literal("Oak Log"), "minecraft:oak_log",
                                            OrderItemIcons.icon("minecraft:oak_log"))
                                    .option(Component.literal("Paper"), "minecraft:paper",
                                            OrderItemIcons.icon("minecraft:paper"))
                                    .option(Component.literal("Emerald"), "minecraft:emerald",
                                            OrderItemIcons.icon("minecraft:emerald"))
                                    .onChange(chosen -> { if (!chosen.isBlank()) icon.set(chosen); })
                                    .width(Math.max(75, width - 31))
                    ).gap(4),
                    Ui.switcher(customIconEditor)
                            .when(true, () -> Ui.textField(icon).maxLength(BoardRequest.MAX_IDENTIFIER_CHARS)
                                    .placeholder("minecraft:item_name").width(width))
                            .when(false, () -> Ui.spacer().height(1))
            ).gap(3);
        }

        /** Compact live card: visual hierarchy instead of raw ID paragraphs. */
        private UIComponent createPreview(int height) {
            List<UIComponent> content = new ArrayList<>();
            content.add(centeredRow(
                    Ui.icon(new ItemStack(Items.BOOK)).size(17),
                    Ui.heading("Job preview")
            ).gap(5));
            content.add(Ui.card(Ui.column(
                    centeredRow(
                            OrderItemIcons.icon(icon.get()).size(29),
                            Ui.heading(title.get().isBlank() ? "Untitled job" : title.get())
                                    .nowrap().ellipsis(true).flex()
                    ).gap(6),
                    centeredRow(
                            Ui.badge(Component.literal(publicAccess.get() ? "Public" : "Restricted"),
                                    publicAccess.get() ? Badge.Variant.SUCCESS : Badge.Variant.WARNING),
                            Ui.badge(Component.literal("Player job"), Badge.Variant.NEUTRAL)
                    ).gap(4),
                    description.get().isBlank() ? Ui.spacer().height(1)
                            : Ui.text(description.get())
            ).gap(5)).padding(5));
            content.add(centeredRow(
                    Ui.card(Ui.column(
                            centeredRow(Ui.icon("$", 0x5BE0BC),
                                    Ui.text("Reward")).gap(4),
                            Ui.heading("$" + reward.get()).nowrap().ellipsis(true)
                    ).gap(3)).padding(4),
                    Ui.card(Ui.column(
                            centeredRow(Ui.icon(new ItemStack(Items.CLOCK)).size(16),
                                    Ui.text("Expires")).gap(4),
                            Ui.heading(friendlyLifetime(lifetime.get()))
                                    .nowrap().ellipsis(true)
                    ).gap(3)).padding(4)
            ).gap(4));
            content.add(centeredRow(
                    Ui.icon(new ItemStack(Items.CHEST)).size(18),
                    Ui.heading("Objectives"), Ui.spacer(),
                    Ui.badge(Component.literal(String.valueOf(objectiveForms.get().size())),
                            Badge.Variant.NEUTRAL)
            ).gap(4));
            for (ObjectiveForm objective : objectiveForms.get()) {
                String type = objective.type.get(), target = objective.target.get();
                content.add(Ui.card(Ui.column(
                        centeredRow(objectiveIcon(type, target),
                                Ui.text(objectiveLabel(type)).nowrap().ellipsis(true).flex()
                        ).gap(4),
                        Ui.text(objective.amount.get() + " x " + readableItem(target))
                                .nowrap().ellipsis(true)
                ).gap(3)).padding(5));
            }
            return Ui.card(Ui.column(
                    Ui.scroll(Ui.column(content.toArray(UIComponent[]::new)).gap(5)).flex(),
                    Ui.divider(),
                    centeredRow(
                            Ui.icon(new ItemStack(Items.EMERALD)).size(16)
                                    .tooltip("The server reserves your Economy reward when you post"),
                            Ui.spacer(),
                            Ui.button("Check", this::validateCreateDraft).small()
                                    .tooltip("Check required fields"),
                            Ui.switcher(posting)
                                    .when(true, () -> Ui.text("Waiting..."))
                                    .when(false, () -> Ui.button("Post", this::submitCreate).primary().small()
                                            .tooltip("Post and fund this bounty"))
                    ).gap(4).justify(Justification.END)
            ).gap(4)).padding(4).height(height);
        }

        private static String friendlyLifetime(String value) {
            long minutes = parseLong(value, 0);
            if (minutes <= 0) return "Set time";
            if (minutes % 1440 == 0) return (minutes / 1440) + "d";
            if (minutes >= 60) return (minutes / 60) + "h " + (minutes % 60) + "m";
            return minutes + "m";
        }

        private static String objectiveLabel(String type) {
            if (type == null) return "Objective";
            return switch (type.substring(type.indexOf(':') + 1)) {
                case "deliver_item" -> "Deliver items";
                case "deliver_fluid" -> "Fluid mB (1000/bucket)";
                case "kill_entity" -> "Defeat mobs";
                case "craft_item" -> "Craft items";
                case "mine_block" -> "Mine blocks";
                case "visit_location" -> "Visit dimension";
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

        private void useHeldItem(Signal<String> target, Signal<String> quickPick) {
            var player = Minecraft.getInstance().player;
            if (player == null || player.getMainHandItem().isEmpty()) {
                notice.set("Hold an item first");
                return;
            }
            target.set(BuiltInRegistries.ITEM.getKey(
                    player.getMainHandItem().getItem()).toString());
            quickPick.set("");
        }

        private UIComponent advancedAudienceForm(int width) {
            return Ui.column(
                    Ui.checkbox("Public", publicAccess),
                    verticalField("Allowed players (names/UUID)", allowedPlayers, width),
                    verticalField("Allowed groups", allowedGroups, width),
                    verticalField("Denied players", deniedPlayers, width),
                    verticalField("Progression group", progressionGroup, width),
                    centeredRow(
                            verticalField("Min lvl", minLevel, Math.max(44, width / 2 - 4)),
                            verticalField("Max lvl", maxLevel, Math.max(44, width / 2 - 4))
                    ).gap(3)
            ).gap(5);
        }

        private UIComponent verticalField(String label, Signal<String> value, int width) {
            return Ui.column(Ui.text(label).nowrap().ellipsis(true),
                    Ui.textField(value).maxLength(value == progressionGroup ? BoardRequest.MAX_IDENTIFIER_CHARS
                            : value == minLevel || value == maxLevel ? 10 : 16384).width(width)).gap(3);
        }

        /**
         * Each task is one natural-height card. Presets and held items cover
         * ordinary gameplay; Custom ID remains available for modded assets.
         */
        private UIComponent objectiveRow(ObjectiveForm form) {
            int editorWidth = BoardBrowserLayout.editorWidth(Math.max(145, mainWidth() - 8));
            int rowWidth = Math.max(80, editorWidth - 32);
            return Ui.card(Ui.column(
                    centeredRow(
                            Ui.component(() -> {
                                String type = form.type.get(), target = form.target.get();
                                return List.of(Ui.node("objective-summary", type + "/" + target,
                                        () -> centeredRow(
                                                objectiveIcon(type, target),
                                                Ui.text(readableItem(target)).nowrap()
                                                        .ellipsis(true).flex()
                                        ).gap(4)));
                            }).flex(),
                            Ui.textField(form.amount).maxLength(19).numeric().placeholder("#")
                                    .width(36).tooltip("Required quantity"),
                            Ui.button("x", () -> removeObjectiveForm(form)).danger().small()
                                    .tooltip("Remove this objective")
                    ).gap(3),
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
                                        form.quickPick.set("");
                                    }).width(Math.max(88, rowWidth - 30)),
                            Ui.button("ID", () -> form.customTarget.set(!form.customTarget.get()))
                                    .ghost().small().tooltip("Edit custom target ID")
                    ).gap(3),
                    centeredRow(
                            Ui.component(() -> {
                                String type = form.type.get();
                                return List.of(Ui.node("objective-options", type,
                                        () -> quickObjectivePicker(form, type,
                                                Math.max(86, rowWidth - 54))));
                            }).flex(),
                            Ui.component(() -> {
                                String type = form.type.get();
                                boolean held = type.endsWith(":deliver_item")
                                        || type.endsWith(":craft_item");
                                return List.of(Ui.node("held-selector", type, () ->
                                        held ? Ui.button("Held", () ->
                                                useHeldItem(form.target, form.quickPick))
                                                .small().tooltip("Use the item in your hand")
                                                : Ui.spacer().height(1)));
                            })
                    ).gap(3),
                    Ui.component(() -> {
                        boolean custom = form.customTarget.get();
                        return List.of(Ui.node("custom-target", String.valueOf(custom),
                                () -> custom ? Ui.textField(form.target).maxLength(BoardRequest.MAX_IDENTIFIER_CHARS)
                                        .placeholder("mod:item_id").width(rowWidth)
                                        .tooltip("Advanced registry ID for this objective")
                                        : Ui.spacer().height(1)));
                    })
            ).gap(3)).padding(4);
        }

        private UIComponent quickObjectivePicker(ObjectiveForm form, String type, int width) {
            var choice = Ui.select(form.quickPick).option("Choose target...", "");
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
            return choice.onChange(selected -> {
                if (!selected.isBlank()) form.target.set(selected);
            }).width(width);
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

        private void validateCreateDraft() {
            if (validateDraftFields())
                notice.set("Draft ready. The server will verify reward funding.");
        }

        private boolean validateDraftFields() {
            try {
                BoardCodec.encodeRequest(BoardRequest.create(draft()).forSession(session, page));
                return true;
            } catch (IllegalArgumentException error) {
                notice.set(error.getMessage());
                return false;
            }
        }

        private void addObjectiveForm() {
            List<ObjectiveForm> current = objectiveForms.get();
            if (current.size() >= MAX_OBJECTIVES) {
                notice.set("A posted bounty can have at most " + MAX_OBJECTIVES + " objectives");
                return;
            }
            List<ObjectiveForm> next = new ArrayList<>(current);
            next.add(new ObjectiveForm("economy_bounties:deliver_item", "minecraft:paper", "1"));
            objectiveForms.set(List.copyOf(next));
        }

        private void removeObjectiveForm(ObjectiveForm form) {
            List<ObjectiveForm> current = objectiveForms.get();
            if (current.size() <= 1) {
                notice.set("A posted bounty needs at least one objective");
                return;
            }
            List<ObjectiveForm> next = new ArrayList<>(current);
            next.remove(form);
            objectiveForms.set(List.copyOf(next));
        }

        /**
         * Center the cross-axis of every board row. OpenUI rows default to STRETCH:
         * text labels otherwise render at the top of a taller input or button.
         */
        private static HStack centeredRow(UIComponent... children) {
            return Ui.row(children).align(Alignment.CENTER);
        }

        private UIComponent field(String label, Signal<String> value, int width) {
            return centeredRow(Ui.text(label + ':'), Ui.textField(value).maxLength(value == progressionGroup ? BoardRequest.MAX_IDENTIFIER_CHARS
                            : value == minLevel || value == maxLevel ? 10 : 16384).width(width)).gap(5);
        }

        private BoardRequest.CreateDraft draft() {
            List<BoardRequest.ObjectiveDraft> objectives = new ArrayList<>();
            for (ObjectiveForm form : objectiveForms.get()) {
                addObjective(objectives, form.type.get(), form.target.get(), form.amount.get());
            }
            BoardRequest.AudienceDraft audience = new BoardRequest.AudienceDraft(
                    publicAccess.get(), split(allowedPlayers.get()), split(allowedGroups.get()), split(deniedPlayers.get()),
                    progressionGroup.get(), parseInt(minLevel.get(), -1), parseInt(maxLevel.get(), -1));
            return new BoardRequest.CreateDraft(
                    title.get(), description.get(), icon.get(), reward.get(), parseLong(lifetime.get(), 0), objectives, audience);
        }

        private void submitCreate() {
            if (posting.get() || !validateDraftFields()) return;
            BoardRequest.CreateDraft next = draft();
            if (!next.equals(lastDraft)) {
                submission = java.util.UUID.randomUUID();
                lastDraft = next;
            }
            try {
                var request = BoardRequest.create(next, submission);
                BoardCodec.encodeRequest(request.forSession(session, page));
                send(request);
                posting.set(true);
                sentAt = refreshTicks;
                notice.set("Checking funds...");
            } catch (IllegalArgumentException error) {
                notice.set(error.getMessage());
            }
        }

        private static void addObjective(List<BoardRequest.ObjectiveDraft> output, String type, String target, String amount) {
            if ((type == null || type.isBlank()) && (target == null || target.isBlank()) && (amount == null || amount.isBlank())) return;
            output.add(new BoardRequest.ObjectiveDraft(type, target, parseLong(amount, 0)));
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
            private final Signal<String> quickPick = Signals.of("");
            private final Signal<Boolean> customTarget = Signals.of(false);

            private ObjectiveForm(String type, String target, String amount) {
                this.type = Signals.of(type);
                this.target = Signals.of(target);
                this.amount = Signals.of(amount);
            }
        }
    }
}
