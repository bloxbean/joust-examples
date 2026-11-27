# Simple Transfer

Funds locked for a designated receiver, who alone can unlock them. Port of the Cardano Foundation template
[simple-transfer](https://github.com/cardano-foundation/cardano-templates) (JuLC version:
`julc-examples/.../cftemplates/simpletransfer/onchain/CfSimpleTransferValidator.java`).

| Language | Contract | Generated |
|---|---|---|
| Java | [`SimpleTransfer.java`](SimpleTransfer.java) | `SimpleTransferValidator`, `SimpleTransferClient` |
| .jsc | [`SimpleTransferJsc.jsc`](../../../../../jsc/com/example/cftemplates/simpletransfer/SimpleTransferJsc.jsc) | `SimpleTransferJscValidator`, `SimpleTransferJscClient` |

## Protocol in JOUST calls

```
deploy(sender, receiver, lovelace)   lock: a new instance holding the lovelace for `receiver`
deposit(anyone, lovelace)            more funds for the receiver
unlock(receiver)                     the receiver signs and takes everything; the instance ends
```

## Mapping

| CF validator | JOUST |
|---|---|
| `@Param receiver`: one script address per receiver | `receiver` in the instance's state: one script, an instance per transfer |
| Any UTxO at the address, datum unused | One instance UTxO with a thread token and an inline datum |
| Spend if the receiver signed | `@Destroy @SignedBy("receiver")` / `destroy unlock() only receiver` |
| Funds go wherever the spender's transaction sends them | The destroy pays the whole balance to the receiver (exact value checked) |

The receiver could also be a `@Params` field, which gives one script per receiver as in CF. State keeps one script
for every transfer, so its address and reference script are shared.

## Run

```
./gradlew test --tests 'com.example.cftemplates.simpletransfer.*'
```
