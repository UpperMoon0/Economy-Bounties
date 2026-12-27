# Architecture

Economy Bounties is layered deliberately:

- **Economy** owns money: accounts, transfers and transaction records.
- **Economy Bounties common** owns bounty rules: definitions, pools, progression eligibility, deterministic selection, objectives, generated/player-posted state machines and persistence contracts.
- **Minecraft integration** owns authoritative gameplay adapters, datapack reload, world persistence, Economy wiring, commands and the bounty-board server controller.
- **OpenUI client** renders server snapshots and sends intent packets. It does not own authoritative bounty or money state.
- **Content addons/modpacks** own concrete bounty content and progression integrations.

The common engine is pure Java and has no Minecraft or Economy implementation dependency. Minecraft adapters translate gameplay/datapack resources into the common API. Economy payout and escrow integration is isolated behind `RewardProvider` / `EscrowProvider`, while `EconomyMoneyAdapter` depends only on Economy's supported public API.

## Server-authoritative bounty board

Interacting with a placed Bounty Board opens the OpenUI screen. The server sends a `BoardSnapshot` and the client sends `BoardRequest` actions such as refresh, accept, cancel, claim, create and deliver. [Chat commands](commands.md) return text and call the same server-side action handler without opening a screen.

The server combines generated work and accepted player contracts for **My Jobs**. For large snapshots it applies `BoardQuery` to the selected tab before dividing results into pages. A complete snapshot uses the same search, filter and sort rules on the client. The snapshot includes the requesting player’s personal Economy balance and eligible inventory counts. Pinning is session-only. A server tick checks pinned work once per second and sends an action-bar message when the next task or its progress changes. Each order carries the board’s `special` flag independently of its scope and reward rarity.

The server identifies the player from the packet context or command source. It derives progress and payment results from trusted state. `BoardActionPolicy` rejects legacy `ROLL` requests before generation.

For a repeated posting ID, the server returns the recorded result for that creator before rechecking mutable limits and online names. A new draft rejected before payment returns to editing. A payment with an uncertain result keeps its submission ID for recovery.

Before mutation, `BountyBoardServer` re-resolves the referenced contract and validates state, ownership/claimant, audience and request bounds. Posted-bounty forms also have objective/audience/outstanding-contract/lifetime limits. Board JSON payloads are size-bounded before parsing.

OpenUI is a client-only runtime dependency. Common networking registration avoids resolving the client screen class, so dedicated servers can load Economy Bounties without OpenUI classes present. Client setup binds the S2C snapshot callback and registers the physical-client receiver.

Minecraft 1.20.1 uses Architectury's legacy `FriendlyByteBuf` receiver registration. Minecraft 1.21.1 and 26.1.2 use typed custom payloads behind version-local `NetworkChannel` facades. The gameplay protocol remains version-neutral.

## Progress semantics

Normal gameplay events such as kills, mining and crafting are intentionally shareable: one legitimate gameplay action may advance every active matching bounty.

Finite-resource delivery is different. A delivery request identifies the exact **source + bounty UUID + objective index**. The server verifies that exact objective, computes its remaining amount and consumes matching inventory before emitting progress. `ProgressScope` carries the exact contract/objective identity through the common engine so the same consumed stack cannot advance a second bounty or a duplicate objective on the same bounty.

`deliver_item` consumes matching item stacks directly from the claimant's server inventory. `deliver_fluid` currently uses matching bucket items, credits 1000 fluid units per bucket and returns empty buckets.

## State and recovery

Generated bounty state is persisted per player through `BountyStateStore` snapshots.

Player-posted contracts use explicit in-flight money states so disk state is committed before an external transfer is attempted:

- `FUNDING -> OPEN`
- `COMPLETED -> PAYING -> CLAIMED`
- `OPEN -> CANCELLING -> CANCELLED`
- `OPEN/ACTIVE -> EXPIRING -> EXPIRED`

On server load and maintenance, the service checks pending funding against Economy's durable receipt without ever initiating a new debit. Payouts and refunds use stable operation IDs on retry. Preserve the Economy account data and its payment witness together. If a legacy operation has no matching durable receipt, reconcile it with account history before retrying. Never delete a receipt to force a payment. Economy operation identifiers are deterministic per bounty operation, allowing the Economy adapter to recognize already-recorded transfers when recovery retries an operation.

World data is stored under the world's Economy Bounties data directory and is loaded only after the server/world is available. Datapack reload validates all bounty/objective definitions before replacing the active catalog.

## Determinism

Generated offers derive their PRNG seed from world seed, player UUID, group/pool id, rotation epoch and reroll ordinal. Restarting or relogging therefore does not change the result for the same roll inputs. Servers may intentionally advance the rotation epoch to rotate offers.

## Extensibility

Public extension points include:

- `ProgressionProvider` — supplies effective player level/rank for a bounty group.
- `RewardProvider` — pays generated bounty rewards using an idempotent payout key.
- `EscrowProvider` — funds, pays and refunds player-posted bounty escrow.
- `ObjectiveType` / `ObjectiveRegistry` — validates objective definitions and converts gameplay progress events into deltas.
- `BountyDefinitionSource` — supplies data-driven generated bounty definitions.
- `BountyStateStore` / `PostedBountyStore` — durable generated and posted state persistence.

Objective, progress-scope and reward metadata is namespaced and immutable at API boundaries.

## Economy integration

Economy Bounties requires Economy **0.0.23 or later**. `EconomyMoneyAdapter` uses only the supported top-level `com.nstut.economy.api` package, including `DurablePayments`, namespaced transaction causes and structured transaction metadata. It must never import `com.nstut.economy.api.internal`, `com.nstut.economy.core`, `trading`, `data`, or loader-specific implementation packages.

Runtime metadata uses 0.0.23 as the minimum version and accepts later compatible releases. Client installations require OpenUI MC 0.0.20 or later.

Jenkins fetches OpenUI MC 0.0.20 from [public Maven](https://nstut.cloud/maven) and verifies the release against source commit `17bb72160f4bee3a8647c25abef8aa8e3c7749b0`. It checks the five Economy 0.0.23 release JARs against `economy.lock.json` and the publisher receipt, then shares one isolated Maven repository across the three version groups. For a local build, supply the verified repository with `./gradlew -PnstutMaven=/absolute/path/to/maven testAllVersions buildAll`. The build uses Gradle 9.1 and JDK 25 with Java 17 and 21 toolchains.

## Delivery and history

Each delivery checkpoints the consumed inventory and a marker in the same player save before recording progress. A matching progress delta confirms delivery on login. If no progress was saved, the server restores the original stacks only when the recorded slot contents still match. Conflicts block further delivery pending reconciliation.

Each active JSON snapshot keeps up to 64 settled jobs in insertion order. The earliest inserted settled jobs move to per-ID archives, so an older job can move directly to its archive when it settles. Retain those archives with the world for idempotent retries. Pending payments and unclaimed work stay in the active snapshot.
