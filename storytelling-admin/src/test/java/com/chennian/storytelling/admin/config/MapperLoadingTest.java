package com.chennian.storytelling.admin.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisXMLMapperBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.Arrays;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class MapperLoadingTest {
    private static final MybatisConfiguration ALIASES = aliases();

    private static MybatisConfiguration aliases() {
        var configuration = new MybatisConfiguration();
        configuration.getTypeAliasRegistry().registerAliases("com.chennian.storytelling.bean.model");
        return configuration;
    }

    static Stream<Arguments> mappers() throws Exception {
        var resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:/mapper/*Mapper.xml");
        return Arrays.stream(resources).map(resource -> Arguments.of(resource.getFilename(), resource));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mappers")
    void mapperXmlLoadsWithoutDatabase(String name, Resource resource) throws Exception {
        var configuration = new MybatisConfiguration();
        ALIASES.getTypeAliasRegistry().getTypeAliases().forEach(
                configuration.getTypeAliasRegistry()::registerAlias);
        try (var input = resource.getInputStream()) {
            new MybatisXMLMapperBuilder(input, configuration, resource.toString(),
                    configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void annotationsAndXmlLoadTogether() throws Exception {
        var configuration = new MybatisConfiguration();
        ALIASES.getTypeAliasRegistry().getTypeAliases().forEach(
                configuration.getTypeAliasRegistry()::registerAlias);
        for (var resource : new PathMatchingResourcePatternResolver()
                .getResources("classpath*:/mapper/*Mapper.xml")) {
            try (var input = resource.getInputStream()) {
                new MybatisXMLMapperBuilder(input, configuration, resource.toString(),
                        configuration.getSqlFragments()).parse();
            }
        }
        configuration.addMappers("com.chennian.storytelling.dao");
        assertDoesNotThrow(() -> configuration.getMappedStatementNames());
    }
}
