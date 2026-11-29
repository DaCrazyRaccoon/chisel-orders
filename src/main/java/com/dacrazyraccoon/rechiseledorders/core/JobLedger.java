package com.dacrazyraccoon.rechiseledorders.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pure bookkeeping for one Mechanical Chisel: which ordered items have arrived, and which chisel jobs
 * ("make N of target T from input I") each Stock Keeper order asked for. No Minecraft types, so it can be
 * unit tested directly; {@code K} is the item key (an item stack key in game, a string in tests).
 *
 * <p>Rules:
 * <ul>
 *   <li>Items are tagged with the order id of the package they came in. A job only ever consumes items of
 *       its own order, so two orders sent to the same chisel never steal from each other.</li>
 *   <li>An order's job list is registered once per order id (Create copies the order context onto every
 *       box of the first request, so the same list can arrive several times).</li>
 *   <li>Items of a chisel order (it asked for chisel jobs) that no job needs (extra items, invalid jobs)
 *       are passed through unchanged.</li>
 *   <li>Items of an order that is known to contain no chisel jobs are chiseled normally (the chisel's own
 *       filter / random variant), exactly like Rechiseled: Create does without this addon.</li>
 *   <li>Items of an order whose job list has not arrived yet wait {@code graceTicks}, because the box that
 *       carries the job list can arrive after boxes from other packagers. After that they are chiseled
 *       normally.</li>
 * </ul>
 */
public final class JobLedger<K> {

    /** Most chisel jobs one order may register (the job list comes from the client). */
    public static final int MAX_JOBS_PER_ORDER = 64;
    /** Most chisel jobs one chisel keeps in total. */
    public static final int MAX_JOBS_TOTAL = 512;

    /** Orders remembered for de-duplication of repeated job lists. */
    public static final int MAX_KNOWN_ORDERS = 256;
    /** Jobs that never get their items (stock ran out mid-order etc.) are dropped after this long. */
    public static final long JOB_TIMEOUT_TICKS = 20L * 60 * 20; // 20 minutes

    public record JobSpec<K>(K input, K target, int count) {
        public JobSpec {
            Objects.requireNonNull(input);
            Objects.requireNonNull(target);
        }
    }

    public static final class Job<K> {
        public final int orderId;
        public final K input;
        public final K target;
        public int remaining;
        public long lastActivity;

        public Job(int orderId, K input, K target, int remaining, long lastActivity) {
            this.orderId = orderId;
            this.input = input;
            this.target = target;
            this.remaining = remaining;
            this.lastActivity = lastActivity;
        }
    }

    public static final class Entry<K> {
        public final int orderId;
        public final K item;
        public int count;
        public final long arrival;

        public Entry(int orderId, K item, int count, long arrival) {
            this.orderId = orderId;
            this.item = item;
            this.count = count;
            this.arrival = arrival;
        }
    }

    public enum Kind {
        /** Put {@code count} of {@code item} into the chisel and make {@code target}. */
        FEED,
        /** Send {@code count} of {@code item} out of the chisel unchanged. */
        PASS,
        /** Put {@code count} of {@code item} into the chisel and let it chisel normally. */
        NORMAL
    }

    public record Action<K>(Kind kind, int orderId, K item, K target, int count) {
    }

    private final List<Job<K>> jobs = new ArrayList<>();
    private final List<Entry<K>> buffer = new ArrayList<>();
    private final LinkedHashSet<Integer> knownOrders = new LinkedHashSet<>();
    private final Set<Integer> ordersWithJobs = new LinkedHashSet<>();

    // ------------------------------------------------------------------ input

    public boolean knowsOrder(int orderId) {
        return knownOrders.contains(orderId);
    }

    /**
     * Records the chisel jobs of an order. Ignored if this order id was registered before.
     * Specs with a non-positive count are skipped; an empty list still marks the order as known.
     */
    public void registerOrder(int orderId, List<JobSpec<K>> specs, long now) {
        registerOrder(orderId, specs, now, false);
    }

    /**
     * @param chiselOrder the order asked for chisel jobs (even if none were valid): whatever its jobs do not
     *                    claim is passed through unchanged instead of being chiseled normally
     */
    public void registerOrder(int orderId, List<JobSpec<K>> specs, long now, boolean chiselOrder) {
        if (knownOrders.contains(orderId))
            return;
        knownOrders.add(orderId);
        while (knownOrders.size() > MAX_KNOWN_ORDERS) {
            Iterator<Integer> it = knownOrders.iterator();
            int oldest = it.next();
            it.remove();
            ordersWithJobs.remove(oldest);
        }
        boolean any = false;
        for (JobSpec<K> spec : specs) {
            if (spec.count() <= 0)
                continue;
            if (jobs.size() >= MAX_JOBS_TOTAL)
                break;
            jobs.add(new Job<>(orderId, spec.input(), spec.target(), spec.count(), now));
            any = true;
        }
        if (any || chiselOrder)
            ordersWithJobs.add(orderId);
    }

    /**
     * Makes a client-supplied job list safe to store: identical (input, target) jobs are merged, every job is
     * clamped to what the order itself contains of that input and to {@code maxCount}, empty jobs are dropped,
     * and at most {@link #MAX_JOBS_PER_ORDER} jobs are kept.
     *
     * @param orderedByInput how many of each input the order contains (from the order's own stack list)
     */
    public static <K> List<JobSpec<K>> sanitize(List<JobSpec<K>> specs, java.util.Map<K, Integer> orderedByInput, int maxCount) {
        java.util.Map<List<K>, Integer> merged = new java.util.LinkedHashMap<>();
        java.util.Map<K, Integer> left = new java.util.HashMap<>(orderedByInput);
        for (JobSpec<K> spec : specs) {
            if (spec.count() <= 0 || spec.input().equals(spec.target()))
                continue;
            List<K> key = List.of(spec.input(), spec.target());
            if (!merged.containsKey(key) && merged.size() >= MAX_JOBS_PER_ORDER)
                continue;
            int available = Math.max(0, left.getOrDefault(spec.input(), 0));
            int already = merged.getOrDefault(key, 0);
            int take = (int) Math.min(Math.min((long) spec.count(), available), Math.max(0, maxCount - already));
            if (take <= 0)
                continue;
            left.put(spec.input(), available - take);
            merged.merge(key, take, Integer::sum);
        }
        List<JobSpec<K>> out = new ArrayList<>();
        merged.forEach((key, count) -> out.add(new JobSpec<>(key.get(0), key.get(1), count)));
        return out;
    }

    /** Adds delivered items of an order to the buffer. */
    public void deliver(int orderId, K item, int count, long now) {
        if (count <= 0)
            return;
        for (Entry<K> e : buffer) {
            if (e.orderId == orderId && e.item.equals(item)) {
                e.count += count;
                touchJobs(orderId, now);
                return;
            }
        }
        buffer.add(new Entry<>(orderId, item, count, now));
        touchJobs(orderId, now);
    }

    private void touchJobs(int orderId, long now) {
        for (Job<K> job : jobs)
            if (job.orderId == orderId)
                job.lastActivity = now;
    }

    // ------------------------------------------------------------------ decisions

    /**
     * What the chisel should do next, or {@code null} if nothing is ready.
     *
     * @param maxFeed most items to put into the chisel at once (1 unless Create's bulk cutting is on)
     */
    public Action<K> next(long now, int graceTicks, int maxFeed) {
        int limit = Math.max(1, maxFeed);
        for (Job<K> job : jobs) {
            if (job.remaining <= 0)
                continue;
            Entry<K> entry = find(job.orderId, job.input);
            if (entry != null)
                return new Action<>(Kind.FEED, job.orderId, job.input, job.target,
                        Math.min(Math.min(entry.count, job.remaining), limit));
        }
        for (Entry<K> entry : buffer) {
            if (ordersWithJobs.contains(entry.orderId)) {
                // Not wanted by any job of its order (the loop above would have claimed it): extra item.
                return new Action<>(Kind.PASS, entry.orderId, entry.item, null, Math.min(entry.count, 64));
            }
            if (knownOrders.contains(entry.orderId) || now - entry.arrival >= graceTicks)
                return new Action<>(Kind.NORMAL, entry.orderId, entry.item, null, Math.min(entry.count, limit));
        }
        return null;
    }

    /** Applies the result of an action: {@code taken} items actually left the buffer. */
    public void commit(Action<K> action, int taken, long now) {
        if (taken <= 0)
            return;
        Entry<K> entry = find(action.orderId(), action.item());
        if (entry != null) {
            entry.count -= taken;
            if (entry.count <= 0)
                buffer.remove(entry);
        }
        if (action.kind() == Kind.FEED) {
            for (Job<K> job : jobs) {
                if (job.orderId == action.orderId() && job.remaining > 0 && job.input.equals(action.item())
                        && job.target.equals(action.target())) {
                    job.remaining -= taken;
                    job.lastActivity = now;
                    break;
                }
            }
        }
        cleanup(now);
    }

    /** Drops finished jobs and jobs that have been starved of items for too long. */
    public void cleanup(long now) {
        jobs.removeIf(job -> job.remaining <= 0
                || (now - job.lastActivity > JOB_TIMEOUT_TICKS && find(job.orderId, job.input) == null));
    }

    private Entry<K> find(int orderId, K item) {
        for (Entry<K> e : buffer)
            if (e.orderId == orderId && e.item.equals(item))
                return e;
        return null;
    }

    // ------------------------------------------------------------------ inspection / persistence

    public int bufferedCount() {
        int total = 0;
        for (Entry<K> e : buffer)
            total += e.count;
        return total;
    }

    public boolean isEmpty() {
        return jobs.isEmpty() && buffer.isEmpty();
    }

    public List<Job<K>> jobs() {
        return Collections.unmodifiableList(jobs);
    }

    public List<Entry<K>> buffer() {
        return Collections.unmodifiableList(buffer);
    }

    public Set<Integer> knownOrders() {
        return Collections.unmodifiableSet(knownOrders);
    }

    public Set<Integer> ordersWithJobs() {
        return Collections.unmodifiableSet(ordersWithJobs);
    }

    /** Removes and returns everything buffered (used when the chisel is broken). */
    public List<Entry<K>> drainBuffer() {
        List<Entry<K>> out = new ArrayList<>(buffer);
        buffer.clear();
        return out;
    }

    public void clear() {
        jobs.clear();
        buffer.clear();
        knownOrders.clear();
        ordersWithJobs.clear();
    }

    /** Restores state written from {@link #jobs()}, {@link #buffer()}, {@link #knownOrders()}, {@link #ordersWithJobs()}. */
    public void restore(List<Job<K>> jobs, List<Entry<K>> buffer, List<Integer> known, List<Integer> withJobs) {
        clear();
        this.jobs.addAll(jobs);
        this.buffer.addAll(buffer);
        this.knownOrders.addAll(known);
        this.ordersWithJobs.addAll(withJobs);
    }
}
