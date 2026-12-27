# Automatic Orders — implementation and datapack guide

Automatic orders come from rotating server offers. The server chooses a requested item and reward for each slot. Players can accept the offer or complete it immediately if they have all the requested items.

## Using the board

1. Right-click a placed Bounty Board to open **Orders**. For a text interface, use the [chat commands](commands.md).
2. Search by item or order title. Filter by scope, type or status, or sort by readiness, reward, time or item. Search and filters cover every page. Changing a filter leaves the offers in place.
3. Select an order to compare inventory and required quantity, check the coin reward and read the timer. On compact screens, choose **Back** to return to the results.
4. Choose **Accept** (or **Accept later** for a ready order) to track an order in **My Jobs**, alongside player jobs you’ve taken. Choose **Deliver now** when you have enough items to accept, deliver and claim in one action. If payment fails after delivery, retry the claim in **My Jobs**.

**Personal** orders are yours alone. If the board allows discards, choose **Discard** and then **Confirm** within five seconds to replace an unwanted offer after the cooldown. **Global** orders are shared and only the first eligible player can accept one. Personal slots begin their cooldown on claim, cancellation or expiry. Global slots can also start restocking when the board observes completed work, so an offline player can claim their reward later without blocking the next offer.

While browsing, the screen refreshes when a visible timer ends and normally every 400 ticks (about 20 seconds). The editor refreshes the wallet every 400 ticks while idle. Confirmation, payment recovery, open pickers and validation messages pause these editor refreshes. For each acceptance or delivery of an offer, the server checks the board ID, slot index and offer UUID against the current slot. It uses its own clock and inventory counts, so an outdated entry can no longer be accepted.

## Datapack configuration

Keep the full board ID, including its namespace, within 128 characters. Every requested item must exist in the server registry and cannot be air. Reload rejects invalid pools before they can generate unusable offers.

Place one JSON file under `data/<namespace>/order_boards/<name>.json`. Four bundled examples are under `common/src/main/resources/data/economy_bounties/order_boards`.

```json
{
  "id": "my_pack:weekly_supplies",
  "scope": "personal",
  "special": true,
  "slots": 6,
  "restock_seconds": 300,
  "rotation_seconds": 86400,
  "allow_discard": true,
  "minimum_reward": "5.00",
  "maximum_reward": "1000.00",
  "inputs": [
    {"item": "minecraft:wheat", "quantity": {"min": 16, "max": 32},
     "weight": 8, "reference_price": "2.50", "min_level": 0}
  ],
  "rewards": [
    {"id": "standard", "title": "Merchant order", "rarity": "Common",
     "weight": 80, "multiplier": "1.25", "bonus": "5.00",
     "timer": "none", "duration_seconds": 3600},
    {"id": "rush", "title": "Urgent dispatch", "rarity": "Rare",
     "weight": 20, "multiplier": "2.00", "bonus": "25.00",
     "timer": "offer", "duration_seconds": 1800}
  ]
}
```

### Scope and type

Set `scope` to `personal` for a separate board per player or `shared` for one global board. Only personal boards honor `allow_discard`.

The optional top-level boolean `special` controls the **Normal / Special** filter for all offers from that board. Set it to `true` for **Special**. Omit it or set it to `false` for **Normal**. Board names, reward rarity and timers do not determine the type. To migrate an existing event board, add `"special": true` beside `"scope"`.

| Example board | Scope in game | Type |
| --- | --- | --- |
| `farm_orders` | Personal | Normal |
| `town_dispatch` | Global | Normal |
| `daily_special` | Personal | Special |
| `harvest_festival` | Global | Special |

### Timers and schedules

| `timer` | Before acceptance | After acceptance |
| --- | --- | --- |
| `none` | Rotates after `rotation_seconds` | No short delivery deadline. The engine sets a ten-year expiry. |
| `offer` | The countdown starts at generation. Rotation can remove an unaccepted offer sooner. | The original deadline stays in effect. |
| `accept` | Rotates after `rotation_seconds` | The delivery countdown starts on acceptance. |

Use `active_from_epoch` (inclusive) and `active_until_epoch` (exclusive) to schedule a board in UTC epoch seconds. Use `start_hour_utc` and `end_hour_utc` on a reward tier to set its daily UTC window. Equal start and end hours make a tier eligible all day. Windows can cross midnight. Accepted jobs remain in **My Jobs** when an event ends.

### Quantity and payout

The server first chooses a weighted eligible input, then a weighted eligible reward tier. It samples the quantity inside the input’s configured range. Define each pool once so any eligible item can pair with any eligible tier.

The payout is `quantity × unit_quote × multiplier + bonus`, clamped to the board minimum and maximum, then rounded to cents. The server bounds Economy Market quotes to 0.5–2 times the configured `reference_price` and falls back to that price when a quote is missing, nonpositive or above ten times the reference price. Choose reference prices carefully because players influence market listings.

Boards support 1–12 slots, up to 128 inputs, up to 64 reward tiers and 1–4,096 items per order. Weights and reference prices must be positive. Restocking takes at least five seconds and rotation takes at least one minute. The maximum payout is 1,000,000. At 24 offered, active or completed but unclaimed generated jobs, a player must settle a job before accepting another order.

## Persistence and safety

The board state lives in the world folder under `data/economy_bounties/order_boards/v2-<board_uuid>/<owner_uuid>.json`; shared boards use `shared.json`. Writes require atomic replacement. The board UUID is derived from the complete board ID. Ambiguous legacy paths require manual reconciliation. The generated bounty lives separately in the existing per-player bounty store.

Acceptance uses a write-ahead **claimant lock**: save the slot claimant first, grant a server-derived bounty using a deterministic instance ID, and mark the grant complete. On restart a pending grant is reconciled for the original claimant; another player cannot steal the locked offer. An expired pending timed claim is released after cooldown if no bounty was granted. The Economy operation remains idempotent and delivery consumes only the exact matching inventory and objective.

Admin datapacks define the items, relative rarity, prices, and active windows; packet clients cannot author them. Avoid disabling atomic file writes or deleting the world-bound order state while a server is running. Keep world backups before changing pack contents.

## Testing

The loader-neutral tests include automatic fills without manual rolls, deterministic persistence after restart, shared first-claim exclusion, stale click rejection, bounded market quotes, payout idempotency, cooldowns, event windows, interrupted-claim recovery and timed claim expiry. Run `:common:test :forge-1.20.1:build` for the primary Forge target. Validate supported Fabric/NeoForge loader builds against the exact published Economy and OpenUI minimum dependencies; do not rely on GitHub Actions.
