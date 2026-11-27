package com.example.cftemplates.escrow;

import com.bloxbean.cardano.client.account.Account;
import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.CallResult;
import org.julclang.state.runtime.Keys;
import org.julclang.stdlib.lib.ByteStringLib;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "escrow" on Yaci DevKit, in Java ({@link TradeEscrow}) and in .jsc ({@code TradeEscrowJsc.jsc}). */
@Tag("devnet")
class TradeEscrowDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    /** What a call paid to an account's key. */
    static BigInteger paid(CallResult<?> r, Account a) {
        return r.payouts().stream().filter(p -> ByteStringLib.equals(p.to(), Keys.pkh(a)))
                .map(p -> p.lovelace()).reduce(BigInteger.ZERO, BigInteger::add);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var initiator = DevKit.fundedAccount(100);
        var recipient = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(TradeEscrowClient.SPEC.minAda());

        // Trade: 20 ADA from the initiator against 30 ADA from the recipient, completed with both signatures.
        var e = TradeEscrowClient.deploy(runtime, initiator, ada(20));
        assertFalse(e.isActive());
        assertThrows(RuntimeException.class, () -> e.deposit(initiator, ada(30)), "the initiator cannot be the recipient");
        assertThrows(RuntimeException.class, () -> e.complete(initiator), "no recipient yet");
        e.deposit(recipient, ada(30));
        assertTrue(e.isActive());
        assertEquals(ada(30), e.lockedByRecipient());
        var signers = e.state().signers();
        assertEquals(2, signers.size());
        assertTrue(ByteStringLib.lessThan(signers.get(0), signers.get(1)), "quorum keys strictly ascending");
        assertThrows(RuntimeException.class, () -> e.deposit(stranger, ada(5)), "one recipient only");
        assertThrows(RuntimeException.class, () -> e.complete(initiator), "one signature is not enough");
        assertThrows(RuntimeException.class, () -> e.complete(recipient), "one signature is not enough");
        assertThrows(RuntimeException.class, () -> e.cancel(stranger), "only a party cancels");
        var done = e.complete(initiator, recipient);
        assertEquals(ada(20), paid(done, recipient), "the recipient gets the initiator's amount");
        assertEquals(ada(30).add(deposit), paid(done, initiator), "the initiator gets the recipient's amount and the deposit");

        // Cancel before a deposit: only the initiator, who gets everything back.
        var e2 = TradeEscrowClient.deploy(runtime, initiator, ada(15));
        assertThrows(RuntimeException.class, () -> e2.cancel(recipient), "only the initiator cancels before a deposit");
        var back = e2.cancel(initiator);
        assertEquals(ada(15).add(deposit), paid(back, initiator));

        // Cancel after the deposit: either party; each gets their own amount back.
        var e3 = TradeEscrowClient.deploy(runtime, initiator, ada(10));
        e3.deposit(recipient, ada(5));
        var undone = e3.cancel(recipient);
        assertEquals(ada(5), paid(undone, recipient));
        assertEquals(ada(10).add(deposit), paid(undone, initiator));
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var initiator = DevKit.fundedAccount(100);
        var recipient = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(TradeEscrowJscClient.SPEC.minAda());

        var e = TradeEscrowJscClient.deploy(runtime, initiator, ada(20));
        assertFalse(e.isActive());
        assertThrows(RuntimeException.class, () -> e.deposit(initiator, ada(30)), "the initiator cannot be the recipient");
        assertThrows(RuntimeException.class, () -> e.complete(initiator), "no recipient yet");
        e.deposit(recipient, ada(30));
        assertTrue(e.isActive());
        assertEquals(ada(30), e.lockedByRecipient());
        var signers = e.state().signers();
        assertTrue(ByteStringLib.lessThan(signers.get(0), signers.get(1)), "quorum keys strictly ascending");
        assertThrows(RuntimeException.class, () -> e.deposit(stranger, ada(5)), "one recipient only");
        assertThrows(RuntimeException.class, () -> e.complete(recipient), "one signature is not enough");
        assertThrows(RuntimeException.class, () -> e.cancel(stranger), "only a party cancels");
        var done = e.complete(recipient, initiator);
        assertEquals(ada(20), paid(done, recipient));
        assertEquals(ada(30).add(deposit), paid(done, initiator));

        var e2 = TradeEscrowJscClient.deploy(runtime, initiator, ada(15));
        assertThrows(RuntimeException.class, () -> e2.cancel(recipient), "only the initiator cancels before a deposit");
        assertEquals(ada(15).add(deposit), paid(e2.cancel(initiator), initiator));

        var e3 = TradeEscrowJscClient.deploy(runtime, initiator, ada(10));
        e3.deposit(recipient, ada(5));
        var undone = e3.cancel(initiator);
        assertEquals(ada(5), paid(undone, recipient));
        assertEquals(ada(10).add(deposit), paid(undone, initiator));
    }
}
