# Token transfer (CF template "token transfer") in JOUST

Tokens of one native asset are locked for a receiver, who alone can take them, and no token can leak anywhere else.
An instance that holds no tokens can be closed (the CF escape hatch).

- Java: `TokenTransfer.java`. .jsc: `src/main/jsc/com/example/cftemplates/tokentransfer/TokenTransferJsc.jsc`.
- Test: `src/test/java/com/example/cftemplates/tokentransfer/TokenTransferDevnetTest.java`.

## Flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| 1 | `deploy(owner, receiver, policy, name)` (`@Init`) | anyone (the owner) | receiver and policy are 28 bytes |
| 2 | `deposit(anyone, amount, lovelace, Assets.of(policy, name, amount))` (`@Action @Payable`, `accepted`) | anyone | `amount > 0`; exactly that much of that asset, plus any lovelace |
| 3a | `claim(receiver)` (`@Destroy @SignedBy("receiver")`) | only the receiver | tokens are held; sends every token and pays all the lovelace to the receiver |
| 3b | `reclaim(owner)` (`@Destroy @SignedBy("owner")`) | only the owner | no tokens held (the escape hatch); pays the lovelace back to the owner |

## Mapping

| CF validator | JOUST |
|---|---|
| `@Param receiver, policy, assetName` (one script per receiver and asset) | State fields `receiver, policy, name` (one contract, one instance per transfer) |
| Lock: send ADA (+ tokens) to the script address | `deploy`, then `deposit` with the tokens (`accepted`) |
| Guarded spend: the asset is present (`> 0`) | `claim` requires `funds.held()` to hold the asset |
| Guarded spend: the receiver signs | `@SignedBy("receiver")` / `only receiver` |
| Anti-drain: no non-ADA token in an output that is not at the script | The exact value check: `deposit` accepts only `(policy, name)` (any other asset fails `funds.received == accepted`), so the instance only ever holds that asset; `claim` sends exactly `funds.held()` to the receiver and nowhere else |
| Escape hatch: an input without the policy spends freely | `reclaim`, allowed only when no tokens are held |

## What differs, and why

- **An owner.** A JOUST destroy must pay what the instance holds to someone, so the escape hatch needs a recipient.
  CF lets anyone spend an ADA-only UTxO; here the account that opened the transfer (and paid its min-ADA deposit)
  takes the lovelace back. Anyone may still `deposit`.
- **Deposits are checked going in**, not only going out: a foreign token can never enter the instance, so it can
  never block the claim or leak through it.
- **The claim ends the instance** and pays the receiver everything, tokens and lovelace (the deposit included),
  to the receiver's enterprise address.
- An instance holding no tokens cannot be claimed (CF's guarded path also requires the asset); it is reclaimed.

## Run

```
./gradlew test --tests 'com.example.cftemplates.tokentransfer.*' --rerun
```

Needs Yaci DevKit. Each test mints its tokens with `DevKit.mintToken`, deposits twice, checks the refusals (a foreign
asset or a same-named token of another policy, a wrong amount, a stranger's claim, reclaiming while tokens are held),
lets the receiver claim (checks the token balance), and runs the escape hatch on a second, empty instance.
