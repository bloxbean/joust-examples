# Escrow (JOUST): `TradeEscrow` / `TradeEscrowJsc`

The Cardano Foundation "escrow" template as a JOUST state contract: a two-phase peer-to-peer swap. The initiator locks
an amount, a recipient locks theirs, then both sign to swap the amounts; or either party cancels and each takes their
own amount back.

- Java: `TradeEscrow.java` (this directory)
- .jsc: `src/main/jsc/com/example/cftemplates/escrow/TradeEscrowJsc.jsc` (+ `TradeEscrowJsc.abi.json`)
- Test: `src/test/java/com/example/cftemplates/escrow/TradeEscrowDevnetTest.java`

## State

`{ initiator, initiatorAmount, recipient: Optional/Option<Key>, recipientAmount, signers: List<Key>, threshold }`

## Protocol in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1. Initiate | `deploy(initiator, amount)` (`@Init @Payable`) | anyone | `received > 0`; `signers = [initiator]`, `threshold = 1` |
| 2. Recipient deposit | `deposit(recipient, amount)` (`@Action @Payable`) | anyone but the initiator | no recipient yet, `received > 0`; `signers` = both keys, strictly ascending; `threshold = 2` |
| 3a. Complete | `complete(caller, cosigner)` (`@Destroy @Quorum(keys = "signers", threshold = "threshold")`) | both parties | a recipient exists; the recipient gets `initiatorAmount`, the initiator `recipientAmount` plus the deposit |
| 3b. Cancel | `cancel(caller)` (`@Destroy`, open) | initiator; after a deposit, either party | each party gets their own amount back (the deposit goes to the initiator) |

## Mapping

| CF validator | JOUST |
|---|---|
| `Initiation` / `ActiveEscrow` datum variants | one state record; the phase is whether `recipient` is present |
| `RecipientDeposit` redeemer with `recipient`, `recipientAmount` | `deposit`: the recipient is `ctx.caller()` (signed), the amount is `ctx.received()` |
| "output lovelace increased by at least the deposit" | exact value: the generated validator requires the new UTxO to hold exactly the old value plus `received` |
| `CompleteTrade`: both parties sign | `@Quorum` / `quorum signers threshold` over state fields: 2 of the 2 keys after the deposit |
| `CancelTrade`: tag 0 initiator only, tag 1 either party | `cancel`: a `match` on `recipient` (Java: `isPresent()` and two helpers) |
| `checkPayment` per party, "no continuing output" | payouts returned by the destroy; the validator checks them, burns the thread token and requires the payouts to allocate the whole balance |

## What differs, and why

- **The quorum lives in the state.** JOUST's quorum names a `List<Key>` and an `Int` field. Before the deposit the
  initiator alone is a well-formed quorum (threshold 1), but `complete` also requires a recipient, so it cannot run.
  After the deposit the keys are stored in strictly ascending byte order (`<` on `Bytes` in .jsc,
  `ByteStringLib.lessThan` in Java): the generated validator refuses any output state whose quorum is not well formed
  (keys strictly ascending, 28 bytes, 1 <= threshold <= count).
- **No recipient chosen in advance**, as in CF: the first caller other than the initiator who deposits becomes the
  recipient. The initiator decides whether to complete.
- **The min-ADA deposit** (paid by the initiator at creation) goes back to the initiator on `complete` and `cancel`.
- CF's escrow tracks lovelace only; so does this port.

## Run

```
./gradlew test --tests 'com.example.cftemplates.escrow.*' --rerun
```

Needs Yaci DevKit (Yaci Store on `:8080`, admin on `:10000`). `java()` and `jsc()` each run one completed trade
(refused first with one signature, by either party), a cancel before the deposit and a cancel after it.
