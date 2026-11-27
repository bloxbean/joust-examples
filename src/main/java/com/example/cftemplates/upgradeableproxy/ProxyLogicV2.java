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

import java.math.BigInteger;

/**
 * CF template "upgradeable proxy", logic V2 (CF's {@code script_logic_v_2}): the upgraded rules the proxy's owner
 * switches to without moving funds.
 * <p>
 * Like CF V2 (whose spend check always passes), V2 is permissive: it approves the proxy's {@code deposit} (tag 0) and
 * {@code withdraw} (tag 1) for the proxy contract it is bound to, with no operator signature. It never approves the
 * owner's actions (upgrade, ownership, close), which the proxy guards by the owner's key anyway. CERTIFY as in V1.
 */
@MultiValidator
public class ProxyLogicV2 {

    /** The proxy contract's policy id: V2 approves nothing for another contract. */
    @Param static byte[] proxyPolicy;

    @Entrypoint(purpose = Purpose.WITHDRAW)
    public static boolean withdraw(Approvals redeemer, ScriptContext ctx) {
        boolean ok = true;
        for (var a : redeemer.approvals()) {
            ok = ok && ByteStringLib.equals(a.policy(), proxyPolicy) && a.action().compareTo(BigInteger.ONE) <= 0;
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
