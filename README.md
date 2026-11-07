# joust-examples

Examples for [JOUST](https://github.com/bloxbean/joust) (Java On UPLC STate): Cardano smart contracts written as a
state record plus pure Java methods. The same method runs on the JVM, to build the transaction, and on-chain, compiled
by [JuLC](https://github.com/bloxbean/julc), to validate it.

This project uses JOUST as an outside developer would: from the development snapshots in the BloxBean Maven
repository. Every scenario has a DevKit test that runs it end to end on a local [Yaci DevKit](https://devkit.yaci.xyz).

## Scenarios

| Package | Scenario | JOUST features |
|---|---|---|
| `counter` | A counter anyone increments; only the owner resets or closes | `@Init`, `@Action`, `@Destroy`, `@SignedBy` |
| `vault` | A time-locked vault | payouts, `@ValidAfter` |
| `escrow` | A two-party escrow with an arbiter | payouts, a deadline, the instance ending |
| `token` | An account-model fungible token | `MerkleMap` state (any number of holders) |
| `bank` | A bank with one account object per customer | `@Owned` objects, `@Shared` reads, an escape hatch |
| `pool` | A pool fed by batched intents | `@Batched` intents and a batcher |
| `dex` | A constant-product DEX with LP tokens | native assets: `Funds`, `accepted`, mint, sends |
| `treasury` | A council treasury | `@Params`, `@Quorum`, `@AuthorizedBy` a withdraw-zero governor |
| `oracle` | A shop priced by an oracle, composed with the oracle's post | `@Reads`, `Compose` |
| `guild` | Heroes and items moving between guilds; vaults with an inventory | several owned types, `@Into`/`@Admits` moves, owned MerkleMaps |
| `fees` | A stall that deposits each sale's fee into a pot | deposits into another contract (`@Receives`) |
| `locker` | A token locker and token-holding safes | MerkleMaps with native assets |
| `wallet` | A counter and a bank used from a CIP-30 wallet address | `WalletAccount`, `Compose.prepare()`, `PreparedTx` |

## Build and run

Needs JDK 25, and a Yaci DevKit with Yaci Store for the tests (`yaci-devkit up --enable-yaci-store`, or the DevKit
desktop app). The tests skip themselves when DevKit is not reachable.

```bash
.github/ci/build-julc.sh      # once: JuLC with ADR-071 into mavenLocal (not published yet)
./gradlew build                 # compiles the contracts (validators + clients) and runs the DevKit tests
./gradlew test --tests 'com.example.joust.guild.*'
```

## Using JOUST in your own project

```gradle
repositories {
    mavenCentral()
    mavenLocal()     // JuLC with ADR-071, until it is published
    maven {
        url = uri('https://repo.bloxbean.org/maven/snapshots')
        mavenContent { snapshotsOnly() }
    }
}
dependencies {
    implementation "org.julclang:julc-state-runtime:$joustVersion"
    annotationProcessor "org.julclang:julc-state-processor:$joustVersion"
    annotationProcessor "org.julclang:julc-state-api:$joustVersion:onchain"   // JOUST's on-chain sources, for JuLC
    annotationProcessor "org.julclang:julc-annotation-processor:$julcVersion"
    testImplementation "org.julclang:julc-state-testkit:$joustVersion"
}
```

The versions are in [gradle.properties](gradle.properties). `joustVersion` is a JOUST commit snapshot
(`0.1.0-<sha7>-SNAPSHOT`); the newest is on JOUST's "Development snapshot" release page.
