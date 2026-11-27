package com.example.cftemplates.upgradeableproxy;

import org.julclang.core.types.JulcList;
import org.julclang.ledger.Credential;
import org.julclang.ledger.ScriptHash;
import org.julclang.state.api.Action;
import org.julclang.state.api.AuthorizedBy;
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
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;

import java.math.BigInteger;

/**
 * CF template "upgradeable proxy": funds held by a proxy whose business rules live in a separate, swappable logic
 * script, which the owner upgrades (V1 to V2) without moving the funds.
 * <p>
 * CF's proxy keeps a state token whose datum points at the logic script and delegates spends and mints to it by
 * requiring a withdrawal from that script. Here the pointer is the state's {@code logic} credential and the delegation
 * is {@code @AuthorizedBy("logic")}: {@code deposit} and {@code withdraw} need the logic script to run as a zero
 * withdrawal whose {@code Approvals} redeemer names this contract, this instance and the action
 * ({@link ProxyLogicV1}, {@link ProxyLogicV2}). The owner swaps the pointer ({@code upgrade}) and hands over ownership
 * in two steps, the new owner signing the second (CF: both sign).
 * Action tags (what a logic script approves): deposit 0, withdraw 1, upgrade 2, offerOwner 3, acceptOwner 4, close 5.
 */
@StateContract(maxDatumBytes = 192)
public class UpgradeableProxy {

    /**
     * {@code logic}: the active logic script; {@code version}: upgrades so far; {@code calls}: business calls the logic
     * approved; {@code pending}: the key offered ownership (the owner itself when no offer is open).
     */
    public record State(byte[] owner, Credential logic, BigInteger version, BigInteger calls, byte[] pending) {}

    public record Withdrawn(State state, JulcList<Payout> payouts) {}

    /** The owner deploys the proxy pointing at the first logic script's hash, with its first funds. */
    @Init
    @Payable
    public static State create(byte[] logic, Ctx ctx) {
        Require.that(ByteStringLib.length(logic) == 28, "the logic must be a 28-byte script hash");
        Require.that(ctx.received().signum() > 0, "fund the proxy");
        return new State(ctx.caller(), script(logic), BigInteger.ZERO, BigInteger.ZERO, ctx.caller());
    }

    /** Adds funds; the active logic script must approve it. */
    @Action
    @Payable
    @AuthorizedBy("logic")
    public static State deposit(State s, Ctx ctx) {
        Require.that(ctx.received().signum() > 0, "deposit some ada");
        return new State(s.owner(), s.logic(), s.version(), s.calls().add(BigInteger.ONE), s.pending());
    }

    /** Pays {@code amount} to {@code to}; the active logic script must approve it. */
    @Action
    @AuthorizedBy("logic")
    public static Withdrawn withdraw(State s, byte[] to, BigInteger amount, Ctx ctx) {
        Require.that(ByteStringLib.length(to) == 28, "the payee must be a 28-byte key hash");
        Require.that(amount.signum() > 0 && amount.compareTo(ctx.balance()) <= 0, "amount out of range");
        State next = new State(s.owner(), s.logic(), s.version(), s.calls().add(BigInteger.ONE), s.pending());
        return new Withdrawn(next, Payouts.of(to, amount));
    }

    /** The owner points the proxy at another logic script; the funds stay where they are. */
    @Action
    @OnlyOwner
    public static State upgrade(State s, byte[] newLogic) {
        Require.that(ByteStringLib.length(newLogic) == 28, "the logic must be a 28-byte script hash");
        return new State(s.owner(), script(newLogic), s.version().add(BigInteger.ONE), s.calls(), s.pending());
    }

    /** The owner offers ownership to {@code newOwner}, who must accept (sign) before it takes effect. */
    @Action
    @OnlyOwner
    public static State offerOwner(State s, byte[] newOwner) {
        Require.that(ByteStringLib.length(newOwner) == 28, "the new owner must be a 28-byte key hash");
        return new State(s.owner(), s.logic(), s.version(), s.calls(), newOwner);
    }

    /** The offered key signs and becomes the owner. */
    @Action
    @SignedBy("pending")
    public static State acceptOwner(State s) {
        return new State(s.pending(), s.logic(), s.version(), s.calls(), s.pending());
    }

    /** The owner closes the proxy and takes everything. */
    @Destroy
    @OnlyOwner
    public static JulcList<Payout> close(State s, Ctx ctx) {
        return Payouts.of(s.owner(), ctx.balance());
    }

    @View
    public static BigInteger version(State s) {
        return s.version();
    }

    @View
    public static BigInteger calls(State s) {
        return s.calls();
    }

    static Credential script(byte[] hash) {
        return new Credential.ScriptCredential(new ScriptHash(hash));
    }
}
