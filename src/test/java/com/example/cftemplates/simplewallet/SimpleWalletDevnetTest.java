package com.example.cftemplates.simplewallet;

import com.bloxbean.cardano.client.account.Account;
import com.bloxbean.cardano.client.common.model.Networks;
import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "simple wallet" on Yaci DevKit, in Java ({@link SimpleWallet}) and in .jsc ({@code SimpleWalletJsc.jsc}). */
@Tag("devnet")
class SimpleWalletDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static byte[] memo(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(300);
        var friend = DevKit.fundedAccount(50);
        var relayer = DevKit.fundedAccount(50);
        var alice = new Account(Networks.testnet());
        var bob = new Account(Networks.testnet());

        var w = SimpleWalletClient.deploy(runtime, owner, ada(30));
        w.deposit(friend, ada(10));

        // The owner approves two payments; nobody else can.
        assertThrows(RuntimeException.class, () -> w.propose(relayer, Keys.pkh(relayer), ada(5), memo("me")), "only the owner proposes");
        w.propose(owner, Keys.pkh(alice), ada(5), memo("rent"));
        w.propose(owner, Keys.pkh(bob), ada(7), memo("invoice 42"));
        assertEquals(2, w.state().intents().size());

        // A relayer executes intent 0: alice is paid exactly its amount.
        var r = w.execute(relayer, BigInteger.ZERO);
        assertArrayEquals(Keys.pkh(alice), r.payouts().get(0).to());
        assertEquals(ada(5), DevKit.balance(alice.enterpriseAddress(), "lovelace"));
        assertFalse(w.isPending(BigInteger.ZERO));
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.ZERO), "an intent pays once");

        // The owner cancels intent 1; executing it is then refused.
        assertThrows(RuntimeException.class, () -> w.cancel(relayer, BigInteger.ONE), "only the owner cancels");
        w.cancel(owner, BigInteger.ONE);
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.ONE), "a cancelled intent");

        // An intent the wallet cannot cover is refused at execution.
        w.propose(owner, Keys.pkh(bob), ada(1000), memo("too much"));
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.TWO), "not enough funds");

        assertThrows(RuntimeException.class, () -> w.withdraw(relayer, ada(1)), "only the owner withdraws");
        w.withdraw(owner, ada(10));
        assertThrows(RuntimeException.class, () -> w.close(relayer), "only the owner closes");
        var closed = w.close(owner);
        assertArrayEquals(Keys.pkh(owner), closed.payouts().get(0).to());
        assertEquals(BigInteger.ZERO, DevKit.balance(bob.enterpriseAddress(), "lovelace"));
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(300);
        var friend = DevKit.fundedAccount(50);
        var relayer = DevKit.fundedAccount(50);
        var alice = new Account(Networks.testnet());
        var bob = new Account(Networks.testnet());

        var w = SimpleWalletJscClient.deploy(runtime, owner, ada(30));
        w.deposit(friend, ada(10));

        assertThrows(RuntimeException.class, () -> w.propose(relayer, Keys.pkh(relayer), ada(5), memo("me")), "only the owner proposes");
        w.propose(owner, Keys.pkh(alice), ada(5), memo("rent"));
        w.propose(owner, Keys.pkh(bob), ada(7), memo("invoice 42"));
        assertEquals(BigInteger.TWO, w.pending());

        var r = w.execute(relayer, BigInteger.ZERO);
        assertArrayEquals(Keys.pkh(alice), r.payouts().get(0).to());
        assertEquals(ada(5), DevKit.balance(alice.enterpriseAddress(), "lovelace"));
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.ZERO), "an intent pays once");

        assertThrows(RuntimeException.class, () -> w.cancel(relayer, BigInteger.ONE), "only the owner cancels");
        w.cancel(owner, BigInteger.ONE);
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.ONE), "a cancelled intent");

        w.propose(owner, Keys.pkh(bob), ada(1000), memo("too much"));
        assertThrows(RuntimeException.class, () -> w.execute(relayer, BigInteger.TWO), "not enough funds");

        assertThrows(RuntimeException.class, () -> w.withdraw(relayer, ada(1)), "only the owner withdraws");
        w.withdraw(owner, ada(10));
        assertThrows(RuntimeException.class, () -> w.close(relayer), "only the owner closes");
        var closed = w.close(owner);
        assertArrayEquals(Keys.pkh(owner), closed.payouts().get(0).to());
    }
}
