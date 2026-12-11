package org.aevora.pocket.guardian;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.spec.SecretKeySpec;

final class ActionGrantTests {
    private static final String TOOL = "phone.message.draft";
    private static final String APP = "example.messages";
    private static final String REQUEST = "request";
    private static final String STEP = "step";
    private static final Set<Target> TARGETS = Collections.singleton(Target.contact("alice"));
    private static final Map<String, Object> ARGS = Collections.singletonMap("body", "hello");

    private static final class Fixture {
        final StopEpoch stop = new StopEpoch();
        final AtomicLong now = new AtomicLong(1_000);
        final ActionGrants grants = ledger(1);

        ActionGrants ledger(int marker) {
            byte[] key = new byte[32];
            Arrays.fill(key, (byte) marker);
            return new ActionGrants(new SecretKeySpec(key, "HmacSHA256"), stop, now::get);
        }

        ActionGrants.Grant issue() throws Exception {
            return grants.issue(REQUEST, STEP, stop.current(), 200, ActionCategory.DRAFT, TOOL, ARGS, APP, TARGETS);
        }

        ActionGrants.Result redeem(ActionGrants.Grant grant) throws Exception {
            return grants.redeem(grant, REQUEST, STEP, TOOL, ARGS, APP, TARGETS);
        }
    }

    static void scope() throws Exception {
        Fixture f = new Fixture();
        ActionGrants.Grant grant = f.issue();
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, "other", STEP, TOOL, ARGS, APP, TARGETS), "changed request");
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, REQUEST, null, TOOL, ARGS, APP, TARGETS), "changed step");
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, REQUEST, STEP, TOOL + ".other", ARGS, APP, TARGETS), "changed tool");
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, REQUEST, STEP, TOOL, Collections.singletonMap("body", "different"), APP, TARGETS),
            "changed text");
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, REQUEST, STEP, TOOL, ARGS, "other.app", TARGETS), "changed app");
        Check.equal(ActionGrants.Result.SCOPE,
            f.grants.redeem(grant, REQUEST, STEP, TOOL, ARGS, APP, Collections.singleton(Target.contact("bob"))),
            "changed recipient");
        Check.equal(ActionGrants.Result.REDEEMED, f.redeem(grant), "approved scope");
        Check.equal(ActionGrants.Result.USED, f.redeem(grant), "single use");
    }

    static void canonical() throws Exception {
        Fixture f = new Fixture();
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("b", Arrays.asList(1L, "exact text"));
        first.put("a", -0.0);
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("a", 0);
        second.put("b", Arrays.asList(1.0, "exact text"));
        Target alice = Target.contact("alice"), team = Target.group("team");
        Set<Target> approved = new LinkedHashSet<>(Arrays.asList(alice, team));
        Set<Target> actual = new LinkedHashSet<>(Arrays.asList(team, alice));
        ActionGrants.Grant grant = f.grants.issue(REQUEST, STEP, 0, 200, ActionCategory.DRAFT, TOOL, first, APP, approved);
        Check.equal(ActionGrants.Result.REDEEMED,
            f.grants.redeem(grant, REQUEST, STEP, TOOL, second, APP, actual), "RFC 8785 order and numeric form");
    }

    static void rejectAmbiguousInputs() throws Exception {
        Fixture f = new Fixture();
        Object[] ambiguous = { 9_007_199_254_740_993L, Double.NaN, new String(new char[]{0xd800}) };
        for (Object value : ambiguous) {
            try {
                f.grants.issue(REQUEST, STEP, 0, 200, ActionCategory.DRAFT, TOOL,
                    Collections.singletonMap("value", value), APP, TARGETS);
                throw new AssertionError("Ambiguous JSON was accepted");
            } catch (IllegalArgumentException expected) {
                // A lossy canonical form must fail closed.
            }
        }
    }

    static void lifecycle() throws Exception {
        Fixture f = new Fixture();
        ActionGrants.Grant closed = f.issue();
        Check.equal(ActionGrants.Result.BAD_SIGNATURE,
            f.ledger(2).redeem(closed, REQUEST, STEP, TOOL, ARGS, APP, TARGETS), "other signing key");
        f.grants.close(closed);
        Check.equal(ActionGrants.Result.CLOSED, f.redeem(closed), "closed grant");
        ActionGrants.Grant expires = f.issue();
        f.now.set(expires.expiry);
        Check.equal(ActionGrants.Result.EXPIRED, f.redeem(expires), "expiry boundary");
        ActionGrants.Grant stopped = f.issue();
        f.stop.trigger();
        Check.equal(ActionGrants.Result.STOPPED, f.redeem(stopped), "Stop invalidates issued grants");
        try {
            f.grants.issue(REQUEST, STEP, stopped.epoch, 200, ActionCategory.DRAFT, TOOL, ARGS, APP, TARGETS);
            throw new AssertionError("Stopped request was issued a grant");
        } catch (IllegalStateException expected) {
            // Approval predating Stop cannot authorise later work.
        }
    }

    static void concurrentRedeem() throws Exception {
        Fixture f = new Fixture();
        ActionGrants.Grant grant = f.issue();
        CountDownLatch start = new CountDownLatch(1);
        FutureTask<ActionGrants.Result> first = new FutureTask<>(() -> { start.await(); return f.redeem(grant); });
        FutureTask<ActionGrants.Result> second = new FutureTask<>(() -> { start.await(); return f.redeem(grant); });
        new Thread(first).start();
        new Thread(second).start();
        start.countDown();
        java.util.List<ActionGrants.Result> results = Arrays.asList(first.get(), second.get());
        Check.equal(1, Collections.frequency(results, ActionGrants.Result.REDEEMED), "only one winner");
        Check.equal(1, Collections.frequency(results, ActionGrants.Result.USED), "one repeat denied");
    }
}
