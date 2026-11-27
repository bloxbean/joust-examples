package com.example.cftemplates.htlc;

import org.julclang.core.types.JulcList;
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
import org.julclang.state.api.ValidAfter;
import org.julclang.state.api.ValidBefore;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;
import org.julclang.stdlib.lib.CryptoLib;

import java.math.BigInteger;

/**
 * CF template "HTLC" (hash time-locked contract): whoever reveals the SHA-256 preimage of {@code secretHash} before
 * {@code expiration} takes the funds; after it, only the owner can take them back.
 * <p>
 * The CF script parameters {@code (secretHash, expiration, owner)} are the instance's state, so one script serves every
 * HTLC. The redeemers {@code Guess(answer)} and {@code Withdraw} become two destroys. {@code guess} is open to anyone,
 * but the caller signs and is paid, so the transaction names who claims; {@code @ValidBefore} makes the client pick a
 * window that ends by the expiration. {@code withdraw} needs the owner's signature and a window after the expiration.
 */
@StateContract(maxDatumBytes = 128)
public class Htlc {

    public record State(byte[] secretHash, BigInteger expiration, byte[] owner) {}

    /** The owner locks the funds behind a SHA-256 hash until {@code expiration} (POSIX ms). */
    @Init
    @Payable
    public static State lock(byte[] secretHash, BigInteger expiration, Ctx ctx) {
        Require.that(ByteStringLib.length(secretHash) == 32, "the secret hash is a 32-byte SHA-256 digest");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "lock some ada");
        Require.that(Clock.before(ctx, expiration), "the expiration must be in the future");
        return new State(secretHash, expiration, ctx.caller());
    }

    /** Anyone who knows the preimage takes everything, strictly before the expiration. */
    @Destroy
    @ValidBefore("expiration")
    public static JulcList<Payout> guess(State s, byte[] answer, Ctx ctx) {
        Require.that(ByteStringLib.equals(CryptoLib.sha2_256(answer), s.secretHash()), "wrong answer");
        return Payouts.of(ctx.caller(), ctx.balance());
    }

    /** After the expiration, the owner takes everything back. */
    @Destroy
    @OnlyOwner
    @ValidAfter("expiration")
    public static JulcList<Payout> withdraw(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static BigInteger expiration(State s) {
        return s.expiration();
    }
}
