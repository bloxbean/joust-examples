# Price Bet (CF template `pricebet`) in JOUST

An owner bets that an asset's price will **not** reach a target before a deadline. A player takes the other side by
matching the stake. If an oracle shows `price >= target` before the deadline (and while the oracle's price is still
valid), the player takes the whole pot; otherwise the owner takes it back after the deadline.

Contracts: `PriceFeed` + `PriceBet` (Java, this directory) and `PriceFeedJsc` + `PriceBetJsc`
(`src/main/jsc/.../pricebet/`, the bet imports the feed with `import contract { PriceFeedJsc } from "./PriceFeedJsc.jsc"`).

## Protocol flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| Feed | `PriceFeedClient.deploy(rt, operator, price, validUntil)` | operator | |
| Feed update | `feed.post(operator, price, validUntil)` | operator only | `@SignedBy("operator")` / `only operator` |
| Create bet | `PriceBetClient.deploy(rt, cfg, owner, target, deadline, stake)` | owner | `@Payable` init: `stake = received` |
| Join | `bet.join(player, stake)` | anyone but the owner | before the deadline, no player yet, `received == stake` |
| Win | `bet.win(player)` | the player | before the deadline; reads the feed (`@Reads("params.feed")`): `price >= target`, `before(validUntil)`; pays the pot to the player |
| Timeout | `bet.timeout(owner)` | owner only | after the deadline, or any time while nobody joined; pays the pot to the owner |

`cfg = new PriceBet.Config(new ForeignInstance(feedPolicy, feedInstanceId))`: the feed is pinned in the bet's
`@Params`, so every feed gives the bet its own script (`PriceBetClient.policyIdFor(cfg)`).

## Mapping (CF validator -> JOUST)

| CF `CfPriceBetValidator` | JOUST |
|---|---|
| `PriceBetDatum(owner, player, oracleVkh, targetRate, deadline, betAmount)` | `State(owner, Optional player, targetPrice, deadline, stake)`; the oracle moves to `@Params` |
| Datum at the script, no thread token | Instance with a one-shot thread token; exact datum and exact value checked by the generated validator |
| `Join`: continuing output, unchanged fields, lovelace >= 2 x bet, signer = new player, `upper <= deadline` | `@Action @Payable @ValidBefore("deadline") join`: the validator checks the continuing output; `received == stake`; `caller` (authenticated) is the player |
| `Win`: oracle found among reference inputs by script hash, datum parsed as `Constr 0 [Constr 2 [Map {0: price, 2: expiry}]]` | `@Destroy win(..., @Reads("params.feed") PriceFeed.State quote)`: the reference input must hold the feed instance's token at the feed's script (I39); typed fields `quote.price()`, `quote.validUntil()` |
| `Win`: `upper <= expiry`, `upper <= deadline`, pot paid to the player | `Clock.before(ctx, quote.validUntil())`, `@ValidBefore("deadline")`, `Payouts.of(player, ctx.balance())` |
| `Timeout`: `lower > deadline`, owner signs, pot to owner | `@Destroy @SignedBy("owner") timeout`: `player.isEmpty() \|\| Clock.after(ctx, deadline)` |
| Empty bytes = no player | `Optional<byte[]>` / `Option<Key>` |

## What differs, and why

- **The oracle is a JOUST contract.** CF reads a third-party oracle datum layout by hand. Here `PriceFeed` is the
  oracle, so the bet reads a typed state, and `@Reads` authenticates it by the feed instance's token, not just by an
  address. Pointing the bet at a real oracle would need a hand-written check of that oracle's datum.
- **The oracle is pinned per bet in `@Params`**, instead of a datum field: a state field could be changed by an
  action, a param cannot. The cost is one script (policy id) per feed.
- **Join pays exactly the stake** (CF: the continuing output holds at least twice the bet). The JOUST validator checks
  the exact value of every output, so "doubling" is `received == stake`.
- **Timeout before the deadline when nobody joined.** CF only allows it after the deadline; letting the owner cancel
  an untaken bet locks nothing anyone relies on.
- **Payouts go to enterprise addresses** of the key (`Payouts.of`), as everywhere in JOUST.

## Run the test

```
./gradlew acceptJscAbi compileJava
./gradlew test --tests 'com.example.cftemplates.pricebet.*' --rerun   # needs Yaci DevKit (Store :8080, admin :10000)
```

`PriceBetDevnetTest` deploys a feed and a bet pinned to it, joins, is refused a win while the price is below the target,
posts a higher price and wins; then (Java) a second bet with a 45 s deadline is timed out after it, and an untaken bet
is cancelled at once; (.jsc) a win with an expired feed price is refused, and the deadline path runs too.
