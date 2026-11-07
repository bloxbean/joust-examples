# CLAUDE.md: joust-examples

Examples for JOUST (`../joust`, bloxbean/joust), consumed the way an outside project would: JOUST development
snapshots from `https://repo.bloxbean.org/maven/snapshots` (versions in `gradle.properties`), JuLC with ADR-071 from
mavenLocal (`.github/ci/build-julc.sh`, until bloxbean/julc#311 is published).

- One Gradle project, JDK 25. Packages `com.example.joust.<scenario>`; each scenario has a `*DevnetTest` that needs a
  Yaci DevKit with Yaci Store (`localhost:8080`, admin `:10000`) and skips itself otherwise.
- The scenarios are ported from `../joust/examples` (package `org.julclang.state.examples.*` renamed). When a JOUST
  example changes, port the change here and bump `joustVersion` to a published snapshot.
- Annotation processor path: `julc-state-processor`, `julc-state-api:<v>:onchain` (JOUST's on-chain sources) and
  `julc-annotation-processor`. Generated classes: `<Name>Validator`, `<Name>Client`.
- `com.example.joust.devkit.DevKit` funds test accounts from DevKit's faucet, falling back to the default-mnemonic
  genesis accounts when the faucet runs dry.
- Don't commit or push unless asked.
