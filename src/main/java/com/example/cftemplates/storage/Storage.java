package com.example.cftemplates.storage;

import org.julclang.state.api.Ctx;
import org.julclang.state.api.Init;
import org.julclang.state.api.Require;
import org.julclang.state.api.StateContract;
import org.julclang.state.api.View;
import org.julclang.stdlib.lib.ByteStringLib;
import org.julclang.stdlib.lib.CryptoLib;

import java.math.BigInteger;

/**
 * CF template "storage": immutable on-chain records (audit snapshot commitments).
 * <p>
 * The CF policy mints a one-shot NFT named {@code sha2_256(snapshotId)} and locks it at a script whose spend always
 * fails, with the record as inline datum. Here each snapshot is one instance: the instance's one-shot thread token is
 * the NFT and its state is the record. The contract has an {@code @Init} and views only, no {@code @Action} and no
 * {@code @Destroy}, so the generated validator accepts no transition: the record never changes and its UTxO can never be
 * spent (the processor warns that the deposit is locked forever, which is the intent).
 */
@StateContract(maxDatumBytes = 192, maxValidityMs = 120_000)
public class Storage {

    /** The snapshot's kind (CF {@code SnapshotType}). */
    public sealed interface Kind permits Daily, Monthly {}
    public record Daily() implements Kind {}
    public record Monthly() implements Kind {}

    /** The record (CF {@code RegistryDatum}), plus who published it. */
    public record State(byte[] snapshotId, Kind kind, byte[] commitment, BigInteger publishedAt, byte[] publisher) {}

    /**
     * Publishes a snapshot: a 1-64 byte id and a 32-byte commitment, stamped with the start of the transaction's validity
     * window (at most {@code maxValidityMs}, 2 minutes, before the real time) and the publisher's key.
     */
    @Init
    public static State publish(byte[] snapshotId, Kind kind, byte[] commitment, Ctx ctx) {
        Require.that(ByteStringLib.length(snapshotId) > 0 && ByteStringLib.length(snapshotId) <= 64,
                "the snapshot id must be 1 to 64 bytes");
        Require.that(ByteStringLib.length(commitment) == 32, "the commitment must be a 32-byte hash");
        return new State(snapshotId, kind, commitment, ctx.validFrom(), ctx.caller());
    }

    @View
    public static byte[] snapshot(State s) {
        return s.snapshotId();
    }

    @View
    public static byte[] commitmentHash(State s) {
        return s.commitment();
    }

    @View
    public static BigInteger published(State s) {
        return s.publishedAt();
    }

    /** The CF template's asset name for the snapshot: {@code sha2_256(snapshotId)}. */
    @View
    public static byte[] recordId(State s) {
        return CryptoLib.sha2_256(s.snapshotId());
    }
}
