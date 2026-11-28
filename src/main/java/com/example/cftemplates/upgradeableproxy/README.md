# Upgradeable proxy (CF template `upgradable-proxy`) in JOUST

Funds sit in a proxy whose business rules live in a separate **logic script**. The owner swaps the logic (V1 to V2)
by changing a pointer in the proxy's state: the funds and the instance never move.

| File | What |
|---|---|
| `UpgradeableProxy.java` | the proxy as a hand-written JOUST state contract |
| `src/main/jsc/.../upgradeableproxy/UpgradeableProxyJsc.jsc` | the same proxy in `.jsc` |
| `ProxyLogicV1.java`, `ProxyLogicV2.java` | plain JuLC withdraw/certify scripts, shared by both proxies |
| `src/test/.../UpgradeableProxyDevnetTest.java` | DevKit test, `java()` and `jsc()` |

## Protocol flow (JOUST calls)

1. Register the stake credentials of V1 and V2 (`DevKit.registerScriptStake`), each bound to the proxy's policy id.
2. `create(logic = V1 hash)` (payable): the caller becomes `owner`; the state is
   `{owner, logic: ScriptCredential(V1), version 0, calls 0, pending = owner}`.
3. `deposit()` (payable) and `withdraw(to, amount)`: `@AuthorizedBy("logic")` / `authorized logic`. The transaction
   withdraws zero from the active logic script, whose `Approvals` redeemer lists `(policy, instance, action tag)`.
4. `upgrade(newLogic)`, owner only: `logic := ScriptCredential(newLogic)`, `version + 1`. Value and instance id unchanged.
5. `offerOwner(newOwner)` (owner), then `acceptOwner()` (signed by the offered key): an ownership change needs both keys.
6. `close()`, owner only: everything to the owner.

Action tags (what a logic script approves): deposit 0, withdraw 1, upgrade 2, offerOwner 3, acceptOwner 4, close 5.

## Mapping

| CF (`CfProxyValidator`, `CfScriptLogicV1/V2`) | JOUST |
|---|---|
| One-shot state token, name `sha3_256(seed ‖ index)` | the instance's thread token (generated) |
| `ProxyDatum{scriptPointer, scriptOwner}` | `State{owner, logic: Credential, version, calls, pending}`, exact datum checked |
| `ProxySpend`/`ProxyMint`: a withdrawal from `scriptPointer` must exist | `@AuthorizedBy("logic")` / `authorized logic`: the logic script withdraws zero **and** its `Approvals` names this policy, instance and action |
| `Update`: old owner signs; a new owner co-signs | `upgrade` `@OnlyOwner`; ownership in two steps, `offerOwner` (owner) + `acceptOwner` (`@SignedBy("pending")`) |
| Logic `@Param proxyPolicyId` | same: `proxyPolicy` param of V1/V2, checked on every listed approval |
| V1: password `"Hello, World!"`, minted token name | V1: its `operator` key (a `@Param`) must sign, and it approves only `deposit` |
| V2: spend always valid, token name ≠ invalid name | V2: approves `deposit` and `withdraw`, no operator |
| CERTIFY: only `RegStaking` | same (`@MultiValidator` with a CERTIFY entrypoint) |
| Non-state-token UTxOs spent through the proxy | the instance's own value, paid out by `withdraw` (exact value checked) |

## What differs and why

- **No password.** A JOUST governor's redeemer is the `Approvals` list, so a secret cannot ride along (and a password
  in a redeemer is public once used anyway). V1's gate is a key signature instead.
- **Approvals are bound.** CF accepts any withdrawal from the pointed-to script; JOUST also requires the script's
  redeemer to name this contract, this instance and this action, so one approval never authorises another call.
- **No delegated minting.** CF's `ProxyMint` mints arbitrary tokens under the proxy policy; JOUST's policy mints only
  the thread token. The business logic here is ada in/out; a token use case would add `Assets`/`mint` actions guarded
  the same way.
- **One UTxO.** CF's proxy address holds many UTxOs plus a state-token UTxO read as a reference input; here the funds
  are the instance's value, so the pointer and the funds are one UTxO and an upgrade changes only the datum.
- **Ownership** is a two-transaction handover (offer, accept) instead of two signatures on one `Update`: the same
  guarantee (the new owner must sign) with JOUST's one-signer-field `@SignedBy`.
- DevKit's `registerScriptStake` uses the deposit-free registration certificate, which needs no script witness, so the
  logic scripts' CERTIFY entrypoint is compiled but not exercised by the test.

## Run

```
./gradlew acceptJscAbi compileJava
./gradlew test --tests 'com.example.cftemplates.upgradeableproxy.*' --rerun   # needs Yaci DevKit
```

The test (per language): registers V1/V2, deploys pointing at V1, deposits through V1 with the operator, shows V1
refusing a deposit without its operator and any withdrawal, and V2 refused while V1 is active; a stranger's upgrade is
refused, the owner's upgrade keeps instance id and value; the withdrawal then succeeds through V2 while a V1 claim and
an approval for the wrong action are refused; ownership passes to a new key that alone can accept, and it closes.
