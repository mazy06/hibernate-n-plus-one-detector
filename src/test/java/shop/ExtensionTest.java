package shop;

import nplusone.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.platform.testkit.engine.*;

class ExtensionTest {
    static void loop() { for (int i = 0; i < 3; i++) NPlusOne.record("select * from book where author_id=?"); }

    /** Run only by the tests below, never by the build itself. */
    @EnabledIfSystemProperty(named = "nplusone.samples", matches = "true")
    static class Samples {
        @Test @DetectNPlusOne void fails() { loop(); }
        @Test @DetectNPlusOne(threshold = 4) void belowThreshold() { loop(); }
        @Test @DetectNPlusOne(mode = DetectNPlusOne.Mode.REPORT) void reportOnly() { loop(); }
        @Test @DetectNPlusOne(ignore = "author_id") void accepted() { loop(); }
        @Test void notWatched() { loop(); }
        @Test @DetectNPlusOne void ownError() { loop(); throw new IllegalStateException("own"); }
    }

    @EnabledIfSystemProperty(named = "nplusone.samples", matches = "true")
    @DetectNPlusOne static class WholeClass {
        @BeforeEach void setup() { loop(); }
        @Test void setupIsNotCounted() { }
        @Test void fails() { loop(); }
        @Nested class Inner { @Test void failsToo() { loop(); } }
    }

    private static Events run(Class<?> type, String... config) {
        System.setProperty("nplusone.samples", "true");
        try {
            EngineTestKit.Builder b = EngineTestKit.engine("junit-jupiter").selectors(selectClass(type));
            for (int i = 0; i < config.length; i += 2) b.configurationParameter(config[i], config[i + 1]);
            return b.execute().testEvents();
        } finally { System.clearProperty("nplusone.samples"); }
    }

    private static java.util.List<String> failed(Events e) { return e.failed().map(x -> x.getTestDescriptor().getDisplayName()).sorted().toList(); }

    @Test void annotationOnMethod() {
        Events e = run(Samples.class);
        assertEquals(java.util.List.of("fails()", "ownError()"), failed(e));
        assertTrue(e.failed().stream().anyMatch(x -> x.getPayload(org.junit.platform.engine.TestExecutionResult.class).get().getThrowable().get().getMessage().equals("own")));
    }

    @Test void annotationOnClass() { assertEquals(java.util.List.of("fails()", "failsToo()"), failed(run(WholeClass.class))); }

    @Test void wholeProject() {
        assertEquals(java.util.List.of("fails()", "notWatched()", "ownError()"), failed(run(Samples.class, "junit.jupiter.extensions.autodetection.enabled", "true", "nplusone.mode", "fail")));
    }
}
