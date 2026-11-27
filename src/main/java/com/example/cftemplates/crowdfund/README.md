# Crowdfund (JOUST): `Crowdfunding` / `CrowdfundingJsc`

The Cardano Foundation "crowdfund" template as a JOUST state contract: donors fund a beneficiary toward a goal by a
deadline. After the deadline the beneficiary withdraws everything if the goal was met; otherwise each donor reclaims
their own donation.

- Java: `Crowdfunding.java` (this directory)
- .jsc: `src/main/jsc/com/example/cftemplates/crowdfund/CrowdfundingJsc.jsc` (+ `CrowdfundingJsc.abi.json`)
- Test: `src/test/java/com/example/cftemplates/crowdfund/CrowdfundingDevnetTest.java`

## State

`{ creator, beneficiary, goal, deadline, donors: JulcMap<byte[], BigInteger> / Map<Key, Int> }`

## Protocol in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1. Launch | `deploy(creator, beneficiary, goal, deadline)` (`@Init`) | the creator (pays the min-ADA deposit) | `goal > 0`, deadline in the future |
| 2. Donate | `donate(donor, amount)` (`@Action @Payable @ValidBefore("deadline")`) | anyone | `received > 0`; adds to the donor's entry |
| 3a. Withdraw | `withdraw(beneficiary)` (`@Destroy @SignedBy("beneficiary") @ValidAfter("deadline")`) | the beneficiary | total >= goal; pays everything to the beneficiary |
| 3b. Reclaim | `reclaim(donor)` (`@Action @ValidAfter("deadline")`, open) | a donor | total < goal; pays the caller their entry and removes it |
| 4. Close | `close(creator)` (`@Destroy @SignedBy("creator") @ValidAfter("deadline")`) | the creator | no donors left; the deposit goes back |

## Mapping

| CF validator | JOUST |
|---|---|
| `@Param beneficiary, goal, deadline` | state fields set by the init: one script serves every campaign, each instance its own thread token |
| Datum `wallets: Map<PKH, lovelace>` | `donors`, an inline map in canonical key order (`SortedMaps` in Java; `Map.set`/`delete` in .jsc) |
| `Donate`: output lovelace grows, map total == output lovelace | `donate`: the caller's entry grows by `ctx.received()`; the exact value and exact datum checks replace the totals check |
| `Withdraw`: after deadline, lovelace >= goal, beneficiary signs | `withdraw` with `@SignedBy` + `@ValidAfter` (`only beneficiary after deadline`) and the map total >= goal |
| `Reclaim`: after deadline, goal not met, signing donors' entries out, partial continuation | `reclaim`: one donor per call (the caller), paid by a payout; the instance continues until `close` |
| No-datum escape hatch | not needed: every JOUST UTxO has the state datum, and `close` ends an empty campaign |

## What differs, and why

- **The total is the map's sum**, not the UTxO's lovelace: the UTxO also holds the min-ADA deposit, and JOUST's exact
  value check already ties the map to the funds (every donation and reclaim moves exactly the entry's lovelace).
- **One reclaim per call.** CF lets several signing donors reclaim in one transaction; JOUST's `caller` is one key, so
  each donor reclaims separately (the map only shrinks, so a reclaim never fails on datum size).
- **`close` is new**: CF's last reclaim consumes the UTxO; here the instance's deposit (paid by the creator) is
  returned by the creator once no donors remain. `withdraw` pays the beneficiary everything, the deposit included.
- **Capacity**: `maxDatumBytes = 1024` holds about 20 donors; a donation that would grow the datum past it is refused.

## Run

```
./gradlew test --tests 'com.example.cftemplates.crowdfund.*' --rerun
```

Needs Yaci DevKit. Each test runs two campaigns with a deadline ~70 s out: one meets its goal (an early withdraw, a
late donation, a reclaim and a non-beneficiary withdraw are refused; the beneficiary withdraws), one misses it (a
withdraw, a non-donor reclaim and an early close are refused; two donors reclaim, then the creator closes).
