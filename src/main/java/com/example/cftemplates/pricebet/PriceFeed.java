package com.example.cftemplates.pricebet;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;

import java.math.BigInteger;

/**
 * The oracle side of CF template "price bet": a price feed. The CF validator reads an external oracle's datum (a map
 * of price, timestamp and expiry); here the feed is a JOUST contract of its own. Its operator posts a price together
 * with the time until which that price is valid, and {@link PriceBet} reads it by reference ({@code @Reads}).
 */
@StateContract(maxDatumBytes = 96)
public class PriceFeed {

    public record State(byte[] operator, BigInteger price, BigInteger validUntil) {}

    /** The caller becomes the operator. */
    @Init
    public static State open(BigInteger price, BigInteger validUntil, Ctx ctx) {
        Require.that(price.signum() > 0, "price must be positive");
        return new State(ctx.caller(), price, validUntil);
    }

    /** Only the operator posts a new price, valid until {@code validUntil} (POSIX ms). */
    @Action
    @SignedBy("operator")
    public static State post(State s, BigInteger price, BigInteger validUntil) {
        Require.that(price.signum() > 0, "price must be positive");
        return new State(s.operator(), price, validUntil);
    }

    @Destroy
    @SignedBy("operator")
    public static JulcList<Payout> close(State s, Ctx ctx) {
        return Payouts.of(s.operator(), ctx.balance());
    }
}
