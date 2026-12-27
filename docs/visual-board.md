# Visual bounty board

Use a placed board to open the menu. The hint follows the bound Use key. The command interface remains available through /bounties help.

* Orders show the requested stack, scope, reward, stock and remaining time. The meter compares inventory with demand. Deliver Now consumes eligible items. Accept Later starts a job.
* My Jobs and Player Jobs show the next unfinished task. Delivery progress counts credited items only. Inventory counts come from the most recent server snapshot. Refresh after inventory changes.
* Pin on an active job sends progress changes above the hotbar. One job per player is tracked until unpinned, finished or disconnected. The server verifies ownership and reads progress once a second while pinned.
* Post Job supports a cover, six task types, target choices, held items and custom IDs. Fluid input uses buckets. Each bucket represents 1000 mB. Public posts omit allowlists while retaining denials and level limits. Review shows the amount before reservation.

## Integration checks

Use matching Bounties client and server builds for tracking and stock counts. The rescaled checkbox tick is in OpenUI-MC PR #30 and requires that build until published.

1. Check dark and light themes at minimum GUI width, 480 units and full width. Verify keyboard navigation, filters, paging and empty lists. Try a long job title and group name next to a short one. Watch both ends of each overflowing label scroll into view without moving the status, price or neighboring row. Descriptions should wrap.
2. Check personal and shared orders with insufficient, exact and surplus stock. Compare both views. Cancel a discard confirmation by changing selection.
3. Try partial delivery and a multi-task job. Pin it, close the screen, advance it, then reconnect. Check a second player cannot pin or deliver someone else's job.
4. Edit each objective type, switch between public and restricted, and verify the preview. On an isolated test economy, verify review, interrupted submission, recovery and funding without duplicate charges.
