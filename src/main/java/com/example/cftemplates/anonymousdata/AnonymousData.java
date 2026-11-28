package com.example.cftemplates.anonymousdata;

import org.julclang.core.types.JulcList;
import org.julclang.state.api.Ctx;
import org.julclang.state.api.Init;
import org.julclang.state.api.Owned;
import org.julclang.state.api.OwnedDestroy;
import org.julclang.state.api.OwnedInit;
import org.julclang.state.api.Payout;
import org.julclang.state.api.Payouts;
import org.julclang.state.api.Require;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;
import org.julclang.stdlib.lib.CryptoLib;

/**
 * CF template "anonymous data": commit-reveal. A record is stored under {@code id = blake2b_256(pkh ++ nonce)} without
 * saying whose it is; later the committer proves it is theirs by revealing the nonce.
 * <p>
 * The CF validator mints a token named {@code id} and checks the reveal against every signer. Here a board is a JOUST
 * instance and each commitment an owned object under it (its own UTxO and token, so commitments never contend). No key
 * is stored: anyone may commit, and {@code reveal} succeeds only for the caller (an authenticated signer) whose hash
 * with the nonce is the id. Revealing ends the object and pays its deposit to the committer.
 */
@StateContract(maxDatumBytes = 256)
public class AnonymousData {

    public record State(byte[] topic) {}

    /** One anonymous record: its commitment id and its data. */
    @Owned
    public record Commitment(byte[] id, byte[] data) {}

    @Init
    public static State open(byte[] topic) {
        return new State(topic);
    }

    /** Anyone commits a record under an id computed off chain. */
    @OwnedInit
    public static Commitment commit(byte[] id, byte[] data) {
        Require.that(ByteStringLib.length(id) == 32, "the id is a 32-byte blake2b-256 hash");
        return new Commitment(id, data);
    }

    /**
     * The committer reveals the nonce: {@code blake2b_256(caller ++ nonce)} must be the id. Open to any caller on
     * purpose (the hash is the authorization), and the escape hatch: it reads no board state.
     */
    @OwnedDestroy
    public static JulcList<Payout> reveal(Commitment c, byte[] nonce, Ctx ctx) {
        byte[] reconstructed = CryptoLib.blake2b_256(ByteStringLib.append(ctx.caller(), nonce));
        Require.that(ByteStringLib.equals(reconstructed, c.id()), "the caller and nonce do not match the commitment");
        return Payouts.of(ctx.caller(), ctx.balance());
    }

    @View
    public static byte[] topic(State s) {
        return s.topic();
    }
}
