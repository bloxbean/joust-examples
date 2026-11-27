package com.example.cftemplates.atomictx;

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
import org.julclang.stdlib.lib.CryptoLib;

import java.math.BigInteger;
import java.util.Optional;

/**
 * CF template "atomic transaction": a password-gated mint and an always-succeeding spend, combined in one transaction
 * to show that a transaction lands whole or not at all.
 * <p>
 * The CF multi-validator's mint checks a password in its redeemer and its spend always succeeds. Here {@link #mint}
 * checks the password against its stored {@code sha2_256} hash and mints one token of the contract's own policy (the
 * {@code mint} result component) to the caller; {@link #deposit} and {@link #withdraw} are the open spend. The
 * atomicity demo composes a withdraw on one instance and a mint on another into one transaction ({@code Compose}): a
 * wrong password refuses the whole transaction, the withdraw included.
 */
@StateContract(maxDatumBytes = 160, assetSlots = 0)
public class AtomicTx {

    public record State(byte[] owner, byte[] passwordHash, byte[] tokenName, BigInteger minted) {}

    public record Minted(State state, JulcList<Send> sends, Value mint) {}

    public record Withdrawn(State state, JulcList<Payout> payouts) {}

    /** Stores the password's {@code sha2_256} hash (never the password); the token is named after the instance. */
    @Init
    public static State open(byte[] passwordHash, Ctx ctx, Funds funds) {
        Require.that(ByteStringLib.length(passwordHash) == 32, "store the password's sha2_256 hash");
        return new State(ctx.caller(), passwordHash, CryptoLib.blake2b_224(funds.self()), BigInteger.ZERO);
    }

    /**
     * The CF minting policy: the right password mints one token, sent to the caller. The password travels in the
     * redeemer, so it is public once used (as in the CF template).
     */
    @Action
    public static Minted mint(State s, byte[] password, Ctx ctx, Funds funds) {
        Require.that(ByteStringLib.equals(CryptoLib.sha2_256(password), s.passwordHash()), "wrong password");
        Value token = Assets.of(funds.policy(), s.tokenName(), BigInteger.ONE);
        State next = new State(s.owner(), s.passwordHash(), s.tokenName(), s.minted().add(BigInteger.ONE));
        return new Minted(next, Sends.of(wallet(ctx.caller()), token, Datum.none()), token);
    }

    /** Anyone adds lovelace. */
    @Action
    @Payable
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().signum() > 0, "deposit some ada");
        return s;
    }

    /** The CF spend "always succeeds": anyone takes lovelace out, to themselves. */
    @Action
    public static Withdrawn withdraw(State s, BigInteger amount, Ctx ctx) {
        Require.that(amount.signum() > 0 && amount.compareTo(ctx.balance()) <= 0, "withdraw within the balance");
        return new Withdrawn(s, Payouts.of(ctx.caller(), amount));
    }

    /** The owner ends the instance and takes what is left, the deposit included. */
    @Destroy
    @SignedBy("owner")
    public static JulcList<Payout> close(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static BigInteger tokensMinted(State s) {
        return s.minted();
    }

    /** A key's enterprise address (never a fee-paying base address; ADR-0007 D6). */
    static Address wallet(byte[] key) {
        return new Address(new Credential.PubKeyCredential(new PubKeyHash(key)), Optional.empty());
    }
}
