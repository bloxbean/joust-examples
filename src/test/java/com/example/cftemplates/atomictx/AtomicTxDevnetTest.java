package com.example.cftemplates.atomictx;

import com.bloxbean.cardano.client.util.HexUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Compose;
import org.julclang.stdlib.lib.CryptoLib;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "atomic transaction" on Yaci DevKit, in Java ({@link AtomicTx}) and in .jsc ({@code AtomicTxJsc.jsc}). A
 * withdraw on instance A and a mint on instance B composed into one transaction: with a wrong password the whole
 * transaction is refused and A is unchanged; with the right one both effects land together.
 */
@Tag("devnet")
class AtomicTxDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);
    static final byte[] PASSWORD = "super_secret_password".getBytes(StandardCharsets.UTF_8);
    static final byte[] WRONG = "guess".getBytes(StandardCharsets.UTF_8);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var alice = DevKit.fundedAccount(10);
        var bob = DevKit.fundedAccount(10);
        byte[] hash = CryptoLib.sha2_256(PASSWORD);

        var a = AtomicTxClient.deploy(runtime, owner, hash);
        var b = AtomicTxClient.deploy(runtime, owner, hash);
        a.deposit(owner, ADA.multiply(BigInteger.valueOf(20)));
        assertThrows(RuntimeException.class, () -> a.deposit(owner, BigInteger.ZERO), "a deposit adds ada");
        assertThrows(RuntimeException.class, () -> b.mint(bob, WRONG), "wrong password");
        String unit = b.instance().contract().policyId() + HexUtil.encodeHexString(b.state().tokenName());

        // One transaction, built and paid by alice: she withdraws 5 ADA from A, bob mints on B with a wrong password.
        // All or nothing. (The payer is one of the callers: a third, separate payer makes the runtime under-estimate the
        // fee, FeeTooSmallUTxO, since TxRunner hands QuickTx every key through one withSigner.)
        BigInteger before = a.lovelace();
        var refused = assertThrows(RuntimeException.class, () -> Compose.of(runtime, alice)
                .add(() -> a.withdraw(alice, ADA.multiply(BigInteger.valueOf(5))))
                .add(() -> b.mint(bob, WRONG))
                .submit(), "the wrong password refuses the whole transaction");
        assertTrue(String.valueOf(refused.getMessage()).contains("wrong password"), refused.getMessage());
        assertEquals(before, a.lovelace(), "A is unchanged: the withdraw did not land either");
        assertEquals(BigInteger.ZERO, DevKit.balance(alice.enterpriseAddress(), "lovelace"));
        assertEquals(BigInteger.ZERO, b.tokensMinted());

        // The same composition with the right password: both effects land, in one transaction.
        String tx = Compose.of(runtime, alice)
                .add(() -> a.withdraw(alice, ADA.multiply(BigInteger.valueOf(5))))
                .add(() -> b.mint(bob, PASSWORD))
                .submit();
        assertNotNull(tx);
        assertEquals(before.subtract(ADA.multiply(BigInteger.valueOf(5))), a.lovelace());
        assertEquals(ADA.multiply(BigInteger.valueOf(5)), DevKit.balance(alice.enterpriseAddress(), "lovelace"));
        assertEquals(BigInteger.ONE, DevKit.balance(bob.enterpriseAddress(), unit), "bob holds the minted token");
        assertEquals(BigInteger.ONE, b.tokensMinted());

        // A single call works too; the owner closes both instances.
        a.mint(alice, PASSWORD);
        assertEquals(BigInteger.ONE, a.tokensMinted());
        assertThrows(RuntimeException.class, () -> b.close(bob), "only the owner closes");
        a.close(owner);
        b.close(owner);
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(100);
        var alice = DevKit.fundedAccount(10);
        var bob = DevKit.fundedAccount(10);
        byte[] hash = CryptoLib.sha2_256(PASSWORD);

        var a = AtomicTxJscClient.deploy(runtime, owner, hash);
        var b = AtomicTxJscClient.deploy(runtime, owner, hash);
        a.deposit(owner, ADA.multiply(BigInteger.valueOf(20)));
        assertThrows(RuntimeException.class, () -> a.withdraw(alice, ADA.multiply(BigInteger.valueOf(21))),
                "withdraw within the balance");
        String unit = b.instance().contract().policyId() + HexUtil.encodeHexString(b.token());

        BigInteger before = a.lovelace();
        var refused = assertThrows(RuntimeException.class, () -> Compose.of(runtime, alice)
                .add(() -> a.withdraw(alice, ADA.multiply(BigInteger.valueOf(7))))
                .add(() -> b.mint(bob, WRONG))
                .submit(), "the wrong password refuses the whole transaction");
        assertTrue(String.valueOf(refused.getMessage()).contains("wrong password"), refused.getMessage());
        assertEquals(before, a.lovelace(), "A is unchanged");
        assertEquals(BigInteger.ZERO, b.tokensMinted());

        Compose.of(runtime, alice)
                .add(() -> a.withdraw(alice, ADA.multiply(BigInteger.valueOf(7))))
                .add(() -> b.mint(bob, PASSWORD))
                .submit();
        assertEquals(before.subtract(ADA.multiply(BigInteger.valueOf(7))), a.lovelace());
        assertEquals(ADA.multiply(BigInteger.valueOf(7)), DevKit.balance(alice.enterpriseAddress(), "lovelace"));
        assertEquals(BigInteger.ONE, DevKit.balance(bob.enterpriseAddress(), unit), "bob holds the minted token");
        assertEquals(BigInteger.ONE, b.tokensMinted());

        a.close(owner);
        b.close(owner);
    }
}
