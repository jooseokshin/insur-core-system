package com.insur.channel.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 채널(channel) 스키마의 모든 테이블과 컬럼에 설명(COMMENT)이 있는지 확인한다 (Flyway 이력 테이블 제외).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(ChannelTestConfig.class)
class ChannelSchemaCommentTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 모든_테이블과_컬럼에_설명이_있다() {
        assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("channel");
        assertThat(jdbc.queryForList("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                 WHERE n.nspname = current_schema() AND c.relkind = 'r' AND c.relname <> 'flyway_schema_history'
                   AND obj_description(c.oid, 'pg_class') IS NULL
                """, String.class)).as("설명이 없는 테이블").isEmpty();
        assertThat(jdbc.queryForList("""
                SELECT c.relname || '.' || a.attname FROM pg_attribute a
                  JOIN pg_class c ON c.oid = a.attrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                 WHERE n.nspname = current_schema() AND c.relkind = 'r' AND c.relname <> 'flyway_schema_history'
                   AND a.attnum > 0 AND NOT a.attisdropped AND col_description(c.oid, a.attnum) IS NULL
                """, String.class)).as("설명이 없는 컬럼").isEmpty();
    }
}
