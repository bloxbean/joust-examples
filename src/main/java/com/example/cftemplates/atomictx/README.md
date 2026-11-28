# Atomic transaction (CF template "atomic transaction") in JOUST

Shows that a Cardano transaction lands whole or not at all. CF combines a spend that always succeeds with a mint that
needs a password: with a wrong password the mint fails and the spend is rolled back with it.

- Java: `AtomicTx.java`. .jsc: `src/main/jsc/com/example/cftemplates/atomictx/AtomicTxJsc.jsc`.
- Test: `src/test/java/com/example/cftemplates/atomictx/AtomicTxDevnetTest.java`.

## Flow in JOUST calls

| Call | Who | Rule |
|---|---|---|
| `deploy(owner, sha2_256(password))` (`@Init`) | anyone (the owner) | the hash is 32 bytes; the token name is `blake2b_224(instance id)` |
| `mint(caller, password)` (`@Action`, `mint` + `sends`) | anyone | `sha2_256(password) == passwordHash`; mints 1 token of the contract's own policy and sends it to the caller |
| `deposit(anyone, lovelace)` (`@Action @Payable`) | anyone | adds ADA |
| `withdraw(anyone, amount)` (`@Action`, payout) | anyone | `0 < amount <= ctx.balance()`; pays the caller (the CF "always succeeds" spend) |
| `close(owner)` (`@Destroy`) | only the owner | pays everything left to the owner |

The atomicity demo, with two instances A and B:

```java
Compose.of(runtime, alice)
        .add(() -> a.withdraw(alice, 5 ADA))      // would succeed on its own
        .add(() -> b.mint(bob, WRONG))            // fails: "wrong password"
        .submit();                                // refused: A unchanged, alice paid nothing, nothing minted
// the same composition with the right password: one transaction, both effects land
```

## Mapping

| CF validator | JOUST |
|---|---|
| `@MultiValidator` with a MINT and a SPEND entrypoint | One `@StateContract`: its policy mints the instance tokens and the user tokens; its spend runs the actions |
| Mint: `redeemer.password() == "super_secret_password"` (hard-coded) | `mint(password)`: `sha2_256(password)` equals the hash stored per instance; the `mint` component (Java) / `mint(tokenName, 1)` (.jsc) mints, a `Send` delivers |
| Spend: always `true` | `deposit` / `withdraw`: open to anyone, as "always succeeds"; the generated validator still checks the thread token, datum and value |
| One transaction holding the spend and the mint | `Compose`: a `withdraw` on instance A and a `mint` on instance B in one transaction |

## What differs, and why

- **Where the refusal happens.** JOUST runs the same method on the JVM before it builds anything, so the wrong
  password is refused while composing (`RequireException: wrong password`) and nothing is submitted. On chain the
  ledger would refuse the transaction as a whole anyway: B's validator fails, so A's spend never applies. Either way
  the test sees A unchanged.
- **Two instances, one policy.** Both calls are of the same contract. Only B mints (`ByAction` names B's input); A's
  `withdraw` declares no mint and accepts a transaction where another transition of the policy owns the mint.
- **The password is stored as a hash**, per instance. It still travels in the redeemer, so it is public once it has
  been used, as in CF.
- **`close`** (owner only) is added so the min-ADA deposit is not locked forever.

## Run

```
./gradlew test --tests 'com.example.cftemplates.atomictx.*' --rerun
```

Needs Yaci DevKit. Note: the composition is paid by alice, one of the callers. With a third account as the payer
(three signers), the transaction was rejected with `FeeTooSmallUTxO`: the runtime gives QuickTx every key through one
`withSigner`, which QuickTx counts as one witness when it estimates the fee.
