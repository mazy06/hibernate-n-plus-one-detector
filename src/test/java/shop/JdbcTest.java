package shop;

import nplusone.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/** JdbcTemplate in a Spring Boot application where nothing mentions the library. */
class JdbcTest {
    @Configuration @EnableAutoConfiguration static class App {}

    static ConfigurableApplicationContext context;

    @BeforeAll static void open() {
        context = new SpringApplicationBuilder(App.class).web(WebApplicationType.NONE).properties("spring.datasource.url=jdbc:h2:mem:jdbc;DB_CLOSE_DELAY=-1", "spring.main.banner-mode=off", "logging.level.root=warn", "spring.jpa.hibernate.ddl-auto=none").run();
        context.getBean(JdbcTemplate.class).execute("create table item(id int primary key, name varchar(20))");
    }

    @AfterAll static void close() { context.close(); }

    private static List<NPlusOne.Problem> watch(Runnable loop) {
        NPlusOne.Recording r = NPlusOne.start(false);
        try (r) { for (int i = 0; i < 4; i++) loop.run(); }
        return r.problems(3);
    }

    private static void seen(List<NPlusOne.Problem> found) {
        assertEquals(1, found.size(), found.toString());
        assertEquals(4, found.get(0).count());
        assertEquals(NPlusOne.Cause.REPEATED, found.get(0).cause());
        assertTrue(found.get(0).location().contains("JdbcTest.java:"), found.get(0).location());
    }

    @Test void jdbcTemplate() { JdbcTemplate t = context.getBean(JdbcTemplate.class); seen(watch(() -> t.queryForList("select name from item where id = ?", String.class, 1))); }

    @Test void namedParameters() { var t = context.getBean(NamedParameterJdbcTemplate.class); seen(watch(() -> t.queryForList("select name from item where id = :id", Map.of("id", 1)))); }

    @Test void jdbcClient() { var c = context.getBean(JdbcClient.class); seen(watch(() -> c.sql("select name from item where id = :id").param("id", 1).query(String.class).list())); }

    @Test void transactionsStillWork() {
        JdbcTemplate t = context.getBean(JdbcTemplate.class);
        context.getBean(TransactionTemplate.class).executeWithoutResult(s -> { t.update("insert into item values (9, 'x')"); s.setRollbackOnly(); });
        assertEquals(0, t.queryForObject("select count(*) from item where id = 9", Integer.class));
    }

    @Test void withoutSpringBoot() {
        DataSource d = new DriverManagerDataSource("jdbc:h2:mem:plain;DB_CLOSE_DELAY=-1");
        JdbcTemplate t = NPlusOneJdbc.watch(new JdbcTemplate(d));
        assertSame(t, NPlusOneJdbc.watch(t));
        seen(watch(() -> t.queryForList("select 1")));
        assertEquals(List.of(), watch(() -> new JdbcTemplate(d).queryForList("select 1")));
    }
}
