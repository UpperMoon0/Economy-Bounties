# Visual bounty board

Use a placed board to open the menu. The hint follows the bound Use key. The command interface remains available through /bounties help.

* The sidebar shows the personal Economy balance used for bounty payments. Hover the coin to see the exact amount. Each board snapshot updates it, including refreshes and payment responses. An unavailable balance shows a dash.
* Orders show the requested stack, scope, reward, stock and remaining time. The meter compares inventory with demand. Deliver Now consumes eligible items. Accept Later starts a job.
* My Jobs and Player Jobs show the next unfinished task. Delivery progress counts credited items only. Inventory counts come from the most recent server snapshot. Refresh after inventory changes.
* Pin on an active job sends progress changes above the hotbar. One job per player is tracked until unpinned, finished or disconnected. The server verifies ownership and reads progress once a second while pinned.
* Post Job supports a searchable cover and target picker. Select the magnifier row to browse the full list or filter by display name, namespace or ID. Items and crafting share the item registry. Mining uses blocks, defeat uses living entity types, fluid delivery uses sources with buckets and visits use dimensions advertised by the server. The Ender Dragon and armor stands bypass standard kill tracking and are unavailable for player jobs. Registry membership alone cannot guarantee a recipe, spawn or accessible location in a particular world. Held items and custom IDs remain available. Player lists can search online names or accept manual names and UUIDs. Groups can search visible scoreboard teams. Enter server tags manually. Fluid input uses buckets. Each bucket represents 1000 mB. Public posts omit allowlists while retaining denials and level limits. Review shows the amount before reservation.

## Integration checks

Use matching Bounties client and server builds for tracking and stock counts. The rescaled checkbox tick is in OpenUI-MC PR #30 and requires that build until published.

1. Check dark and light themes at minimum GUI width, 480 units and full width. Verify keyboard navigation, filters, paging and empty lists. Try a long job title and group name next to a short one. Watch both ends of each overflowing label scroll into view without moving the status, price or neighboring row. Descriptions should wrap.
2. Check personal and shared orders with insufficient, exact and surplus stock. Compare both views. Cancel a discard confirmation by changing selection.
3. Try partial delivery and a multi-task job. Pin it, close the screen, advance it, then reconnect. Check a second player cannot pin or deliver someone else's job.
4. Edit each objective type, switch between public and restricted, and verify the preview. On an isolated test economy, verify review, interrupted submission, recovery and funding without duplicate charges.
