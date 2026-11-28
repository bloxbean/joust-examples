package com.example.cftemplates.pricebet;

import com.example.cftemplates.pricebet.PriceFeed;
import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Clock;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.ForeignInstance;
import org.julclang.state.api.Init;
import org.julclang.state.api.Params;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Reads;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.ValidBefore;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "price bet": an owner stakes ada that a price will not reach a target before a deadline; a player
 * matches the stake and takes the whole pot if the oracle shows price >= target in time, else the owner takes it back.
 * <p>
 * The CF validator finds the oracle among the reference inputs by its script hash (a datum field). Here the feed
 * instance is pinned in the params ({@code @Params}, applied at deploy), and {@code win} reads its state with
 * {@code @Reads}, which the generated validator authenticates (the instance's token at the feed's script). The player
 * slot is an {@code Optional} instead of CF's empty-bytes sentinel; the doubling is "the player pays exactly the stake".
 */
@StateContract(maxDatumBytes = 160)
public class PriceBet {

    @Params
    public record Config(ForeignInstance feed) {}

    public record State(byte[] owner, Optional<byte[]> player, BigInteger targetPrice, BigInteger deadline,
                        BigInteger stake) {}

    /** The owner opens the bet with their stake. */
    @Init
    @Payable
    public static State open(Config cfg, BigInteger targetPrice, BigInteger deadline, Ctx ctx) {
        Require.that(ctx.received().signum() > 0, "stake some ada");
        Require.that(targetPrice.signum() > 0, "the target price must be positive");
        return new State(ctx.caller(), Optional.empty(), targetPrice, deadline, ctx.received());
    }

    /** A player matches the stake exactly, before the deadline: the pot doubles. */
    @Action
    @Payable
    @ValidBefore("deadline")
    public static State join(State s, Ctx ctx) {
        Require.that(s.player().isEmpty(), "the bet already has a player");
        Require.that(!ByteStringLib.equals(ctx.caller(), s.owner()), "the owner cannot take their own bet");
        Require.that(ctx.received().compareTo(s.stake()) == 0, "match the stake exactly");
        return new State(s.owner(), Optional.of(ctx.caller()), s.targetPrice(), s.deadline(), s.stake());
    }

    /**
     * The player takes the pot when the pinned feed shows the target reached, before the deadline and while the feed's
     * price is valid.
     */
    @Destroy
    @ValidBefore("deadline")
    public static JulcList<Payout> win(State s, Config cfg, @Reads("params.feed") PriceFeed.State quote, Ctx ctx) {
        Optional<byte[]> player = s.player();
        Require.that(player.isPresent() && ByteStringLib.equals(player.get(), ctx.caller()), "only the player wins");
        Require.that(quote.price().compareTo(s.targetPrice()) >= 0, "the price has not reached the target");
        Require.that(Clock.before(ctx, quote.validUntil()), "the feed's price has expired");
        return Payouts.of(ctx.caller(), ctx.balance());
    }

    /** The owner takes the pot back after the deadline, or at any time while nobody has joined. */
    @Destroy
    @SignedBy("owner")
    public static JulcList<Payout> timeout(State s, Ctx ctx) {
        Require.that(s.player().isEmpty() || Clock.after(ctx, s.deadline()), "the bet runs until its deadline");
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static boolean hasPlayer(State s) {
        return s.player().isPresent();
    }
}
