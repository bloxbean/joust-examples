package com.example.cftemplates.lottery;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Clock;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.ValidAfter;
import org.julclang.state.api.ValidBefore;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;
import org.julclang.stdlib.lib.CryptoLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "lottery": a two-player commit-reveal game.
 * <p>
 * Each player commits to {@code blake2b_256(secret)} and stakes the same amount; player 1 reveals before
 * {@code endReveal}, player 2 before {@code endReveal + delta}; the parity of the sum of the secrets (unsigned
 * big-endian integers) picks the winner: odd pays player 1, even player 2. A player who does not reveal in time loses
 * the pot ({@link #timeout1}, {@link #timeout2}). CF creates the game with both players' signatures in one mint; a
 * JOUST init has one caller, so player 1 opens it ({@link #open}) naming player 2, who joins ({@link #join}) with
 * their commitment and the same stake. The thread token replaces CF's LOTTERY_TOKEN and its {@code gameIndex}
 * parameter; the reveals are {@code Optional}s instead of empty-bytes sentinels.
 */
@StateContract(maxDatumBytes = 512)
public class Lottery {

    public record State(byte[] player1, byte[] player2, byte[] commit1, Optional<byte[]> commit2,
                        Optional<byte[]> n1, Optional<byte[]> n2, BigInteger stake, BigInteger endReveal,
                        BigInteger delta) {}

    /** Player 1 stakes, commits and names player 2 and the reveal windows. */
    @Init
    @Payable
    public static State open(byte[] player2, byte[] commit1, BigInteger endReveal, BigInteger delta, Ctx ctx) {
        Require.that(ByteStringLib.length(player2) == 28, "player 2 must be a 28-byte key hash");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "stake some ada");
        Require.that(!ByteStringLib.equals(player2, ctx.caller()), "player 2 must be someone else");
        Require.that(ByteStringLib.length(commit1) == 32, "the commitment is a blake2b_256 hash");
        Require.that(delta.compareTo(BigInteger.ZERO) > 0, "player 2 needs a reveal window");
        Require.that(Clock.before(ctx, endReveal), "the reveal deadline must be in the future");
        Optional<byte[]> none = Optional.empty();
        return new State(ctx.caller(), player2, commit1, none, none, none, ctx.received(), endReveal, delta);
    }

    /** Player 2 commits and matches the stake, before player 1's reveal deadline. */
    @Action
    @Payable
    @SignedBy("player2")
    @ValidBefore("endReveal")
    public static State join(State s, byte[] commitment, Ctx ctx) {
        Require.that(s.commit2().isEmpty(), "player 2 has already joined");
        Require.that(ByteStringLib.length(commitment) == 32, "the commitment is a blake2b_256 hash");
        Require.that(!ByteStringLib.equals(commitment, s.commit1()), "commit to your own secret");
        Require.that(ctx.received().compareTo(s.stake()) == 0, "match the stake exactly");
        return new State(s.player1(), s.player2(), s.commit1(), Optional.of(commitment), s.n1(), s.n2(), s.stake(),
                s.endReveal(), s.delta());
    }

    /** Player 1 reveals first, before {@code endReveal}. */
    @Action
    @SignedBy("player1")
    @ValidBefore("endReveal")
    public static State reveal1(State s, byte[] secret, Ctx ctx) {
        Require.that(s.commit2().isPresent(), "player 2 has not joined");
        Require.that(s.n1().isEmpty(), "player 1 has already revealed");
        Require.that(ByteStringLib.equals(CryptoLib.blake2b_256(secret), s.commit1()),
                "the secret does not match the commitment");
        return new State(s.player1(), s.player2(), s.commit1(), s.commit2(), Optional.of(secret), s.n2(), s.stake(),
                s.endReveal(), s.delta());
    }

    /** Player 2 reveals second, before {@code endReveal + delta}. */
    @Action
    @SignedBy("player2")
    public static State reveal2(State s, byte[] secret, Ctx ctx) {
        Require.that(Clock.before(ctx, s.endReveal().add(s.delta())), "the reveal window has closed");
        Require.that(s.n1().isPresent(), "player 1 has not revealed");
        Require.that(s.n2().isEmpty(), "player 2 has already revealed");
        byte[] commit2 = s.commit2().get();
        Require.that(ByteStringLib.equals(CryptoLib.blake2b_256(secret), commit2),
                "the secret does not match the commitment");
        return new State(s.player1(), s.player2(), s.commit1(), s.commit2(), s.n1(), Optional.of(secret), s.stake(),
                s.endReveal(), s.delta());
    }

    /** Both revealed: the parity of the sum decides, and anyone may settle (the pot goes to the winner). */
    @Destroy
    public static JulcList<Payout> settle(State s, Ctx ctx) {
        Require.that(s.n1().isPresent() && s.n2().isPresent(), "both players must reveal first");
        byte[] n1 = s.n1().get();
        byte[] n2 = s.n2().get();
        BigInteger total = ByteStringLib.byteStringToInteger(true, n1).add(ByteStringLib.byteStringToInteger(true, n2));
        byte[] winner = total.remainder(BigInteger.TWO).compareTo(BigInteger.ONE) == 0 ? s.player1() : s.player2();
        return Payouts.of(winner, ctx.balance());
    }

    /** Player 1 did not reveal by {@code endReveal}: player 2 takes the pot. */
    @Destroy
    @SignedBy("player2")
    @ValidAfter("endReveal")
    public static JulcList<Payout> timeout1(State s, Ctx ctx) {
        Require.that(s.commit2().isPresent(), "player 2 never joined");
        Require.that(s.n1().isEmpty(), "player 1 revealed in time");
        return Payouts.of(s.player2(), ctx.balance());
    }

    /** Player 2 did not reveal by {@code endReveal + delta}: player 1 takes the pot. */
    @Destroy
    @SignedBy("player1")
    public static JulcList<Payout> timeout2(State s, Ctx ctx) {
        Require.that(Clock.after(ctx, s.endReveal().add(s.delta())), "player 2 can still reveal");
        Require.that(s.n1().isPresent(), "player 1 has not revealed");
        Require.that(s.n2().isEmpty(), "player 2 revealed in time");
        return Payouts.of(s.player1(), ctx.balance());
    }

    /** Player 2 never joined: player 1 takes the stake back. */
    @Destroy
    @SignedBy("player1")
    public static JulcList<Payout> abandon(State s, Ctx ctx) {
        Require.that(s.commit2().isEmpty(), "player 2 has joined");
        return Payouts.of(s.player1(), ctx.balance());
    }

    @View
    public static boolean joined(State s) {
        return s.commit2().isPresent();
    }

    @View
    public static BigInteger revealed(State s) {
        BigInteger first = s.n1().isPresent() ? BigInteger.ONE : BigInteger.ZERO;
        return s.n2().isPresent() ? first.add(BigInteger.ONE) : first;
    }
}
