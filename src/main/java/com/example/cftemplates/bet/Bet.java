package com.example.cftemplates.bet;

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

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "bet": a two-player wager settled by an oracle key.
 * <p>
 * Player 1 opens the bet with the stake and names the oracle and the expiration ({@link #open}, CF's mint policy);
 * player 2 matches the stake before the expiration ({@link #join}: CF's "pot doubled" is {@code received == stake},
 * the exact value the generated validator checks); after it, the oracle names the winner, who takes the pot
 * ({@link #announce}). CF's empty player 2 is an {@code Optional}. Added: player 1 may {@link #cancel} while nobody
 * has joined, so a stake is never stuck.
 */
@StateContract(maxDatumBytes = 160)
public class Bet {

    public record State(byte[] player1, Optional<byte[]> player2, byte[] oracle, BigInteger stake, BigInteger expiration) {}

    /** Player 1 stakes and names the oracle and the expiration. */
    @Init
    @Payable
    public static State open(byte[] oracle, BigInteger expiration, Ctx ctx) {
        Require.that(ByteStringLib.length(oracle) == 28, "the oracle must be a 28-byte key hash");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "stake some ada");
        Require.that(!ByteStringLib.equals(oracle, ctx.caller()), "the oracle cannot be a player");
        Require.that(Clock.before(ctx, expiration), "the expiration must be in the future");
        Optional<byte[]> nobody = Optional.empty();
        return new State(ctx.caller(), nobody, oracle, ctx.received(), expiration);
    }

    /** Player 2 matches the stake before the expiration. */
    @Action
    @Payable
    @ValidBefore("expiration")
    public static State join(State s, Ctx ctx) {
        Require.that(s.player2().isEmpty(), "the bet already has two players");
        Require.that(!ByteStringLib.equals(ctx.caller(), s.player1()) && !ByteStringLib.equals(ctx.caller(), s.oracle()),
                "the joiner cannot be player 1 or the oracle");
        Require.that(ctx.received().compareTo(s.stake()) == 0, "match the stake exactly");
        return new State(s.player1(), Optional.of(ctx.caller()), s.oracle(), s.stake(), s.expiration());
    }

    /** After the expiration the oracle names the winner, who takes the pot. */
    @Destroy
    @SignedBy("oracle")
    @ValidAfter("expiration")
    public static JulcList<Payout> announce(State s, byte[] winner, Ctx ctx) {
        Require.that(ByteStringLib.length(winner) == 28, "the winner must be a 28-byte key hash");
        Require.that(s.player2().isPresent(), "nobody joined the bet");
        byte[] player2 = s.player2().get();
        Require.that(ByteStringLib.equals(winner, s.player1()) || ByteStringLib.equals(winner, player2),
                "the winner must be a player");
        return Payouts.of(winner, ctx.balance());
    }

    /** Player 1 takes the stake back while nobody has joined. */
    @Destroy
    @SignedBy("player1")
    public static JulcList<Payout> cancel(State s, Ctx ctx) {
        Require.that(s.player2().isEmpty(), "player 2 has joined");
        return Payouts.of(s.player1(), ctx.balance());
    }

    @View
    public static boolean joined(State s) {
        return s.player2().isPresent();
    }

    @View
    public static BigInteger pot(State s) {
        return s.player2().isPresent() ? s.stake().multiply(BigInteger.TWO) : s.stake();
    }
}
