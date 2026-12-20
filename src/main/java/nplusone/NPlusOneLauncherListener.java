package nplusone;

import org.junit.platform.launcher.*;

/** Runs before any test: Hibernate reads system properties only once, when it is first used. */
public final class NPlusOneLauncherListener implements LauncherSessionListener {
    @Override public void launcherSessionOpened(LauncherSession session) { NPlusOneInspector.install(); }
}
