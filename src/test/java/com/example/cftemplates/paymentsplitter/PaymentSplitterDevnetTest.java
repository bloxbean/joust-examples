package com.example.cftemplates.paymentsplitter;

import com.example.joust.devkit.DevKit;
import com.bloxbean.cardano.client.account.Account;
import org.julclang.core.types.JulcList;
import org.julclang.state.api.Payout;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "payment splitter" on Yaci DevKit, in Java ({@link PaymentSplitter}) and in .jsc ({@code PaymentSplitterJsc.jsc}). */
@Tag("devnet")
class PaymentSplitterDevnetTest {
    static final BigInteger ADA = BigInteger.valueOf(1_000_000);

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static BigInteger ada(long n) {
        return ADA.multiply(BigInteger.valueOf(n));
    }

    static BigInteger paidTo(List<Payout> payouts, Account a) {
        return payouts.stream().filter(p -> Arrays.equals(p.to(), Keys.pkh(a))).map(Payout::lovelace)
                .reduce(BigInteger.ZERO, BigInteger::add);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var funder = DevKit.fundedAccount(100);
        var p1 = DevKit.fundedAccount(10);
        var p2 = DevKit.fundedAccount(10);
        var p3 = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        var payees = JulcList.of(Keys.pkh(p1), Keys.pkh(p2), Keys.pkh(p3));

        assertThrows(RuntimeException.class, () -> PaymentSplitterClient.deploy(runtime, funder,
                JulcList.of(Keys.pkh(p1), Keys.pkh(p1)), ada(10)), "payees must be distinct");
        var s = PaymentSplitterClient.deploy(runtime, funder, payees, ada(30));
        s.deposit(stranger, ada(6));
        assertEquals(BigInteger.valueOf(3), s.payeeCount());

        // release: 36 ADA beyond the deposit, 12 each, the instance stays.
        assertThrows(RuntimeException.class, () -> s.release(stranger), "only a payee releases");
        var r = s.release(p1);
        for (var p : List.of(p1, p2, p3)) assertEquals(ada(12), paidTo(r.payouts(), p));
        assertEquals(BigInteger.valueOf(PaymentSplitterClient.SPEC.minAda()), s.lovelace());

        // split: everything, the deposit included; equal shares, the remainder to the caller.
        s.deposit(funder, ada(10).add(BigInteger.ONE));
        assertThrows(RuntimeException.class, () -> s.split(stranger), "only a payee splits");
        var held = s.lovelace();
        var share = held.divide(BigInteger.valueOf(3));
        var rest = held.subtract(share.multiply(BigInteger.valueOf(3)));
        var d = s.split(p2);
        assertEquals(share, paidTo(d.payouts(), p1));
        assertEquals(share.add(rest), paidTo(d.payouts(), p2));
        assertEquals(share, paidTo(d.payouts(), p3));
        assertEquals(held, d.payouts().stream().map(Payout::lovelace).reduce(BigInteger.ZERO, BigInteger::add));
        assertTrue(DevKit.balance(p3.enterpriseAddress(), "lovelace").compareTo(ada(12).add(share)) >= 0);
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var funder = DevKit.fundedAccount(100);
        var p1 = DevKit.fundedAccount(10);
        var p2 = DevKit.fundedAccount(10);
        var p3 = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        var payees = JulcList.of(Keys.pkh(p1), Keys.pkh(p2), Keys.pkh(p3));

        assertThrows(RuntimeException.class, () -> PaymentSplitterJscClient.deploy(runtime, funder,
                JulcList.of(Keys.pkh(p1), Keys.pkh(p1)), ada(10)), "payees must be distinct");
        var s = PaymentSplitterJscClient.deploy(runtime, funder, payees, ada(30));
        s.deposit(stranger, ada(6));
        assertEquals(BigInteger.valueOf(3), s.payeeCount());

        assertThrows(RuntimeException.class, () -> s.release(stranger), "only a payee releases");
        var r = s.release(p1);
        for (var p : List.of(p1, p2, p3)) assertEquals(ada(12), paidTo(r.payouts(), p));
        assertEquals(BigInteger.valueOf(PaymentSplitterJscClient.SPEC.minAda()), s.lovelace());

        s.deposit(funder, ada(10).add(BigInteger.ONE));
        assertThrows(RuntimeException.class, () -> s.split(stranger), "only a payee splits");
        var held = s.lovelace();
        var share = held.divide(BigInteger.valueOf(3));
        var rest = held.subtract(share.multiply(BigInteger.valueOf(3)));
        var d = s.split(p2);
        assertEquals(share, paidTo(d.payouts(), p1));
        assertEquals(share.add(rest), paidTo(d.payouts(), p2));
        assertEquals(share, paidTo(d.payouts(), p3));
        assertEquals(held, d.payouts().stream().map(Payout::lovelace).reduce(BigInteger.ZERO, BigInteger::add));
        assertTrue(DevKit.balance(p3.enterpriseAddress(), "lovelace").compareTo(ada(12).add(share)) >= 0);
    }
}
