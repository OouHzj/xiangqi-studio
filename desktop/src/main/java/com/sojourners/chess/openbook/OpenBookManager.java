package com.sojourners.chess.openbook;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.openbook.MoveRule;
import com.sojourners.chess.model.BookData;

import java.util.ArrayList;
import java.util.List;

public class OpenBookManager {

    private volatile static OpenBookManager instance;

    private OpenBook cloudOpenBook;

    Properties prop;

    /** 云端那条 HTTP 用的独立锁：以前靠管理器大锁串行，现在保住"同时只有一个云请求"这条旧语义。 */
    private final Object cloudLock = new Object();

    /**
     * 复制-写发布：读侧只取一次快照，不需要锁；写侧（重载配置）自己串行。
     * 老实现是 {@code List} 就地 clear+add，与 {@code queryBook} 的迭代共用一把管理器大锁，
     * 于是云端一次超时会把本地每一本书的查询全堵住。
     */
    private volatile List<BookEntry> localOpenBooks = List.of();

    /**
     * 一本书 + 它自己的串行锁 + 它的关闭状态。
     *
     * <p>{@code closed} 只在 {@code lock} 下读写。它存在的理由是收窄锁之后新出现的窗口：
     * 读侧取快照与写侧关库之间，可能有一次查询落在一个已经关掉的 SQLite 连接上。
     * 老实现靠管理器大锁顺带挡住了这个，现在显式挡住——查询遇到已关的书就跳过，
     * 而不是把 SQLException 当成"这本书没有招"。
     */
    private static final class BookEntry {
        private final OpenBook book;
        private final Object lock = new Object();
        private boolean closed;

        BookEntry(OpenBook book) {
            this.book = book;
        }

        List<BookData> query(char[][] cells, boolean redGo, MoveRule rule) {
            synchronized (lock) {
                if (closed) {
                    return List.of();
                }
                return book.query(cells, redGo, rule);
            }
        }

        void close() {
            synchronized (lock) {
                if (closed) {
                    return;
                }
                closed = true;
                book.close();
            }
        }
    }

    private OpenBookManager() {
        this.cloudOpenBook = new CloudOpenBook();
        prop = Properties.getInstance();

        setLocalOpenBooks();
    }

    public synchronized void close() {
        for (BookEntry entry : localOpenBooks) {
            entry.close();
        }
    }

    /** 测试缝：注入假的书架，用来验证"一本书慢不会拖住另一本书"。 */
    synchronized void replaceBooksForTest(List<OpenBook> books) {
        List<BookEntry> entries = new ArrayList<>();
        for (OpenBook ob : books) {
            entries.add(new BookEntry(ob));
        }
        this.localOpenBooks = List.copyOf(entries);
    }

    public synchronized void setLocalOpenBooks() {
        close();
        List<BookEntry> entries = new ArrayList<>();
        for (String path : prop.getOpenBookList()) {
            try {
                OpenBook book = null;
                if (path.endsWith(".xqb")) {
                    book = new XqbOpenBook(path);
                } else if (path.endsWith(".obk")) {
                    book = new BhOpenBook(path);
                } else if (path.endsWith(".pfBook")) {
                    book = new PfOpenBook(path);
                }
                if (book != null) {
                    entries.add(new BookEntry(book));
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        this.localOpenBooks = List.copyOf(entries);
    }

    public List<BookData> queryBook(char[][] b, boolean redGo, boolean offManual) {

        List<BookData> cloudResults = new ArrayList<>();
        if (prop.getUseCloudBook()) {
            String fenCode = ChessBoard.fenCode(b, redGo);
            synchronized (cloudLock) {
                cloudResults.addAll(cloudOpenBook.query(fenCode, offManual, prop.getMoveRule()));
            }
        }

        List<BookData> localResults = new ArrayList<>();
        if (!offManual) {
            // 只取一次快照：重载配置发布新列表不影响正在迭代的这一次查询。
            MoveRule rule = prop.getMoveRule();
            for (BookEntry entry : this.localOpenBooks) {
                localResults.addAll(entry.query(b, redGo, rule));
            }
            if (localResults.isEmpty()) {
                localResults.addAll(BundledRepertoire.instance().query(b, redGo, rule));
            }
        }

        if (prop.getLocalBookFirst()) {
            localResults.addAll(cloudResults);
            return localResults;
        } else {
            cloudResults.addAll(localResults);
            return cloudResults;
        }
    }

    public static OpenBookManager getInstance() {
        if (instance == null) {
            synchronized (OpenBookManager.class) {
                if (instance == null) {
                    instance = new OpenBookManager();
                }
            }
        }
        return instance;
    }



}
