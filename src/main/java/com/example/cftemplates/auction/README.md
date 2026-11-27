# Auction (CF template "auction") in JOUST

An English auction of a native asset for ADA. The seller auctions a lot (one NFT or a quantity of a fungible token)
until an expiration time. Each bid must beat the highest bid and the minimum, and refunds the previous high bidder.
After the expiration the winner gets the lot and the seller gets the winning bid. Without bids the seller takes the
lot back.

- Java: `Auction.java`. .jsc: `src/main/jsc/com/example/cftemplates/auction/AuctionJsc.jsc` (same behaviour).
- Test: `src/test/java/com/example/cftemplates/auction/AuctionDevnetTest.java`.

## Flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1 | `deploy(seller, assetPolicy, assetName, assetQty, minBid, expiration)` (`@Init`) | the seller | qty and minBid > 0; `Clock.before(expiration)` |
| 2 | `lot(seller, 0, Assets.of(policy, name, qty))` (`@Action @Payable`, `accepted`) | only the seller | before expiration; nothing held yet; exactly the lot, no ADA |
| 3 | `bid(bidder, amount, Assets.none())` (`@Action @Payable`) | anyone but the seller | before expiration; the lot is held; `amount >= minBid && amount > highBid`; pays `highBid` back to the previous bidder |
| 4 | `settle(anyone)` (`@Destroy`) | anyone (no bids: only the seller) | after expiration; `Send` of the lot to the winner (or the seller), payout of everything else to the seller |

## Mapping

| CF validator | JOUST |
|---|---|
| Mint entrypoint: the auction token, minted when the seller locks the asset | The instance's one-shot thread token (minted by `deploy`) |
| `AuctionDatum(seller, highestBidder, highestBid, expiration, assetPolicy, assetName)` | `State`, plus `assetQty` and `minBid`; `highestBidder` empty bytes → `Optional<byte[]>` / `Option<Key>` |
| Seller signs the mint; the asset is in the output | `deploy` signed by the seller (`ctx.caller()`), then `lot` (`@SignedBy("seller")`, `accepted` = the lot) |
| `Bid`: not expired (`upper bound <= expiration`) | `@ValidBefore("expiration")` / `before expiration` |
| `Bid`: higher bid, bidder signed, datum fields unchanged, value non-decreasing | `ctx.received()` checked; `ctx.caller()` is a required signer; the next state is built by the method, the exact datum and value are checked by the generated validator |
| `Bid`: previous bidder refunded (`>= highestBid` to any output at that key) | A `Payout` of exactly `highBid`, tagged with this input (no double satisfaction) |
| `End` after expiration (`lower bound >= expiration`) | `@ValidAfter("expiration")` / `after expiration` on the destroy |
| `End` with bids: the seller gets `>= highestBid`, the winner the asset | `Payouts.of(seller, ctx.balance())` + `Sends.of(wallet(winner), funds.held())` |
| `End` without bids: the seller signs | `Require.that(caller == seller)` in the no-bid branch; the lot is sent back to the seller |
| `Withdraw` redeemer (always fails) | Omitted: a method that cannot succeed is not needed |

## What differs, and why

- **Two steps to open.** CF locks the asset in the minting transaction. A JOUST `@Init` cannot take native assets yet
  (Java: `@Init` cannot return `accepted`, only `@OwnedInit` can; .jsc: `JSC0426`), so the seller opens the auction
  and then puts the lot in with `lot`. Bids are refused until the lot is held, and `lot` runs only once.
- **A minimum bid** (`minBid`) is a field of its own; in CF the seller's initial `highestBid` plays that role.
- **Exact amounts.** The seller receives everything the instance holds (winning bid + the min-ADA deposit the seller
  paid at deploy), and the refund is exact, where CF checks "at least" against any output to that key.
- **The lot goes to the winner's enterprise address** (a `Send`; never the fee payer's base address, ADR-0007 D6).
- **Settling** with a winner is open to anyone, as in CF. Without bids only the seller settles, as in CF.

## Run

```
./gradlew test --tests 'com.example.cftemplates.auction.*' --rerun
```

Needs Yaci DevKit. Each test mints its lots with `DevKit.mintToken`, runs two auctions with an 80 s expiration
(one with two bids, one without), checks the refund, the refusals (too low, seller bidding, settling early, a
stranger settling an unsold auction), then waits for the expiration and settles both. About 100 s per test.
