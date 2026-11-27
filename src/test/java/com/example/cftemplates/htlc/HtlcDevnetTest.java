package com.example.cftemplates.htlc;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "HTLC" on Yaci DevKit, in Java ({@link Htlc}) and in .jsc ({@code HtlcJsc.jsc}). */
@Tag("devnet")
class HtlcDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);
    static final byte[] SECRET = "open sesame".getBytes(StandardCharsets.UTF_8);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static byte[] sha256(byte[] b) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(b);
    }

    static void sleepUntil(long ms) throws InterruptedException {
        while (System.currentTimeMillis() < ms) Thread.sleep(1_000);
    }

    @Test
    void java() throws Exception {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var claimer = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        byte[] hash = sha256(SECRET);

        // B expires in 40 s: the owner's withdraw is tested after it. A expires in an hour: the guesses.
        long expB = System.currentTimeMillis() + 40_000;
        var b = HtlcClient.deploy(runtime, owner, hash, BigInteger.valueOf(expB), ada(15));
        assertThrows(RuntimeException.class, () -> b.withdraw(owner), "the owner waits for the expiration");

        var a = HtlcClient.deploy(runtime, owner, hash, BigInteger.valueOf(System.currentTimeMillis() + 3_600_000), ada(20));
        assertThrows(RuntimeException.class, () -> a.guess(claimer, "sesame".getBytes(StandardCharsets.UTF_8)), "wrong answer");
        var held = a.lovelace();
        var r = a.guess(claimer, SECRET);
        assertArrayEquals(Keys.pkh(claimer), r.payouts().get(0).to(), "the claimer is paid");
        assertEquals(held, r.payouts().get(0).lovelace());
        assertTrue(DevKit.balance(claimer.enterpriseAddress(), "lovelace").compareTo(ada(20)) >= 0);

        sleepUntil(expB + 2_000);
        assertThrows(RuntimeException.class, () -> b.guess(claimer, SECRET), "too late to guess");
        assertThrows(RuntimeException.class, () -> b.withdraw(stranger), "only the owner withdraws");
        var heldB = b.lovelace();
        var rb = b.withdraw(owner);
        assertArrayEquals(Keys.pkh(owner), rb.payouts().get(0).to());
        assertEquals(heldB, rb.payouts().get(0).lovelace());
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var claimer = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        byte[] hash = sha256(SECRET);

        long expB = System.currentTimeMillis() + 40_000;
        var b = HtlcJscClient.deploy(runtime, owner, hash, BigInteger.valueOf(expB), ada(15));
        assertEquals(BigInteger.valueOf(expB), b.expiresAt());
        assertThrows(RuntimeException.class, () -> b.withdraw(owner), "the owner waits for the expiration");
        assertThrows(RuntimeException.class, () -> HtlcJscClient.deploy(runtime, owner, hash,
                BigInteger.valueOf(System.currentTimeMillis() - 1_000), ada(5)), "the expiration must be in the future");

        var a = HtlcJscClient.deploy(runtime, owner, hash, BigInteger.valueOf(System.currentTimeMillis() + 3_600_000), ada(20));
        assertThrows(RuntimeException.class, () -> a.guess(claimer, "sesame".getBytes(StandardCharsets.UTF_8)), "wrong answer");
        var held = a.lovelace();
        var r = a.guess(claimer, SECRET);
        assertArrayEquals(Keys.pkh(claimer), r.payouts().get(0).to(), "the claimer is paid");
        assertEquals(held, r.payouts().get(0).lovelace());
        assertTrue(DevKit.balance(claimer.enterpriseAddress(), "lovelace").compareTo(ada(20)) >= 0);

        sleepUntil(expB + 2_000);
        assertThrows(RuntimeException.class, () -> b.guess(claimer, SECRET), "too late to guess");
        assertThrows(RuntimeException.class, () -> b.withdraw(stranger), "only the owner withdraws");
        var heldB = b.lovelace();
        var rb = b.withdraw(owner);
        assertArrayEquals(Keys.pkh(owner), rb.payouts().get(0).to());
        assertEquals(heldB, rb.payouts().get(0).lovelace());
    }
}
