# Economy Bounties

Complete server orders and post player-funded jobs in Minecraft. [Economy](https://github.com/UpperMoon0/Economy) handles accounts and payments. Economy Bounties tracks objectives, eligibility, deadlines and rewards.

## Open the Bounty Board

The [OpenUI MC](https://github.com/UpperMoon0/OpenUI-MC) screen opens only when you right-click a placed **Bounty Board**. To manage jobs in chat, use [`/bounties`](docs/commands.md).

Find the block in the **Economy Bounties** creative tab or craft it with this pattern.

| Left | Center | Right |
| --- | --- | --- |
| Iron ingot | Iron ingot | Iron ingot |
| Emerald | Book | Emerald |
| Smooth stone | Smooth stone | Smooth stone |

## Find and finish a job

The [visual board guide](docs/visual-board.md) covers the searchable pickers, side panel and progress indicators. The coin display shows your personal Economy balance, even if you selected a team wallet in the Market. Hover to see the exact amount.

- **Orders** lists server-generated offers. Select one to see the item, how many you have, the coin reward and the deadline. Choose **Accept** (or **Accept later** for a ready order) to work on it later. If you have the full quantity, **Deliver now** accepts the order, consumes the required items and claims the reward in one step.
- **My Jobs** combines accepted orders and player contracts you’ve taken. Check each objective, deliver supplies and claim completed rewards here.
- **Player Jobs** lists player-funded contracts. Filter by **Created** to find your own posts. Review the objectives, deadline and reward before accepting a job.
- **Post Job** lets you choose an icon, add objectives, set the reward and lifetime, and restrict eligibility. Use **Held** to copy an item from your main hand. Choose **Check** to validate your draft and **Review** to check the terms. **Reserve & post** reserves the reward from your Economy account.

On compact screens, open an entry for details and choose **Back** to return to the browser. To discard an offer or cancel a job, select **Discard** or **Cancel**, then **Confirm** within five seconds.

Item deliveries use plain, unmodified stacks in your main inventory or hotbar. For fluids, enter the number of whole buckets in **Post Job**. Each full bucket supplies 1,000 mB and returns an empty bucket. Deliveries count toward the selected objective only. The server also tracks kills, mining, crafting and visits to specified destinations.

On the board, use 1–4 to switch tabs, Up and Down to select entries, and Page Up or Page Down to change pages. Escape returns from compact details. Text fields and open menus keep their keyboard input.

If a payment is unconfirmed, choose **Retry** to check the original submission using the same payment ID. Your later edits stay separate. Before starting over, check your posted jobs and balance. Posting a duplicate draft reserves a new reward.

## Automatic orders

Search and sort offers or filter by readiness. **Personal** offers belong to you. **Global** offers go to the first eligible player who accepts. The **Normal / Special** filter works independently of scope. A datapack can mark either kind of board with `"special": true`.

Orders rotate automatically. Personal slots begin their cooldown on claim, cancellation or expiry. Global slots can also start restocking when the board observes completed work, so an offline player can claim their reward later without blocking the next offer. A personal board can also allow discards. The configured cooldown then determines when the next order appears.

The server combines weighted item and reward pools, then calculates the payout from an Economy Market quote or the configured reference price. It checks inventory, eligibility and payment state before applying an action. The bundled `economy_bounties:example_board` is an engine example. Playable offers come from the order-board pools.

See the [automatic order guide](docs/automatic-orders.md) for datapack examples, reward bounds, timers and recovery.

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

Jenkins fetches OpenUI MC 0.0.20 from [public Maven](https://nstut.cloud/maven) and verifies the release against source commit `17bb72160f4bee3a8647c25abef8aa8e3c7749b0`. It downloads the five Economy 0.0.23 JARs and POMs from the same public Maven repository, checks their SHA-256 hashes against `economy.lock.json`, then shares one isolated Maven repository across the three version groups. For a local build, use Python 3.10+, JDK 25 and the bundled Gradle 9.1 wrapper. Set `JAVA_HOME_17` and `JAVA_HOME_21` if Gradle cannot discover the other toolchains. The helper downloads the published binaries, checks their SHA-256 hashes and prints the isolated repository path.

```sh
maven=$(python3 tools/stage_dependencies.py) && ./gradlew "-PnstutMaven=$maven" testAllVersions buildAll
```

On PowerShell, use `$maven = python tools/stage_dependencies.py` and then `.\gradlew.bat "-PnstutMaven=$maven" testAllVersions buildAll` after a successful download.

For a memory-constrained build, use the same staged repository and run one version group at a time from the project root.

```sh
./gradlew --no-daemon --max-workers=2 "-PnstutMaven=$maven" :common:test :common-1.20.1:test :fabric-1.20.1:build :forge-1.20.1:build :forge-1.20.1:runGameTestServer
./gradlew --no-daemon --max-workers=2 "-PnstutMaven=$maven" :common-1.21.1:test :fabric-1.21.1:build :neoforge-1.21.1:build
./gradlew --no-daemon --max-workers=2 "-PnstutMaven=$maven" :neoforge-26.1.2:build
```

If the Forge GameTest server runs out of memory while loading the test world, add `-PgameTestHeap=2048m` to the first command. The first command finishes remapping the production JARs before starting the Forge GameTest server. The 26.1.2 build uses patched Minecraft binaries when `nstutMaven` is set. For IDE source generation, omit that property and let Gradle resolve the mod dependencies from public Maven.

See [`docs/architecture.md`](docs/architecture.md) for boundary rules and persistence/recovery details.
