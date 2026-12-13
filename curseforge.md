**Economy Bounties** is a data-driven framework for bounties and commissions in Minecraft. It is designed for server owners and modpack authors who want to give players repeatable objectives tied to their server's economy.

## Bounty design

- Organize bounties into groups and tiers, with eligibility based on player progression.
- Define objectives and rewards in data so different modpacks can build their own bounty pools.
- Use weighted offer generation, rotations, and cooldowns to control which bounties appear and when.
- Track objective progress and completion as part of each bounty.

## Economy integration

Economy Bounties handles the bounty rules and player progress. [NsTut Economy](https://www.curseforge.com/minecraft/mc-mods/nstut-economy) is the companion mod for accounts, currency, and transactions.

Right-click a placed Bounty Board to open the screen. Use `/bounties` for text commands in chat.

Browse **Orders** for server offers or **Player Jobs** for funded contracts. Check your inventory and the coin reward before accepting. **My Jobs** tracks both kinds of work. Use **Post Job** to fund a contract with your own objectives, eligibility rules and deadline.

Install Economy 0.0.23 or later and Architectury API on both sides. Clients also need OpenUI MC 0.0.20 or later. Fabric installations require Fabric API. Choose matching files for Fabric or Forge 1.20.1, Fabric or NeoForge 1.21.1, or NeoForge 26.1.2.

[Source code and architecture](https://github.com/UpperMoon0/Economy-Bounties)
