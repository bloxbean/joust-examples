package com.example.cftemplates.simpletransfer;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "simple transfer" on Yaci DevKit, in Java ({@link SimpleTransfer}) and in .jsc ({@code SimpleTransferJsc.jsc}). */
@Tag("devnet")
class SimpleTransferDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var sender = DevKit.fundedAccount(100);
        var friend = DevKit.fundedAccount(10);
        var receiver = DevKit.fundedAccount(10);

        var t = SimpleTransferClient.deploy(runtime, sender, Keys.pkh(receiver), ADA.multiply(BigInteger.valueOf(20)));
        assertArrayEquals(Keys.pkh(receiver), t.receiver());
        t.deposit(friend, ADA.multiply(BigInteger.valueOf(5)));
        assertEquals(ADA.multiply(BigInteger.valueOf(25)).add(BigInteger.valueOf(SimpleTransferClient.SPEC.minAda())), t.lovelace());

        assertThrows(RuntimeException.class, () -> t.unlock(sender), "only the receiver unlocks");
        var held = t.lovelace();
        var r = t.unlock(receiver);
        assertArrayEquals(Keys.pkh(receiver), r.payouts().get(0).to());
        assertEquals(held, r.payouts().get(0).lovelace(), "the receiver takes everything, the deposit included");
        assertTrue(DevKit.balance(receiver.enterpriseAddress(), "lovelace").compareTo(ADA.multiply(BigInteger.valueOf(25))) >= 0);
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var sender = DevKit.fundedAccount(100);
        var friend = DevKit.fundedAccount(10);
        var receiver = DevKit.fundedAccount(10);

        var t = SimpleTransferJscClient.deploy(runtime, sender, Keys.pkh(receiver), ADA.multiply(BigInteger.valueOf(20)));
        assertArrayEquals(Keys.pkh(receiver), t.receiverKey());
        t.deposit(friend, ADA.multiply(BigInteger.valueOf(5)));
        assertThrows(RuntimeException.class, () -> t.deposit(friend, BigInteger.ZERO), "a deposit adds ada");

        assertThrows(RuntimeException.class, () -> t.unlock(friend), "only the receiver unlocks");
        var r = t.unlock(receiver);
        assertArrayEquals(Keys.pkh(receiver), r.payouts().get(0).to());
        assertTrue(DevKit.balance(receiver.enterpriseAddress(), "lovelace").compareTo(ADA.multiply(BigInteger.valueOf(25))) >= 0);
    }
}
