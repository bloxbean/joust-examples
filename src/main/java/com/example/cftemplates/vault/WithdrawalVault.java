package com.example.cftemplates.vault;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Clock;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.OnlyOwner;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "vault": a two-phase, delayed withdrawal that protects against a stolen key. The owner requests an
 * amount, waits {@code waitTime}, then completes the withdrawal; until then the owner can cancel. A thief with the
 * owner's key must wait out {@code waitTime} in the open, and the owner sees the request and cancels it.
 * <p>
 * The CF {@code WithdrawDatum(lockTime)} on a separate UTxO becomes {@code pending}, an optional {@link Withdrawal} in
 * the state; {@code Withdraw}/{@code Finalize}/{@code Cancel} become {@code request}/{@code complete}/{@code cancel}.
 * {@code since} is the window's end, the latest the request could have happened, so the wait never starts early.
 * {@code total} tracks the funds beyond the min-ADA deposit (the validator's exact value accounting keeps it equal to
 * what the vault holds): funds leave only through a completed request, and {@code close} returns just the deposit.
 */
@StateContract(maxDatumBytes = 160)
public class WithdrawalVault {

    public record Withdrawal(BigInteger amount, BigInteger since) {}

    public record State(byte[] owner, BigInteger waitTime, BigInteger total, Optional<Withdrawal> pending) {}

    public record Result(State state, JulcList<Payout> payouts) {}

    /** The owner opens a vault with a wait time (ms) and, optionally, a first deposit. */
    @Init
    @Payable
    public static State open(BigInteger waitTime, Ctx ctx) {
        Require.that(waitTime.compareTo(BigInteger.ZERO) > 0, "the wait time must be positive");
        return new State(ctx.caller(), waitTime, ctx.received(), Optional.empty());
    }

    /** Anyone can add funds. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "deposit some ada");
        return new State(s.owner(), s.waitTime(), s.total().add(ctx.received()), s.pending());
    }

    /** Phase 1: the owner asks for {@code amount}; the wait counts from the window's end. */
    @Action
    @OnlyOwner
    public static State request(State s, BigInteger amount, Ctx ctx) {
        Require.that(s.pending().isEmpty(), "a request is already pending");
        Require.that(amount.compareTo(BigInteger.ZERO) > 0 && amount.compareTo(s.total()) <= 0, "bad amount");
        return new State(s.owner(), s.waitTime(), s.total(), Optional.of(new Withdrawal(amount, ctx.validTo())));
    }

    /** Phase 2: once {@code waitTime} has passed since the request, the owner takes the amount. */
    @Action
    @OnlyOwner
    public static Result complete(State s, Ctx ctx) {
        Require.that(s.pending().isPresent(), "no pending request");
        Withdrawal w = s.pending().get();
        Require.that(Clock.after(ctx, w.since().add(s.waitTime())), "the wait time has not passed");
        State next = new State(s.owner(), s.waitTime(), s.total().subtract(w.amount()), Optional.empty());
        return new Result(next, Payouts.of(s.owner(), w.amount()));
    }

    /** The owner drops a pending request (for instance one a thief made). */
    @Action
    @OnlyOwner
    public static State cancel(State s) {
        Require.that(s.pending().isPresent(), "no pending request");
        return new State(s.owner(), s.waitTime(), s.total(), Optional.empty());
    }

    /** An empty vault with no pending request: the owner takes the min-ADA deposit back. */
    @Destroy
    @OnlyOwner
    public static JulcList<Payout> close(State s, Ctx ctx) {
        Require.that(s.pending().isEmpty(), "a request is pending");
        Require.that(s.total().signum() == 0, "withdraw the funds first");
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static BigInteger total(State s) {
        return s.total();
    }

    @View
    public static boolean hasPending(State s) {
        return s.pending().isPresent();
    }
}
