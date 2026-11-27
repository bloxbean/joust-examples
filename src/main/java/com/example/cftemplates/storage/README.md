# Storage (CF template "storage") in JOUST

Immutable on-chain records: audit snapshot commitments. Each snapshot is anchored on chain as a one-shot NFT locked
with its record, and nothing can ever spend it.

- Java: `Storage.java`. .jsc: `src/main/jsc/com/example/cftemplates/storage/StorageJsc.jsc`.
- Test: `src/test/java/com/example/cftemplates/storage/StorageDevnetTest.java`.

## Flow in JOUST calls

| Call | Who | Rule |
|---|---|---|
| `deploy(publisher, snapshotId, kind, commitment)` (`@Init`) | anyone | `snapshotId` is 1 to 64 bytes; `commitment` is 32 bytes; stamps `publishedAt` (the window's start) and `publisher` (the caller) |
| `at(runtime, instanceId)`, `state()`, views `snapshot()`, `commitmentHash()`, `published()`, `recordId()` | anyone, off chain | read the record |

There is nothing else: no `@Action`, no `@Destroy`. The generated validator has no transition to accept, so the
instance's UTxO can never be spent and its record never changes. The processor warns (`this @StateContract has no
@Destroy method: ... its min-ADA deposit ... is locked forever`): here that is the point.

## Mapping

| CF validator | JOUST |
|---|---|
| Mint: consumes the seed UTxO (`@Param seedTxHash, seedIndex`), one-shot | `deploy` consumes a seed UTxO and mints the instance's one-shot thread token: that token is the snapshot's NFT |
| Mint: exactly 1 token named `sha2_256(snapshotId)` | The thread token, named by the instance id; `sha2_256(snapshotId)` is the `recordId()` view |
| Output at the script with `RegistryDatum(snapshotId, snapshotType, commitmentHash, publishedAt)` | `State(snapshotId, kind, commitment, publishedAt, publisher)`, the inline datum the validator checks at creation |
| `commitmentHash` is 32 bytes, `snapshotId` non-empty | `Require.that` in the `@Init` (and an upper bound of 64 bytes on the id, to bound the datum) |
| `SnapshotType` = `Daily` / `Monthly` | Java: `sealed interface Kind permits Daily, Monthly`; .jsc: `enum Kind { Daily, Monthly }` (same encoding) |
| Spend: always `false` | No action and no destroy: no client method spends, and the validator refuses any spend |

## What differs, and why

- **One contract for every snapshot.** CF applies the policy to a seed per snapshot, so each snapshot has its own
  script. Here one contract serves all snapshots, and each instance is one-shot by construction.
- **`publishedAt` is checked.** CF takes it from the datum as given; here it is the transaction's validity start
  (`ctx.validFrom()` / `windowStart()`), at most `maxValidityMs` (2 minutes) before the real time, and the record
  also names its publisher.
- The NFT's name is the instance id rather than `sha2_256(snapshotId)`; the CF name is still available as a view.

## Run

```
./gradlew test --tests 'com.example.cftemplates.storage.*' --rerun
```

Needs Yaci DevKit. Each test publishes two snapshots (daily and monthly), reads them back by instance id, checks that
malformed records are refused, and builds a raw spend of a record with cardano-client-lib (any redeemer, everything to
the attacker): the script refuses it (`Script evaluation failed for Spend[0]`), and the record is still there.
