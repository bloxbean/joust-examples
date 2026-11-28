package com.example.cftemplates.tokentransfer;

import org.julclang.core.types.JulcList;
import org.julclang.ledger.Address;
import org.julclang.ledger.Credential;
import org.julclang.ledger.PubKeyHash;
import org.julclang.ledger.Value;
import org.julclang.state.api.Action;
import org.julclang.state.api.Assets;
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
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "token transfer": tokens of one asset locked for a receiver, who alone can take them; no token can leak
 * anywhere else.
 * <p>
 * The CF validator is parameterised by (receiver, policy, name): a UTxO holding the policy needs the receiver's
 * signature and no token may leave to another address; one without the policy spends freely (the escape hatch). Here
 * the three are the instance's state. {@link #deposit} accepts exactly the declared amount of that asset (anything else
 * fails the exact-value check), so the instance only ever holds it; {@link #claim} is signed by the receiver and sends
 * everything to the receiver. The escape hatch is {@link #reclaim}: an instance holding no tokens can be closed by
 * whoever opened it.
 */
@StateContract(maxDatumBytes = 160, assetSlots = 1)
public class TokenTransfer {

    public record State(byte[] owner, byte[] receiver, byte[] policy, byte[] name) {}

    public record Deposited(State state, Value accepted) {}

    public record Claimed(JulcList<Payout> payouts, JulcList<Send> sends) {}

    /** Opens a transfer of {@code (policy, name)} to {@code receiver}; the caller pays the deposit. */
    @Init
    public static State open(byte[] receiver, byte[] policy, byte[] name, Ctx ctx) {
        Require.that(ByteStringLib.length(receiver) == 28, "the receiver must be a 28-byte key hash");
        Require.that(ByteStringLib.length(policy) == 28, "the policy must be 28 bytes");
        return new State(ctx.caller(), receiver, policy, name);
    }

    /** Anyone adds {@code amount} of the token, and optionally lovelace; any other asset is refused. */
    @Action
    @Payable
    public static Deposited deposit(State s, BigInteger amount, Ctx ctx, Funds funds) {
        Require.that(amount.signum() > 0, "deposit some tokens");
        return new Deposited(s, Assets.of(s.policy(), s.name(), amount));
    }

    /** The receiver takes every token and all the lovelace, the deposit included. */
    @Destroy
    @SignedBy("receiver")
    public static Claimed claim(State s, Ctx ctx, Funds funds) {
        Require.that(Assets.quantity(funds.held(), s.policy(), s.name()).signum() > 0, "no tokens to claim");
        return new Claimed(Payouts.of(s.receiver(), ctx.balance()),
                Sends.of(wallet(s.receiver()), funds.held(), Datum.none()));
    }

    /** The escape hatch: with no tokens held, the owner closes the instance and takes its lovelace back. */
    @Destroy
    @SignedBy("owner")
    public static JulcList<Payout> reclaim(State s, Ctx ctx, Funds funds) {
        Require.that(Assets.isEmpty(funds.held()), "tokens are held: only the receiver can take them");
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static byte[] receiver(State s) {
        return s.receiver();
    }

    /** A key's enterprise address (never a fee-paying base address; ADR-0007 D6). */
    static Address wallet(byte[] key) {
        return new Address(new Credential.PubKeyCredential(new PubKeyHash(key)), Optional.empty());
    }
}
