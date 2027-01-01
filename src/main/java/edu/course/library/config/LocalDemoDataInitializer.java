package edu.course.library.config;

import edu.course.library.mapper.BookMapper;
import edu.course.library.mapper.ReaderMapper;
import java.sql.Date;
import java.time.LocalDate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * local 演示 profile 专用种子：向 H2 内存库写入演示读者与样例图书。
 * 仅用于本机无 MySQL 时的前端演示截图；内存库重启即清空，不替代真实数据库验证。
 * 说明：H2 的 getGeneratedKeys 会返回所有生成列，这里直接用 JdbcTemplate 插入、忽略回收主键，
 * 避免复用 Mapper.insert 时 getKey() 遇到多键报错。
 */
@Profile("local")
@Component
public class LocalDemoDataInitializer implements ApplicationRunner {
    private final ReaderMapper readers;
    private final BookMapper books;
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder;
    private final LibrarySettings settings;

    public LocalDemoDataInitializer(ReaderMapper readers, BookMapper books, JdbcTemplate jdbc,
                                   BCryptPasswordEncoder encoder, LibrarySettings settings) {
        this.readers = readers;
        this.books = books;
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.settings = settings;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (readers.findByCard("1001") == null) {
            jdbc.update("INSERT INTO reader_account(card_no,name,password_hash,status,borrowed_count,borrow_limit,register_date) "
                + "VALUES(?,?,?,'NORMAL',0,?,?)",
                "1001", "演示读者", encoder.encode(settings.demoReaderPassword), 5, Date.valueOf(LocalDate.now()));
        }
        if (books.findByBarcode("BC-0001") == null) {
            jdbc.update("INSERT INTO book_inventory(barcode,isbn,title,author,category,location,status) "
                + "VALUES(?,?,?,?,?,?,'AVAILABLE')",
                "BC-0001", "9787536692930", "三体", "刘慈欣", "科幻", "A区");
        }
        if (books.findByBarcode("BC-0002") == null) {
            jdbc.update("INSERT INTO book_inventory(barcode,isbn,title,author,category,location,status) "
                + "VALUES(?,?,?,?,?,?,'AVAILABLE')",
                "BC-0002", "9787536692930", "三体", "刘慈欣", "科幻", "B区");
        }
    }
}
