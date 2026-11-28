# CLAUDE.md: joust-examples

Examples for JOUST (`../joust`, bloxbean/joust), consumed the way an outside project would: through JOUST's Gradle
plugin `org.julclang.joust` at `joustVersion` (gradle.properties), which fixes the JOUST, JuLC and cardano-client-lib
versions and adds the processors, the on-chain sources, the testkit and `.jsc` (`src/main/jsc`).

- `joustVersion` is a JOUST release (0.1.0-pre3: JuLC 0.1.0-pre22, cardano-client-lib 0.8.0-pre8), resolved from Maven
  Central or the BloxBean release repository. To try JOUST main, publish it to mavenLocal (`./gradlew publishToMavenLocal
  -Pversion=0.1.0-pre4-SNAPSHOT` in a JOUST checkout; the build appends the commit), add `mavenLocal()` to both
  repository lists and set `joustVersion` to the result.
- One Gradle project, JDK 25. Two example trees:
  - `com.example.joust.<scenario>`: the JOUST feature scenarios, ported from `../joust/examples` (package
    `org.julclang.state.examples.*` renamed). When a JOUST example changes, port the change here.
  - `com.example.cftemplates.<template>`: the Cardano Foundation templates (cardano-templates; JuLC ports in
    `../julc-examples/.../cftemplates`) as JOUST contracts, each in Java (`src/main/java`, `<Name>.java`) and in .jsc
    (`src/main/jsc`, `<Name>Jsc.jsc` with its committed `<Name>Jsc.abi.json`), with a README per template.
- Each example has a `*DevnetTest` that needs a Yaci DevKit with Yaci Store (`localhost:8080`, admin `:10000`) and skips
  itself otherwise. A cftemplates test runs the Java and the .jsc contract (`java()`, `jsc()`).
- **Contract simple names are unique across the project**: JuLC writes `META-INF/plutus/<SimpleName>Validator.plutus.json`,
  so two contracts with one simple name in different packages break the build (hence `TradeEscrow`, `WithdrawalVault`,
  `Crowdfunding`, `PriceFeed` in cftemplates).
- After adding or changing a `.jsc` contract: `./gradlew acceptJscAbi`, then review and commit the `.abi.json`.
- `com.example.joust.devkit.DevKit` funds test accounts from DevKit's faucet, falling back to the default-mnemonic
  genesis accounts when the faucet runs dry; also `mintToken`, `balance`, `sweepEnterprise`, `registerScriptStake`.
- Don't commit or push unless asked.
