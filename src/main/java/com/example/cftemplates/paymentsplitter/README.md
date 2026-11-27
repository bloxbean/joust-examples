# Payment splitter (CF template `paymentsplitter`)

Funds shared **equally** among a fixed list of payees. Anyone can pay in; a payee triggers the split.

Contracts: [`PaymentSplitter.java`](PaymentSplitter.java) and its .jsc twin
[`PaymentSplitterJsc.jsc`](../../../../../jsc/com/example/cftemplates/paymentsplitter/PaymentSplitterJsc.jsc).
CF original: `julc-examples/.../cftemplates/paymentsplitter/onchain/CfPaymentSplitterValidator.java`.

## Flow

| Step | Java | .jsc |
|---|---|---|
| Lock the first funds for the payees (≥ 1, distinct) | `@Init @Payable lock(payees)` | `init(payees) payable` |
| Anyone deposits | `@Action @Payable deposit` | `action deposit() payable` |
| A payee pays every payee `balance / n` of the funds beyond the deposit; the splitter stays | `@Action release` | `action release() open` |
| A payee pays out everything and ends the splitter; the remainder goes to the caller | `@Destroy split` | `destroy split() open` |

## Mapping

| CF validator | JOUST |
|---|---|
| Script parameter `payees` (one script per group) | State `{payees}`: one script, many splitters; keys checked at creation |
| Any spend whose outputs all go to payees and give each payee the same *net* amount (outputs minus inputs, fee adjusted) | The contract computes the payouts (`share = balance / n` each) and the validator requires exactly those outputs |
| No caller restriction | `release` / `split` require `caller ∈ payees` |
| Rounding left to the transaction builder | `split`: the remainder (`balance - n * share`) goes to the calling payee; `release`: it stays for next time |

## What differs

- The CF check on net amounts makes the fee payer's change part of the rule, which is fragile (a payee who pays the
  fee must receive exactly the others' amount plus change). JOUST's payouts are explicit, so the fee and the change
  are outside the rule.
- `release` is new: it splits what the splitter holds beyond its min-ADA deposit (`ctx.balance()` in an action) and
  keeps the instance for more deposits. `split` is the CF behaviour: everything goes out, deposit included.
- A payee's share must be at least the ledger's minimum UTxO (about 1 ADA), or the transaction is rejected.

## Run

```
./gradlew test --tests 'com.example.cftemplates.paymentsplitter.*' --rerun
```

`PaymentSplitterDevnetTest` (DevKit, 3 payees): duplicate payees refused; a deposit, a stranger's `release` refused,
a `release` paying 12 ADA to each payee; another deposit, a stranger's `split` refused, and a `split` paying equal
shares with the remainder to the caller, in Java and .jsc.
