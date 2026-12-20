package nplusone;

import java.lang.annotation.*;
import org.junit.jupiter.api.extension.ExtendWith;

/** Fails a test that runs the same SELECT again and again. Goes on a test class or a test method. */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Documented
@ExtendWith(NPlusOneExtension.class)
public @interface DetectNPlusOne {
    /** Number of executions of one query from which it is reported. */
    int threshold() default 3;

    /** FAIL stops the build, REPORT only prints the problem. */
    Mode mode() default Mode.FAIL;

    /** Also watch the other threads, for a server started by the test. Do not use it with parallel tests. */
    boolean allThreads() default false;

    /** Queries containing one of these texts are accepted. */
    String[] ignore() default {};

    enum Mode { FAIL, REPORT, OFF }
}
