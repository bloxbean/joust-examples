# Bet (JOUST): `Bet` / `BetJsc`

The Cardano Foundation "bet" template as a JOUST state contract: a two-player wager settled by an oracle key. Player 1
opens the bet with the stake, naming the oracle and the expiration; player 2 matches the stake before the expiration;
after it, the oracle names the winner, who takes the pot.

- Java: `Bet.java` (this directory)
- .jsc: `src/main/jsc/com/example/cftemplates/bet/BetJsc.jsc` (+ `BetJsc.abi.json`)
- Test: `src/test/java/com/example/cftemplates/bet/BetDevnetTest.java`

## State

`{ player1, player2: Optional/Option<Key>, oracle, stake, expiration }`

## Protocol in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1. Create | `deploy(player1, oracle, expiration, stake)` (`@Init @Payable`) | player 1 | `received > 0`, oracle is not player 1, expiration in the future (`Clock.before`) |
| 2. Join | `join(player2, stake)` (`@Action @Payable @ValidBefore("expiration")`) | anyone but player 1 and the oracle | no player 2 yet, `received == stake` |
| 3. Announce | `announce(oracle, winner)` (`@Destroy @SignedBy("oracle") @ValidAfter("expiration")`) | the oracle | player 2 joined, `winner` is a player; pays the whole pot to the winner |
| (added) Cancel | `cancel(player1)` (`@Destroy @SignedBy("player1")`) | player 1 | nobody joined; the stake goes back |

## Mapping

| CF validator | JOUST |
|---|---|
| MINT purpose: player 1 signs, player 2 empty, oracle != player 1, upper bound <= expiration | `@Init`: the caller is player 1 (signed), `player2 = None`, `require(oracle != caller)`, `Clock.before(ctx, expiration)` / `before(expiration)` |
| Bet token minted with the bet | the JOUST thread token, minted by the init and burned by a destroy |
| `Join`: player 2 signs, fields unchanged, pot doubled, before expiration | `join`: `player2 = caller`; the exact datum check keeps the other fields; `received == stake` plus the exact value check is "pot doubled"; `@ValidBefore` / `before expiration` |
| `AnnounceWinner(winner)`: oracle signs, after expiration, payout to winner | `announce(winner)` with `@SignedBy("oracle")` + `@ValidAfter("expiration")` (`only oracle after expiration`); the payout is checked by the validator |
| `emptyByteString` as "no player 2" | `Optional<byte[]>` / `Option<Key>` |

## What differs, and why

- **`cancel` is new.** CF has no way out when nobody joins, so player 1's stake would stay locked; JOUST warns about
  instances without an exit, and a cancel while nobody has joined is the natural one.
- **Exact payouts.** CF only checks that *some* output pays the winner; JOUST pays the whole balance (both stakes plus
  the min-ADA deposit player 1 put up) to the winner, and the validator requires the payouts to allocate it all.
- The oracle is any 28-byte key (checked in Java with `ByteStringLib.length`, in .jsc by the `Key` type).

## Run

```
./gradlew test --tests 'com.example.cftemplates.bet.*' --rerun
```

Needs Yaci DevKit. Each test uses an expiration ~45 s out: player 2 joins, a second join and an early announce are
refused, a second bet is cancelled by player 1, then after the expiration a non-oracle announce and a non-player
winner are refused and the oracle pays the winner.
