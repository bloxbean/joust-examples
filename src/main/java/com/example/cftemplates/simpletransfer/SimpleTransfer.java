package com.example.cftemplates.simpletransfer;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Action;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "simple transfer": funds locked for a designated receiver, who alone can unlock them.
 * <p>
 * The CF validator is parameterised by the receiver and accepts any spend the receiver signs. Here the receiver is the
 * instance's state: whoever locks the funds names the receiver, anyone may add more, and only the receiver can take
 * everything out, which ends the instance.
 */
@StateContract(maxDatumBytes = 64)
public class SimpleTransfer {

    public record State(byte[] receiver) {}

    /** Locks the first funds for {@code receiver}. */
    @Init
    @Payable
    public static State lock(byte[] receiver, Ctx ctx) {
        Require.that(ByteStringLib.length(receiver) == 28, "the receiver must be a 28-byte key hash");
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "lock some ada");
        return new State(receiver);
    }

    /** Anyone may add funds for the receiver. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().compareTo(BigInteger.ZERO) > 0, "deposit some ada");
        return s;
    }

    /** The receiver signs and takes everything, the deposit included. */
    @Destroy
    @SignedBy("receiver")
    public static JulcList<Payout> unlock(State s, Ctx ctx) {
        return Payouts.of(s.receiver(), ctx.balance());
    }

    @View
    public static byte[] receiver(State s) {
        return s.receiver();
    }
}
