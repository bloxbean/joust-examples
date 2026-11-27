package com.example.cftemplates.upgradeableproxy;

import com.bloxbean.cardano.client.account.Account;
import com.bloxbean.cardano.client.plutus.spec.BytesPlutusData;
import com.bloxbean.cardano.client.plutus.spec.PlutusScript;
import com.bloxbean.cardano.client.util.HexUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.clientlib.JulcScriptLoader;
import org.julclang.core.types.JulcList;
import org.julclang.ledger.Value;
import org.julclang.state.api.Approval;
import org.julclang.state.api.Approvals;
import org.julclang.state.runtime.Authorization;
import org.julclang.state.runtime.CallResult;
import org.julclang.state.runtime.Keys;
import org.julclang.state.runtime.StateRuntime;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "upgradeable proxy" on Yaci DevKit, in Java ({@link UpgradeableProxy}) and in .jsc ({@code UpgradeableProxyJsc.jsc}),
 * both delegating to the plain JuLC logic scripts {@link ProxyLogicV1} and {@link ProxyLogicV2} by zero withdrawals.
 */
@Tag("devnet")
class UpgradeableProxyDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);
    static final long DEPOSIT = 0, WITHDRAW = 1;

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    /** The two generated clients have the same calls; the scenario runs over this view of either. */
    interface Proxy {
        String instanceId();
        String policyId();
        BigInteger lovelace();
        Value fullValue();
        BigInteger version();
        BigInteger calls();
        CallResult<?> deposit(Account caller, BigInteger lovelace, Authorization auth);
        CallResult<?> withdraw(Account caller, byte[] to, BigInteger amount, Authorization auth);
        CallResult<?> upgrade(Account caller, byte[] newLogic);
        CallResult<?> offerOwner(Account caller, byte[] newOwner);
        CallResult<?> acceptOwner(Account caller);
        CallResult<?> close(Account caller);
    }

    interface Deployer {
        Proxy deploy(Account owner, byte[] logic, BigInteger lovelace);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        run(UpgradeableProxyClient.contract(runtime).policyId(), (owner, logic, lovelace) -> {
            var c = UpgradeableProxyClient.deploy(runtime, owner, logic, lovelace);
            return new Proxy() {
                public String instanceId() { return c.instanceId(); }
                public String policyId() { return c.instance().contract().policyId(); }
                public BigInteger lovelace() { return c.lovelace(); }
                public Value fullValue() { return c.fullValue(); }
                public BigInteger version() { return c.version(); }
                public BigInteger calls() { return c.calls(); }
                public CallResult<?> deposit(Account a, BigInteger l, Authorization z) { return c.deposit(a, l, z); }
                public CallResult<?> withdraw(Account a, byte[] to, BigInteger m, Authorization z) { return c.withdraw(a, to, m, z); }
                public CallResult<?> upgrade(Account a, byte[] l) { return c.upgrade(a, l); }
                public CallResult<?> offerOwner(Account a, byte[] k) { return c.offerOwner(a, k); }
                public CallResult<?> acceptOwner(Account a) { return c.acceptOwner(a); }
                public CallResult<?> close(Account a) { return c.close(a); }
            };
        });
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        run(UpgradeableProxyJscClient.contract(runtime).policyId(), (owner, logic, lovelace) -> {
            var c = UpgradeableProxyJscClient.deploy(runtime, owner, logic, lovelace);
            return new Proxy() {
                public String instanceId() { return c.instanceId(); }
                public String policyId() { return c.instance().contract().policyId(); }
                public BigInteger lovelace() { return c.lovelace(); }
                public Value fullValue() { return c.fullValue(); }
                public BigInteger version() { return c.currentVersion(); }
                public BigInteger calls() { return c.approvedCalls(); }
                public CallResult<?> deposit(Account a, BigInteger l, Authorization z) { return c.deposit(a, l, z); }
                public CallResult<?> withdraw(Account a, byte[] to, BigInteger m, Authorization z) { return c.withdraw(a, to, m, z); }
                public CallResult<?> upgrade(Account a, byte[] l) { return c.upgrade(a, l); }
                public CallResult<?> offerOwner(Account a, byte[] k) { return c.offerOwner(a, k); }
                public CallResult<?> acceptOwner(Account a) { return c.acceptOwner(a); }
                public CallResult<?> close(Account a) { return c.close(a); }
            };
        });
    }

    static void run(String policyHex, Deployer deployer) {
        var owner = DevKit.fundedAccount(100);
        var operator = DevKit.fundedAccount(10);
        var user = DevKit.fundedAccount(50);
        var stranger = DevKit.fundedAccount(10);
        var heir = DevKit.fundedAccount(10);

        // The two logic scripts, bound to this proxy contract's policy (CF: the proxy policy id is their @Param), and
        // their stake credentials registered so zero withdrawals from them are possible.
        byte[] policy = HexUtil.decodeHexString(policyHex);
        PlutusScript v1 = JulcScriptLoader.load(ProxyLogicV1.class, new BytesPlutusData(policy), new BytesPlutusData(Keys.pkh(operator)));
        PlutusScript v2 = JulcScriptLoader.load(ProxyLogicV2.class, new BytesPlutusData(policy));
        String rewardV1 = DevKit.registerScriptStake(v1, owner);
        String rewardV2 = DevKit.registerScriptStake(v2, owner);
        byte[] v1Hash = hash(v1);
        byte[] v2Hash = hash(v2);

        var p = deployer.deploy(owner, v1Hash, ADA.multiply(BigInteger.valueOf(30)));
        assertEquals(policyHex, p.policyId());
        byte[] id = HexUtil.decodeHexString(p.instanceId());

        // V1: a deposit approved by the logic script, with its operator signing.
        p.deposit(user, ADA.multiply(BigInteger.valueOf(5)), Authorization.script(rewardV1, v1, approvals(policy, id, DEPOSIT), operator));
        assertEquals(BigInteger.ONE, p.calls());
        refused("V1 needs its operator's signature", () -> p.deposit(user, ADA,
                Authorization.script(rewardV1, v1, approvals(policy, id, DEPOSIT))));
        refused("V1 never approves a withdrawal", () -> p.withdraw(user, Keys.pkh(user), ADA.multiply(BigInteger.TWO),
                Authorization.script(rewardV1, v1, approvals(policy, id, WITHDRAW), operator)));
        refused("V2 is not the active logic yet", () -> p.withdraw(user, Keys.pkh(user), ADA.multiply(BigInteger.TWO),
                Authorization.script(rewardV2, v2, approvals(policy, id, WITHDRAW))));

        // The upgrade: only the owner swaps the pointer; the instance and its funds stay where they are.
        refused("only the owner upgrades", () -> p.upgrade(stranger, v2Hash));
        Value before = p.fullValue();
        p.upgrade(owner, v2Hash);
        assertEquals(BigInteger.ONE, p.version());
        assertEquals(HexUtil.encodeHexString(id), p.instanceId(), "same instance");
        assertEquals(before, p.fullValue(), "the upgrade moves no funds");

        // V2: the same withdrawal V1 refused now succeeds, without the operator; a call claiming V1 is refused.
        var held = p.lovelace();
        var w = p.withdraw(user, Keys.pkh(user), ADA.multiply(BigInteger.TWO),
                Authorization.script(rewardV2, v2, approvals(policy, id, WITHDRAW)));
        assertArrayEquals(Keys.pkh(user), w.payouts().get(0).to());
        assertEquals(ADA.multiply(BigInteger.TWO), w.payouts().get(0).lovelace());
        assertEquals(held.subtract(ADA.multiply(BigInteger.TWO)), p.lovelace());
        refused("V1 is no longer the logic", () -> p.deposit(user, ADA,
                Authorization.script(rewardV1, v1, approvals(policy, id, DEPOSIT), operator)));
        refused("an approval names its action", () -> p.withdraw(user, Keys.pkh(user), ADA,
                Authorization.script(rewardV2, v2, approvals(policy, id, DEPOSIT))));
        assertEquals(BigInteger.TWO, p.calls());

        // Ownership changes hands only when the new owner signs; then the new owner closes the proxy.
        p.offerOwner(owner, Keys.pkh(heir));
        refused("only the offered key accepts", () -> p.acceptOwner(stranger));
        p.acceptOwner(heir);
        refused("the old owner no longer closes", () -> p.close(owner));
        var all = p.lovelace();
        var r = p.close(heir);
        assertArrayEquals(Keys.pkh(heir), r.payouts().get(0).to());
        assertEquals(all, r.payouts().get(0).lovelace(), "the owner takes everything, the deposit included");
    }

    /** The call is refused; prints why (the first line of the failure). */
    static void refused(String why, org.junit.jupiter.api.function.Executable call) {
        var e = assertThrows(RuntimeException.class, call, why);
        System.out.println("[refused: " + why + "] " + String.valueOf(e.getMessage()).lines().findFirst().orElse(""));
    }

    /** Registers a logic script's stake credential; one registered by an earlier run (V2's hash is fixed) is fine. */
    static Approvals approvals(byte[] policy, byte[] instance, long action) {
        return new Approvals(JulcList.<Approval>empty().prepend(new Approval(policy, instance, BigInteger.valueOf(action))));
    }

    static byte[] hash(PlutusScript script) {
        try {
            return script.getScriptHash();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
