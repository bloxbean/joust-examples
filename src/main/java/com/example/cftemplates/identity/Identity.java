package com.example.cftemplates.identity;

import org.julclang.core.types.JulcList;
import org.julclang.core.types.JulcMap;
import org.julclang.state.api.Action;
import org.julclang.state.api.Clock;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.OnlyOwner;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SortedMaps;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "decentralized identity": an identity has an owner and delegates, each valid until a time.
 * <p>
 * The CF datum {@code (owner, delegates)} is the instance's state, the delegates a map key → expiresAt (POSIX ms) kept
 * in canonical order with {@link SortedMaps}. The redeemers {@code TransferOwner}, {@code AddDelegate} and
 * {@code RemoveDelegate} become owner-only actions; the CF checks on the continuing output (owner kept, exactly one
 * delegate added or removed, value preserved) are what the generated validator enforces for any action: the next
 * datum equals the method's result and the value is exact. Anyone reads the identity off chain through the views.
 */
@StateContract(maxDatumBytes = 1024)
public class Identity {

    public record State(byte[] owner, JulcMap<byte[], BigInteger> delegates) {}

    /** The caller creates an identity it owns, with no delegates. */
    @Init
    public static State create(Ctx ctx) {
        JulcMap<byte[], BigInteger> none = JulcMap.empty();
        return new State(ctx.caller(), none);
    }

    /** The owner hands the identity to {@code newOwner}. */
    @Action
    @OnlyOwner
    public static State transferOwner(State s, byte[] newOwner) {
        Require.that(ByteStringLib.length(newOwner) == 28, "the new owner must be a 28-byte key hash");
        Require.that(!ByteStringLib.equals(newOwner, s.owner()), "already the owner");
        return new State(newOwner, s.delegates());
    }

    /** The owner adds {@code delegate}, valid until {@code expiresAt}, which must be in the future. */
    @Action
    @OnlyOwner
    public static State addDelegate(State s, byte[] delegate, BigInteger expiresAt, Ctx ctx) {
        Require.that(ByteStringLib.length(delegate) == 28, "the delegate must be a 28-byte key hash");
        Require.that(!s.delegates().containsKey(delegate), "already a delegate");
        Require.that(!ByteStringLib.equals(delegate, s.owner()), "the owner cannot be a delegate");
        Require.that(Clock.before(ctx, expiresAt), "the delegation must expire in the future");
        return new State(s.owner(), SortedMaps.put(s.delegates(), delegate, expiresAt));
    }

    /** The owner removes {@code delegate}. */
    @Action
    @OnlyOwner
    public static State removeDelegate(State s, byte[] delegate) {
        Require.that(s.delegates().containsKey(delegate), "not a delegate");
        return new State(s.owner(), SortedMaps.remove(s.delegates(), delegate));
    }

    /** The owner ends the identity and takes the deposit back. */
    @Destroy
    @OnlyOwner
    public static JulcList<Payout> close(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    /** Whether {@code key} is a delegate at time {@code at} (POSIX ms): present and not yet expired. */
    @View
    public static boolean isDelegate(State s, byte[] key, BigInteger at) {
        return SortedMaps.getOr(s.delegates(), key, BigInteger.ZERO).compareTo(at) > 0;
    }

    @View
    public static BigInteger delegateCount(State s) {
        return BigInteger.valueOf(s.delegates().size());
    }

    @View
    public static byte[] owner(State s) {
        return s.owner();
    }
}
