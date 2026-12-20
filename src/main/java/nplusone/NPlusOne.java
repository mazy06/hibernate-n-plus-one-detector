package nplusone;

import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Records the statements run by Hibernate and finds the ones repeated for each row. */
public final class NPlusOne {
    /** Why a query is repeated, read from the call stack. */
    public enum Cause {
        LAZY_COLLECTION("Collection chargée à chaque tour de boucle", "Charge la collection avec la requête principale : join fetch, @EntityGraph ou @BatchSize."),
        LAZY_ENTITY("Association chargée à chaque tour de boucle", "Charge l'association avec la requête principale : join fetch, @EntityGraph ou @BatchSize sur l'entité cible."),
        EAGER("Association EAGER chargée ligne par ligne", "Passe l'association en fetch = LAZY, ou ajoute un join fetch à la requête : une requête HQL ne tient pas compte d'EAGER pour ses jointures."),
        REPEATED("Même requête lancée plusieurs fois par le code", "Regroupe les appels : une seule requête avec « in (…) » au lieu d'un appel par élément.");

        final String title, fix;
        Cause(String title, String fix) { this.title = title; this.fix = fix; }
    }

    /** @param location first line of the project's own code that led to the query */
    public record Problem(String sql, int count, Cause cause, String location) {}

    private record Call(String sql, Cause cause, String location) {}

    private static final ThreadLocal<Deque<Recording>> CURRENT = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Set<Recording> GLOBAL = new CopyOnWriteArraySet<>();
    private static final Pattern LIBRARY = Pattern.compile("^(java|javax|jdk|sun|com\\.sun|jakarta|org\\.(hibernate|springframework|junit|aopalliance|aspectj|apache|eclipse|jboss|mockito|assertj|opentest4j|testng)|net\\.bytebuddy|com\\.(zaxxer|fasterxml|querydsl)|io\\.(netty|undertow|micrometer|quarkus)|reactor|kotlin|kotlinx|groovy|nplusone)\\..*");

    private NPlusOne() {}

    /** Statements seen between {@link #start} and {@link Recording#close}. */
    public static final class Recording implements AutoCloseable {
        private final Map<String, List<Call>> calls = new ConcurrentHashMap<>();
        private final boolean all;

        private Recording(boolean all) { this.all = all; }

        @Override public void close() { if (all) GLOBAL.remove(this); else CURRENT.get().remove(this); }

        /** Number of statements, whatever their kind. */
        public int count() { return calls.values().stream().mapToInt(List::size).sum(); }

        public List<Problem> problems(int threshold) { return problems(threshold, List.of()); }

        public List<Problem> problems(int threshold, List<String> ignore) {
            if (threshold < 2) throw new IllegalArgumentException("threshold doit valoir au moins 2");
            List<Problem> out = new ArrayList<>();
            calls.forEach((key, list) -> {
                Call first = list.get(0);
                if (list.size() >= threshold && first.sql.stripLeading().regionMatches(true, 0, "select", 0, 6) && ignore.stream().noneMatch(first.sql::contains)) out.add(new Problem(first.sql, list.size(), first.cause, first.location));
            });
            out.sort(Comparator.comparingInt(Problem::count).reversed().thenComparing(Problem::sql));
            return out;
        }
    }

    /** Starts recording the current thread, or every thread. */
    public static Recording start(boolean allThreads) {
        Recording r = new Recording(allThreads);
        if (allThreads) GLOBAL.add(r); else CURRENT.get().push(r);
        return r;
    }

    @FunctionalInterface public interface Code { void run() throws Throwable; }

    /** Fails if this block repeats a query at least three times. */
    public static void assertNone(Code code) { assertNone(3, code); }

    public static void assertNone(int threshold, Code code) {
        Recording r = start(false);
        try { code.run(); } catch (Throwable t) { NPlusOne.<RuntimeException>rethrow(t); } finally { r.close(); }
        List<Problem> found = r.problems(threshold);
        if (!found.isEmpty()) throw new AssertionError(describe(found, r.count()));
    }

    @SuppressWarnings("unchecked") private static <T extends Throwable> void rethrow(Throwable t) throws T { throw (T) t; }

    /** Called for each statement. Call it yourself if your project already has its own StatementInspector. */
    public static void record(String sql) {
        Deque<Recording> mine = CURRENT.get();
        if (mine.isEmpty() && GLOBAL.isEmpty() || sql == null) return;
        Call call = call(sql);
        // Two threads running a query once each is not a loop.
        String key = Thread.currentThread().getId() + "|" + sql;
        for (Recording r : mine) r.calls.computeIfAbsent(key, k -> Collections.synchronizedList(new ArrayList<>())).add(call);
        for (Recording r : GLOBAL) r.calls.computeIfAbsent(key, k -> Collections.synchronizedList(new ArrayList<>())).add(call);
    }

    private static Call call(String sql) {
        return StackWalker.getInstance().walk(frames -> {
            Cause cause = null;
            for (StackWalker.StackFrame f : (Iterable<StackWalker.StackFrame>) frames::iterator) {
                String c = f.getClassName(), simple = c.substring(c.lastIndexOf('.') + 1);
                if (c.startsWith("org.hibernate.")) {
                    if (c.startsWith("org.hibernate.collection.")) cause = Cause.LAZY_COLLECTION;
                    else if (cause == null && (simple.equals("AbstractLazyInitializer") || c.startsWith("org.hibernate.proxy.") || c.contains(".enhance."))) cause = Cause.LAZY_ENTITY;
                    if (cause == null && simple.matches("TwoPhaseLoad|EntitySelectFetch\\w*")) cause = Cause.EAGER;
                // Generated classes (proxies) have no source file.
                } else if (!LIBRARY.matcher(c).matches() && f.getFileName() != null && !c.contains("$$") && !c.contains("$HibernateProxy")) {
                    return new Call(sql, cause == null ? Cause.REPEATED : cause, simple + "." + f.getMethodName().replaceAll("lambda\\$(.+?)\\$\\d+", "$1") + " (" + f.getFileName() + ":" + f.getLineNumber() + ")");
                }
            }
            return new Call(sql, cause == null ? Cause.REPEATED : cause, "inconnu");
        });
    }

    static String describe(List<Problem> found, int total) {
        return "N+1 détecté : " + found.size() + (found.size() > 1 ? " requêtes répétées" : " requête répétée") + " sur " + total + " exécutées\n\n" + found.stream().map(p ->
            p.count + " fois : " + p.cause.title + "\n  Code     : " + p.location + "\n  Requête  : " + p.sql.replaceAll("\\s+", " ") + "\n  Solution : " + p.cause.fix).collect(Collectors.joining("\n\n"));
    }
}
