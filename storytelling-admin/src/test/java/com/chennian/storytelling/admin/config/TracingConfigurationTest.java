package com.chennian.storytelling.admin.config;

import brave.Tracer;
import brave.Tracing;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TracingConfigurationTest {

    @Test
    void exposesTracerRequiredByConferenceComponents() {
        new ApplicationContextRunner()
                .withUserConfiguration(TracingConfiguration.class,
                        TracingUtils.class, ConferenceTracingInterceptor.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(Tracer.class);
                    assertThat(context.getBean(Tracer.class))
                            .isSameAs(context.getBean(Tracing.class).tracer());
                });
    }

    @Test
    void startsJvmMonitorWithDefaultSchedule() {
        new ApplicationContextRunner()
                .withUserConfiguration(PerformanceConfig.class,
                        JVMConfig.class, JVMPerformanceMonitor.class,
                        ApplicationPerformanceMonitor.class, PerformanceTuningAdvisor.class,
                        PerformanceHealthIndicator.class)
                .withBean(SimpleMeterRegistry.class, SimpleMeterRegistry::new)
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(JVMPerformanceMonitor.class)
                        .hasSingleBean(ApplicationPerformanceMonitor.class)
                        .hasSingleBean(PerformanceTuningAdvisor.class)
                        .hasSingleBean(PerformanceHealthIndicator.class));
    }
}
