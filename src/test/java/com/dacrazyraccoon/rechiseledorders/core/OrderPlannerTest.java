package com.dacrazyraccoon.rechiseledorders.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.dacrazyraccoon.rechiseledorders.core.JobLedger.JobSpec;

class OrderPlannerTest {

    @Test
    void twoVariantsShareTheOrderedSource() {
        List<JobSpec<String>> jobs = OrderPlanner.allocate(Map.of("wool", 96),
                List.of(OrderPlanner.Want.of("wool", "woolA", 64), OrderPlanner.Want.of("wool", "woolB", 32)));
        assertEquals(List.of(new JobSpec<>("wool", "woolA", 64), new JobSpec<>("wool", "woolB", 32)), jobs);
    }

    @Test
    void jobsAreClampedToWhatIsOrdered() {
        List<JobSpec<String>> jobs = OrderPlanner.allocate(Map.of("wool", 40),
                List.of(OrderPlanner.Want.of("wool", "woolA", 32), OrderPlanner.Want.of("wool", "woolB", 32)));
        assertEquals(List.of(new JobSpec<>("wool", "woolA", 32), new JobSpec<>("wool", "woolB", 8)), jobs);
    }

    @Test
    void missingInputDropsTheJob() {
        assertEquals(List.of(), OrderPlanner.allocate(Map.of("stone", 5), List.of(OrderPlanner.Want.of("wool", "woolA", 3))));
    }

    @Test
    void sameVariantTwiceIsMergedAndSelfTargetIgnored() {
        List<JobSpec<String>> jobs = OrderPlanner.allocate(Map.of("wool", 10),
                List.of(OrderPlanner.Want.of("wool", "woolA", 2), OrderPlanner.Want.of("wool", "wool", 2), OrderPlanner.Want.of("wool", "woolA", 3)));
        assertEquals(List.of(new JobSpec<>("wool", "woolA", 5)), jobs);
    }

    @Test
    void anyVariantBackToOriginalSplitsPerVariantSent() {
        Map<String, Integer> ordered = new java.util.LinkedHashMap<>();
        ordered.put("woolScaled", 2);
        ordered.put("woolBarky", 3);
        List<JobSpec<String>> jobs = OrderPlanner.allocate(ordered,
                List.of(new OrderPlanner.Want<>(List.of("woolBarky", "woolScaled", "woolKnitted"), "wool", 4)));
        assertEquals(List.of(new JobSpec<>("woolScaled", "wool", 2), new JobSpec<>("woolBarky", "wool", 2)), jobs);
    }

    @Test
    void forwardAndBackRecipesInOneOrderDoNotShareItems() {
        Map<String, Integer> ordered = new java.util.LinkedHashMap<>();
        ordered.put("wool", 3);
        ordered.put("woolScaled", 2);
        List<JobSpec<String>> jobs = OrderPlanner.allocate(ordered, List.of(
                OrderPlanner.Want.of("wool", "woolBarky", 3),
                new OrderPlanner.Want<>(List.of("woolBarky", "woolScaled"), "wool", 2)));
        assertEquals(List.of(new JobSpec<>("wool", "woolBarky", 3), new JobSpec<>("woolScaled", "wool", 2)), jobs);
    }
}
