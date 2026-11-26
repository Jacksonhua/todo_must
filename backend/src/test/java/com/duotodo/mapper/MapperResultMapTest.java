package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.InputStream;
import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.ResultMap;
import org.apache.ibatis.mapping.ResultMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 校验 mapper XML 里 {@code <constructor><arg javaType="...">} 与 DTO 构造器**完全一致**。
 *
 * <p>为什么要单独测这个：MyBatis 的类型别名里 {@code int}/{@code long} 指向的是
 * **包装类型** {@code Integer}/{@code Long}，原始类型要写 {@code _int}/{@code _long}。
 * 写错了不会在启动时报错，只会在**第一次查到数据时**抛
 * {@code ReflectionException: NoSuchMethodException} —— mock 掉 Mapper 的单元测试完全发现不了。
 */
class MapperResultMapTest {

    /** 所有带 {@code <constructor>} 的 mapper。新增时记得加进来。 */
    private static final List<String> MAPPERS = List.of(
            "mapper/GoalItemMapper.xml",
            "mapper/GoalNoteMapper.xml");

    @Test
    @DisplayName("构造器映射的 javaType 能对上 DTO 的构造器")
    void constructorArgsMatchDtoConstructor() throws Exception {
        Configuration configuration = new Configuration();
        for (String resource : MAPPERS) {
            try (InputStream input = Resources.getResourceAsStream(resource)) {
                new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }

        List<ResultMap> constructorMaps = configuration.getResultMapNames().stream()
                .map(configuration::getResultMap)
                .filter(resultMap -> !resultMap.getConstructorResultMappings().isEmpty())
                .toList();

        assertThat(constructorMaps).as("应该解析到带 <constructor> 的 resultMap").isNotEmpty();

        for (ResultMap resultMap : constructorMaps) {
            Class<?>[] argTypes = resultMap.getConstructorResultMappings().stream()
                    .map(MapperResultMapTest::javaTypeOf)
                    .toArray(Class<?>[]::new);

            assertThatCode(() -> resultMap.getType().getDeclaredConstructor(argTypes))
                    .as("resultMap %s 的参数类型 %s 找不到 %s 的构造器",
                            resultMap.getId(), List.of(argTypes), resultMap.getType().getSimpleName())
                    .doesNotThrowAnyException();
        }
    }

    /** 没写 javaType 时 MyBatis 会退回 Object —— 对 record 同样找不到构造器，如实还原。 */
    private static Class<?> javaTypeOf(ResultMapping mapping) {
        return mapping.getJavaType() == null ? Object.class : mapping.getJavaType();
    }
}
