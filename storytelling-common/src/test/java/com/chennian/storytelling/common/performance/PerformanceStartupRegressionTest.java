package com.chennian.storytelling.common.performance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PerformanceStartupRegressionTest {

    private final PerformanceTester tester = new PerformanceTester();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void stressConfigurationCanBeReadFromJson() throws Exception {
        PerformanceTester.StressTestConfig config = mapper.readValue(
                "{\"concurrentUsers\":2,\"durationSeconds\":1,\"requestsPerSecond\":5}",
                PerformanceTester.StressTestConfig.class);
        assertEquals(2, config.getConcurrentUsers());
        assertEquals(1, config.getDurationSeconds());
        assertEquals(5, config.getRequestsPerSecond());
    }

    @Test
    void concurrencyEndpointConfigurationExecutesAllTasks() throws Exception {
        PerformanceTester.ConcurrencyTestConfig config = mapper.readValue(
                "{\"testName\":\"startup-regression\",\"concurrency\":2,\"tasksPerThread\":3}",
                PerformanceTester.ConcurrencyTestConfig.class);
        PerformanceTester.ConcurrencyTestResult<Void> result = tester.executeConcurrencyTest(config);
        assertEquals("startup-regression", result.getTestName());
        assertEquals(6, result.getSuccessfulTasks());
        assertEquals(0, result.getErrors());
    }

    @Test
    void invalidBenchmarkAndConcurrencyAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> tester.executeBenchmark("invalid", () -> {}, 0));
        assertThrows(IllegalArgumentException.class,
                () -> tester.executeConcurrencyTest("invalid", () -> 1, 0, 1));
    }

    @Test
    void invalidStressConfigurationIsRejectedBeforeStartingThreads() {
        assertThrows(IllegalArgumentException.class,
                () -> tester.executeStressTest(new PerformanceTester.StressTestConfig(0, 1, 10)));
    }
}
