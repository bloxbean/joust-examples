package com.example.cftemplates.bet;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "bet" on Yaci DevKit, in Java ({@link Bet}) and in .jsc ({@code BetJsc.jsc}). */
@Tag("devnet")
class BetDevnetTest {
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
        var player1 = DevKit.fundedAccount(100);
        var player2 = DevKit.fundedAccount(100);
        var oracle = DevKit.fundedAccount(20);
        var stranger = DevKit.fundedAccount(100);
        var deposit = BigInteger.valueOf(BetClient.SPEC.minAda());
        long expiration = System.currentTimeMillis() + 45_000;

        assertThrows(RuntimeException.class,
                () -> BetClient.deploy(runtime, player1, Keys.pkh(player1), BigInteger.valueOf(expiration), ada(10)),
                "the oracle cannot be a player");
        var b = BetClient.deploy(runtime, player1, Keys.pkh(oracle), BigInteger.valueOf(expiration), ada(10));
        assertThrows(RuntimeException.class, () -> b.join(player1, ada(10)), "player 1 cannot join");
        assertThrows(RuntimeException.class, () -> b.join(player2, ada(5)), "the stake must match");
        b.join(player2, ada(10));
        assertTrue(b.joined());
        assertEquals(ada(20), b.pot());
        assertThrows(RuntimeException.class, () -> b.join(stranger, ada(10)), "no third player");
        assertThrows(RuntimeException.class, () -> b.cancel(player1), "player 2 has joined");
        assertThrows(RuntimeException.class, () -> b.announce(oracle, Keys.pkh(player2)), "before the expiration");

        // A second bet nobody joins: player 1 cancels it.
        var lonely = BetClient.deploy(runtime, player1, Keys.pkh(oracle), BigInteger.valueOf(expiration + 60_000), ada(5));
        assertThrows(RuntimeException.class, () -> lonely.cancel(oracle), "only player 1 cancels");
        var back = lonely.cancel(player1);
        assertEquals(ada(5).add(deposit), back.payouts().get(0).lovelace());

        sleepUntil(expiration + 2_000);
        assertThrows(RuntimeException.class, () -> b.announce(stranger, Keys.pkh(stranger)), "only the oracle announces");
        assertThrows(RuntimeException.class, () -> b.announce(oracle, Keys.pkh(stranger)), "the winner must be a player");
        var won = b.announce(oracle, Keys.pkh(player2));
        assertArrayEquals(Keys.pkh(player2), won.payouts().get(0).to());
        assertEquals(ada(20).add(deposit), won.payouts().get(0).lovelace(), "the winner takes the pot");
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var player1 = DevKit.fundedAccount(100);
        var player2 = DevKit.fundedAccount(100);
        var oracle = DevKit.fundedAccount(20);
        var stranger = DevKit.fundedAccount(100);
        var deposit = BigInteger.valueOf(BetJscClient.SPEC.minAda());
        long expiration = System.currentTimeMillis() + 45_000;

        var b = BetJscClient.deploy(runtime, player1, Keys.pkh(oracle), BigInteger.valueOf(expiration), ada(10));
        assertThrows(RuntimeException.class, () -> b.join(oracle, ada(10)), "the oracle cannot join");
        assertThrows(RuntimeException.class, () -> b.join(player2, ada(11)), "the stake must match");
        b.join(player2, ada(10));
        assertEquals(ada(20), b.pot());
        assertThrows(RuntimeException.class, () -> b.join(stranger, ada(10)), "no third player");
        assertThrows(RuntimeException.class, () -> b.announce(oracle, Keys.pkh(player1)), "before the expiration");

        var lonely = BetJscClient.deploy(runtime, player1, Keys.pkh(oracle), BigInteger.valueOf(expiration + 60_000), ada(5));
        assertThrows(RuntimeException.class, () -> lonely.cancel(stranger), "only player 1 cancels");
        assertEquals(ada(5).add(deposit), lonely.cancel(player1).payouts().get(0).lovelace());

        sleepUntil(expiration + 2_000);
        assertThrows(RuntimeException.class, () -> b.announce(player1, Keys.pkh(player1)), "only the oracle announces");
        var won = b.announce(oracle, Keys.pkh(player1));
        assertArrayEquals(Keys.pkh(player1), won.payouts().get(0).to());
        assertEquals(ada(20).add(deposit), won.payouts().get(0).lovelace());
    }
}
