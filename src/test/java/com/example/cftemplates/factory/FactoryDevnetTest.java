package com.example.cftemplates.factory;

import com.example.joust.devkit.DevKit;
import org.julclang.state.runtime.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** CF "factory" on Yaci DevKit, in Java ({@link Factory}) and in .jsc ({@code FactoryJsc.jsc}). */
@Tag("devnet")
class FactoryDevnetTest {

    @BeforeAll
    static void devkit() {
        assumeTrue(DevKit.isReachable(), "Yaci DevKit not reachable");
    }

    static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void java() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(300);
        var holder = DevKit.fundedAccount(50);
        var stranger = DevKit.fundedAccount(50);

        var factory = FactoryClient.deploy(runtime, owner);
        assertArrayEquals(Keys.pkh(owner), factory.owner());

        // The owner creates two products (the factory is read by reference, never spent).
        var widget = factory.create(owner, b("widget"), Keys.pkh(owner));
        var gadget = factory.create(owner, b("gadget"), Keys.pkh(holder));
        assertArrayEquals(b("widget"), widget.value().name());
        assertArrayEquals(Keys.pkh(holder), gadget.value().holder());
        assertNotEquals(widget.objectId(), gadget.objectId());
        assertThrows(RuntimeException.class, () -> factory.create(stranger, b("fake"), Keys.pkh(stranger)),
                "only the factory's owner creates products");

        // Products belong to their holders.
        assertThrows(RuntimeException.class, () -> gadget.rename(owner, b("gizmo")), "only the holder renames");
        gadget.rename(holder, b("gizmo"));
        assertArrayEquals(b("gizmo"), factory.product(gadget.objectId()).value().name());
        assertThrows(RuntimeException.class, () -> gadget.retire(stranger), "only the holder retires");
        var r = gadget.retire(holder);
        assertArrayEquals(Keys.pkh(holder), r.payouts().get(0).to());

        // Handing the factory over moves the right to create.
        factory.handOver(owner, Keys.pkh(holder));
        assertThrows(RuntimeException.class, () -> factory.create(owner, b("late"), Keys.pkh(owner)), "no longer the owner");
        var next = factory.create(holder, b("next"), Keys.pkh(holder));
        assertArrayEquals(b("next"), next.value().name());
        widget.retire(owner);
    }

    @Test
    void jsc() {
        var runtime = DevKit.runtime();
        var owner = DevKit.fundedAccount(300);
        var holder = DevKit.fundedAccount(50);
        var stranger = DevKit.fundedAccount(50);

        var factory = FactoryJscClient.deploy(runtime, owner);

        var widget = factory.create(owner, b("widget"), Keys.pkh(owner));
        var gadget = factory.create(owner, b("gadget"), Keys.pkh(holder));
        assertArrayEquals(Keys.pkh(holder), gadget.value().holder());
        assertThrows(RuntimeException.class, () -> factory.create(stranger, b("fake"), Keys.pkh(stranger)),
                "only the factory's owner creates products");
        assertThrows(RuntimeException.class, () -> factory.create(owner, new byte[0], Keys.pkh(owner)), "a name is required");

        assertThrows(RuntimeException.class, () -> gadget.rename(owner, b("gizmo")), "only the holder renames");
        gadget.rename(holder, b("gizmo"));
        assertArrayEquals(b("gizmo"), factory.product(gadget.objectId()).value().name());
        assertThrows(RuntimeException.class, () -> gadget.retire(stranger), "only the holder retires");
        var r = gadget.retire(holder);
        assertArrayEquals(Keys.pkh(holder), r.payouts().get(0).to());

        factory.handOver(owner, Keys.pkh(holder));
        assertThrows(RuntimeException.class, () -> factory.create(owner, b("late"), Keys.pkh(owner)), "no longer the owner");
        factory.create(holder, b("next"), Keys.pkh(holder));
        widget.retire(owner);
    }
}
