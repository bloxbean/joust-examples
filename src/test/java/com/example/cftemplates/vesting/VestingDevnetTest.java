package com.example.cftemplates.vesting;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "vesting" on Yaci DevKit, in Java ({@link Vesting}) and in .jsc ({@code VestingJsc.jsc}). */
@Tag("devnet")
class VestingDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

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
        var beneficiary = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);

        // A: unlocks in 30 s. B: unlocks in an hour, reclaimed by the owner.
        long lockUntil = System.currentTimeMillis() + 30_000;
        var a = VestingClient.deploy(runtime, owner, Keys.pkh(beneficiary), BigInteger.valueOf(lockUntil), ada(20));
        assertArrayEquals(Keys.pkh(beneficiary), a.beneficiary());
        assertEquals(BigInteger.valueOf(lockUntil), a.lockUntil());
        assertThrows(RuntimeException.class, () -> a.claim(beneficiary), "the beneficiary waits for lockUntil");
        assertThrows(RuntimeException.class, () -> a.reclaim(stranger), "only the owner reclaims");
        assertThrows(RuntimeException.class, () -> a.claim(stranger), "only the beneficiary claims");

        var b = VestingClient.deploy(runtime, owner, Keys.pkh(beneficiary), BigInteger.valueOf(lockUntil + 3_600_000), ada(15));
        assertThrows(RuntimeException.class, () -> b.claim(beneficiary), "still locked");
        var heldB = b.lovelace();
        var rb = b.reclaim(owner);
        assertArrayEquals(Keys.pkh(owner), rb.payouts().get(0).to());
        assertEquals(heldB, rb.payouts().get(0).lovelace(), "the owner takes everything back");

        sleepUntil(lockUntil + 2_000);
        assertThrows(RuntimeException.class, () -> a.claim(stranger), "still only the beneficiary");
        var held = a.lovelace();
        var r = a.claim(beneficiary);
        assertArrayEquals(Keys.pkh(beneficiary), r.payouts().get(0).to());
        assertEquals(held, r.payouts().get(0).lovelace(), "the beneficiary takes everything, the deposit included");
        assertTrue(DevKit.balance(beneficiary.enterpriseAddress(), "lovelace").compareTo(ada(20)) >= 0);
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var beneficiary = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);

        long lockUntil = System.currentTimeMillis() + 30_000;
        var a = VestingJscClient.deploy(runtime, owner, Keys.pkh(beneficiary), BigInteger.valueOf(lockUntil), ada(20));
        assertArrayEquals(Keys.pkh(beneficiary), a.beneficiaryKey());
        assertEquals(BigInteger.valueOf(lockUntil), a.unlocksAt());
        assertThrows(RuntimeException.class, () -> a.claim(beneficiary), "the beneficiary waits for lockUntil");
        assertThrows(RuntimeException.class, () -> a.reclaim(stranger), "only the owner reclaims");
        assertThrows(RuntimeException.class, () -> VestingJscClient.deploy(runtime, owner, Keys.pkh(beneficiary),
                BigInteger.valueOf(lockUntil), BigInteger.ZERO), "lock some ada");

        var b = VestingJscClient.deploy(runtime, owner, Keys.pkh(beneficiary), BigInteger.valueOf(lockUntil + 3_600_000), ada(15));
        assertThrows(RuntimeException.class, () -> b.claim(beneficiary), "still locked");
        var heldB = b.lovelace();
        var rb = b.reclaim(owner);
        assertArrayEquals(Keys.pkh(owner), rb.payouts().get(0).to());
        assertEquals(heldB, rb.payouts().get(0).lovelace());

        sleepUntil(lockUntil + 2_000);
        assertThrows(RuntimeException.class, () -> a.claim(stranger), "still only the beneficiary");
        var held = a.lovelace();
        var r = a.claim(beneficiary);
        assertArrayEquals(Keys.pkh(beneficiary), r.payouts().get(0).to());
        assertEquals(held, r.payouts().get(0).lovelace());
        assertTrue(DevKit.balance(beneficiary.enterpriseAddress(), "lovelace").compareTo(ada(20)) >= 0);
    }
}
