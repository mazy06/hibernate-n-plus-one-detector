package shop;

import nplusone.*;
import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.*;
import java.util.*;
import java.util.function.Consumer;
import org.hibernate.*;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.*;

/** Runs against a real Hibernate and an in-memory H2 database. */
class DetectionTest {
    @Entity(name = "Author") static class Author {
        @Id Long id;
        @OneToMany(mappedBy = "author") List<Book> books = new ArrayList<>();
        String name;
        protected Author() {}
        Author(Long id) { this.id = id; name = "a" + id; }
        String getName() { return name; }
    }

    @Entity(name = "Book") static class Book {
        @Id Long id;
        @ManyToOne(fetch = FetchType.LAZY) Author author;
        protected Book() {}
        Book(Long id, Author a) { this.id = id; author = a; }
    }

    @Entity(name = "Review") static class Review {
        @Id Long id;
        @ManyToOne(fetch = FetchType.EAGER) Author author;
        protected Review() {}
        Review(Long id, Author a) { this.id = id; author = a; }
    }

    static SessionFactory factory;

    @BeforeAll static void open() {
        // The inspector is not named here: the library has to install itself.
        factory = new Configuration().addAnnotatedClass(Author.class).addAnnotatedClass(Book.class).addAnnotatedClass(Review.class)
            .setProperty("hibernate.connection.url", "jdbc:h2:mem:t;DB_CLOSE_DELAY=-1").setProperty("hibernate.connection.driver_class", "org.h2.Driver")
            .setProperty("hibernate.hbm2ddl.auto", "create").buildSessionFactory();
        run(s -> { for (long i = 1; i <= 5; i++) { Author a = new Author(i); s.persist(a); s.persist(new Book(i, a)); s.persist(new Review(i, a)); } });
    }

    @AfterAll static void close() { factory.close(); }

    static void run(Consumer<Session> work) {
        try (Session s = factory.openSession()) { Transaction t = s.beginTransaction(); work.accept(s); t.commit(); }
    }

    private static List<NPlusOne.Problem> watch(Consumer<Session> work) {
        NPlusOne.Recording r = NPlusOne.start(false);
        try (r) { run(work); }
        return r.problems(3);
    }

    private static void only(NPlusOne.Cause cause, List<NPlusOne.Problem> found) {
        assertEquals(1, found.size(), found.toString());
        assertEquals(cause, found.get(0).cause());
        assertEquals(5, found.get(0).count());
        assertTrue(found.get(0).location().startsWith("DetectionTest") && found.get(0).location().contains("DetectionTest.java:"), found.get(0).location());
    }

    @Test void lazyCollection() { only(NPlusOne.Cause.LAZY_COLLECTION, watch(s -> { for (Author a : s.createQuery("from Author", Author.class).list()) a.books.size(); })); }

    @Test void lazyEntity() { only(NPlusOne.Cause.LAZY_ENTITY, watch(s -> { for (Book b : s.createQuery("from Book", Book.class).list()) b.author.getName(); })); }

    @Test void eager() { only(NPlusOne.Cause.EAGER, watch(s -> s.createQuery("from Review", Review.class).list())); }

    @Test void repeatedCall() { only(NPlusOne.Cause.REPEATED, watch(s -> { for (long i = 1; i <= 5; i++) s.createQuery("from Book b where b.id = :id", Book.class).setParameter("id", i).list(); })); }

    @Test void joinFetchIsClean() {
        assertEquals(List.of(), watch(s -> { for (Author a : s.createQuery("select distinct a from Author a join fetch a.books", Author.class).list()) a.books.size(); }));
        NPlusOne.assertNone(() -> run(s -> s.createQuery("from Author", Author.class).list()));
    }

    @Test void writesAreNotReported() {
        assertEquals(List.of(), watch(s -> { for (long i = 100; i < 105; i++) s.persist(new Author(i)); }));
        run(s -> { for (long i = 100; i < 105; i++) s.remove(s.getReference(Author.class, i)); });
    }

    @Test void thresholdAndIgnore() {
        NPlusOne.Recording r = NPlusOne.start(false);
        try (r) { run(s -> { for (Author a : s.createQuery("from Author", Author.class).list()) a.books.size(); }); }
        assertEquals(0, r.problems(6).size());
        assertEquals(0, r.problems(3, List.of("author_id")).size());
        assertEquals(6, r.count());
    }

    @Test void blockAssertion() {
        AssertionError e = assertThrows(AssertionError.class, () -> NPlusOne.assertNone(() -> run(s -> { for (Author a : s.createQuery("from Author", Author.class).list()) a.books.size(); })));
        assertTrue(e.getMessage().contains("5 fois") && e.getMessage().contains("join fetch"), e.getMessage());
        System.out.println(e.getMessage());
    }

    @Test void otherThreads() throws Exception {
        NPlusOne.Recording mine = NPlusOne.start(false), all = NPlusOne.start(true);
        try (mine; all) { Thread t = new Thread(() -> run(s -> { for (Author a : s.createQuery("from Author", Author.class).list()) a.books.size(); })); t.start(); t.join(); }
        assertEquals(0, mine.problems(3).size());
        assertEquals(1, all.problems(3).size());
    }
}
