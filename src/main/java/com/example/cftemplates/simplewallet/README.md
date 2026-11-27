# Simple Wallet (CF template `simplewallet`) in JOUST

Owner-controlled funds that leave the wallet only against payment intents the owner approved. The owner approves
("proposes") a payment of an amount to a recipient; the payment is then executed, which pays the recipient exactly that
amount and uses the intent up. The owner can cancel an intent, withdraw directly, and close the wallet.

Contracts: `SimpleWallet` (Java, this directory) and `SimpleWalletJsc` (`src/main/jsc/.../simplewallet/`).

## Protocol flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| Open | `SimpleWalletClient.deploy(rt, owner, lovelace)` | anyone (becomes owner) | `@Payable` init |
| Deposit | `w.deposit(anyone, lovelace)` | anyone | `@Payable`, `received > 0` |
| Approve | `w.propose(owner, recipient, amount, memo)` | owner only | appends `Payment(nextId, recipient, amount, memo)` |
| Execute | `w.execute(anyone, id)` | anyone (a relayer) | the intent exists and the balance covers it; pays the recipient, removes it |
| Cancel | `w.cancel(owner, id)` | owner only | removes the intent |
| Withdraw | `w.withdraw(owner, amount)` | owner only | `0 < amount <= balance` |
| Close | `w.close(owner)` | owner only | `@Destroy`: everything to the owner |

## Mapping (CF validators -> JOUST)

| CF | JOUST |
|---|---|
| `CfWalletFundsValidator` UTxOs (the funds) | The instance's value (`ctx.balance()`) |
| `CfSimpleWalletValidator` MINT `MintIntent`: owner signs, 1 INTENT_MARKER to the wallet script with a `PaymentIntent` datum | `@Action @SignedBy("owner") propose`: a `Payment` appended to `State.intents` (ids from `nextId`) |
| `PaymentIntent(recipient address, lovelaceAmt, data)` | `Payment(id, recipient key, amount, memo)` |
| Funds SPEND `ExecuteTx`: owner signs, recipient gets exactly the amount, marker burned | `@Action execute(id)`: payout of exactly `amount` to the recipient (exact value checked by the validator), intent removed from the state |
| MINT `BurnIntent`: owner burns a marker | `@Action @SignedBy("owner") cancel(id)` |
| Funds SPEND `WithdrawFunds`: owner signs | `withdraw(amount)` (partial) and `@Destroy close` (everything) |
| Two validators linked by `walletPolicyId` | One contract: no cross-script link to get wrong |

## What differs, and why

- **Execution is open (anyone, e.g. a relayer).** CF requires the owner's signature on the execution too. Here the
  owner's approval is the `propose` call; once approved, anyone may trigger the payment, which can only pay exactly the
  approved amount to the approved recipient. Add `@SignedBy("owner")` to `execute` to keep CF's rule.
- **Intents live in the datum**, not as marker-token UTxOs: the list is bounded by `maxDatumBytes` (1024 here, roughly
  a dozen pending intents). For many concurrent payers, JOUST's `@Batched` intents (ADR-0004) or owned objects (one
  per intent) are the scalable alternatives.
- **Recipients are key hashes** paid at their enterprise address (`Payouts`). Paying an arbitrary address (a script, a
  base address) would use `Sends` with an `Address` field.
- **Partial withdrawal and close** instead of CF's single "withdraw any funds UTxO".

## Run the test

```
./gradlew acceptJscAbi compileJava
./gradlew test --tests 'com.example.cftemplates.simplewallet.*' --rerun   # needs Yaci DevKit
```

`SimpleWalletDevnetTest` (Java and .jsc): deposit, propose two intents (a stranger's propose refused), a relayer
executes one (the recipient's enterprise balance is exactly the amount; executing it again is refused), the owner
cancels the other (the relayer's cancel and executing it afterwards refused), an intent beyond the balance is refused,
withdraw and close (strangers refused).
