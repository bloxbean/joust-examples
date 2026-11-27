# Identity (CF template `identity`, "decentralized identity")

An on-chain identity: an **owner** plus **delegates**, each valid until a time. The owner transfers ownership and
adds or removes delegates; anyone can read the identity and ask whether a key is a delegate at a given time.

Contracts: [`Identity.java`](Identity.java) and its .jsc twin
[`IdentityJsc.jsc`](../../../../../jsc/com/example/cftemplates/identity/IdentityJsc.jsc).
CF original: `julc-examples/.../cftemplates/identity/onchain/CfIdentityValidator.java`.

## Flow

| Step | Java | .jsc |
|---|---|---|
| The caller creates an identity it owns | `@Init create` | `init()` |
| Transfer ownership | `@Action @OnlyOwner transferOwner(newOwner)` | `action transferOwner(newOwner) only owner` |
| Add a delegate until `expiresAt` (in the future) | `@Action @OnlyOwner addDelegate(delegate, expiresAt)` | `action addDelegate(delegate, expiresAt) only owner` |
| Remove a delegate | `@Action @OnlyOwner removeDelegate(delegate)` | `action removeDelegate(delegate) only owner` |
| Read | `@View isDelegate(key, at)`, `delegateCount`, `owner` | `view isDelegate(key, atTime)`, `delegateCount`, `ownerKey` |
| Close | `@Destroy @OnlyOwner close` (deposit back) | `destroy close() only owner` |

## Mapping

| CF validator | JOUST |
|---|---|
| Datum `IdentityDatum(owner, List<Delegate(key, expires)>)` | State `{owner, delegates}`: Java `JulcMap<byte[], BigInteger>` kept canonical with `SortedMaps`; .jsc `Map<Key, Int>` |
| Find own input, the single continuing output, decode both datums, compare lovelace | Generated: thread token, exactly one continuing output, inline datum == the method's result, exact value |
| `TransferOwner`: new datum has `newOwner`, delegates unchanged | `transferOwner`: returns `{newOwner, delegates}` (and refuses the current owner) |
| `AddDelegate`: absent before, present after, not the owner, `upperBound <= expires`, size + 1 | `addDelegate`: `!containsKey`, not the owner, `Clock.before(ctx, expiresAt)` / `before(expiresAt)`, then `put` |
| `RemoveDelegate`: present before, absent after, size − 1 | `removeDelegate`: `containsKey`, then `remove` |
| (no read path) | Views, off chain, no transaction |
| (no close path) | `close`: the owner ends the identity and takes the min-ADA deposit back |

## What differs

- The CF validator checks a hand-built next datum against the redeemer; here the next state *is* the method's
  result, so the "exactly one delegate added/removed" and "delegates unchanged" checks follow from the code.
- A map instead of a list: a key appears once by construction, lookups are by key.
- A delegate is valid while `at < expiresAt` (the view); the CF template stores the time but leaves its meaning to
  readers.

## Run

```
./gradlew test --tests 'com.example.cftemplates.identity.*' --rerun
```

`IdentityDevnetTest` (DevKit): two delegates added (a duplicate, the owner, an expired one and a stranger's add
refused), one removed, ownership transferred, the old owner refused afterwards, the new owner closes, in Java and .jsc.
