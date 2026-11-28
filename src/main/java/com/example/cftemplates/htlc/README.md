# HTLC (CF template `htlc`)

A hash time-locked contract: whoever reveals the **preimage** of a SHA-256 `secretHash` before `expiration` takes the
funds; after `expiration` only the **owner** can take them back. The building block of atomic swaps.

Contracts: [`Htlc.java`](Htlc.java) and its .jsc twin
[`HtlcJsc.jsc`](../../../../../jsc/com/example/cftemplates/htlc/HtlcJsc.jsc).
CF original: `julc-examples/.../cftemplates/htlc/onchain/CfHtlcValidator.java`.

## Flow

| Step | Java | .jsc |
|---|---|---|
| The owner locks funds behind `secretHash` until `expiration` | `@Init @Payable lock(secretHash, expiration)` | `init(secretHash, expiration) payable` |
| Anyone with the preimage claims, before `expiration` | `@Destroy @ValidBefore("expiration") guess(answer)` | `destroy guess(answer) open before expiration` |
| After `expiration`, the owner takes the funds back | `@Destroy @OnlyOwner @ValidAfter("expiration") withdraw` | `destroy withdraw() only owner after expiration` |

## Mapping

| CF validator | JOUST |
|---|---|
| Script parameters `secretHash`, `expiration`, `owner` (one script per HTLC) | State `{secretHash, expiration, owner}`: one script serves every HTLC, each a thread-token instance |
| Redeemer `Guess(answer)`: `sha2_256(answer) == secretHash && upperBound <= expiration` | `guess`: the same hash check (`CryptoLib.sha2_256` / `std/crypto`), `@ValidBefore` / `before expiration` |
| Redeemer `Withdraw`: `signedBy(owner) && lowerBound >= expiration` | `withdraw`: `@OnlyOwner` + `@ValidAfter` |
| Guess outputs unconstrained | `guess` pays the whole balance to `caller`, the key that signs the claim |
| `lock` writes any parameters | `lock` checks a 32-byte hash, a positive amount and an expiration in the future |

## What differs

- **The claimer signs and is paid.** The CF guess path lets the transaction send the funds anywhere; JOUST pays the
  caller's key. The answer is still public once the transaction is in the mempool, as in any HTLC: whoever's
  transaction lands first wins. Pick secrets that are revealed only for this purpose.
- `@ValidBefore` makes the client shorten the validity window so it ends by `expiration`; `Clock.before` in the body
  would use the default window. `lock` uses `Clock.before` (time annotations are not allowed on `@Init`).
- Both paths end the instance and pay everything, the min-ADA deposit included.

## Run

```
./gradlew test --tests 'com.example.cftemplates.htlc.*' --rerun
```

`HtlcDevnetTest` (DevKit): a wrong answer refused, the right one pays the claimer; on a second instance the owner's
`withdraw` refused before `expiration`, then after it a late `guess` and a stranger's `withdraw` refused and the
owner's `withdraw` paid, in Java and .jsc.
