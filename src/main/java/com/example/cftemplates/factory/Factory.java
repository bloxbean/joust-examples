package com.example.cftemplates.factory;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Init;
import org.julclang.state.api.Owned;
import org.julclang.state.api.OwnedAction;
import org.julclang.state.api.OwnedDestroy;
import org.julclang.state.api.OwnedInit;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.Shared;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

/**
 * CF template "factory": a factory that alone authorizes the creation of products, and keeps track of them.
 * <p>
 * The CF version is two validators: a factory UTxO with a one-shot marker NFT whose datum lists the product policies,
 * spent (owner-signed) every time a product token is minted under a product validator. Here the factory is a JOUST
 * instance (its thread token is the marker) and each product an owned object under it: its own UTxO, with a token under
 * the factory's policy that only {@code create} mints. {@code create} reads the factory by reference ({@code @Shared})
 * and requires the factory owner's signature, so the factory is never spent and products are created in parallel. The
 * factory's products are exactly its objects on chain, so no list is kept in its datum.
 */
@StateContract(maxDatumBytes = 128)
public class Factory {

    public record State(byte[] owner) {}

    /** A product: who holds it, and its name. */
    @Owned
    public record Product(byte[] holder, byte[] name) {}

    /** The caller owns the new factory. */
    @Init
    public static State open(Ctx ctx) {
        return new State(ctx.caller());
    }

    /** The factory's owner hands the factory to another key. */
    @Action
    @SignedBy("owner")
    public static State handOver(State s, byte[] next) {
        Require.that(ByteStringLib.length(next) == 28, "the new owner must be a 28-byte key hash");
        return new State(next);
    }

    /** Only the factory's owner creates a product, for {@code holder}. */
    @OwnedInit
    public static Product create(@Shared State factory, byte[] name, byte[] holder, Ctx ctx) {
        Require.that(ByteStringLib.equals(ctx.caller(), factory.owner()), "only the factory's owner creates products");
        Require.that(ByteStringLib.length(holder) == 28, "the holder must be a 28-byte key hash");
        checkName(name);
        return new Product(holder, name);
    }

    /** The product's holder renames it. */
    @OwnedAction
    @SignedBy("holder")
    public static Product rename(Product p, byte[] name) {
        checkName(name);
        return new Product(p.holder(), name);
    }

    /** The holder retires the product and takes its deposit: the escape hatch, which needs no factory state. */
    @OwnedDestroy
    @SignedBy("holder")
    public static JulcList<Payout> retire(Product p, Ctx ctx) {
        return Payouts.of(p.holder(), ctx.balance());
    }

    @View
    public static byte[] owner(State s) {
        return s.owner();
    }

    static void checkName(byte[] name) {
        Require.that(ByteStringLib.length(name) > 0 && ByteStringLib.length(name) <= 32, "a product name has 1 to 32 bytes");
    }
}
