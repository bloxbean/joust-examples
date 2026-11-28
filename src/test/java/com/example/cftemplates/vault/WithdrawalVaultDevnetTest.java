package com.example.cftemplates.vault;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "vault" (delayed withdrawal) on Yaci DevKit, in Java ({@link WithdrawalVault}) and in .jsc ({@code WithdrawalVaultJsc.jsc}). */
@Tag("devnet")
class WithdrawalVaultDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);
    static final BigInteger WAIT = BigInteger.valueOf(20_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static void sleepUntil(long ms) throws InterruptedException {
        while (System.currentTimeMillis() < ms) Thread.sleep(1_000);
    }

    @Test
    void java() throws Exception {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var friend = DevKit.fundedAccount(20);
        var thief = DevKit.fundedAccount(10);

        var v = WithdrawalVaultClient.deploy(runtime, owner, WAIT, ada(20));
        v.deposit(friend, ada(5));
        assertEquals(ada(25), v.total());

        assertThrows(RuntimeException.class, () -> v.request(thief, ada(10)), "only the owner requests");
        assertThrows(RuntimeException.class, () -> v.request(owner, ada(26)), "no more than the vault holds");
        v.request(owner, ada(10));
        assertTrue(v.hasPending());
        assertThrows(RuntimeException.class, () -> v.request(owner, ada(1)), "one request at a time");
        assertThrows(RuntimeException.class, () -> v.cancel(thief), "only the owner cancels");
        v.cancel(owner);
        assertFalse(v.hasPending());

        v.request(owner, ada(25));
        var since = v.state().pending().get().since().longValue();
        assertThrows(RuntimeException.class, () -> v.complete(owner), "the wait time has not passed");
        assertThrows(RuntimeException.class, () -> v.close(owner), "a request is pending");
        sleepUntil(since + WAIT.longValue() + 2_000);
        assertThrows(RuntimeException.class, () -> v.complete(thief), "only the owner completes");
        var r = v.complete(owner);
        assertArrayEquals(Keys.pkh(owner), r.payouts().get(0).to());
        assertEquals(ada(25), r.payouts().get(0).lovelace());
        assertEquals(BigInteger.ZERO, v.total());
        assertEquals(BigInteger.valueOf(WithdrawalVaultClient.SPEC.minAda()), v.lovelace(), "only the deposit is left");

        var c = v.close(owner);
        assertEquals(BigInteger.valueOf(WithdrawalVaultClient.SPEC.minAda()), c.payouts().get(0).lovelace());
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var friend = DevKit.fundedAccount(20);
        var thief = DevKit.fundedAccount(10);

        var v = WithdrawalVaultJscClient.deploy(runtime, owner, WAIT, ada(20));
        v.deposit(friend, ada(5));
        assertEquals(ada(25), v.total());

        assertThrows(RuntimeException.class, () -> v.request(thief, ada(10)), "only the owner requests");
        assertThrows(RuntimeException.class, () -> v.request(owner, ada(26)), "no more than the vault holds");
        v.request(owner, ada(10));
        assertEquals(ada(10), v.pendingAmount());
        assertThrows(RuntimeException.class, () -> v.request(owner, ada(1)), "one request at a time");
        assertThrows(RuntimeException.class, () -> v.cancel(thief), "only the owner cancels");
        v.cancel(owner);
        assertEquals(BigInteger.ZERO, v.pendingAmount());

        v.request(owner, ada(25));
        var since = v.state().since().longValue();
        assertThrows(RuntimeException.class, () -> v.complete(owner), "the wait time has not passed");
        assertThrows(RuntimeException.class, () -> v.close(owner), "a request is pending");
        sleepUntil(since + WAIT.longValue() + 2_000);
        assertThrows(RuntimeException.class, () -> v.complete(thief), "only the owner completes");
        var r = v.complete(owner);
        assertArrayEquals(Keys.pkh(owner), r.payouts().get(0).to());
        assertEquals(ada(25), r.payouts().get(0).lovelace());
        assertEquals(BigInteger.ZERO, v.total());

        var c = v.close(owner);
        assertEquals(BigInteger.valueOf(WithdrawalVaultJscClient.SPEC.minAda()), c.payouts().get(0).lovelace());
    }
}
