# joust-examples

Examples for [JOUST](https://github.com/bloxbean/joust) (Java On UPLC STate): Cardano smart contracts written as a
state record plus pure Java methods. The same method runs on the JVM, to build the transaction, and on-chain, compiled
by [JuLC](https://github.com/bloxbean/julc), to validate it.

This project uses JOUST as an outside developer would: through JOUST's Gradle plugin, `org.julclang.joust`. Every
example has a DevKit test that runs it end to end on a local [Yaci DevKit](https://devkit.yaci.xyz).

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

## Cardano Foundation templates

`com.example.cftemplates.<template>` ports the Cardano Foundation's
[cardano-templates](https://github.com/cardano-foundation/cardano-templates) (their JuLC versions:
[julc-examples](https://github.com/bloxbean/julc-examples/tree/main/src/main/java/com/example/cftemplates)) to JOUST,
to show JOUST covering each use case. Every template is written twice: in Java (`src/main/java`, `<Name>.java`) and in
[.jsc](https://github.com/bloxbean/joust/blob/main/docs/adr/0018-jsc-2-immutable-contract-language.md) (`src/main/jsc`,
`<Name>Jsc.jsc` beside its committed ABI manifest `<Name>Jsc.abi.json`). One DevKit test per template runs both
(`java()` and `jsc()`). Each template's README, in its Java package, maps the CF validator to JOUST and lists what
differs.

| Template | Contracts | Use case | JOUST features |
|---|---|---|---|
| `simpletransfer` | `SimpleTransfer` | Funds only a named receiver can unlock | `@Payable` init, `@SignedBy` destroy |
| `vesting` | `Vesting` | Beneficiary claims after a lock time; owner reclaims any time | `@ValidAfter`, two destroys |
| `htlc` | `Htlc` | Hash time-locked contract: claim with the secret before expiry, owner refund after | `sha2_256`, `@ValidBefore`/`@ValidAfter` |
| `vault` | `WithdrawalVault` | Withdrawals wait `waitTime` after a request; the owner can cancel | stored times, `Clock.after`, `Optional` state |
| `escrow` | `TradeEscrow` | Two-party swap: both deposit, both sign to complete, either cancels | `@Quorum` 2-of-2 over state keys |
| `crowdfund` | `Crowdfunding` | Goal by a deadline: beneficiary withdraws, or donors reclaim | `JulcMap`/`Map` state, `SortedMaps` |
| `paymentsplitter` | `PaymentSplitter` | Equal shares for a list of payees | list state, several payouts |
| `identity` | `Identity` | Owner, transferable, with expiring delegates | map state, views |
| `bet` | `Bet` | Two-player bet settled by an oracle key | `Optional` player, `@SignedBy("oracle")` after expiry |
| `lottery` | `Lottery` | Two-player commit-reveal, parity decides; timeouts | `blake2b_256` commitments, staged deadlines |
| `pricebet` | `PriceBet`, `PriceFeed` | A bet won when a price feed reaches a target | `@Params`, `@Reads` another contract, `import contract` |
| `auction` | `Auction` | English auction of a native asset for ADA | `Funds`, `accepted`, `Send`, refunds as payouts |
| `tokentransfer` | `TokenTransfer` | Tokens locked for a receiver; none can leak | native assets, exact value |
| `atomictx` | `AtomicTx` | A password mint and a spend succeed or fail together | own-policy `mint`, `Compose` |
| `storage` | `Storage` | Immutable snapshot records | init and views only: never spendable |
| `anonymousdata` | `AnonymousData` | Commit data under `blake2b_256(pkh ‖ nonce)`, reveal later | `@Owned` objects, open owned destroy |
| `factory` | `Factory` | A factory that alone creates products | `@Owned` objects, `@Shared` read |
| `simplewallet` | `SimpleWallet` | Owner-approved payment intents anyone can execute | list of intents in state |
| `upgradeableproxy` | `UpgradeableProxy`, `ProxyLogicV1/V2` | Logic delegated to a swappable withdraw-zero script | `@AuthorizedBy` a `Credential` field, `Approvals` |

## Build and run

Needs JDK 25, and a Yaci DevKit with Yaci Store for the tests (`yaci-devkit up --enable-yaci-store`, or the DevKit
desktop app). The tests skip themselves when DevKit is not reachable.

The examples use the JOUST release in `gradle.properties` (`joustVersion`, 0.1.0-pre3):

```bash
./gradlew build                 # lowers the .jsc, compiles the contracts (validators + clients), runs the DevKit tests
./gradlew test --tests 'com.example.joust.guild.*'
./gradlew test --tests 'com.example.cftemplates.lottery.*'
./gradlew acceptJscAbi          # after changing a .jsc contract: rewrite its ABI manifest, then review and commit it
```

## Using JOUST in your own project

```gradle
// settings.gradle
pluginManagement {
    repositories {
        maven { url = uri('https://repo.bloxbean.org/maven/releases') }
        gradlePluginPortal()
    }
}

// build.gradle
plugins {
    id 'org.julclang.joust' version '0.1.0-pre3'
}
repositories {
    mavenCentral()
    maven { url = uri('https://repo.bloxbean.org/maven/releases') }   // JuLC releases
}
```

The plugin adds the runtime, the JOUST and JuLC annotation processors, JOUST's on-chain sources, the testkit and the
`.jsc` tasks (for `src/main/jsc`), all at the versions of that JOUST release.
