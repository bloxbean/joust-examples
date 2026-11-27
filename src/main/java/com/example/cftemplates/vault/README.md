# Withdrawal vault (CF template `vault`)

A vault with a **two-phase, delayed withdrawal**: the owner requests an amount, waits `waitTime`, then completes the
withdrawal, and can cancel a pending request at any time. If the owner's key is stolen, the thief cannot drain the
vault at once: the request sits on chain for `waitTime`, and the owner cancels it.

Contracts: [`WithdrawalVault.java`](WithdrawalVault.java) and its .jsc twin
[`WithdrawalVaultJsc.jsc`](../../../../../jsc/com/example/cftemplates/vault/WithdrawalVaultJsc.jsc).
CF original: `julc-examples/.../cftemplates/vault/onchain/CfVaultValidator.java`.

## Flow

| Step | Java | .jsc |
|---|---|---|
| The owner opens the vault with `waitTime` (ms) | `@Init @Payable open(waitTime)` | `init(waitTime) payable` |
| Anyone deposits | `@Action @Payable deposit` | `action deposit() payable` |
| The owner requests `amount` | `@Action @OnlyOwner request(amount)` | `action request(amount) only owner` |
| After `since + waitTime`, the owner takes it | `@Action @OnlyOwner complete` (pays `amount`) | `action complete() only owner` |
| The owner cancels a pending request | `@Action @OnlyOwner cancel` | `action cancel() only owner` |
| The owner closes an empty vault | `@Destroy @OnlyOwner close` (deposit back) | `destroy close() only owner` |

## Mapping

| CF validator | JOUST |
|---|---|
| Script parameters `owner`, `waitTime` | State `owner`, `waitTime` (one script, many vaults) |
| `Withdraw`: re-lock the funds with `WithdrawDatum(lockTime)`, `lockTime <= lowerBound` | `request(amount)`: `pending = Some(Withdrawal(amount, since = validTo))` in the same state UTxO |
| `Finalize`: `lowerBound >= lockTime + waitTime`, outputs free | `complete`: `Clock.after(ctx, since + waitTime)` / `require(after(since + waitTime))`, pays `amount` to the owner |
| `Cancel`: funds back to the script | `cancel`: `pending = None` |
| `signedBy(owner)` on every path | `@OnlyOwner` / `only owner` on every owner path |
| (no deposit path) | `deposit`, open to anyone |

## What differs

- **The wait starts at the window's end.** The CF `Withdraw` accepts any `lockTime` not after the window's start, so
  a back-dated `lockTime` (even 0) lets a thief finalize at once. JOUST records `since = validTo` (Java
  `ctx.validTo()`, .jsc `windowEnd()` from `std/time`), the latest moment the request could have happened.
- **A request names an amount** and partial withdrawals keep the vault alive. `total` tracks the funds beyond the
  min-ADA deposit (exact value accounting keeps it honest), so `close` (only with no request pending and `total == 0`)
  returns just the deposit: every ADA leaves through request → wait → complete.
- **.jsc state shape.** Java keeps `Optional<Withdrawal>` with `{amount, since}`. In .jsc, `since` is a *time field*
  (set from `windowEnd()`, warning `JSC9003`), and the time rule taints a whole record that holds a time value: a
  `Withdrawal` record would make `amount` a time value too, so `pay(owner, w.amount)` is refused (`JSC0501`) and
  `total - w.amount` would turn `total` into a time field. The .jsc twin keeps `pending: Option<Int>` (the amount) and
  `since: Int` side by side.
- `finalize` is a reserved name (`JSC0211`; it is also `Object.finalize` in Java), hence `complete`.

## Run

```
./gradlew test --tests 'com.example.cftemplates.vault.*' --rerun
```

`WithdrawalVaultDevnetTest` (DevKit, `waitTime` 20 s): a stranger's request, an over-large request and a second
request refused; a cancel; then a full request, `complete` and `close` refused before the wait, a thief's `complete`
refused after it, the owner's `complete` paid, and `close` returning the deposit, in Java and .jsc.
