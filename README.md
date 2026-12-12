# Economy Bounties

A data-driven bounty and commission addon for Minecraft, built on [Economy](https://github.com/UpperMoon0/Economy) with an [OpenUI MC](https://github.com/UpperMoon0/OpenUI-MC) client interface.

Economy Bounties owns bounty gameplay: groups, tiers, deterministic generation, progression eligibility, objectives, player-posted contracts, escrow lifecycle, completion tracking, persistence and rewards. Economy remains responsible for accounts, currency and transactions.

## Automatic Orders (Hay Day-style)

The **Orders** tab on the same OpenUI Bounty Board fills automatically from independent, weighted *item inputs* and *reward tiers*. There is no Roll button. Filter by **All / Personal / Global** scope, with **Normal / Special** as a separate type filter. Global offers are shared first-come orders; Special can be either Personal or Global. Search items, filter availability, sort, and toggle grid/list. Accept an offer to create a normal generated bounty, then finish and claim it under **My Jobs**. If you already have the entire required stack in your inventory, use **Deliver now** for a single server-authoritative action that accepts, consumes the exact items, and claims the Economy payout; the slot restocks only after settlement. Personal orders may be discarded for a cooldown. No player funds these server-generated orders.

**Using the screen:** The board uses a narrow, independently scrollable **Economy-style left sidebar** for Orders, My Jobs, Posted and Create, replacing the large horizontal tab bar. Orders defaults to a scrollable, two-column **item-icon grid**; search, scope/type/status filters, sorting, Ready-only and a **Grid/List** toggle are available at the top. Select an offer to see inventory progress, Economy reward and timing on the right. **Details scroll independently while Accept, Deliver now and Discard stay pinned.** My Jobs and Posted use the same search/filter/sort/grid/list browser, with independently scrolling objective details and pinned delivery/claim/cancel actions. Posted supports **Mine** filtering from a server-trusted creator flag. Post Job uses a single-scrolling, content-sized objective builder with native Minecraft item icons, quick target selectors, Use Held Item and optional custom ID, compact reward/lifetime cards, collapsible audience restrictions and a card-style live preview with fixed Check / Post actions. Post validates required fields before sending the server-authoritative funding request.

Included datapack examples: `farm_orders`, `town_dispatch`, `daily_special`, and `harvest_festival`. Inputs define items, quantity ranges, relative weights, progression levels and reference prices; reward tiers independently define rarity weights, multipliers, bonuses, and one of `none`, `offer` or `accept` deadline policies. Optional UTC availability windows and event epoch ranges support daily and seasonal content.

Rewards use Economy's read-only Market price quotation API when a price is available; otherwise they use the datapack's reference price. Market quotes are bounded to 0.5–2 times the configured reference to resist spoofed listings, and every board has an absolute payout ceiling. Only the server chooses automatic order rewards and quantities and applies inventory progress.

See **[Automatic Orders: configuration, UX and recovery](docs/automatic-orders.md)** for the schema, authoring guide, timer semantics, persistence and failure modes.

## Playable flow

Run `/bounties` to open the server-backed OpenUI bounty board.

The board supports:

- **My Jobs** — track automatically issued orders, deliver objectives, and claim Economy rewards. Players cannot manually generate system bounty offers.
- **Player-posted bounties** — create and fund contracts, choose one or more objectives, set a lifetime and audience policy, accept eligible contracts, complete them and collect escrowed rewards.
- **Delivery objectives** — `deliver_item` consumes plain, unmodified stacks from the main inventory and hotbar; `deliver_fluid` requires whole buckets of 1,000 mB and returns empty buckets.
- **Gameplay objectives** — built-in adapters record entity kills, block mining, item crafting and location/dimension visits from server-side gameplay events.
- **Crash-safe money operations** — posted funding, payout and refund states persist before Economy transfers and recover safely after restart.

The client never supplies player identity, progress counters or payout results. Board packets are intent-only; the server re-reads the selected bounty and validates its current status, claimant/creator, audience, objective, inventory and Economy operation before mutating state.

Consumable delivery is scoped to an exact **bounty UUID + objective index**. Delivering one stack therefore cannot advance another active bounty—or another identical objective on the same bounty—with the same target.

## Playable Bounty Board

Place `economy_bounties:bounty_board` and right-click it to open the existing **OpenUI** bounty screen. The board is listed in its own **Economy Bounties** creative tab; `/bounties` remains available as a shortcut. The front shows a sealed bounty poster. The other five faces use Economy's casing texture.

The bundled `economy_bounties:example_board` contains six legacy engine/datapack test definitions. **They are not player-rollable.** Playable automatic offers are generated by the dedicated order-board pools and appear under Orders; accepted offers are tracked under My Jobs.

## Supported targets

- Fabric 1.20.1
- Forge 1.20.1
- Fabric 1.21.1
- NeoForge 1.21.1
- NeoForge 26.1.2

Runtime metadata requires **Economy 0.0.23 or later**. OpenUI MC **0.0.20 or later** is a required **client-side** dependency and is not required on a dedicated server.

## Engine and extension points

The loader-neutral `common` module provides:

- stable namespaced public identifiers with no Minecraft-version type leakage
- immutable bounty/objective/reward definitions with tiers and min/max progression levels
- weighted bounty pools that choose an eligible group and then a weighted bounty inside it
- deterministic selection from world seed, player UUID, group/pool, rotation epoch and reroll ordinal
- deterministic objective quantities and currency reward ranges
- recent-history suppression and per-definition cooldowns
- generated `OFFERED -> ACTIVE -> COMPLETED -> CLAIMED` lifecycle with expiry/cancellation
- durable player-posted funding/open/active/completed/paying/cancelling/expiring/terminal states
- extensible `ProgressionProvider`, `RewardProvider`, `EscrowProvider`, `ObjectiveType`, `ObjectiveRegistry`, `BountyStateStore` and `PostedBountyStore` APIs
- built-in objective identifiers for item/fluid delivery, kills, crafting, mining and location visits
- scoped progress metadata for finite-resource objectives while ordinary gameplay events remain shareable across matching active contracts
- deterministic payout/escrow operation identifiers
- JSON codecs for bounty definitions, weighted pools and board protocol payloads
- bounded network payload parsing and server-side request validation

The common engine remains independent of Minecraft and Economy implementation packages. Minecraft-facing integration targets Economy 0.0.23+ exclusively through the supported top-level `com.nstut.economy.api` surface; it must not import Economy `core`, `trading`, `data`, `api.internal` or loader implementation packages.

## Definition format

Example generated bounty:

```json
{
  "id": "bounty_harvest:carrot_delivery",
  "group": "economy_bounties:farming",
  "tier": 2,
  "min_level": 5,
  "max_level": 20,
  "weight": 8,
  "offer_duration_seconds": 1800,
  "cooldown_seconds": 3600,
  "objectives": [
    {
      "type": "economy_bounties:deliver_item",
      "target": "minecraft:carrot",
      "amount": { "min": 48, "max": 80 }
    }
  ],
  "reward": {
    "currency": { "min": "160.00", "max": "230.00" },
    "metadata": { "funding": "treasury" }
  },
  "tags": ["farming", "early_game"]
}
```

A board/guild/NPC can define a weighted group pool independently:

```json
{
  "id": "bounty_harvest:village_board",
  "groups": [
    { "id": "economy_bounties:farming", "weight": 5 },
    { "id": "economy_bounties:mining", "weight": 3 },
    { "id": "economy_bounties:hunting", "weight": 2 }
  ]
}
```

The engine discards groups that have no level-eligible, non-cooled-down definition for the player before applying group weights. Recent-history suppression is then applied across the eligible pool, avoiding high-weight but unavailable groups swallowing rolls.

Datapack resources are decoded with `BountyJsonCodec` / `BountyPoolJsonCodec`, every objective is validated against the registered `ObjectiveRegistry`, and reload atomically replaces the active definition/pool catalog.

## Economy integration contract

A progression addon supplies `ProgressionProvider.level(player, group)`. Minecraft integration translates authoritative gameplay into `ProgressEvent`s. A reward integration implements `RewardProvider` and must treat `RewardContext.payoutKey()` as an idempotency key.

The built-in Economy adapter uses Economy 0.0.23+'s stable public API. Bounty transactions use namespaced causes such as `economy_bounties:bounty_reward`, with bounty identifiers and operation identifiers copied into structured transaction metadata. Generated rewards may be mint-backed or treasury-backed; player-posted bounty funds use the Economy server account as their transfer boundary.

Jenkins fetches OpenUI MC 0.0.20 from [public Maven](https://nstut.cloud/maven) and verifies the release against source commit `17bb72160f4bee3a8647c25abef8aa8e3c7749b0`. It checks the five Economy 0.0.23 release JARs against `economy.lock.json` and the publisher receipt, then shares one isolated Maven repository across the three version groups. For a local build, use Python 3.10+, JDK 25 and the bundled Gradle 9.1 wrapper. Set `JAVA_HOME_17` and `JAVA_HOME_21` if Gradle cannot discover the other toolchains. The helper downloads the published binaries, checks their SHA-256 hashes and prints the isolated repository path.

```sh
maven=$(python3 tools/stage_dependencies.py) && ./gradlew "-PnstutMaven=$maven" testAllVersions buildAll
```

On PowerShell, use `$maven = python tools/stage_dependencies.py` and then `.\gradlew.bat "-PnstutMaven=$maven" testAllVersions buildAll` after a successful download.

See [`docs/architecture.md`](docs/architecture.md) for boundary rules and persistence/recovery details.
