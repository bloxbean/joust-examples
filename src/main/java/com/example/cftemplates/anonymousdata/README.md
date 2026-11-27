# Anonymous Data (CF template `anonymousdata`) in JOUST

Commit-reveal: a user stores a record under `id = blake2b_256(pkh ++ nonce)` without revealing who they are. Later
they prove the record is theirs by revealing the nonce: only the key whose hash with the nonce gives the id can do it.

Contracts: `AnonymousData` (Java, this directory) and `AnonymousDataJsc` (`src/main/jsc/.../anonymousdata/`).

## The JOUST idiom: owned objects without an owner field

A **board** is an instance (state `{topic}`); each commitment is an **owned object** under it
(`@Owned record Commitment(id, data)`). The object stores no key, so the chain does not say whose it is. Commitments
are separate UTxOs, so many users commit and reveal in parallel.

## Protocol flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| Open a board | `AnonymousDataClient.deploy(rt, host, topic)` | anyone | |
| Commit | `board.commit(anyone, id, data)` | anyone (even a relayer) | `@OwnedInit`: `id` is 32 bytes |
| Reveal | `commitment.reveal(committer, nonce)` | the committer | `@OwnedDestroy`: `blake2b_256(caller ++ nonce) == id`; pays the object's funds to the caller |

The committer computes `id` off chain (`Blake2bUtil.blake2bHash256(pkh ++ nonce)` in the test).

## Mapping (CF validator -> JOUST)

| CF `CfAnonymousDataValidator` | JOUST |
|---|---|
| MINT: 1 token named `id`, output with an inline datum (the data) | `@OwnedInit commit(id, data)`: the object token is named from a seed (not `id`); `id` and `data` are the object's datum, checked exactly |
| SPEND: the spent UTxO holds exactly one non-ADA token, its name is the id | The generated validator checks the object token (kind, policy, instance) before `reveal` runs; `c.id()` is typed |
| SPEND: some signer `s` has `blake2b_256(s ++ nonce) == id` | `ctx.caller()` is an authenticated signer (redeemer field + `signedBy`), so `blake2b_256(caller ++ nonce) == id` |
| The token stays (spend only) | `reveal` ends the object: burns its token and pays everything to the committer |

## What differs, and why

- **The id is in the datum, not the token name.** JOUST names object tokens itself (one-shot, from a seed), so two
  commitments with the same id are possible (CF prevents it only per transaction, by minting one token of that name in
  it). If uniqueness per id matters, use keyed objects (ADR-0016, `owned Commitment keyed by id`).
- **Reveal consumes the commitment** and refunds its deposit to the revealer. CF leaves what happens to the funds to
  the transaction builder; JOUST must allocate every lovelace of a destroyed object.
- **`reveal` has no `@SignedBy` on purpose**: the processor warns ("anyone can call it"), but the hash check is the
  authorization, and `caller` is still a signer. It also is the escape hatch (it reads no board state). The board has
  no instance `@Destroy`, as JOUST requires beside owned objects.
- **Commit is open**: anyone may submit a commitment, so a relayer can post it for the committer (the .jsc test does),
  and the commit transaction does not link the record to the committer's wallet.

## Run the test

```
./gradlew acceptJscAbi compileJava
./gradlew test --tests 'com.example.cftemplates.anonymousdata.*' --rerun   # needs Yaci DevKit
```

`AnonymousDataDevnetTest` (Java and .jsc): a 31-byte id is refused; a commitment is made (in .jsc by a stranger
relaying it); the stranger's reveal and a wrong nonce are refused; the committer reveals and takes the deposit.
