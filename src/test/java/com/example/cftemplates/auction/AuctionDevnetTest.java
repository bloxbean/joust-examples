package com.example.cftemplates.auction;

import com.bloxbean.cardano.client.util.HexUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.state.api.Assets;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "auction" on Yaci DevKit, in Java ({@link Auction}) and in .jsc ({@code AuctionJsc.jsc}): two bids (the first
 * bidder refunded), refused bids, a settle refused before the expiration, the winner taking the lot after it; and an
 * auction without bids, whose lot goes back to the seller.
 */
@Tag("devnet")
class AuctionDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static String unit(byte[] policy, byte[] name) {
        return HexUtil.encodeHexString(policy) + HexUtil.encodeHexString(name);
    }

    static void sleepUntil(long ms) throws InterruptedException {
        while (System.currentTimeMillis() < ms) Thread.sleep(1_000);
    }

    @Test
    void java() throws Exception {
        var runtime = DevKit.runtime();
        var seller = DevKit.fundedAccount(100);
        var alice = DevKit.fundedAccount(100);
        var bob = DevKit.fundedAccount(100);
        byte[] art = "Art".getBytes(StandardCharsets.UTF_8);
        byte[] vase = "Vase".getBytes(StandardCharsets.UTF_8);
        byte[] policy = HexUtil.decodeHexString(DevKit.mintToken(seller, "Art", 1));
        DevKit.mintToken(seller, "Vase", 1);
        long expiration = System.currentTimeMillis() + 80_000;

        var auction = AuctionClient.deploy(runtime, seller, policy, art, BigInteger.ONE, ada(5), BigInteger.valueOf(expiration));
        var unsold = AuctionClient.deploy(runtime, seller, policy, vase, BigInteger.ONE, ada(5), BigInteger.valueOf(expiration));
        assertThrows(RuntimeException.class, () -> auction.bid(alice, ada(10), Assets.none()), "no bid before the lot is in");
        assertThrows(RuntimeException.class, () -> auction.lot(alice, BigInteger.ZERO, Assets.of(policy, art, BigInteger.ONE)),
                "only the seller puts the lot in");
        auction.lot(seller, BigInteger.ZERO, Assets.of(policy, art, BigInteger.ONE));
        unsold.lot(seller, BigInteger.ZERO, Assets.of(policy, vase, BigInteger.ONE));
        assertEquals(BigInteger.ONE, Assets.quantity(auction.fullValue(), policy, art), "the auction holds the lot");

        assertThrows(RuntimeException.class, () -> auction.bid(alice, ada(4), Assets.none()), "below the minimum bid");
        assertThrows(RuntimeException.class, () -> auction.bid(seller, ada(10), Assets.none()), "the seller cannot bid");
        auction.bid(alice, ada(10), Assets.none());
        assertThrows(RuntimeException.class, () -> auction.bid(bob, ada(10), Assets.none()), "a bid must beat the highest");
        var outbid = auction.bid(bob, ada(15), Assets.none());
        assertArrayEquals(Keys.pkh(alice), outbid.payouts().get(0).to());
        assertEquals(ada(10), outbid.payouts().get(0).lovelace(), "alice gets her bid back");
        assertEquals(ada(10), DevKit.balance(alice.enterpriseAddress(), "lovelace"), "alice's refund landed");
        assertArrayEquals(Keys.pkh(bob), auction.leader().orElseThrow());
        assertEquals(ada(15), auction.highestBid());
        assertEquals(ada(15).add(BigInteger.valueOf(AuctionClient.SPEC.minAda())), auction.lovelace());

        assertThrows(RuntimeException.class, () -> auction.settle(alice), "not before the expiration");
        sleepUntil(expiration + 2_000);
        assertThrows(RuntimeException.class, () -> auction.bid(alice, ada(20), Assets.none()), "no bid after the expiration");

        var settled = auction.settle(alice);   // anyone settles an auction with a winner
        assertArrayEquals(Keys.pkh(seller), settled.payouts().get(0).to());
        assertEquals(ada(15).add(BigInteger.valueOf(AuctionClient.SPEC.minAda())), settled.payouts().get(0).lovelace());
        assertEquals(BigInteger.ONE, DevKit.balance(bob.enterpriseAddress(), unit(policy, art)), "the winner holds the lot");

        assertThrows(RuntimeException.class, () -> unsold.settle(alice), "without bids only the seller settles");
        unsold.settle(seller);
        assertEquals(BigInteger.ONE, DevKit.balance(seller.enterpriseAddress(), unit(policy, vase)), "the lot went back");
    }

    @Test
    void jsc() throws Exception {
        var runtime = DevKit.runtime();
        var seller = DevKit.fundedAccount(100);
        var alice = DevKit.fundedAccount(100);
        var bob = DevKit.fundedAccount(100);
        byte[] coin = "Coin".getBytes(StandardCharsets.UTF_8);
        byte[] ring = "Ring".getBytes(StandardCharsets.UTF_8);
        byte[] policy = HexUtil.decodeHexString(DevKit.mintToken(seller, "Coin", 3));
        DevKit.mintToken(seller, "Ring", 1);
        long expiration = System.currentTimeMillis() + 80_000;

        // A lot of 3 fungible tokens.
        var auction = AuctionJscClient.deploy(runtime, seller, policy, coin, BigInteger.valueOf(3), ada(5), BigInteger.valueOf(expiration));
        var unsold = AuctionJscClient.deploy(runtime, seller, policy, ring, BigInteger.ONE, ada(5), BigInteger.valueOf(expiration));
        assertThrows(RuntimeException.class, () -> auction.lot(seller, BigInteger.ZERO, Assets.of(policy, coin, BigInteger.TWO)),
                "exactly the lot");
        auction.lot(seller, BigInteger.ZERO, Assets.of(policy, coin, BigInteger.valueOf(3)));
        unsold.lot(seller, BigInteger.ZERO, Assets.of(policy, ring, BigInteger.ONE));

        assertThrows(RuntimeException.class, () -> auction.bid(alice, ada(4), Assets.none()), "below the minimum bid");
        auction.bid(alice, ada(10), Assets.none());
        assertThrows(RuntimeException.class, () -> auction.bid(bob, ada(9), Assets.none()), "a bid must beat the highest");
        var outbid = auction.bid(bob, ada(12), Assets.none());
        assertArrayEquals(Keys.pkh(alice), outbid.payouts().get(0).to());
        assertEquals(ada(10), DevKit.balance(alice.enterpriseAddress(), "lovelace"), "alice's refund landed");
        assertArrayEquals(Keys.pkh(bob), auction.leader().orElseThrow());

        assertThrows(RuntimeException.class, () -> auction.settle(bob), "not before the expiration");
        sleepUntil(expiration + 2_000);

        var settled = auction.settle(bob);
        assertEquals(ada(12).add(BigInteger.valueOf(AuctionJscClient.SPEC.minAda())), settled.payouts().get(0).lovelace());
        assertEquals(BigInteger.valueOf(3), DevKit.balance(bob.enterpriseAddress(), unit(policy, coin)), "the winner holds the lot");

        assertThrows(RuntimeException.class, () -> unsold.settle(bob), "without bids only the seller settles");
        unsold.settle(seller);
        assertEquals(BigInteger.ONE, DevKit.balance(seller.enterpriseAddress(), unit(policy, ring)), "the lot went back");
    }
}
