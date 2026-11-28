package com.example.cftemplates.crowdfund;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "crowdfund" on Yaci DevKit, in Java ({@link Crowdfunding}) and in .jsc ({@code CrowdfundingJsc.jsc}): one
 * campaign meets its goal (the beneficiary withdraws), one misses it (the donors reclaim, the creator closes).
 */
@Tag("devnet")
class CrowdfundingDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static void sleepUntil(long t) throws InterruptedException {
        while (System.currentTimeMillis() < t) Thread.sleep(1_000);
    }

    @Test
    void java() throws Exception {
        var runtime = DevKit.runtime();
        var creator = DevKit.fundedAccount(50);
        var other = DevKit.fundedAccount(50); // creates the first campaign (a second deploy right after the first may not see its change yet)
        var beneficiary = DevKit.fundedAccount(10);
        var d1 = DevKit.fundedAccount(100);
        var d2 = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(CrowdfundingClient.SPEC.minAda());
        long deadline = System.currentTimeMillis() + 70_000;
        var end = BigInteger.valueOf(deadline);

        var met = CrowdfundingClient.deploy(runtime, other, Keys.pkh(beneficiary), ada(30), end);
        var missed = CrowdfundingClient.deploy(runtime, creator, Keys.pkh(beneficiary), ada(100), end);
        met.donate(d1, ada(20));
        met.donate(d2, ada(10));
        met.donate(d1, ada(5));
        assertEquals(ada(35), met.total());
        assertEquals(ada(25), met.donationOf(Keys.pkh(d1)));
        missed.donate(d1, ada(10));
        missed.donate(d2, ada(15));
        assertThrows(RuntimeException.class, () -> met.withdraw(beneficiary), "the campaign is still running");
        assertThrows(RuntimeException.class, () -> missed.reclaim(d1), "the campaign is still running");

        sleepUntil(deadline + 2_000);
        assertThrows(RuntimeException.class, () -> met.donate(stranger, ada(5)), "the campaign has ended");
        assertThrows(RuntimeException.class, () -> met.reclaim(d1), "the goal was met: no reclaims");
        assertThrows(RuntimeException.class, () -> met.withdraw(stranger), "only the beneficiary withdraws");
        var withdrawn = met.withdraw(beneficiary);
        assertArrayEquals(Keys.pkh(beneficiary), withdrawn.payouts().get(0).to());
        assertEquals(ada(35).add(deposit), withdrawn.payouts().get(0).lovelace());

        assertThrows(RuntimeException.class, () -> missed.withdraw(beneficiary), "the goal was not met");
        assertThrows(RuntimeException.class, () -> missed.reclaim(stranger), "not a donor");
        assertThrows(RuntimeException.class, () -> missed.close(creator), "donors remain");
        assertEquals(ada(10), missed.reclaim(d1).payouts().get(0).lovelace());
        assertEquals(ada(15), missed.reclaim(d2).payouts().get(0).lovelace());
        assertEquals(BigInteger.ZERO, missed.total());
        var closed = missed.close(creator);
        assertArrayEquals(Keys.pkh(creator), closed.payouts().get(0).to());
        assertEquals(deposit, closed.payouts().get(0).lovelace(), "the creator gets the deposit back");
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var creator = DevKit.fundedAccount(50);
        var other = DevKit.fundedAccount(50); // creates the first campaign (a second deploy right after the first may not see its change yet)
        var beneficiary = DevKit.fundedAccount(10);
        var d1 = DevKit.fundedAccount(100);
        var d2 = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(CrowdfundingJscClient.SPEC.minAda());
        long deadline = System.currentTimeMillis() + 70_000;
        var end = BigInteger.valueOf(deadline);

        var met = CrowdfundingJscClient.deploy(runtime, other, Keys.pkh(beneficiary), ada(30), end);
        var missed = CrowdfundingJscClient.deploy(runtime, creator, Keys.pkh(beneficiary), ada(100), end);
        met.donate(d1, ada(20));
        met.donate(d2, ada(10));
        met.donate(d1, ada(5));
        assertEquals(ada(35), met.total());
        assertEquals(ada(25), met.donationOf(Keys.pkh(d1)));
        missed.donate(d1, ada(10));
        missed.donate(d2, ada(15));
        assertThrows(RuntimeException.class, () -> met.withdraw(beneficiary), "the campaign is still running");

        sleepUntil(deadline + 2_000);
        assertThrows(RuntimeException.class, () -> met.reclaim(d2), "the goal was met: no reclaims");
        var withdrawn = met.withdraw(beneficiary);
        assertEquals(ada(35).add(deposit), withdrawn.payouts().get(0).lovelace());

        assertThrows(RuntimeException.class, () -> missed.withdraw(beneficiary), "the goal was not met");
        assertThrows(RuntimeException.class, () -> missed.reclaim(stranger), "not a donor");
        assertThrows(RuntimeException.class, () -> missed.close(creator), "donors remain");
        assertEquals(ada(10), missed.reclaim(d1).payouts().get(0).lovelace());
        assertEquals(ada(15), missed.reclaim(d2).payouts().get(0).lovelace());
        assertEquals(deposit, missed.close(creator).payouts().get(0).lovelace());
    }
}
