package com.example.cftemplates.escrow;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Quorum;
import org.julclang.state.api.Require;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "escrow": a two-phase peer-to-peer swap.
 * <p>
 * The initiator locks an amount ({@link #open}), a recipient locks theirs ({@link #deposit}), then both sign to swap
 * the amounts ({@link #complete}), or either party cancels and each takes their own amount back ({@link #cancel}).
 * CF's datum phases (Initiation, ActiveEscrow) are the presence of {@code recipient}; CF's "both must sign" is a
 * {@code @Quorum} over the signers the state keeps: the initiator alone (threshold 1) until the deposit, then both
 * keys in strictly ascending order (threshold 2), as the generated quorum check requires.
 */
@StateContract(maxDatumBytes = 192)
public class TradeEscrow {

    public record State(byte[] initiator, BigInteger initiatorAmount, Optional<byte[]> recipient,
                        BigInteger recipientAmount, JulcList<byte[]> signers, BigInteger threshold) {}

    /** The initiator locks their side of the trade. */
    @Init
    @Payable
    public static State open(Ctx ctx) {
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "lock some ada");
        Optional<byte[]> nobody = Optional.empty();
        return new State(ctx.caller(), ctx.received(), nobody, BigInteger.ZERO, JulcList.of(ctx.caller()), BigInteger.ONE);
    }

    /** The recipient locks their side; from now on both must sign to complete. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(s.recipient().isEmpty(), "a recipient has already deposited");
        Require.that(!ByteStringLib.equals(ctx.caller(), s.initiator()), "the initiator cannot be the recipient");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "deposit some ada");
        JulcList<byte[]> both = ByteStringLib.lessThan(ctx.caller(), s.initiator())
                ? JulcList.of(ctx.caller(), s.initiator())
                : JulcList.of(s.initiator(), ctx.caller());
        return new State(s.initiator(), s.initiatorAmount(), Optional.of(ctx.caller()), ctx.received(), both,
                BigInteger.TWO);
    }

    /** Both parties sign: the initiator receives the recipient's amount (and the deposit), the recipient the initiator's. */
    @Destroy
    @Quorum(keys = "signers", threshold = "threshold")
    public static JulcList<Payout> complete(State s, Ctx ctx) {
        Require.that(s.recipient().isPresent(), "no recipient has deposited yet");
        byte[] recipient = s.recipient().get();
        JulcList<Payout> toRecipient = Payouts.of(recipient, s.initiatorAmount());
        return Payouts.add(toRecipient, s.initiator(), ctx.balance().subtract(s.initiatorAmount()));
    }

    /** Before a deposit only the initiator cancels; after it either party does. Each takes their own amount back. */
    @Destroy
    public static JulcList<Payout> cancel(State s, Ctx ctx) {
        return s.recipient().isPresent() ? cancelActive(s, ctx) : cancelInitiation(s, ctx);
    }

    static JulcList<Payout> cancelInitiation(State s, Ctx ctx) {
        Require.that(ByteStringLib.equals(ctx.caller(), s.initiator()), "only the initiator can cancel before a deposit");
        return Payouts.of(s.initiator(), ctx.balance());
    }

    static JulcList<Payout> cancelActive(State s, Ctx ctx) {
        byte[] recipient = s.recipient().get();
        Require.that(ByteStringLib.equals(ctx.caller(), s.initiator()) || ByteStringLib.equals(ctx.caller(), recipient),
                "only a party to the trade can cancel");
        JulcList<Payout> toRecipient = Payouts.of(recipient, s.recipientAmount());
        return Payouts.add(toRecipient, s.initiator(), ctx.balance().subtract(s.recipientAmount()));
    }

    @View
    public static boolean isActive(State s) {
        return s.recipient().isPresent();
    }

    @View
    public static BigInteger lockedByInitiator(State s) {
        return s.initiatorAmount();
    }

    @View
    public static BigInteger lockedByRecipient(State s) {
        return s.recipientAmount();
    }
}
