# Factory (CF template `factory`) in JOUST

A factory authorizes the creation of products and keeps track of them: only the factory's owner can create a product,
and every product is linked to the factory that made it.

Contracts: `Factory` (Java, this directory) and `FactoryJsc` (`src/main/jsc/.../factory/FactoryJsc.jsc`).

## The JOUST idiom: owned objects

The factory is a JOUST **instance** (state `{owner}`); each product is an **owned object** under it
(`@Owned record Product(holder, name)` / `owned Product { holder: Key, name: Bytes }`). An object is its own UTxO with
a token under the factory's policy, named from a spent seed (29 bytes, `0x4F...`), and a datum naming its instance.

## Protocol flow in JOUST calls

| Step | Call | Who | Rule |
|---|---|---|---|
| Open factory | `FactoryClient.deploy(rt, owner)` | anyone (becomes owner) | mints the instance token (CF's FACTORY_MARKER) |
| Create product | `factory.create(owner, name, holder)` | factory owner only | `@OwnedInit` with `@Shared State factory`: `caller == factory.owner` |
| Rename | `product.rename(holder, name)` | product holder | `@OwnedAction @SignedBy("holder")` |
| Retire | `product.retire(holder)` | product holder | `@OwnedDestroy @SignedBy("holder")`: burns the token, pays the deposit back; the escape hatch |
| Hand over | `factory.handOver(owner, newOwner)` | factory owner | `@Action @SignedBy("owner")` |

## Mapping (CF validators -> JOUST)

| CF | JOUST |
|---|---|
| `CfFactoryValidator` MINT: one-shot FACTORY_MARKER from a seed UTxO, owner signs | The instance's creation: one-shot thread token from a seed (generated) |
| `@Param owner` | `State.owner` (can be handed over with `handOver`) |
| SPEND `CreateProduct`: owner signs, marker continues, product token minted, datum lists the product | `@OwnedInit create`: the factory is a **reference input** (`@Shared`), not spent; the object token is minted only by this creation (I18), under an existing instance |
| `FactoryDatum(products)` | The factory's objects on chain: tokens of the factory policy whose datum names this instance. No list in the datum |
| `CfProductValidator` MINT: factory marker spent, 1 product token, sent to a script with `ProductDatum` | Same validator: object token + `Holding(instance, Product)` datum, exact value, checked by the generated code |
| `CfProductValidator` SPEND: owner signs | `@SignedBy("holder")` on `rename` / `retire` |

## What differs, and why

- **One validator, not two.** A product is an object of the factory's own contract, so the "product validator" and the
  link to the factory (`factoryMarkerPolicy`) are generated: the product token's policy *is* the factory's.
- **No product list in the factory datum.** In CF every creation spends the factory UTxO to append to its list, so
  creations are serialised and the datum grows without bound. With `@Shared`, a creation only reads the factory, so
  products are created in parallel; the list is the set of objects (the JS client's `inst.objects()`, or an address
  query). If you need unique product names, use keyed objects (ADR-0016, `owned Product keyed by name`), at the cost of
  a link cooldown per neighbour; a product count in the datum would need a spending action (or batched intents).
- **The holder may differ from the factory owner** (CF: the product's owner is a param). Products carry a `name` instead
  of CF's opaque `tag`, and can be renamed by their holder.
- **No instance `@Destroy`**: JOUST forbids it beside owned objects (products would be stranded). Each product can always
  be retired by its holder, whatever the factory's state.

## Run the test

```
./gradlew acceptJscAbi compileJava
./gradlew test --tests 'com.example.cftemplates.factory.*' --rerun   # needs Yaci DevKit
```

`FactoryDevnetTest` (Java and .jsc): the owner creates two products (one for another holder), a stranger's create is
refused, the holder renames and retires their product (others refused), and after `handOver` only the new owner can
create.
