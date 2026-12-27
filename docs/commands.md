# Bounties in chat

Run `/bounties` for help. Every command works through text. To use the graphical board instead, interact with a placed Bounty Board. Commands use the player running them and the same server rules as the board. They cannot generate new system offers on demand.

## Find work

Use Tab to complete commands, current IDs, objective numbers, player names and registry IDs. Lists show six entries per page. Insert the optional page number immediately after the command, before any filters.

| Command | What it shows |
| --- | --- |
| `/bounties list [page]` or `/bounties refresh [page]` | All visible offers and jobs, read again from the server |
| `/bounties orders [page]` | Personal and global offers, inventory counts and special orders |
| `/bounties jobs [page]` | Generated work and player posts you have taken |
| `/bounties posts [page]` | Visible player posts |
| `/bounties mine [page]` | Your own posts |
| `/bounties generated [page]` | Generated jobs, including accepted orders |
| `/bounties history [page]` | Claimed, expired and cancelled entries still visible on the server |
| `/bounties show <id> [page]` | Full ID, timing, objectives, progress and available actions |

IDs start with `o-` for an order, `g-` for a generated job or `p-` for a player post. Use the displayed short ID, such as `o-6bd49a21`, or the full ID suggested by Tab. An unprefixed UUID also works when unique. A rotated offer gets a new ID. Refresh the list if an old one no longer matches.

### Filters

Orders accept one scope (`personal` or `global`), one kind (`regular` or `special`) and one state (`ready`, `available`, `taken` or `restocking`). Ready means you already carry enough matching items. Sort with `sort=reward`, `sort=time` or `sort=item`.

Jobs and posts accept `active`, `claimable`, `completed`, `expired` or `open`. Sort with `sort=progress`, `sort=reward` or `sort=time`. Add `search <text>` last. Filtering and sorting apply across all pages.

```text
/bounties orders personal ready sort=reward search wheat
/bounties orders 2 special
/bounties jobs claimable
/bounties posts open sort=time search oak log
```

## Take, deliver and claim

Replace the sample IDs with IDs from your own lists. For actions that spend coins, remove inventory or discard work, read the summary and enter `/bounties confirm <code>` using the code from chat. Only your latest code works, once, within 45 seconds. The server checks the original target again when you confirm.

| Command | Effect |
| --- | --- |
| `/bounties accept <id>` | Take an eligible order, generated offer or player post |
| `/bounties fulfill <order-id>` | Accept, deliver the full quantity and attempt to claim in one step |
| `/bounties discard <order-id>` | Skip an eligible personal offer |
| `/bounties deliver <job-id> <number>` | Turn in matching plain items or full buckets from your main inventory, up to the amount remaining on that objective |
| `/bounties claim <job-id>` | Collect the reward for completed work |
| `/bounties cancel <job-id>` | Cancel eligible generated work or withdraw your own open post |

After accepting an order, find the resulting **job ID** under `/bounties jobs`. Use the number shown by `show` for each delivery, starting at 1. For example, `/bounties deliver g-43a706fb 2` turns in items for objective 2. The server counts crafting, mining, kills and dimension visits automatically. Delivered items cannot be returned by cancelling. Check `jobs` for unfinished deliveries or rewards awaiting a claim.

## Post a job

The draft belongs to your current player session. It survives respawning and starts public. Finish it before leaving the server or reloading commands. The title and description take the rest of the line, without quotes.

```text
/bounties post new 25.50 1440 Market supplies
/bounties post description Bring bread and two buckets of water.
/bounties post icon minecraft:bread
/bounties post add deliver_item minecraft:bread 16
/bounties post add deliver_fluid minecraft:water 2000
/bounties post group team:builders
/bounties post levels minecraft:experience 5 60
/bounties post preview
/bounties post submit
```

The example offers **25.50 coins** for 1,440 minutes to members of the builders team with 5–60 XP levels. Review the confirmation and enter the displayed code to fund the reward. Until then, the draft has no effect on your balance. A rejected payment keeps the draft editable. While a payment is unconfirmed, retry the unchanged draft with the same submission ID. Check `/bounties mine` and your balance before resetting it. Resetting cannot cancel a payment.

All commands below follow `/bounties post`.

| Arguments | Purpose |
| --- | --- |
| `new <reward> <minutes> <title>` | Start a draft. Rewards range from 0.01 to 1,000,000,000 coins with at most two decimal places. Lifetime is 1–43,200 minutes. |
| `title <text>`, `reward <amount>`, `lifetime <minutes>` | Change a field. Titles may contain up to 96 characters. |
| `description <text>`, `append <text>` | Set or extend the description up to 512 characters. Use `description -` to clear it. |
| `icon <item-id>` | Set an icon or use `icon -` for the default |
| `add <type> <target> <amount>` | Add a numbered objective. Use 1–16 objectives per post. |
| `remove <number>` | Remove an objective and renumber the rest |
| `preview [page]` | Inspect the draft, including all audience entries |
| `submit` | Validate the draft and request funding confirmation |
| `reset` | Ask to discard the unfinished draft |

Use namespaced targets such as `minecraft:stone`. The objective types are `deliver_item`, `deliver_fluid`, `craft_item`, `mine_block`, `kill_entity` and `visit_location`. Fluids use millibuckets in whole buckets of 1,000 mB. Visits take a dimension ID such as `minecraft:the_nether`. The Ender Dragon and armor stands bypass standard kill tracking and are unavailable for player jobs.

### Choose who can accept

Use `/bounties post audience private` to restrict a draft. Both `allow` and `group` automatically make it private. A private audience needs at least one permitted player, group or progression range.

| Arguments after `/bounties post` | Effect |
| --- | --- |
| `allow <player>`, `unallow <player>` | Add or remove a player by online name or full UUID. Use a UUID for an offline player. |
| `group <group>`, `ungroup <group>` | Match a scoreboard team with `team:builders` or a tag with `tag:trader`. A bare value matches either. |
| `deny <player>`, `undeny <player>` | Exclude or restore a player. Denial takes priority over all other rules. |
| `levels <group-id> <min> <max>`, `levels clear` | Require an inclusive progression range or clear it. The built-in provider uses Minecraft XP levels. |
| `audience public` | Allow everyone subject to exclusions and progression. Remove listed players and groups first. |

An allowed player or a member of any allowed group can qualify. Progression applies in addition to those rules. A private post with only a progression range accepts anyone in that range unless excluded. Use `/bounties help actions`, `help filters`, `help post` or `help audience` for reminders in chat.
