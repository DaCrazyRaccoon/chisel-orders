package com.dacrazyraccoon.rechiseledorders.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side: turns the chisel recipes picked in the Stock Keeper into job specs that fit the items
 * actually being ordered. Pure logic (no Minecraft types) so it is unit tested.
 */
public final class OrderPlanner {

    private OrderPlanner() {
    }

    /** "Make {@code count} of {@code target} from any of {@code inputs}" (one input item per output item). */
    public record Want<K>(List<K> inputs, K target, int count) {
        public static <K> Want<K> of(K input, K target, int count) {
            return new Want<>(List.of(input), target, count);
        }
    }

    /**
     * @param ordered items in the outgoing order, by key, in order (Create already picked which of several
     *                acceptable inputs to send)
     * @param wanted  requested chisel recipes, in the order they were added
     * @return one job per (actual input item, target), clamped so inputs never exceed what is ordered; jobs
     *         with nothing left are dropped, identical jobs are merged
     */
    public static <K> List<JobLedger.JobSpec<K>> allocate(Map<K, Integer> ordered, List<Want<K>> wanted) {
        Map<K, Integer> left = new LinkedHashMap<>(ordered);
        Map<List<K>, Integer> merged = new LinkedHashMap<>();
        for (Want<K> want : wanted) {
            int need = want.count();
            if (need <= 0)
                continue;
            for (Map.Entry<K, Integer> available : left.entrySet()) {
                if (need <= 0)
                    break;
                K input = available.getKey();
                if (!want.inputs().contains(input) || input.equals(want.target()))
                    continue;
                int take = Math.min(available.getValue(), need);
                if (take <= 0)
                    continue;
                available.setValue(available.getValue() - take);
                need -= take;
                merged.merge(List.of(input, want.target()), take, Integer::sum);
            }
        }
        List<JobLedger.JobSpec<K>> out = new ArrayList<>();
        merged.forEach((pair, count) -> out.add(new JobLedger.JobSpec<>(pair.get(0), pair.get(1), count)));
        return out;
    }
}
