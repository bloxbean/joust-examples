package com.example.cftemplates.pricebet;

import com.bloxbean.cardano.client.util.HexUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.state.api.ForeignInstance;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "price bet" on Yaci DevKit, in Java ({@link PriceBet} reading {@link PriceFeed}) and in .jsc
 * ({@code PriceBetJsc.jsc} importing {@code PriceFeedJsc.jsc}).
 */
@Tag("devnet")
class PriceBetDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);
    static final BigInteger STAKE = ADA.multiply(BigInteger.valueOf(20));

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger in(long ms) {
        return BigInteger.valueOf(System.currentTimeMillis() + ms);
    }

    static void sleepUntil(BigInteger t) throws InterruptedException {
        while (System.currentTimeMillis() < t.longValue() + 2_000) Thread.sleep(1_000);
    }

    @Test
    void java() throws InterruptedException {
        var runtime = DevKit.runtime();
        var operator = DevKit.fundedAccount(100);
        var owner = DevKit.fundedAccount(300);
        var player = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(100);

        // The feed, and a bet pinned to it: the params name the feed's policy and instance.
        var feed = PriceFeedClient.deploy(runtime, operator, BigInteger.valueOf(90), in(600_000));
        var cfg = new PriceBet.Config(new ForeignInstance(HexUtil.decodeHexString(feed.instance().contract().policyId()),
                HexUtil.decodeHexString(feed.instanceId())));
        var bet = PriceBetClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), in(150_000), STAKE);
        assertEquals(PriceBetClient.policyIdFor(cfg), bet.instance().contract().policyId(), "each feed is its own script");
        assertFalse(bet.hasPlayer());

        assertThrows(RuntimeException.class, () -> bet.join(owner, STAKE), "the owner cannot take their own bet");
        assertThrows(RuntimeException.class, () -> bet.join(player, ADA.multiply(BigInteger.TEN)), "match the stake exactly");
        bet.join(player, STAKE);
        assertArrayEquals(Keys.pkh(player), bet.state().player().get());
        assertThrows(RuntimeException.class, () -> bet.join(stranger, STAKE), "one player only");
        assertThrows(RuntimeException.class, () -> bet.timeout(owner), "the owner waits for the deadline once joined");

        assertThrows(RuntimeException.class, () -> bet.win(player), "the price (90) is below the target (100)");
        assertThrows(RuntimeException.class, () -> feed.post(stranger, BigInteger.valueOf(120), in(600_000)), "only the operator posts");
        feed.post(operator, BigInteger.valueOf(120), in(600_000));
        assertThrows(RuntimeException.class, () -> bet.win(stranger), "only the player wins");
        var pot = bet.lovelace();
        var r = bet.win(player);
        assertArrayEquals(Keys.pkh(player), r.payouts().get(0).to());
        assertEquals(pot, r.payouts().get(0).lovelace(), "the player takes the whole pot");
        assertTrue(DevKit.balance(player.enterpriseAddress(), "lovelace").compareTo(STAKE.multiply(BigInteger.TWO)) >= 0);

        // A second bet with a short deadline: after it, win is refused and the owner takes the pot back.
        var deadline = in(45_000);
        var bet2 = PriceBetClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), deadline, STAKE);
        bet2.join(player, STAKE);
        sleepUntil(deadline);
        assertThrows(RuntimeException.class, () -> bet2.join(stranger, STAKE), "too late to join");
        assertThrows(RuntimeException.class, () -> bet2.win(player), "too late to win");
        var r2 = bet2.timeout(owner);
        assertArrayEquals(Keys.pkh(owner), r2.payouts().get(0).to());
        assertTrue(r2.payouts().get(0).lovelace().compareTo(STAKE.multiply(BigInteger.TWO)) >= 0);

        // A bet nobody joined can be taken back at once.
        var bet3 = PriceBetClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), in(600_000), STAKE);
        assertThrows(RuntimeException.class, () -> bet3.timeout(stranger), "only the owner times out");
        bet3.timeout(owner);
    }

    @Test
    void jsc() throws InterruptedException {
        var runtime = DevKit.runtime();
        var operator = DevKit.fundedAccount(100);
        var owner = DevKit.fundedAccount(300);
        var player = DevKit.fundedAccount(100);
        var stranger = DevKit.fundedAccount(100);

        var feed = PriceFeedJscClient.deploy(runtime, operator, BigInteger.valueOf(90), in(600_000));
        var cfg = new PriceBetJsc.Config(new ForeignInstance(HexUtil.decodeHexString(feed.instance().contract().policyId()),
                HexUtil.decodeHexString(feed.instanceId())));
        var bet = PriceBetJscClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), in(150_000), STAKE);
        assertEquals(PriceBetJscClient.policyIdFor(cfg), bet.instance().contract().policyId());

        assertThrows(RuntimeException.class, () -> bet.join(owner, STAKE), "the owner cannot take their own bet");
        assertThrows(RuntimeException.class, () -> bet.join(player, ADA.multiply(BigInteger.TEN)), "match the stake exactly");
        bet.join(player, STAKE);
        assertTrue(bet.hasPlayer());
        assertThrows(RuntimeException.class, () -> bet.timeout(owner), "the owner waits for the deadline once joined");

        assertThrows(RuntimeException.class, () -> bet.win(player), "the price (90) is below the target (100)");
        assertThrows(RuntimeException.class, () -> feed.post(stranger, BigInteger.valueOf(120), in(600_000)), "only the operator posts");
        feed.post(operator, BigInteger.valueOf(120), in(600_000));
        assertThrows(RuntimeException.class, () -> bet.win(stranger), "only the player wins");
        var pot = bet.lovelace();
        var r = bet.win(player);
        assertArrayEquals(Keys.pkh(player), r.payouts().get(0).to());
        assertEquals(pot, r.payouts().get(0).lovelace());
        assertTrue(DevKit.balance(player.enterpriseAddress(), "lovelace").compareTo(STAKE.multiply(BigInteger.TWO)) >= 0);

        // An expired price: the feed's validUntil has passed, so win is refused even at a winning price.
        var bet2 = PriceBetJscClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), in(600_000), STAKE);
        bet2.join(player, STAKE);
        feed.post(operator, BigInteger.valueOf(150), in(5_000));
        assertThrows(RuntimeException.class, () -> bet2.win(player), "the feed's price has expired");
        feed.post(operator, BigInteger.valueOf(150), in(600_000));
        bet2.win(player);

        // A short deadline: after it, win is refused and the owner takes the pot back.
        var deadline = in(45_000);
        var bet3 = PriceBetJscClient.deploy(runtime, cfg, owner, BigInteger.valueOf(100), deadline, STAKE);
        bet3.join(player, STAKE);
        sleepUntil(deadline);
        assertThrows(RuntimeException.class, () -> bet3.win(player), "too late to win");
        var r3 = bet3.timeout(owner);
        assertArrayEquals(Keys.pkh(owner), r3.payouts().get(0).to());
    }
}
