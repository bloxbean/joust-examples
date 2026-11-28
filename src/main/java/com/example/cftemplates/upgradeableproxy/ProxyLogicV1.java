package com.example.cftemplates.upgradeableproxy;

import org.julclang.core.PlutusData;
import org.julclang.ledger.ScriptContext;
import org.julclang.ledger.ScriptInfo;
import org.julclang.ledger.TxCert;
import org.julclang.state.api.Approvals;
import org.julclang.stdlib.annotation.Entrypoint;
import org.julclang.stdlib.annotation.MultiValidator;
import org.julclang.stdlib.annotation.Param;
import org.julclang.stdlib.annotation.Purpose;
import org.julclang.stdlib.lib.ByteStringLib;
import org.julclang.stdlib.lib.ContextsLib;

import java.math.BigInteger;

/**
 * CF template "upgradeable proxy", logic V1 (CF's {@code script_logic_v_1}): the first rules behind
 * {@link UpgradeableProxy} and {@code UpgradeableProxyJsc}, run as a zero withdrawal from its reward account.
 * <p>
 * CF V1 checks a password and a minted token's name. A JOUST governor's redeemer is an {@code Approvals} list
 * (policy, instance, action tag), which carries no password, so V1's gate is its operator key instead: it approves
 * only the proxy's {@code deposit} (tag 0), only for the proxy contract it is bound to, and only when the operator
 * signs. CERTIFY, as in CF: the logic's own stake credential may be registered, nothing else (no deregistration, which
 * would block every call).
 */
@MultiValidator
public class ProxyLogicV1 {

    /** The proxy contract's policy id: V1 approves nothing for another contract. */
    @Param static byte[] proxyPolicy;
    /** The key that must sign every call V1 approves (CF V1's password). */
    @Param static byte[] operator;

    @Entrypoint(purpose = Purpose.WITHDRAW)
    public static boolean withdraw(Approvals redeemer, ScriptContext ctx) {
        boolean ok = ContextsLib.signedBy(ctx.txInfo(), operator);
        for (var a : redeemer.approvals()) {
            ok = ok && ByteStringLib.equals(a.policy(), proxyPolicy) && a.action().compareTo(BigInteger.ZERO) == 0;
        }
        return ok;
    }

    @Entrypoint(purpose = Purpose.CERTIFY)
    public static boolean certify(PlutusData redeemer, ScriptContext ctx) {
        ScriptInfo.CertifyingScript info = (ScriptInfo.CertifyingScript) ctx.scriptInfo();
        TxCert cert = info.cert();
        return switch (cert) {
            case TxCert.RegStaking rs -> true;
            default -> false;
        };
    }
}
