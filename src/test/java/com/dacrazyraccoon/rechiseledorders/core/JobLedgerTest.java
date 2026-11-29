package com.dacrazyraccoon.rechiseledorders.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.dacrazyraccoon.rechiseledorders.core.JobLedger.Action;
import com.dacrazyraccoon.rechiseledorders.core.JobLedger.JobSpec;
import com.dacrazyraccoon.rechiseledorders.core.JobLedger.Kind;

class JobLedgerTest {

    private static final int GRACE = 100;

    /** Runs the ledger like the chisel does (one item at a time) and tallies what comes out. */
    private static Map<String, Integer> drain(JobLedger<String> ledger, long now) {
        Map<String, Integer> out = new HashMap<>();
        for (int guard = 0; guard < 10_000; guard++) {
            Action<String> a = ledger.next(now, GRACE, 1);
            if (a == null)
                break;
            String key = switch (a.kind()) {
                case FEED -> a.target();
                case PASS -> "pass:" + a.item();
                case NORMAL -> "normal:" + a.item();
            };
            out.merge(key, a.count(), Integer::sum);
            ledger.commit(a, a.count(), now);
        }
        return out;
    }

    @Test
    void twoVariantsFromSameSourceGetExactCounts() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(1, List.of(new JobSpec<>("wool", "woolA", 3), new JobSpec<>("wool", "woolB", 2)), 0);
        l.deliver(1, "wool", 5, 0);
        assertEquals(Map.of("woolA", 3, "woolB", 2), drain(l, 0));
        assertTrue(l.isEmpty());
    }

    @Test
    void repeatedJobListIsIgnored() {
        JobLedger<String> l = new JobLedger<>();
        List<JobSpec<String>> jobs = List.of(new JobSpec<>("wool", "woolA", 2), new JobSpec<>("wool", "woolB", 2));
        l.registerOrder(7, jobs, 0);
        l.deliver(7, "wool", 2, 0);
        l.registerOrder(7, jobs, 0); // second box of the same request carries the same context
        l.deliver(7, "wool", 2, 0);
        assertEquals(Map.of("woolA", 2, "woolB", 2), drain(l, 0));
    }

    @Test
    void itemsWaitForLateJobList() {
        JobLedger<String> l = new JobLedger<>();
        l.deliver(3, "wool", 3, 0);            // box from another packager arrives first
        assertNull(l.next(10, GRACE, 1));       // nothing happens inside the grace period
        l.registerOrder(3, List.of(new JobSpec<>("wool", "woolA", 5)), 20);
        l.deliver(3, "wool", 2, 20);
        assertEquals(Map.of("woolA", 5), drain(l, 20));
    }

    @Test
    void unclaimedItemsChiselNormallyAfterGrace() {
        JobLedger<String> l = new JobLedger<>();
        l.deliver(4, "wool", 2, 0);
        assertNull(l.next(GRACE - 1, GRACE, 1));
        assertEquals(Map.of("normal:wool", 2), drain(l, GRACE));
    }

    @Test
    void orderKnownWithoutJobsChiselsNormallyAtOnce() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(5, List.of(), 0);
        l.deliver(5, "stone", 2, 0);
        assertEquals(Map.of("normal:stone", 2), drain(l, 0));
    }

    @Test
    void extraItemsOfAnOrderPassThroughUnchanged() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(6, List.of(new JobSpec<>("wool", "woolA", 2)), 0);
        l.deliver(6, "wool", 3, 0);
        l.deliver(6, "dirt", 1, 0);
        assertEquals(Map.of("woolA", 2, "pass:wool", 1, "pass:dirt", 1), drain(l, 0));
    }

    @Test
    void sanitizeMergesClampsAndCaps() {
        // duplicates merged, clamped to the 10 wool the order contains, self-jobs and other inputs dropped
        List<JobSpec<String>> safe = JobLedger.sanitize(List.of(
                new JobSpec<>("wool", "woolA", 6), new JobSpec<>("wool", "woolA", 6),
                new JobSpec<>("wool", "woolB", 1_000_000), new JobSpec<>("wool", "wool", 5),
                new JobSpec<>("stone", "stoneA", 3)), Map.of("wool", 10), 4096);
        assertEquals(List.of(new JobSpec<>("wool", "woolA", 10)), safe);
        // a huge count is limited by maxCount even when the order claims more
        assertEquals(List.of(new JobSpec<>("wool", "woolA", 4096)),
                JobLedger.sanitize(List.of(new JobSpec<>("wool", "woolA", Integer.MAX_VALUE)), Map.of("wool", Integer.MAX_VALUE), 4096));
        // at most MAX_JOBS_PER_ORDER different jobs
        List<JobSpec<String>> many = new java.util.ArrayList<>();
        for (int i = 0; i < 1000; i++)
            many.add(new JobSpec<>("wool", "variant" + i, 1));
        assertEquals(JobLedger.MAX_JOBS_PER_ORDER, JobLedger.sanitize(many, Map.of("wool", 5000), 4096).size());
    }

    @Test
    void totalJobsAreCapped() {
        JobLedger<String> l = new JobLedger<>();
        for (int order = 0; order < 100; order++) {
            List<JobSpec<String>> specs = new java.util.ArrayList<>();
            for (int i = 0; i < JobLedger.MAX_JOBS_PER_ORDER; i++)
                specs.add(new JobSpec<>("wool", "v" + i, 1));
            l.registerOrder(order, specs, 0);
        }
        assertEquals(JobLedger.MAX_JOBS_TOTAL, l.jobs().size());
    }

    @Test
    void chiselOrderWithoutValidJobsPassesItemsThrough() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(8, List.of(), 0, true);
        l.deliver(8, "wool", 2, 0);
        assertEquals(Map.of("pass:wool", 2), drain(l, 0));
    }

    @Test
    void ordersDoNotStealEachOthersItems() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(1, List.of(new JobSpec<>("wool", "woolA", 2)), 0);
        l.registerOrder(2, List.of(new JobSpec<>("wool", "woolB", 2)), 0);
        l.deliver(2, "wool", 2, 0);
        Map<String, Integer> first = drain(l, 0);
        assertEquals(Map.of("woolB", 2), first);  // order 1's job must not take order 2's wool
        l.deliver(1, "wool", 2, 0);
        assertEquals(Map.of("woolA", 2), drain(l, 0));
    }

    @Test
    void feedRespectsBulkLimitAndJobSize() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(1, List.of(new JobSpec<>("wool", "woolA", 10)), 0);
        l.deliver(1, "wool", 64, 0);
        Action<String> a = l.next(0, GRACE, 64);
        assertEquals(Kind.FEED, a.kind());
        assertEquals(10, a.count());
    }

    @Test
    void partialAcceptanceOnlyCommitsWhatWasTaken() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(1, List.of(new JobSpec<>("wool", "woolA", 3)), 0);
        l.deliver(1, "wool", 3, 0);
        Action<String> a = l.next(0, GRACE, 3);
        l.commit(a, 1, 0); // chisel only had room for one
        assertEquals(2, l.bufferedCount());
        assertEquals(2, l.jobs().get(0).remaining);
    }

    @Test
    void starvedJobsTimeOut() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(1, List.of(new JobSpec<>("wool", "woolA", 3)), 0);
        l.cleanup(JobLedger.JOB_TIMEOUT_TICKS + 1);
        assertTrue(l.jobs().isEmpty());
    }

    @Test
    void restoreRoundTrip() {
        JobLedger<String> l = new JobLedger<>();
        l.registerOrder(9, List.of(new JobSpec<>("wool", "woolA", 2)), 0);
        l.deliver(9, "wool", 1, 0);
        JobLedger<String> copy = new JobLedger<>();
        copy.restore(List.copyOf(l.jobs()), List.copyOf(l.buffer()), List.copyOf(l.knownOrders()),
                List.copyOf(l.ordersWithJobs()));
        copy.deliver(9, "wool", 1, 0);
        copy.registerOrder(9, List.of(new JobSpec<>("wool", "woolA", 99)), 0); // still de-duplicated
        assertEquals(Map.of("woolA", 2), drain(copy, 0));
    }

    @Test
    void knownOrderMemoryIsBounded() {
        JobLedger<String> l = new JobLedger<>();
        for (int i = 0; i < JobLedger.MAX_KNOWN_ORDERS + 10; i++)
            l.registerOrder(i, List.of(), 0);
        assertEquals(JobLedger.MAX_KNOWN_ORDERS, l.knownOrders().size());
    }
}
