package nplusone;

import java.lang.reflect.AnnotatedElement;
import java.util.*;
import org.junit.jupiter.api.extension.*;
import org.junit.platform.commons.support.AnnotationSupport;

/** Watches the body of each test; what @BeforeEach and @AfterEach do is not counted. */
public final class NPlusOneExtension implements BeforeTestExecutionCallback, AfterTestExecutionCallback {
    private static final ExtensionContext.Namespace SPACE = ExtensionContext.Namespace.create(NPlusOneExtension.class);

    static { NPlusOneInspector.install(); }

    private record Settings(DetectNPlusOne.Mode mode, int threshold, boolean allThreads, List<String> ignore) {}

    @Override public void beforeTestExecution(ExtensionContext c) {
        // With the extension registered twice (annotation and autodetection), the first one does the work.
        if (c.getStore(SPACE).get("recording") != null) return;
        Settings s = settings(c);
        if (s.mode == DetectNPlusOne.Mode.OFF) return;
        c.getStore(SPACE).put("settings", s);
        c.getStore(SPACE).put("recording", NPlusOne.start(s.allThreads));
    }

    @Override public void afterTestExecution(ExtensionContext c) {
        NPlusOne.Recording r = c.getStore(SPACE).remove("recording", NPlusOne.Recording.class);
        if (r == null) return;
        r.close();
        Settings s = c.getStore(SPACE).get("settings", Settings.class);
        List<NPlusOne.Problem> found = r.problems(s.threshold, s.ignore);
        if (found.isEmpty()) return;
        String message = NPlusOne.describe(found, r.count());
        if (s.mode == DetectNPlusOne.Mode.REPORT) System.err.println("[" + c.getRequiredTestClass().getSimpleName() + "." + c.getRequiredTestMethod().getName() + "] " + message);
        // A test that already fails keeps its own error.
        else if (c.getExecutionException().isEmpty()) throw new AssertionError(message);
    }

    private static Settings settings(ExtensionContext c) {
        for (AnnotatedElement e = c.getElement().orElse(null); e != null; ) {
            Optional<DetectNPlusOne> a = AnnotationSupport.findAnnotation(e, DetectNPlusOne.class);
            if (a.isPresent()) return new Settings(a.get().mode(), a.get().threshold(), a.get().allThreads(), List.of(a.get().ignore()));
            // Method, then its class, then the classes around a @Nested class.
            e = e instanceof Class<?> k ? k.getEnclosingClass() : c.getRequiredTestClass();
        }
        return new Settings(c.getConfigurationParameter("nplusone.mode", m -> DetectNPlusOne.Mode.valueOf(m.toUpperCase(Locale.ROOT))).orElse(DetectNPlusOne.Mode.REPORT),
                c.getConfigurationParameter("nplusone.threshold", Integer::valueOf).orElse(3), false, List.of());
    }
}
