package com.example.cftemplates.crowdfund;

import org.julclang.core.types.JulcList;
import org.julclang.core.types.JulcMap;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.SortedMaps;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.ValidAfter;
import org.julclang.state.api.ValidBefore;
import org.julclang.state.api.View;
import org.julclang.state.api.Clock;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "crowdfund": donors fund a beneficiary toward a goal by a deadline.
 * <p>
 * The donors are an inline map (donor key hash to lovelace) kept in canonical key order with {@link SortedMaps}, so
 * the datum the client writes is the one the validator recomputes. After the deadline the beneficiary withdraws
 * everything if the goal was met ({@link #withdraw}); otherwise each donor reclaims their own donation
 * ({@link #reclaim}) and the creator closes the empty campaign ({@link #close}). CF's {@code @Param} fields
 * (beneficiary, goal, deadline) are state set by the init, so one script serves every campaign; the total raised is
 * the sum of the map, not the UTxO's lovelace. About 20 donors fit in {@code maxDatumBytes}; reclaims only shrink it.
 */
@StateContract(maxDatumBytes = 1024)
public class Crowdfunding {

    public record State(byte[] creator, byte[] beneficiary, BigInteger goal, BigInteger deadline,
                        JulcMap<byte[], BigInteger> donors) {}

    public record Reclaimed(State state, JulcList<Payout> payouts) {}

    @Init
    public static State launch(byte[] beneficiary, BigInteger goal, BigInteger deadline, Ctx ctx) {
        Require.that(ByteStringLib.length(beneficiary) == 28, "the beneficiary must be a 28-byte key hash");
        Require.that(goal.compareTo(BigInteger.ZERO) > 0, "the goal must be positive");
        Require.that(Clock.before(ctx, deadline), "the deadline must be in the future");
        JulcMap<byte[], BigInteger> none = JulcMap.empty();
        return new State(ctx.caller(), beneficiary, goal, deadline, none);
    }

    /** Before the deadline anyone donates; repeat donations add to the donor's entry. */
    @Action
    @Payable
    @ValidBefore("deadline")
    public static State donate(State s, Ctx ctx) {
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "donate some ada");
        BigInteger before = SortedMaps.getOr(s.donors(), ctx.caller(), BigInteger.ZERO);
        JulcMap<byte[], BigInteger> donors = SortedMaps.put(s.donors(), ctx.caller(), before.add(ctx.received()));
        return new State(s.creator(), s.beneficiary(), s.goal(), s.deadline(), donors);
    }

    /** The goal was met: after the deadline the beneficiary takes everything. */
    @Destroy
    @SignedBy("beneficiary")
    @ValidAfter("deadline")
    public static JulcList<Payout> withdraw(State s, Ctx ctx) {
        Require.that(raised(s.donors()).compareTo(s.goal()) >= 0, "the goal was not met");
        return Payouts.of(s.beneficiary(), ctx.balance());
    }

    /** The goal was missed: after the deadline a donor takes their donation back. */
    @Action
    @ValidAfter("deadline")
    public static Reclaimed reclaim(State s, Ctx ctx) {
        Require.that(raised(s.donors()).compareTo(s.goal()) < 0, "the goal was met: no reclaims");
        BigInteger donated = SortedMaps.getOr(s.donors(), ctx.caller(), BigInteger.ZERO);
        Require.that(donated.compareTo(BigInteger.ZERO) > 0, "nothing to reclaim");
        State next = new State(s.creator(), s.beneficiary(), s.goal(), s.deadline(),
                SortedMaps.remove(s.donors(), ctx.caller()));
        return new Reclaimed(next, Payouts.of(ctx.caller(), donated));
    }

    /** Every donor has reclaimed: the creator closes the campaign and takes the deposit back. */
    @Destroy
    @SignedBy("creator")
    @ValidAfter("deadline")
    public static JulcList<Payout> close(State s, Ctx ctx) {
        Require.that(s.donors().isEmpty(), "donors still have funds in the campaign");
        return Payouts.of(s.creator(), ctx.balance());
    }

    /** The total donated: the sum of the donors' entries. */
    static BigInteger raised(JulcMap<byte[], BigInteger> donors) {
        BigInteger sum = BigInteger.ZERO;
        for (BigInteger amount : donors.values()) {
            sum = sum.add(amount);
        }
        return sum;
    }

    @View
    public static BigInteger total(State s) {
        return raised(s.donors());
    }

    @View
    public static BigInteger donationOf(State s, byte[] donor) {
        return SortedMaps.getOr(s.donors(), donor, BigInteger.ZERO);
    }
}
