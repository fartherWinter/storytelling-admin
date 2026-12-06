package com.chennian.storytelling.common.performance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import static org.junit.jupiter.api.Assertions.*;

/**
 * PerformanceTester集成测试类
 * 验证BenchmarkConfig和executeBenchmark方法的集成功能
 * 
 * @author chennian
 * @since 2024-01-01
 */
public class PerformanceTesterIntegrationTest {

    private PerformanceTester performanceTester;
    
    @Mock
    private PerformanceMonitor performanceMonitor;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        performanceTester = new PerformanceTester();
        // 注入mock的performanceMonitor
        // performanceTester.performanceMonitor = performanceMonitor;
    }

    @Test
    public void testExecuteBenchmarkWithConfig() {
        // 创建BenchmarkConfig
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
            "CPU Benchmark Test", "cpu", 100);
        
        // 执行基准测试
        PerformanceTester.BenchmarkResult result = performanceTester.executeBenchmark(config);
        
        // 验证结果
        assertNotNull(result);
        assertEquals("CPU Benchmark Test", result.getTestName());
        assertEquals(100, result.getIterations());
        assertTrue(result.getAvgTime() >= 0);
        assertTrue(result.getTotalTime() >= 0);
        assertTrue(result.getMinTime() >= 0);
        assertTrue(result.getMaxTime() >= result.getMinTime());
    }

    @Test
    public void testExecuteBenchmarkWithDifferentTypes() {
        String[] testTypes = {"cpu", "memory", "io", "network", "unknown"};
        
        for (String testType : testTypes) {
            PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
                testType + " Test", testType, 50);
            
            PerformanceTester.BenchmarkResult result = performanceTester.executeBenchmark(config);
            
            assertNotNull(result, "Result should not be null for test type: " + testType);
            assertEquals(testType + " Test", result.getTestName());
            assertEquals(50, result.getIterations());
        }
    }

    @Test
    public void testBenchmarkResultProperties() {
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
            "Property Test", "cpu", 10);
        
        PerformanceTester.BenchmarkResult result = performanceTester.executeBenchmark(config);
        
        // 验证所有属性都有合理的值
        assertNotNull(result.getTestName());
        assertTrue(result.getIterations() > 0);
        assertTrue(result.getErrors() >= 0);
        assertTrue(result.getTotalTime() >= 0);
        assertTrue(result.getAvgTime() >= 0);
        assertTrue(result.getMinTime() >= 0);
        assertTrue(result.getMaxTime() >= 0);
        assertTrue(result.getMedianTime() >= 0);
        assertTrue(result.getP95Time() >= 0);
        assertTrue(result.getP99Time() >= 0);
        
        // 验证时间关系
        assertTrue(result.getMaxTime() >= result.getMinTime());
        assertTrue(result.getP99Time() >= result.getP95Time());
        assertTrue(result.getP95Time() >= result.getMedianTime());
    }

    @Test
    public void testBenchmarkConfigDefaults() {
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig();
        config.setTestName("Default Test");
        config.setTestType("cpu");
        
        PerformanceTester.BenchmarkResult result = performanceTester.executeBenchmark(config);
        
        assertNotNull(result);
        assertEquals("Default Test", result.getTestName());
        assertEquals(1000, result.getIterations()); // 默认迭代次数
    }

    @Test
    public void testBenchmarkWithNullTestType() {
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
            "Null Type Test", null, 50);
        
        // 应该使用默认的CPU测试类型
        PerformanceTester.BenchmarkResult result = performanceTester.executeBenchmark(config);
        
        assertNotNull(result);
        assertEquals("Null Type Test", result.getTestName());
        assertEquals(50, result.getIterations());
    }
}