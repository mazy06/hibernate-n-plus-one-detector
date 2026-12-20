package nplusone;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/** Hibernate calls it before each statement. It is installed by {@link NPlusOneLauncherListener}, or by the setting {@link #SETTING}. */
public final class NPlusOneInspector implements StatementInspector {
    public static final String SETTING = "hibernate.session_factory.statement_inspector";

    @Override public String inspect(String sql) {
        NPlusOne.record(sql);
        return sql;
    }

    static void install() {
        if (System.getProperty(SETTING) == null) System.setProperty(SETTING, NPlusOneInspector.class.getName());
    }
}
