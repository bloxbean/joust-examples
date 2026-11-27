# Lottery (JOUST): `Lottery` / `LotteryJsc`

The Cardano Foundation "lottery" template as a JOUST state contract: a two-player commit-reveal game. Each player
commits to `blake2b_256(secret)` and stakes the same amount; player 1 reveals before `endReveal`, player 2 before
`endReveal + delta`; the parity of the sum of the secrets (read as unsigned big-endian integers) picks the winner: odd
pays player 1, even player 2. A player who does not reveal in time loses the pot.

- Java: `Lottery.java` (this directory)
- .jsc: `src/main/jsc/com/example/cftemplates/lottery/LotteryJsc.jsc` (+ `LotteryJsc.abi.json`)
- Test: `src/test/java/com/example/cftemplates/lottery/LotteryDevnetTest.java`

## State

`{ player1, player2, commit1, commit2: Option<Bytes>, n1: Option<Bytes>, n2: Option<Bytes>, stake, endReveal, delta }`

## Protocol in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1a. Create | `deploy(p1, player2, commit1, endReveal, delta, stake)` (`@Init @Payable`) | player 1 | `received > 0`, 32-byte commitment, `delta > 0`, `endReveal` in the future |
| 1b. Join | `join(p2, commit2, stake)` (`@Payable @SignedBy("player2") @ValidBefore("endReveal")`) | player 2 | not joined yet, 32-byte commitment != `commit1`, `received == stake` |
| 2. Reveal 1 | `reveal1(p1, n1)` (`@SignedBy("player1") @ValidBefore("endReveal")`) | player 1 | player 2 joined, not revealed, `blake2b_256(n1) == commit1` |
| 3. Reveal 2 | `reveal2(p2, n2)` (`@SignedBy("player2")`, `Clock.before(endReveal + delta)`) | player 2 | n1 revealed, n2 not, `blake2b_256(n2) == commit2` |
| 4. Settle | `settle(anyone)` (`@Destroy`, open) | anyone | both revealed; pays everything to the parity's winner |
| T1. Timeout 1 | `timeout1(p2)` (`@SignedBy("player2") @ValidAfter("endReveal")`) | player 2 | player 2 joined, n1 not revealed |
| T2. Timeout 2 | `timeout2(p1)` (`@SignedBy("player1")`, `Clock.after(endReveal + delta)`) | player 1 | n1 revealed, n2 not |
| (added) Abandon | `abandon(p1)` (`@SignedBy("player1")`) | player 1 | player 2 never joined |

## Mapping

| CF validator | JOUST |
|---|---|
| MINT `Create`: both players sign, one LOTTERY_TOKEN | `@Init` by player 1 + `join` by player 2; the thread token is the game token |
| `@Param gameIndex` (one script per game) | not needed: every instance has its own thread token under one script |
| MINT `BurnToken` | every destroy burns the thread token |
| Reveal/timeout/settle SPEND redeemers | one `@Action` or `@Destroy` each; "continuing output" and "script consumed" are the generated validator's |
| `n1`, `n2` empty bytes = unrevealed | `Optional<byte[]>` / `Option<Bytes>` |
| `byteStringToInteger(n1) + byteStringToInteger(n2)`, `% 2 == 1` | Java `ByteStringLib.byteStringToInteger(true, n)`; .jsc `toInt(n)` from `std/bytes` (the same function) |
| Lower bound >= deadline | `@ValidAfter` / `after f`, or `Clock.after(ctx, endReveal + delta)` / `require(after(endReveal + delta))` for a sum |

## What differs, and why

- **Creation in two calls.** A JOUST init has one caller; CF's creation needs both signatures in one transaction. Player
  1 names player 2, who joins with their commitment and the same stake (`received == stake`), or never joins and player
  1 `abandon`s.
- **Hardening the two-call opening.** `join` must happen before `endReveal` (a late join would leave player 1 no time
  to reveal and hand player 2 `timeout1`); `reveal1` waits for player 2's commitment (else player 2 could pick a winning
  secret); `join` refuses `commit2 == commit1` (copying player 1's commitment and then their revealed secret would make
  the sum even every time); `timeout1` needs player 2 to have joined.
- **`settle` is open.** CF requires the winner's signature; here the payout goes to the winner whoever submits it.
- The pot (both stakes plus player 1's min-ADA deposit) goes to the winner in one payout.

## Run

```
./gradlew test --tests 'com.example.cftemplates.lottery.*' --rerun
```

Needs Yaci DevKit. Each test plays a full game (Java: odd sum, player 1 wins; .jsc: even sum, player 2 wins) with
wrong reveals and a copied commitment refused, an abandoned game, and a timeout game (`endReveal` ~45 s out, delta
20 s) where player 1 never reveals and player 2 claims `timeout1` after `endReveal`.
