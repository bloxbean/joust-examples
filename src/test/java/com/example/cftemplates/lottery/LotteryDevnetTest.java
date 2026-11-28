package com.example.cftemplates.lottery;

import com.bloxbean.cardano.client.crypto.Blake2bUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "lottery" on Yaci DevKit, in Java ({@link Lottery}) and in .jsc ({@code LotteryJsc.jsc}): a full game settled by
 * parity, a timeout game (player 1 never reveals) and an abandoned game (player 2 never joins).
 */
@Tag("devnet")
class LotteryDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    /** A random 32-byte secret whose last byte (and so whose parity as an unsigned big-endian integer) is fixed. */
    static byte[] secret(int lastByte) {
        byte[] s = new byte[32];
        new SecureRandom().nextBytes(s);
        s[31] = (byte) lastByte;
        return s;
    }

    static byte[] commit(byte[] secret) {
        return Blake2bUtil.blake2bHash256(secret);
    }

    static void sleepUntil(long t) throws InterruptedException {
        while (System.currentTimeMillis() < t) Thread.sleep(1_000);
    }

    @Test
    void java() throws Exception {
        var runtime = DevKit.runtime();
        var p1 = DevKit.fundedAccount(100);
        var p2 = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(LotteryClient.SPEC.minAda());
        var delta = BigInteger.valueOf(20_000);

        // The timeout game starts first, so its reveal window closes while the full game is played.
        long shortEnd = System.currentTimeMillis() + 45_000;
        var t1 = secret(1);
        var t = LotteryClient.deploy(runtime, p1, Keys.pkh(p2), commit(t1), BigInteger.valueOf(shortEnd), delta, ada(5));
        t.join(p2, commit(secret(2)), ada(5));

        // A full game: 3 + 4 is odd, so player 1 wins.
        var s1 = secret(3);
        var s2 = secret(4);
        var g = LotteryClient.deploy(runtime, p1, Keys.pkh(p2), commit(s1),
                BigInteger.valueOf(System.currentTimeMillis() + 120_000), delta, ada(10));
        assertThrows(RuntimeException.class, () -> g.reveal1(p1, s1), "player 2 has not joined");
        assertThrows(RuntimeException.class, () -> g.join(stranger, commit(s2), ada(10)), "only player 2 joins");
        assertThrows(RuntimeException.class, () -> g.join(p2, commit(s1), ada(10)), "player 2 cannot copy the commitment");
        assertThrows(RuntimeException.class, () -> g.join(p2, commit(s2), ada(9)), "the stake must match");
        g.join(p2, commit(s2), ada(10));
        assertTrue(g.joined());
        assertThrows(RuntimeException.class, () -> g.reveal1(p1, s2), "a wrong secret");
        assertThrows(RuntimeException.class, () -> g.reveal2(p2, s2), "player 1 reveals first");
        g.reveal1(p1, s1);
        assertThrows(RuntimeException.class, () -> g.settle(stranger), "player 2 has not revealed");
        assertThrows(RuntimeException.class, () -> g.reveal2(p2, s1), "a wrong secret");
        g.reveal2(p2, s2);
        assertEquals(BigInteger.TWO, g.revealed());
        var settled = g.settle(stranger);
        assertArrayEquals(Keys.pkh(p1), settled.payouts().get(0).to(), "odd sum: player 1 wins");
        assertEquals(ada(20).add(deposit), settled.payouts().get(0).lovelace());

        // An abandoned game: player 2 never joins, player 1 takes the stake back.
        var a = LotteryClient.deploy(runtime, p1, Keys.pkh(p2), commit(secret(5)),
                BigInteger.valueOf(System.currentTimeMillis() + 60_000), delta, ada(5));
        assertThrows(RuntimeException.class, () -> a.abandon(p2), "only player 1 abandons");
        assertEquals(ada(5).add(deposit), a.abandon(p1).payouts().get(0).lovelace());

        // The timeout game: player 1 never revealed, so after endReveal player 2 takes the pot.
        assertThrows(RuntimeException.class, () -> t.timeout1(p2), "player 1 can still reveal");
        assertThrows(RuntimeException.class, () -> t.abandon(p1), "player 2 has joined");
        sleepUntil(shortEnd + 2_000);
        assertThrows(RuntimeException.class, () -> t.reveal1(p1, t1), "too late to reveal");
        assertThrows(RuntimeException.class, () -> t.timeout1(p1), "only player 2 claims timeout1");
        var timedOut = t.timeout1(p2);
        assertArrayEquals(Keys.pkh(p2), timedOut.payouts().get(0).to());
        assertEquals(ada(10).add(deposit), timedOut.payouts().get(0).lovelace());
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var p1 = DevKit.fundedAccount(100);
        var p2 = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(20);
        var deposit = BigInteger.valueOf(LotteryJscClient.SPEC.minAda());
        var delta = BigInteger.valueOf(20_000);

        long shortEnd = System.currentTimeMillis() + 45_000;
        var t1 = secret(1);
        var t = LotteryJscClient.deploy(runtime, p1, Keys.pkh(p2), commit(t1), BigInteger.valueOf(shortEnd), delta, ada(5));
        t.join(p2, commit(secret(2)), ada(5));

        // A full game: 3 + 5 is even, so player 2 wins.
        var s1 = secret(3);
        var s2 = secret(5);
        var g = LotteryJscClient.deploy(runtime, p1, Keys.pkh(p2), commit(s1),
                BigInteger.valueOf(System.currentTimeMillis() + 120_000), delta, ada(10));
        assertThrows(RuntimeException.class, () -> g.join(p2, commit(s1), ada(10)), "player 2 cannot copy the commitment");
        g.join(p2, commit(s2), ada(10));
        assertThrows(RuntimeException.class, () -> g.reveal1(p1, s2), "a wrong secret");
        assertThrows(RuntimeException.class, () -> g.reveal1(p2, s1), "only player 1 reveals first");
        g.reveal1(p1, s1);
        assertThrows(RuntimeException.class, () -> g.reveal2(p2, s1), "a wrong secret");
        g.reveal2(p2, s2);
        var settled = g.settle(stranger);
        assertArrayEquals(Keys.pkh(p2), settled.payouts().get(0).to(), "even sum: player 2 wins");
        assertEquals(ada(20).add(deposit), settled.payouts().get(0).lovelace());

        var a = LotteryJscClient.deploy(runtime, p1, Keys.pkh(p2), commit(secret(5)),
                BigInteger.valueOf(System.currentTimeMillis() + 60_000), delta, ada(5));
        assertEquals(ada(5).add(deposit), a.abandon(p1).payouts().get(0).lovelace());

        assertThrows(RuntimeException.class, () -> t.timeout1(p2), "player 1 can still reveal");
        sleepUntil(shortEnd + 2_000);
        assertThrows(RuntimeException.class, () -> t.reveal1(p1, t1), "too late to reveal");
        var timedOut = t.timeout1(p2);
        assertArrayEquals(Keys.pkh(p2), timedOut.payouts().get(0).to());
        assertEquals(ada(10).add(deposit), timedOut.payouts().get(0).lovelace());
    }
}
