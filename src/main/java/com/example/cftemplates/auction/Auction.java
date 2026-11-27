package com.example.cftemplates.auction;

import org.julclang.core.types.JulcList;
import org.julclang.ledger.Address;
import org.julclang.ledger.Credential;
import org.julclang.ledger.PubKeyHash;
import org.julclang.ledger.Value;
import org.julclang.state.api.Action;
import org.julclang.state.api.Assets;
import org.julclang.state.api.Clock;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Datum;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Funds;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.Send;
import org.julclang.state.api.Sends;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.ValidAfter;
import org.julclang.state.api.ValidBefore;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "auction": an English auction of a native asset for ADA.
 * <p>
 * The CF policy mints an auction token when the seller locks the asset with an {@code AuctionDatum}; bids replace the
 * datum and refund the previous bidder; {@code End} pays out after the expiration. Here the instance's thread token is
 * the auction token and the state is the datum. The seller opens the auction ({@code @Init}) and puts the lot in with
 * {@link #lot} (an {@code @Init} cannot take native assets yet). A {@link #bid} must beat the highest bid and the
 * minimum before the expiration; its refund to the previous bidder is a payout. After the expiration {@link #settle}
 * sends the lot to the winner (a {@code Send}) and pays the seller everything else; without bids only the seller
 * settles and the lot goes back to them.
 */
@StateContract(maxDatumBytes = 256, assetSlots = 1)
public class Auction {

    /** The auction (CF {@code AuctionDatum}); {@code highBidder} is empty until the first bid. */
    public record State(byte[] seller, byte[] assetPolicy, byte[] assetName, BigInteger assetQty, BigInteger minBid,
                        BigInteger expiration, Optional<byte[]> highBidder, BigInteger highBid) {}

    public record Lotted(State state, Value accepted) {}

    public record Outbid(State state, JulcList<Payout> payouts, Value accepted) {}

    public record Settled(JulcList<Payout> payouts, JulcList<Send> sends) {}

    /** Opens an auction of {@code assetQty} of {@code (assetPolicy, assetName)}, ending at {@code expiration} (POSIX ms). */
    @Init
    public static State open(byte[] assetPolicy, byte[] assetName, BigInteger assetQty, BigInteger minBid,
                             BigInteger expiration, Ctx ctx) {
        Require.that(ByteStringLib.length(assetPolicy) == 28, "the asset policy must be 28 bytes");
        Require.that(assetQty.signum() > 0, "auction at least one token");
        Require.that(minBid.signum() > 0, "the minimum bid must be positive");
        Require.that(Clock.before(ctx, expiration), "the auction must end in the future");
        return new State(ctx.caller(), assetPolicy, assetName, assetQty, minBid, expiration, Optional.empty(), BigInteger.ZERO);
    }

    /** The seller puts the lot in: exactly {@code assetQty} of the asset, once, and no ADA. */
    @Action
    @Payable
    @SignedBy("seller")
    @ValidBefore("expiration")
    public static Lotted lot(State s, Ctx ctx, Funds funds) {
        Require.that(Assets.isEmpty(funds.held()), "the lot is already in");
        Require.that(ctx.received().signum() == 0, "the lot is the asset, not ada");
        return new Lotted(s, Assets.of(s.assetPolicy(), s.assetName(), s.assetQty()));
    }

    /** A bid of {@code ctx.received()}: at least the minimum and above the highest bid; refunds the previous bidder. */
    @Action
    @Payable
    @ValidBefore("expiration")
    public static Outbid bid(State s, Ctx ctx, Funds funds) {
        Require.that(Assets.quantity(funds.held(), s.assetPolicy(), s.assetName()).compareTo(s.assetQty()) == 0,
                "the lot is not in yet");
        Require.that(!ByteStringLib.equals(ctx.caller(), s.seller()), "the seller cannot bid");
        BigInteger amount = ctx.received();
        Require.that(amount.compareTo(s.minBid()) >= 0 && amount.compareTo(s.highBid()) > 0,
                "bid at least the minimum and more than the highest bid");
        State next = new State(s.seller(), s.assetPolicy(), s.assetName(), s.assetQty(), s.minBid(), s.expiration(),
                Optional.of(ctx.caller()), amount);
        return new Outbid(next, refund(s), Assets.none());
    }

    /**
     * After the expiration, anyone settles: the winner gets the lot, the seller the winning bid and the deposit. Without
     * bids only the seller settles, and takes the lot (if it was put in) and the deposit back.
     */
    @Destroy
    @ValidAfter("expiration")
    public static Settled settle(State s, Ctx ctx, Funds funds) {
        JulcList<Payout> seller = Payouts.of(s.seller(), ctx.balance());
        if (s.highBidder().isPresent()) {
            return new Settled(seller, Sends.of(wallet(s.highBidder().get()), funds.held(), Datum.none()));
        } else {
            Require.that(ByteStringLib.equals(ctx.caller(), s.seller()), "without bids only the seller settles");
            JulcList<Send> back = Assets.isEmpty(funds.held()) ? Sends.none()
                    : Sends.of(wallet(s.seller()), funds.held(), Datum.none());
            return new Settled(seller, back);
        }
    }

    @View
    public static BigInteger highestBid(State s) {
        return s.highBid();
    }

    @View
    public static Optional<byte[]> leader(State s) {
        return s.highBidder();
    }

    /** The previous high bidder's refund, if there is one. */
    static JulcList<Payout> refund(State s) {
        if (s.highBidder().isPresent()) {
            return Payouts.of(s.highBidder().get(), s.highBid());
        } else {
            return Payouts.none();
        }
    }

    /** A key's enterprise address (never a fee-paying base address; ADR-0007 D6). */
    static Address wallet(byte[] key) {
        return new Address(new Credential.PubKeyCredential(new PubKeyHash(key)), Optional.empty());
    }
}
