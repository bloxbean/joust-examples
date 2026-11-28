package com.example.cftemplates.identity;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "decentralized identity" on Yaci DevKit, in Java ({@link Identity}) and in .jsc ({@code IdentityJsc.jsc}). */
@Tag("devnet")
class IdentityDevnetTest {

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(50);
        var heir = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        byte[] d1 = Keys.pkh(DevKit.fundedAccount(1));
        byte[] d2 = Keys.pkh(DevKit.fundedAccount(1));
        long now = System.currentTimeMillis();
        var later = BigInteger.valueOf(now + 600_000);

        var id = IdentityClient.deploy(runtime, owner);
        assertArrayEquals(Keys.pkh(owner), id.owner());
        id.addDelegate(owner, d1, later);
        id.addDelegate(owner, d2, later.add(BigInteger.valueOf(60_000)));
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, d1, later), "already a delegate");
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, Keys.pkh(owner), later), "not the owner");
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, Keys.pkh(heir), BigInteger.valueOf(now - 1)),
                "an expired delegation");
        assertThrows(RuntimeException.class, () -> id.addDelegate(stranger, Keys.pkh(heir), later), "only the owner");
        assertEquals(BigInteger.TWO, id.delegateCount());
        assertTrue(id.isDelegate(d1, BigInteger.valueOf(now)));
        assertFalse(id.isDelegate(d1, later), "expired at expiresAt");

        assertThrows(RuntimeException.class, () -> id.removeDelegate(owner, Keys.pkh(heir)), "not a delegate");
        id.removeDelegate(owner, d1);
        assertEquals(BigInteger.ONE, id.delegateCount());
        assertFalse(id.isDelegate(d1, BigInteger.valueOf(now)));
        assertTrue(id.isDelegate(d2, BigInteger.valueOf(now)));

        assertThrows(RuntimeException.class, () -> id.transferOwner(owner, Keys.pkh(owner)), "already the owner");
        id.transferOwner(owner, Keys.pkh(heir));
        assertArrayEquals(Keys.pkh(heir), id.owner());
        assertThrows(RuntimeException.class, () -> id.removeDelegate(owner, d2), "the old owner is out");
        assertThrows(RuntimeException.class, () -> id.close(owner), "the old owner cannot close");
        var r = id.close(heir);
        assertArrayEquals(Keys.pkh(heir), r.payouts().get(0).to());
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(50);
        var heir = DevKit.fundedAccount(10);
        var stranger = DevKit.fundedAccount(10);
        byte[] d1 = Keys.pkh(DevKit.fundedAccount(1));
        byte[] d2 = Keys.pkh(DevKit.fundedAccount(1));
        long now = System.currentTimeMillis();
        var later = BigInteger.valueOf(now + 600_000);

        var id = IdentityJscClient.deploy(runtime, owner);
        assertArrayEquals(Keys.pkh(owner), id.ownerKey());
        id.addDelegate(owner, d1, later);
        id.addDelegate(owner, d2, later.add(BigInteger.valueOf(60_000)));
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, d1, later), "already a delegate");
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, Keys.pkh(owner), later), "not the owner");
        assertThrows(RuntimeException.class, () -> id.addDelegate(owner, Keys.pkh(heir), BigInteger.valueOf(now - 1)),
                "an expired delegation");
        assertThrows(RuntimeException.class, () -> id.addDelegate(stranger, Keys.pkh(heir), later), "only the owner");
        assertEquals(BigInteger.TWO, id.delegateCount());
        assertTrue(id.isDelegate(d1, BigInteger.valueOf(now)));
        assertFalse(id.isDelegate(d1, later), "expired at expiresAt");

        assertThrows(RuntimeException.class, () -> id.removeDelegate(owner, Keys.pkh(heir)), "not a delegate");
        id.removeDelegate(owner, d1);
        assertEquals(BigInteger.ONE, id.delegateCount());
        assertFalse(id.isDelegate(d1, BigInteger.valueOf(now)));
        assertTrue(id.isDelegate(d2, BigInteger.valueOf(now)));

        assertThrows(RuntimeException.class, () -> id.transferOwner(owner, Keys.pkh(owner)), "already the owner");
        id.transferOwner(owner, Keys.pkh(heir));
        assertArrayEquals(Keys.pkh(heir), id.ownerKey());
        assertThrows(RuntimeException.class, () -> id.removeDelegate(owner, d2), "the old owner is out");
        assertThrows(RuntimeException.class, () -> id.close(owner), "the old owner cannot close");
        var r = id.close(heir);
        assertArrayEquals(Keys.pkh(heir), r.payouts().get(0).to());
    }
}
