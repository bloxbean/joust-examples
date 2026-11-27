package com.example.cftemplates.paymentsplitter;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "payment splitter": funds shared equally among a fixed list of payees.
 * <p>
 * The CF script parameter {@code payees} is the instance's state (distinct 28-byte keys, checked at creation). Instead
 * of checking that every output goes to a payee with an equal net amount, the contract computes the payouts and the
 * generated validator enforces them exactly. A payee calls {@code release} to pay every payee {@code balance / n} of
 * what the splitter holds beyond its deposit (the remainder stays), or {@code split} to pay out everything and end the
 * instance (the rounding remainder goes to the calling payee). Anyone may {@code deposit}.
 */
@StateContract(maxDatumBytes = 512)
public class PaymentSplitter {

    public record State(JulcList<byte[]> payees) {}

    public record Result(State state, JulcList<Payout> payouts) {}

    /** Locks the first funds for {@code payees}. */
    @Init
    @Payable
    public static State lock(JulcList<byte[]> payees, Ctx ctx) {
        Require.that(!payees.isEmpty(), "name at least one payee");
        Require.that(allKeys(payees), "every payee must be a 28-byte key hash");
        Require.that(distinct(payees), "payees must be distinct");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "lock some ada");
        return new State(payees);
    }

    /** Anyone may add funds. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "deposit some ada");
        return s;
    }

    /** A payee pays every payee {@code balance / n}; the remainder stays in the splitter. */
    @Action
    public static Result release(State s, Ctx ctx) {
        Require.that(contains(s.payees(), ctx.caller()), "only a payee can release");
        BigInteger share = ctx.balance().divide(BigInteger.valueOf(s.payees().size()));
        Require.that(share.compareTo(BigInteger.ZERO) > 0, "nothing to release");
        JulcList<Payout> out = Payouts.none();
        for (byte[] p : s.payees()) {
            out = Payouts.add(out, p, share);
        }
        return new Result(s, out);
    }

    /** A payee pays out everything: {@code balance / n} each, the remainder to the caller; the splitter ends. */
    @Destroy
    public static JulcList<Payout> split(State s, Ctx ctx) {
        Require.that(contains(s.payees(), ctx.caller()), "only a payee can split");
        BigInteger n = BigInteger.valueOf(s.payees().size());
        BigInteger share = ctx.balance().divide(n);
        BigInteger rest = ctx.balance().subtract(share.multiply(n));
        JulcList<Payout> out = Payouts.none();
        for (byte[] p : s.payees()) {
            BigInteger amount = ByteStringLib.equals(p, ctx.caller()) ? share.add(rest) : share;
            if (amount.signum() > 0) {
                out = Payouts.add(out, p, amount);
            }
        }
        return out;
    }

    @View
    public static BigInteger payeeCount(State s) {
        return BigInteger.valueOf(s.payees().size());
    }

    static boolean contains(JulcList<byte[]> xs, byte[] k) {
        if (xs.isEmpty()) return false;
        return ByteStringLib.equals(xs.head(), k) || contains(xs.tail(), k);
    }

    static boolean distinct(JulcList<byte[]> xs) {
        if (xs.isEmpty()) return true;
        JulcList<byte[]> rest = xs.tail();
        return !contains(rest, xs.head()) && distinct(rest);
    }

    static boolean allKeys(JulcList<byte[]> xs) {
        if (xs.isEmpty()) return true;
        return ByteStringLib.length(xs.head()) == 28 && allKeys(xs.tail());
    }
}
