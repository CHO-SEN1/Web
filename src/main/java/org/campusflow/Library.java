package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/library")
class Library {
    record Chapter(String title, String body) {}
    record Book(String id, String title, String author, String category, String description,
                String difficulty, List<String> tags, String cover, List<Chapter> chapters) {
        Map<String,Object> summary() {
            return Map.of("id", id, "title", title, "author", author, "category", category,
                "description", description, "difficulty", difficulty, "tags", tags,
                "cover", cover == null ? "" : cover, "length", chapters.size());
        }
    }

    private final Db db;
    private final Access access;
    private final LibrarySearch search;
    private final List<Book> books;

    Library(Db db, Access access, LibrarySearch search, ObjectMapper json) throws IOException {
        this.db = db;
        this.access = access;
        this.search = search;
        try (var input = new ClassPathResource("library-books.json").getInputStream()) {
            books = json.readValue(input, new TypeReference<List<Book>>() {});
        }
    }

    private Book book(String id) {
        return books.stream().filter(b -> b.id().equals(id)).findFirst().orElseThrow(Inputs::missing);
    }

    private List<String> categories() {
        return books.stream().map(Book::category).distinct().toList();
    }

    private List<String> interests(String user) {
        return db.list("SELECT category FROM library_interests WHERE user_id=? ORDER BY category", user)
            .stream().map(row -> string(row,"category")).toList();
    }

    @GetMapping
    Map<String,Object> home(HttpServletRequest request) {
        String user = access.role(request, "student").id();
        var recent = db.list("""
            SELECT book_id,chapter_no FROM library_progress WHERE user_id=?
            ORDER BY last_read DESC,book_id
            """, user);
        // Each row is the latest visit for one student/book pair. A recent row therefore
        // counts exactly once, however many chapters this student opened in the window.
        var popular = db.list("""
            SELECT book_id,COUNT(*) AS readers FROM library_progress
            WHERE last_read >= ? GROUP BY book_id ORDER BY readers DESC,book_id
            """, java.sql.Timestamp.from(java.time.Instant.now().minus(java.time.Duration.ofDays(7))));
        var selected = interests(user);
        Map<String,Integer> scores = new HashMap<>();
        selected.forEach(category -> scores.put(category, 6));
        Set<String> read = new HashSet<>();
        for (var row : recent) read.add(string(row, "book_id"));
        recent.stream().limit(5).forEach(row -> books.stream()
            .filter(b -> b.id().equals(row.get("book_id"))).findFirst()
            .ifPresent(b -> scores.merge(b.category(), 1, Integer::sum)));
        var recommended = books.stream().filter(b -> scores.containsKey(b.category()))
            .sorted(Comparator.comparing((Book b) -> read.contains(b.id()))
                .thenComparing(b -> scores.get(b.category()), Comparator.reverseOrder()))
            .limit(4).map(Book::id).toList();
        return Map.of("books", books.stream().map(Book::summary).toList(), "recent", recent,
            "popular", popular, "interests", selected, "recommendations", recommended);
    }

    @PostMapping("/interests")
    @Transactional
    Map<String,Object> preferences(HttpServletRequest request, @RequestBody Map<String,Object> input) {
        String user = access.role(request, "student").id();
        if (!(input.get("categories") instanceof List<?> chosen) || !categories().containsAll(chosen))
            throw bad("请选择书库中已有的分类");
        db.one("SELECT id FROM users WHERE id=? FOR UPDATE", user);
        db.exec("DELETE FROM library_interests WHERE user_id=?", user);
        for (Object category : new LinkedHashSet<>(chosen))
            db.exec("INSERT INTO library_interests(user_id,category) VALUES(?,?)", user, category);
        return Map.of("ok", true);
    }

    @GetMapping("/books/{id}")
    Map<String,Object> details(HttpServletRequest request, @PathVariable String id) {
        String user = access.role(request, "student").id();
        Book book = book(id);
        var progress = db.one("SELECT chapter_no FROM library_progress WHERE user_id=? AND book_id=?", user, id);
        return Map.of("book", book.summary(), "chapters", book.chapters().stream().map(Chapter::title).toList(),
            "position", progress == null ? 0 : progress.get("chapter_no"));
    }

    @PostMapping("/books/{id}/read")
    Map<String,Object> read(HttpServletRequest request, @PathVariable String id, @RequestBody Map<String,Object> input) {
        String user = access.role(request, "student").id();
        Book book = book(id);
        int number = integer(input, "chapter", 1, book.chapters().size());
        db.exec("""
            INSERT INTO library_progress(user_id,book_id,chapter_no,last_read) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE chapter_no=VALUES(chapter_no),last_read=VALUES(last_read)
            """, user, id, number, java.sql.Timestamp.from(java.time.Instant.now()));
        return Map.of("book", book.summary(), "number", number, "chapter", book.chapters().get(number-1));
    }

    @PostMapping("/search")
    List<Map<String,String>> search(HttpServletRequest request, @RequestBody Map<String,Object> input) {
        access.role(request, "student");
        return search.matches(required(input, "query", 400), books);
    }
}
