package com.example.cftemplates.storage;

import com.bloxbean.cardano.client.api.model.Utxo;
import com.bloxbean.cardano.client.backend.api.DefaultProtocolParamsSupplier;
import com.bloxbean.cardano.client.backend.api.DefaultScriptSupplier;
import com.bloxbean.cardano.client.backend.api.DefaultUtxoSupplier;
import com.bloxbean.cardano.client.account.Account;
import com.bloxbean.cardano.client.function.helper.SignerProviders;
import com.bloxbean.cardano.client.plutus.spec.ConstrPlutusData;
import com.bloxbean.cardano.client.plutus.spec.PlutusV3Script;
import com.bloxbean.cardano.client.quicktx.QuickTxBuilder;
import com.bloxbean.cardano.client.quicktx.ScriptTx;
import com.example.joust.devkit.DevKit;
import org.julclang.clientlib.eval.JulcTransactionEvaluator;
import org.julclang.clientlib.eval.SlotConfig;
import org.julclang.state.runtime.Keys;
import org.julclang.stdlib.lib.CryptoLib;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CF "storage" on Yaci DevKit, in Java ({@link Storage}) and in .jsc ({@code StorageJsc.jsc}): two snapshots published
 * and read back; nothing can spend them (the clients have no method to, and a hand-built spend is refused).
 */
@Tag("devnet")
class StorageDevnetTest {

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var auditor = DevKit.fundedAccount(50);
        long before = System.currentTimeMillis();

        byte[] dailyCommit = CryptoLib.sha2_256(bytes("ledger 2026-11-19"));
        var daily = StorageClient.deploy(runtime, auditor, bytes("2026-11-19"), new Storage.Daily(), dailyCommit);
        var monthly = StorageClient.deploy(runtime, auditor, bytes("2026-11"), new Storage.Monthly(),
                CryptoLib.sha2_256(bytes("ledger 2026-11")));
        assertNotEquals(daily.instanceId(), monthly.instanceId(), "one instance (one NFT) per snapshot");

        // Read back through the client: views and the whole state.
        var again = StorageClient.at(runtime, daily.instanceId());
        assertArrayEquals(bytes("2026-11-19"), again.snapshot());
        assertArrayEquals(dailyCommit, again.commitmentHash());
        assertArrayEquals(CryptoLib.sha2_256(bytes("2026-11-19")), again.recordId());
        assertInstanceOf(Storage.Daily.class, again.state().kind());
        assertInstanceOf(Storage.Monthly.class, monthly.state().kind());
        assertArrayEquals(Keys.pkh(auditor), monthly.state().publisher());
        long publishedAt = again.published().longValue();
        assertTrue(publishedAt > before - 120_000 && publishedAt <= System.currentTimeMillis(),
                "publishedAt is the window's start: " + publishedAt);

        // Malformed records are refused at publication.
        assertThrows(RuntimeException.class, () -> StorageClient.deploy(runtime, auditor, bytes("x"), new Storage.Daily(),
                bytes("not a 32-byte hash")), "the commitment must be 32 bytes");
        assertThrows(RuntimeException.class, () -> StorageClient.deploy(runtime, auditor, new byte[0], new Storage.Daily(),
                dailyCommit), "the snapshot id must not be empty");

        // The client has no method that spends an instance; a hand-built spend is refused by the validator.
        assertSpendRefused(auditor, daily.instance().utxo(), daily.instance().contract().script());
        assertArrayEquals(dailyCommit, StorageClient.at(runtime, daily.instanceId()).commitmentHash(), "still there");
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var auditor = DevKit.fundedAccount(50);

        byte[] commit = CryptoLib.sha2_256(bytes("ledger 2026-11-18"));
        var daily = StorageJscClient.deploy(runtime, auditor, bytes("2026-11-18"), new StorageJsc.Daily(), commit);
        var monthly = StorageJscClient.deploy(runtime, auditor, bytes("2026-10"), new StorageJsc.Monthly(),
                CryptoLib.sha2_256(bytes("ledger 2026-10")));

        var again = StorageJscClient.at(runtime, daily.instanceId());
        assertArrayEquals(bytes("2026-11-18"), again.snapshot());
        assertArrayEquals(commit, again.commitmentHash());
        assertInstanceOf(StorageJsc.Daily.class, again.snapshotKind());
        assertInstanceOf(StorageJsc.Monthly.class, monthly.snapshotKind());
        assertArrayEquals(Keys.pkh(auditor), again.publishedBy());
        assertArrayEquals(CryptoLib.sha2_256(bytes("2026-10")), monthly.recordId());
        assertTrue(again.published().signum() > 0);

        assertThrows(RuntimeException.class, () -> StorageJscClient.deploy(runtime, auditor, bytes("x"), new StorageJsc.Daily(),
                bytes("short")), "the commitment must be 32 bytes");

        assertSpendRefused(auditor, monthly.instance().utxo(), monthly.instance().contract().script());
        assertArrayEquals(bytes("2026-10"), StorageJscClient.at(runtime, monthly.instanceId()).snapshot(), "still there");
    }

    /** Builds a raw spend of the record's UTxO (any redeemer, everything to the attacker); the script refuses it. */
    static void assertSpendRefused(Account attacker, Utxo record, PlutusV3Script script) {
        var backend = DevKit.backend();
        var time = DevKit.chainTime(backend);
        var evaluator = new JulcTransactionEvaluator(new DefaultUtxoSupplier(backend.getUtxoService()),
                new DefaultProtocolParamsSupplier(backend.getEpochService()), new DefaultScriptSupplier(backend.getScriptService()),
                new SlotConfig(time.zeroSlot(), time.zeroTimeMs(), time.slotLengthMs()));
        var tx = new ScriptTx()
                .collectFrom(record, ConstrPlutusData.of(0))
                .payToAddress(attacker.enterpriseAddress(), record.getAmount())
                .attachSpendingValidator(script);
        Exception refused = assertThrows(Exception.class, () -> {
            var r = new QuickTxBuilder(backend).compose(tx)
                    .feePayer(attacker.baseAddress())
                    .collateralPayer(attacker.baseAddress())
                    .withSigner(SignerProviders.signerFrom(attacker))
                    .withTxEvaluator(evaluator)
                    .completeAndWait(Duration.ofSeconds(30));
            if (!r.isSuccessful()) throw new IllegalStateException("refused: " + r.getResponse());
        }, "nothing can spend a record");
        var why = new StringBuilder();
        for (Throwable t = refused; t != null; t = t.getCause()) why.append(" / ").append(t.getMessage());
        System.out.println("  raw spend refused" + why);
    }
}
