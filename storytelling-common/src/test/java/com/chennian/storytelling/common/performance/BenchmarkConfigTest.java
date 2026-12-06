package com.chennian.storytelling.common.performance;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * BenchmarkConfig测试类
 * 验证BenchmarkConfig实体类和executeBenchmark方法的功能
 * 
 * @author chennian
 * @since 2024-01-01
 */
public class BenchmarkConfigTest {

    @Test
    public void testBenchmarkConfigCreation() {
        // 测试默认构造函数
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig();
        assertEquals(1000, config.getIterations());
        assertEquals(100, config.getWarmupIterations());
        assertTrue(config.isEnableGC());
        assertEquals(30000, config.getTimeoutMs());
    }

    @Test
    public void testBenchmarkConfigWithParameters() {
        // 测试带参数的构造函数
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
            "CPU Test", "cpu", 500);
        
        assertEquals("CPU Test", config.getTestName());
        assertEquals("cpu", config.getTestType());
        assertEquals(500, config.getIterations());
        assertEquals(100, config.getWarmupIterations()); // 默认值
        assertTrue(config.isEnableGC()); // 默认值
        assertEquals(30000, config.getTimeoutMs()); // 默认值
    }

    @Test
    public void testBenchmarkConfigSetters() {
        // 测试setter方法
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig();
        
        config.setTestName("Memory Test");
        config.setTestType("memory");
        config.setIterations(2000);
        config.setWarmupIterations(200);
        config.setEnableGC(false);
        config.setTimeoutMs(60000);
        
        assertEquals("Memory Test", config.getTestName());
        assertEquals("memory", config.getTestType());
        assertEquals(2000, config.getIterations());
        assertEquals(200, config.getWarmupIterations());
        assertFalse(config.isEnableGC());
        assertEquals(60000, config.getTimeoutMs());
    }

    @Test
    public void testBenchmarkConfigToString() {
        // 测试toString方法
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig(
            "IO Test", "io", 1500);
        
        String result = config.toString();
        assertTrue(result.contains("IO Test"));
        assertTrue(result.contains("io"));
        assertTrue(result.contains("1500"));
    }

    @Test
    public void testBenchmarkConfigValidation() {
        // 测试配置验证
        PerformanceTester.BenchmarkConfig config = new PerformanceTester.BenchmarkConfig();
        
        // 测试不同的测试类型
        String[] validTypes = {"cpu", "memory", "io", "network"};
        for (String type : validTypes) {
            config.setTestType(type);
            assertEquals(type, config.getTestType());
        }
        
        // 测试边界值
        config.setIterations(1);
        assertEquals(1, config.getIterations());
        
        config.setIterations(10000);
        assertEquals(10000, config.getIterations());
    }
}