import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 单文件 TCP 转发器：把本地回环端口转发到远端隧道地址。
 *
 * <p>用途：公网隧道（ngrok / frp / cloudflared）给的是<b>域名</b>，
 * 而 Chrome 111+ 的 {@code /json/*} 端点会拒绝域名 Host（返回 500
 * {@code Host header is specified and is not an IP address or localhost}）。
 * 在服务器上起一个本地转发，让 Playwright 用 {@code http://127.0.0.1:19223} 访问，
 * Host 变成 localhost 即可通过校验；Chrome 返回的 {@code webSocketDebuggerUrl}
 * 又会跟随 Host 变成 {@code ws://127.0.0.1:19223/...}，仍然打回这个转发器，
 * 链路自动闭合，不需要改写任何 HTTP 内容。</p>
 *
 * <p>启动（JDK 11+ 单文件源码模式，无需编译）：</p>
 * <pre>
 *   java Forwarder.java 19223 6.tcp.ap.ngrok.io 12345
 * </pre>
 *
 * <p>参数：监听端口、目标主机、目标端口。只监听 127.0.0.1，不对外暴露。</p>
 */
public final class Forwarder {

    /**
     * 单连接缓冲区大小；CDP 上多是 KB 级 JSON，16KB 足够，不必压到 MTU 以下。
     */
    private static final int BUFFER_SIZE = 16 * 1024;

    /**
     * 连目标地址的超时；跨公网隧道握手慢，但 10 秒仍拿不到 TCP 连接基本就是地址错了。
     */
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("用法: java Forwarder.java <监听端口> <目标主机> <目标端口>");
            System.err.println("示例: java Forwarder.java 19223 6.tcp.ap.ngrok.io 12345");
            System.exit(2);
        }
        int listenPort = Integer.parseInt(args[0]);
        String targetHost = args[1];
        int targetPort = Integer.parseInt(args[2]);

        ServerSocket server = new ServerSocket();
        server.setReuseAddress(true);
        // 只绑回环：隧道端口暴露到内网等于把客户浏览器交给整个内网
        server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), listenPort), 128);
        log("监听 127.0.0.1:" + listenPort + "  ->  " + targetHost + ":" + targetPort);

        ExecutorService pool = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "forwarder-conn");
            thread.setDaemon(true);
            return thread;
        });

        while (true) {
            Socket client = server.accept();
            pool.execute(() -> relay(client, targetHost, targetPort));
        }
    }

    /**
     * 接一条连接：连上游，然后两个方向各起一个线程搬字节。
     */
    private static void relay(Socket client, String host, int port) {
        Socket upstream = null;
        try {
            client.setTcpNoDelay(true);
            upstream = new Socket();
            upstream.setTcpNoDelay(true);
            upstream.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);

            Socket target = upstream;
            Thread back = new Thread(() -> pump(target, client), "forwarder-back");
            back.setDaemon(true);
            back.start();

            pump(client, target);
            // 去程结束说明客户端不再发数据，等回程把剩余响应搬完再关，避免截断响应体
            back.join(CONNECT_TIMEOUT_MILLIS);
        } catch (Exception e) {
            log("连接 " + host + ":" + port + " 失败: " + e);
        } finally {
            closeQuietly(upstream);
            closeQuietly(client);
        }
    }

    /**
     * 单向搬运，读到 EOF 后对上游做半关闭而不是直接 close——
     * 直接 close 会把另一方向还在传的数据一起掐断，WebSocket 握手就会失败。
     */
    private static void pump(Socket from, Socket to) {
        byte[] buffer = new byte[BUFFER_SIZE];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            to.shutdownOutput();
        } catch (IOException ignored) {
            // 对端关闭或隧道断开都是正常收场，交由 finally 统一清理
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 关闭失败无需处理
            }
        }
    }

    private static void log(String message) {
        System.out.println("[" + LocalTime.now().withNano(0) + "] [forwarder] " + message);
    }
}
