# Vesting (CF template `vesting`)

Funds are locked for a **beneficiary** until a time (`lockUntil`, POSIX ms). The beneficiary can claim them once
that time has passed; the **owner** who locked them can take them back at any time.

Contracts: [`Vesting.java`](Vesting.java) and its .jsc twin
[`VestingJsc.jsc`](../../../../../jsc/com/example/cftemplates/vesting/VestingJsc.jsc).
CF original: `julc-examples/.../cftemplates/vesting/onchain/CfVestingValidator.java`.

## Flow

| Step | Java | .jsc |
|---|---|---|
| The owner locks funds, naming the beneficiary and `lockUntil` | `@Init @Payable lock(beneficiary, lockUntil)` | `init(beneficiary, lockUntil) payable` |
| The beneficiary claims everything after `lockUntil` | `@Destroy @SignedBy("beneficiary") @ValidAfter("lockUntil") claim` | `destroy claim() only beneficiary after lockUntil` |
| The owner reclaims everything, any time | `@Destroy @OnlyOwner reclaim` | `destroy reclaim() only owner` |

## Mapping

| CF validator | JOUST |
|---|---|
| Datum `VestingDatum(lockUntil, owner, beneficiary)` on a plain script UTxO | State `{owner, beneficiary, lockUntil}`, the inline datum of a thread-token UTxO |
| Whoever builds the lock tx writes any datum | `lock` sets `owner = caller` (signed) and checks the beneficiary is a 28-byte key |
| `signedBy(owner)` → any spend | `reclaim`: owner signs, pays the whole balance to the owner |
| `signedBy(beneficiary) && lowerBound >= lockUntil` | `claim`: `@SignedBy` + `@ValidAfter` (the client picks a window that starts after `lockUntil`) |
| Outputs unconstrained: the signer sends the funds anywhere | The payout goes to the signer's key (its enterprise address), and must be the whole balance |

## What differs

- Both paths end the instance and pay *everything*, the min-ADA deposit included. The CF validator lets the signer
  route the funds anywhere; JOUST pays the named key, so a beneficiary cannot be tricked into a transaction that pays
  someone else, and the thread token rules out a fake "vesting" UTxO with a forged datum.
- `@ValidAfter` checks a finite lower bound; the CF code's `IntervalLib.finiteLowerBound` returns -1 for an infinite
  one, which happens to fail safe there.

## Run

```
./gradlew test --tests 'com.example.cftemplates.vesting.*' --rerun
```

`VestingDevnetTest` (DevKit): `claim` refused before `lockUntil` and refused to a stranger, a stranger's `reclaim`
refused, an owner `reclaim` on a second instance, then the beneficiary's `claim` after `lockUntil`, in Java and .jsc.
