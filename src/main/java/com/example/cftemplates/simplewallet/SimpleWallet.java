package com.example.cftemplates.simplewallet;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Action;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Destroy;
import org.julclang.state.api.Init;
import org.julclang.state.api.Payable;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.SignedBy;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "simple wallet": owner-controlled funds, paid out only against payment intents the owner approved.
 * <p>
 * The CF version is two validators: a funds script, and an intent script whose INTENT_MARKER tokens (minted by the
 * owner) carry a payment intent datum; executing burns the marker and pays the recipient. Here one JOUST instance holds
 * both: its value is the funds and its state the list of approved intents. The owner proposes and cancels intents;
 * anyone (a relayer) may execute an approved one, which pays its recipient exactly its amount and removes it.
 */
@StateContract(maxDatumBytes = 1024)
public class SimpleWallet {

    /** An approved payment: {@code amount} lovelace to {@code recipient}, with a free-form memo. */
    public record Payment(BigInteger id, byte[] recipient, BigInteger amount, byte[] memo) {}

    public record State(byte[] owner, BigInteger nextId, JulcList<Payment> intents) {}

    /** An action's next state and its payouts. */
    public record Paid(State state, JulcList<Payout> payouts) {}

    /** The caller owns the new wallet, funded with what the call pays. */
    @Init
    @Payable
    public static State open(Ctx ctx) {
        return new State(ctx.caller(), BigInteger.ZERO, JulcList.empty());
    }

    /** Anyone may fund the wallet. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().signum() > 0, "deposit some ada");
        return s;
    }

    /** The owner approves a payment of {@code amount} to {@code recipient}. */
    @Action
    @SignedBy("owner")
    public static State propose(State s, byte[] recipient, BigInteger amount, byte[] memo) {
        Require.that(ByteStringLib.length(recipient) == 28, "the recipient must be a 28-byte key hash");
        Require.that(amount.signum() > 0, "the amount must be positive");
        Payment p = new Payment(s.nextId(), recipient, amount, memo);
        return new State(s.owner(), s.nextId().add(BigInteger.ONE), s.intents().concat(JulcList.of(p)));
    }

    /** Anyone executes an approved intent: its recipient is paid from the wallet and the intent is used up. */
    @Action
    public static Paid execute(State s, BigInteger intentId, Ctx ctx) {
        Optional<Payment> found = find(s.intents(), intentId);
        Require.that(found.isPresent(), "no such intent");
        Payment p = found.get();
        Require.that(p.amount().compareTo(ctx.balance()) <= 0, "the wallet cannot cover the intent");
        return new Paid(new State(s.owner(), s.nextId(), without(s.intents(), intentId)),
                Payouts.of(p.recipient(), p.amount()));
    }

    /** The owner withdraws an approved intent. */
    @Action
    @SignedBy("owner")
    public static State cancel(State s, BigInteger intentId) {
        Require.that(find(s.intents(), intentId).isPresent(), "no such intent");
        return new State(s.owner(), s.nextId(), without(s.intents(), intentId));
    }

    /** The owner takes funds out directly. */
    @Action
    @SignedBy("owner")
    public static Paid withdraw(State s, BigInteger amount, Ctx ctx) {
        Require.that(amount.signum() > 0 && amount.compareTo(ctx.balance()) <= 0, "amount outside the balance");
        return new Paid(s, Payouts.of(s.owner(), amount));
    }

    /** The owner closes the wallet and takes everything. */
    @Destroy
    @SignedBy("owner")
    public static JulcList<Payout> close(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static boolean isPending(State s, BigInteger intentId) {
        return find(s.intents(), intentId).isPresent();
    }

    static Optional<Payment> find(JulcList<Payment> intents, BigInteger id) {
        if (intents.isEmpty()) return Optional.empty();
        Payment p = intents.head();
        return p.id().compareTo(id) == 0 ? Optional.of(p) : find(intents.tail(), id);
    }

    static JulcList<Payment> without(JulcList<Payment> intents, BigInteger id) {
        if (intents.isEmpty()) return intents;
        Payment p = intents.head();
        JulcList<Payment> rest = without(intents.tail(), id);
        return p.id().compareTo(id) == 0 ? rest : rest.prepend(p);
    }
}
