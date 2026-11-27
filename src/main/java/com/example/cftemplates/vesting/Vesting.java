package com.example.cftemplates.vesting;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.OnlyOwner;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.ValidAfter;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "vesting": funds locked for a beneficiary until a time; the owner may take them back at any time.
 * <p>
 * The CF datum {@code (lockUntil, owner, beneficiary)} is the instance's state. The owner is whoever locks the funds
 * (the caller of {@code lock}). The CF validator's two spending paths become two destroys: {@code claim} (the
 * beneficiary signs, and the whole validity window is after {@code lockUntil}) and {@code reclaim} (the owner signs, any
 * time). Both pay everything the instance holds, the min-ADA deposit included.
 */
@StateContract(maxDatumBytes = 128)
public class Vesting {

    public record State(byte[] owner, byte[] beneficiary, BigInteger lockUntil) {}

    /** The owner locks the first funds for {@code beneficiary} until {@code lockUntil} (POSIX ms). */
    @Init
    @Payable
    public static State lock(byte[] beneficiary, BigInteger lockUntil, Ctx ctx) {
        Require.that(ByteStringLib.length(beneficiary) == 28, "the beneficiary must be a 28-byte key hash");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "lock some ada");
        return new State(ctx.caller(), beneficiary, lockUntil);
    }

    /** The beneficiary takes everything once {@code lockUntil} has passed. */
    @Destroy
    @SignedBy("beneficiary")
    @ValidAfter("lockUntil")
    public static JulcList<Payout> claim(State s, Ctx ctx) {
        return Payouts.of(s.beneficiary(), ctx.balance());
    }

    /** The owner takes everything back, at any time. */
    @Destroy
    @OnlyOwner
    public static JulcList<Payout> reclaim(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static BigInteger lockUntil(State s) {
        return s.lockUntil();
    }

    @View
    public static byte[] beneficiary(State s) {
        return s.beneficiary();
    }
}
