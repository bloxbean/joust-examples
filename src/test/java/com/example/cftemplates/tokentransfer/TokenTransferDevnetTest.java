package com.example.cftemplates.tokentransfer;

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
 * CF "token transfer" on Yaci DevKit, in Java ({@link TokenTransfer}) and in .jsc ({@code TokenTransferJsc.jsc}): two
 * deposits, a foreign asset refused, a stranger's claim refused, the receiver's claim; and the escape hatch on an
 * instance without tokens.
 */
@Tag("devnet")
class TokenTransferDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger n(long v) {
        return BigInteger.valueOf(v);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var sender = DevKit.fundedAccount(100);
        var receiver = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        byte[] gold = "Gold".getBytes(StandardCharsets.UTF_8);
        byte[] junk = "Junk".getBytes(StandardCharsets.UTF_8);
        byte[] policy = HexUtil.decodeHexString(DevKit.mintToken(sender, "Gold", 100));
        DevKit.mintToken(sender, "Junk", 10);
        String unit = HexUtil.encodeHexString(policy) + HexUtil.encodeHexString(gold);

        var t = TokenTransferClient.deploy(runtime, sender, Keys.pkh(receiver), policy, gold);
        t.deposit(sender, n(30), BigInteger.ZERO, Assets.of(policy, gold, n(30)));
        t.deposit(sender, n(20), ADA.multiply(n(5)), Assets.of(policy, gold, n(20)));
        assertEquals(n(50), Assets.quantity(t.fullValue(), policy, gold));
        assertThrows(RuntimeException.class, () -> t.deposit(sender, n(5), BigInteger.ZERO, Assets.of(policy, junk, n(5))),
                "only the named asset goes in");
        assertThrows(RuntimeException.class, () -> t.deposit(sender, n(5), BigInteger.ZERO, Assets.of(policy, gold, n(6))),
                "exactly the declared amount");

        assertThrows(RuntimeException.class, () -> t.claim(stranger), "only the receiver claims");
        assertThrows(RuntimeException.class, () -> t.claim(sender), "not even the sender");
        assertThrows(RuntimeException.class, () -> t.reclaim(sender), "no escape hatch while tokens are held");
        var held = t.lovelace();
        var r = t.claim(receiver);
        assertArrayEquals(Keys.pkh(receiver), r.payouts().get(0).to());
        assertEquals(held, r.payouts().get(0).lovelace(), "the receiver takes all the lovelace too");
        assertEquals(n(50), DevKit.balance(receiver.enterpriseAddress(), unit), "the receiver holds every token");

        // The escape hatch: an instance that never got tokens.
        var empty = TokenTransferClient.deploy(runtime, sender, Keys.pkh(receiver), policy, gold);
        assertThrows(RuntimeException.class, () -> empty.claim(receiver), "nothing to claim");
        assertThrows(RuntimeException.class, () -> empty.reclaim(stranger), "only the owner reclaims");
        var back = empty.reclaim(sender);
        assertArrayEquals(Keys.pkh(sender), back.payouts().get(0).to());
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var sender = DevKit.fundedAccount(100);
        var friend = DevKit.fundedAccount(50);
        var receiver = DevKit.fundedAccount(10);
        byte[] gem = "Gem".getBytes(StandardCharsets.UTF_8);
        byte[] policy = HexUtil.decodeHexString(DevKit.mintToken(sender, "Gem", 40));
        byte[] friendPolicy = HexUtil.decodeHexString(DevKit.mintToken(friend, "Gem", 40));
        String unit = HexUtil.encodeHexString(policy) + HexUtil.encodeHexString(gem);

        var t = TokenTransferJscClient.deploy(runtime, sender, Keys.pkh(receiver), policy, gem);
        t.deposit(sender, n(25), BigInteger.ZERO, Assets.of(policy, gem, n(25)));
        t.deposit(sender, n(15), ADA.multiply(n(3)), Assets.of(policy, gem, n(15)));
        assertThrows(RuntimeException.class, () -> t.deposit(friend, n(5), BigInteger.ZERO, Assets.of(friendPolicy, gem, n(5))),
                "a token of the same name under another policy is refused");
        assertThrows(RuntimeException.class, () -> t.deposit(sender, BigInteger.ZERO, ADA, Assets.none()), "deposit some tokens");

        assertThrows(RuntimeException.class, () -> t.claim(friend), "only the receiver claims");
        assertThrows(RuntimeException.class, () -> t.reclaim(sender), "no escape hatch while tokens are held");
        t.claim(receiver);
        assertEquals(n(40), DevKit.balance(receiver.enterpriseAddress(), unit), "the receiver holds every token");

        var empty = TokenTransferJscClient.deploy(runtime, friend, Keys.pkh(receiver), policy, gem);
        assertThrows(RuntimeException.class, () -> empty.claim(receiver), "nothing to claim");
        assertThrows(RuntimeException.class, () -> empty.reclaim(sender), "only the owner reclaims");
        var back = empty.reclaim(friend);
        assertArrayEquals(Keys.pkh(friend), back.payouts().get(0).to());
    }
}
