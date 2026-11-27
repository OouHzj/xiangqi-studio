package com.sojourners.chess.lan;

import com.xiangqi.studio.shared.net.LanProtocol;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * 局域网分析服务端：一次连接处理一个请求，跑完立刻回一行 JSON 并关闭。
 * 只监听局域网、必须带口令；默认端口 32109。引擎调用串行化，避免多客户端抢 CPU。
 */
public final class LanAnalysisServer implements Closeable {

    public interface Analyzer {
        LanProtocol.Result analyze(LanProtocol.Req req) throws Exception;
    }

    private static final int MAX_REQUEST_CHARS = 8192;
    private static final int REQUEST_TIMEOUT_MS = 5000;

    private final int port;
    private final String token;
    private final Analyzer analyzer;
    private ServerSocket server;
    private Thread thread;
    private Socket client;
    private volatile boolean running;
    private volatile String lastClient = "";
    private volatile int boundPort;

    public LanAnalysisServer(int port, String token, Analyzer analyzer) {
        this.port = port;
        if (token == null || token.isBlank()) throw new IllegalArgumentException("请输入局域网分析口令");
        this.token = token;
        this.analyzer = analyzer;
    }

    public synchronized void start() throws IOException {
        if (running) return;
        ServerSocket listener = new ServerSocket();
        try {
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress("0.0.0.0", port));
        } catch (IOException e) {
            listener.close();
            throw e;
        }
        server = listener;
        boundPort = listener.getLocalPort();
        running = true;
        thread = new Thread(() -> loop(listener), "lan-analysis");
        thread.setDaemon(true);
        thread.start();
    }

    private void loop(ServerSocket listener) {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept()) {
                synchronized (this) {
                    if (server != listener) return;
                    client = socket;
                    lastClient = socket.getInetAddress().getHostAddress();
                }
                try {
                    socket.setSoTimeout(REQUEST_TIMEOUT_MS);
                    handle(socket);
                } finally {
                    synchronized (this) {
                        if (client == socket) client = null;
                    }
                }
            } catch (IOException e) {
                if (listener.isClosed()) return;
            }
        }
    }

    private static String readRequest(BufferedReader in) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(REQUEST_TIMEOUT_MS);
        StringBuilder line = new StringBuilder();
        while (System.nanoTime() - deadline < 0) {
            int c = in.read();
            if (c == -1 || c == '\n' || c == '\r') {
                return c == -1 && line.length() == 0 ? null : line.toString();
            }
            if (line.length() == MAX_REQUEST_CHARS) throw new IOException("request too long");
            line.append((char) c);
        }
        throw new IOException("request timed out");
    }

    private void handle(Socket s) {
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)) {
            String line = readRequest(in);
            if (line == null) return;
            LanProtocol.Req req;
            try {
                req = LanProtocol.parseRequest(line);
            } catch (Exception e) {
                out.write(LanProtocol.error("bad request"));
                out.flush();
                return;
            }
            if (!token.equals(req.token)) {
                out.write(LanProtocol.error("bad token"));
                out.flush();
                return;
            }
            try {
                LanProtocol.Result r = analyzer.analyze(req);
                out.write(LanProtocol.response(r));
            } catch (Exception e) {
                out.write(LanProtocol.error("analyze failed"));
            }
            out.flush();
        } catch (IOException ignored) {
        }
    }

    public boolean isRunning() {
        return running;
    }

    public int port() {
        return boundPort > 0 ? boundPort : port;
    }

    public String lastClient() {
        return lastClient;
    }

    @Override
    public synchronized void close() {
        running = false;
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) {
            }
            server = null;
        }
        if (client != null) {
            try {
                client.close();
            } catch (IOException ignored) {
            }
            client = null;
        }
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }
}
