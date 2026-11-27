package com.example.cftemplates.anonymousdata;

import com.bloxbean.cardano.client.crypto.Blake2bUtil;
import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "anonymous data" (commit-reveal) on Yaci DevKit, in Java ({@link AnonymousData}) and in .jsc ({@code AnonymousDataJsc.jsc}). */
@Tag("devnet")
class AnonymousDataDevnetTest {

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static byte[] nonce() {
        var n = new byte[16];
        new SecureRandom().nextBytes(n);
        return n;
    }

    /** id = blake2b_256(pkh ++ nonce), computed off chain by the committer. */
    static byte[] id(byte[] pkh, byte[] nonce) {
        var both = new byte[pkh.length + nonce.length];
        System.arraycopy(pkh, 0, both, 0, pkh.length);
        System.arraycopy(nonce, 0, both, pkh.length, nonce.length);
        return Blake2bUtil.blake2bHash256(both);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var host = DevKit.fundedAccount(300);
        var committer = DevKit.fundedAccount(50);
        var stranger = DevKit.fundedAccount(50);

        var board = AnonymousDataClient.deploy(runtime, host, "ballot".getBytes(StandardCharsets.UTF_8));
        var nonce = nonce();
        var id = id(Keys.pkh(committer), nonce);
        var data = "vote: yes".getBytes(StandardCharsets.UTF_8);

        assertThrows(RuntimeException.class, () -> board.commit(committer, new byte[31], data), "the id is 32 bytes");
        var c = board.commit(committer, id, data);
        assertArrayEquals(id, c.value().id());
        assertArrayEquals(data, c.value().data());

        assertThrows(RuntimeException.class, () -> c.reveal(stranger, nonce), "the stranger's key does not give the id");
        assertThrows(RuntimeException.class, () -> c.reveal(committer, nonce()), "a wrong nonce");
        var held = c.lovelace();
        var r = c.reveal(committer, nonce);
        assertArrayEquals(Keys.pkh(committer), r.payouts().get(0).to());
        assertEquals(held, r.payouts().get(0).lovelace(), "the committer takes the object's funds");
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var host = DevKit.fundedAccount(300);
        var committer = DevKit.fundedAccount(50);
        var stranger = DevKit.fundedAccount(50);

        var board = AnonymousDataJscClient.deploy(runtime, host, "ballot".getBytes(StandardCharsets.UTF_8));
        var nonce = nonce();
        var id = id(Keys.pkh(committer), nonce);
        var data = "vote: no".getBytes(StandardCharsets.UTF_8);

        assertThrows(RuntimeException.class, () -> board.commit(committer, new byte[31], data), "the id is 32 bytes");
        // Anyone may submit the commitment: here a stranger relays it, so the chain never links it to the committer.
        var c = board.commit(stranger, id, data);
        assertArrayEquals(data, c.value().data());

        assertThrows(RuntimeException.class, () -> c.reveal(stranger, nonce), "the stranger's key does not give the id");
        assertThrows(RuntimeException.class, () -> c.reveal(committer, nonce()), "a wrong nonce");
        var r = c.reveal(committer, nonce);
        assertArrayEquals(Keys.pkh(committer), r.payouts().get(0).to());
    }
}
