package org.example;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

public class Main {
    private static final String DB_URL = "jdbc:h2:mem:lab7db;DB_CLOSE_DELAY=-1";
    private static final String DB_USER = "sa";
    private static final String DB_PASSWORD = "";

    public static void main(String[] args) {
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD)) {
            prepareMusicSchemaAndData(conn);

            task1PrintAllMusic(conn);
            task2FilterMusicWithoutMAndT(conn);
            task3InsertFavoriteMusic(conn, "Kanye West - Runaway");

            task4CreateTablesAndLoadJson(conn);
            task5PrintBooksSortedByYear(conn);
            task6PrintBooksBefore2000(conn);
            task7InsertSelfAndFavoriteBooks(conn);
            task8DropVisitorsAndBooksTables(conn);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // Подготовка схемы study и выполнение скрипта music-create.sql
    private static void prepareMusicSchemaAndData(Connection conn) throws Exception {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA IF NOT EXISTS study");
        }

        try (InputStream is = Main.class.getClassLoader().getResourceAsStream("music-create.sql")) {
            if (is == null) {
                throw new IllegalStateException("Файл music-create.sql не найден в src/main/resources");
            }
            String sqlScript = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            try (Statement stmt = conn.createStatement()) {
                for (String statementSql : sqlScript.split(";")) {
                    if (!statementSql.isBlank()) {
                        stmt.execute(statementSql.trim());
                    }
                }
            }
        }
    }

    // № 1. Список музыкальных композиций
    private static void task1PrintAllMusic(Connection conn) throws SQLException {
        System.out.println("=== Задание № 1: Все музыкальные композиции ===");
        String sql = "SELECT id, name FROM study.music ORDER BY id";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                System.out.printf("%d. %s%n", rs.getInt("id"), rs.getString("name"));
            }
        }
    }

    // № 2. Фильтрация композиций без букв m и t без учёта регистра
    private static void task2FilterMusicWithoutMAndT(Connection conn) throws SQLException {
        System.out.println("\n=== Задание № 2: Композиции без букв 'm' и 't' (без учёта регистра) ===");
        String sql = "SELECT id, name FROM study.music " +
                "WHERE LOWER(name) NOT LIKE '%m%' AND LOWER(name) NOT LIKE '%t%' " +
                "ORDER BY id";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                System.out.printf("%d. %s%n", rs.getInt("id"), rs.getString("name"));
            }
        }
    }

    // № 3. Добавление любимой композиции через INSERT
    private static void task3InsertFavoriteMusic(Connection conn, String songName) throws SQLException {
        System.out.println("\n=== Задание № 3: Добавление новой композиции ===");
        String insertSql = "INSERT INTO study.music (name) VALUES (?)";
        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
            ps.setString(1, songName);
            int affectedRows = ps.executeUpdate();
            System.out.printf("Добавлено записей: %d -> \"%s\"%n", affectedRows, songName);
        }
    }

    // № 4. Создание таблиц и загрузка уникальных посетителей и книг из books.json
    private static void task4CreateTablesAndLoadJson(Connection conn) throws Exception {
        System.out.println("\n=== Задание № 4: Загрузка уникальных посетителей и книг из books.json ===");

        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS visitors (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    name VARCHAR(100) NOT NULL,
                    surname VARCHAR(100) NOT NULL,
                    phone VARCHAR(30) NOT NULL UNIQUE,
                    subscribed BOOLEAN NOT NULL
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS books (
                    id INT AUTO_INCREMENT PRIMARY KEY,
                    name VARCHAR(255) NOT NULL,
                    author VARCHAR(255) NOT NULL,
                    publishing_year INT NOT NULL,
                    isbn VARCHAR(50) NOT NULL UNIQUE,
                    publisher VARCHAR(255) NOT NULL
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS visitor_books (
                    visitor_id INT NOT NULL,
                    book_id INT NOT NULL,
                    PRIMARY KEY (visitor_id, book_id),
                    FOREIGN KEY (visitor_id) REFERENCES visitors(id),
                    FOREIGN KEY (book_id) REFERENCES books(id)
                )
            """);
        }

        List<Visitor> visitors;
        try (InputStream is = Main.class.getClassLoader().getResourceAsStream("books.json")) {
            if (is == null) {
                throw new IllegalStateException("Файл books.json не найден в src/main/resources");
            }
            try (Reader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                Type listType = new TypeToken<List<Visitor>>() {}.getType();
                visitors = new Gson().fromJson(reader, listType);
            }
        }

        String mergeVisitorSql = "MERGE INTO visitors (name, surname, phone, subscribed) KEY(phone) VALUES (?, ?, ?, ?)";
        String getVisitorIdSql = "SELECT id FROM visitors WHERE phone = ?";
        String mergeBookSql = "MERGE INTO books (name, author, publishing_year, isbn, publisher) KEY(isbn) VALUES (?, ?, ?, ?, ?)";
        String getBookIdSql = "SELECT id FROM books WHERE isbn = ?";
        String mergeLinkSql = "MERGE INTO visitor_books (visitor_id, book_id) KEY(visitor_id, book_id) VALUES (?, ?)";

        try (PreparedStatement psMergeVisitor = conn.prepareStatement(mergeVisitorSql);
             PreparedStatement psGetVisitorId = conn.prepareStatement(getVisitorIdSql);
             PreparedStatement psMergeBook = conn.prepareStatement(mergeBookSql);
             PreparedStatement psGetBookId = conn.prepareStatement(getBookIdSql);
             PreparedStatement psMergeLink = conn.prepareStatement(mergeLinkSql)) {

            for (Visitor visitor : visitors) {
                psMergeVisitor.setString(1, visitor.getName());
                psMergeVisitor.setString(2, visitor.getSurname());
                psMergeVisitor.setString(3, visitor.getPhone());
                psMergeVisitor.setBoolean(4, visitor.isSubscribed());
                psMergeVisitor.executeUpdate();

                int visitorId = findIdByUniqueKey(psGetVisitorId, visitor.getPhone());

                if (visitor.getFavoriteBooks() != null) {
                    for (Book book : visitor.getFavoriteBooks()) {
                        psMergeBook.setString(1, book.getName());
                        psMergeBook.setString(2, book.getAuthor());
                        psMergeBook.setInt(3, book.getPublishingYear());
                        psMergeBook.setString(4, book.getIsbn());
                        psMergeBook.setString(5, book.getPublisher());
                        psMergeBook.executeUpdate();

                        int bookId = findIdByUniqueKey(psGetBookId, book.getIsbn());

                        psMergeLink.setInt(1, visitorId);
                        psMergeLink.setInt(2, bookId);
                        psMergeLink.executeUpdate();
                    }
                }
            }
        }

        System.out.println("Загружено уникальных посетителей: " + getTableCount(conn, "visitors"));
        System.out.println("Загружено уникальных книг: " + getTableCount(conn, "books"));
    }

    // № 5. Сортировка книг по году издания через ORDER BY
    private static void task5PrintBooksSortedByYear(Connection conn) throws SQLException {
        System.out.println("\n=== Задание № 5: Книги, отсортированные по году издания (ORDER BY) ===");
        String sql = "SELECT id, name, author, publishing_year, isbn, publisher " +
                "FROM books ORDER BY publishing_year ASC";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                System.out.printf("%d г. — «%s» (%s, изд-во «%s», ISBN: %s)%n",
                        rs.getInt("publishing_year"),
                        rs.getString("name"),
                        rs.getString("author"),
                        rs.getString("publisher"),
                        rs.getString("isbn"));
            }
        }
    }

    // № 6. Книги, изданные до 2000 года через WHERE publishing_year < 2000
    private static void task6PrintBooksBefore2000(Connection conn) throws SQLException {
        System.out.println("\n=== Задание № 6: Книги, изданные до 2000 года (WHERE < 2000) ===");
        String sql = "SELECT id, name, author, publishing_year, publisher " +
                "FROM books WHERE publishing_year < 2000 ORDER BY publishing_year ASC";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                System.out.printf("%d г. — «%s» (%s, изд-во «%s»)%n",
                        rs.getInt("publishing_year"),
                        rs.getString("name"),
                        rs.getString("author"),
                        rs.getString("publisher"));
            }
        }
    }

    // № 7. Добавление информации о себе и своих любимых книгах и их вывод из БД
    private static void task7InsertSelfAndFavoriteBooks(Connection conn) throws SQLException {
        System.out.println("\n=== Задание № 7: Добавление данных о себе и любимых книгах ===");
        String myPhone = "+79990001122";
        String mergeVisitorSql = "MERGE INTO visitors (name, surname, phone, subscribed) KEY(phone) VALUES (?, ?, ?, ?)";
        String getVisitorIdSql = "SELECT id FROM visitors WHERE phone = ?";
        String mergeBookSql = "MERGE INTO books (name, author, publishing_year, isbn, publisher) KEY(isbn) VALUES (?, ?, ?, ?, ?)";
        String getBookIdSql = "SELECT id FROM books WHERE isbn = ?";
        String mergeLinkSql = "MERGE INTO visitor_books (visitor_id, book_id) KEY(visitor_id, book_id) VALUES (?, ?)";

        try (PreparedStatement psVisitor = conn.prepareStatement(mergeVisitorSql);
             PreparedStatement psGetVisitor = conn.prepareStatement(getVisitorIdSql);
             PreparedStatement psBook = conn.prepareStatement(mergeBookSql);
             PreparedStatement psGetBook = conn.prepareStatement(getBookIdSql);
             PreparedStatement psLink = conn.prepareStatement(mergeLinkSql)) {

            psVisitor.setString(1, "Варвара");
            psVisitor.setString(2, "Иванова");
            psVisitor.setString(3, myPhone);
            psVisitor.setBoolean(4, true);
            psVisitor.executeUpdate();

            int myVisitorId = findIdByUniqueKey(psGetVisitor, myPhone);

            List<Book> myFavoriteBooks = List.of(
                    new Book("Евгений Онегин", "Александр Пушкин", 1833, "978-5-389-06256-6", "Азбука"),
                    new Book("Собачье сердце", "Михаил Булгаков", 1925, "978-5-17-112394-9", "АСТ")
            );

            for (Book book : myFavoriteBooks) {
                psBook.setString(1, book.getName());
                psBook.setString(2, book.getAuthor());
                psBook.setInt(3, book.getPublishingYear());
                psBook.setString(4, book.getIsbn());
                psBook.setString(5, book.getPublisher());
                psBook.executeUpdate();

                int bookId = findIdByUniqueKey(psGetBook, book.getIsbn());

                psLink.setInt(1, myVisitorId);
                psLink.setInt(2, bookId);
                psLink.executeUpdate();
            }
        }

        String selectSelfSql = """
                SELECT v.name AS visitor_name,
                       v.surname AS visitor_surname,
                       v.phone,
                       v.subscribed,
                       b.name AS book_name,
                       b.author,
                       b.publishing_year,
                       b.isbn
                FROM visitors v
                JOIN visitor_books vb ON v.id = vb.visitor_id
                JOIN books b ON vb.book_id = b.id
                WHERE v.phone = ?
                ORDER BY b.publishing_year ASC
                """;

        try (PreparedStatement ps = conn.prepareStatement(selectSelfSql)) {
            ps.setString(1, myPhone);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    System.out.printf("Посетитель: %s %s (тел: %s, подписка: %b) -> Книга: «%s» (%s, %d г., ISBN: %s)%n",
                            rs.getString("visitor_name"),
                            rs.getString("visitor_surname"),
                            rs.getString("phone"),
                            rs.getBoolean("subscribed"),
                            rs.getString("book_name"),
                            rs.getString("author"),
                            rs.getInt("publishing_year"),
                            rs.getString("isbn"));
                }
            }
        }
    }

    // № 8. Удаление созданных таблиц посетителей и книг через DROP TABLE
    private static void task8DropVisitorsAndBooksTables(Connection conn) throws SQLException {
        System.out.println("\n=== Задание № 8: Удаление таблиц посетителей и книг ===");
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("DROP TABLE IF EXISTS visitor_books");
            stmt.execute("DROP TABLE IF EXISTS books");
            stmt.execute("DROP TABLE IF EXISTS visitors");
        }
        System.out.println("Таблицы visitor_books, books и visitors успешно удалены из БД.");
    }

    private static int findIdByUniqueKey(PreparedStatement ps, String key) throws SQLException {
        ps.setString(1, key);
        try (ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getInt(1);
            }
            throw new SQLException("Не найдена запись по ключу: " + key);
        }
    }

    private static int getTableCount(Connection conn, String tableName) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }
}