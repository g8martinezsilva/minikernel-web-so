package edu.udistrital.minikernel.dev;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import edu.udistrital.minikernel.persistence.JdbcPersistence;
import edu.udistrital.minikernel.persistence.MemoryPersistence;
import edu.udistrital.minikernel.persistence.Persistence;
import edu.udistrital.minikernel.web.Api;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Arranque sin Maven (solo JDK): sirve ../frontend y /api con la misma clase Api que usa Spring. */
public class DevServer {
    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Path root = Path.of(args.length > 1 ? args[1] : "../frontend").toAbsolutePath().normalize();
        Persistence persistence;
        try {
            persistence = new JdbcPersistence("jdbc:h2:file:./data/minikernel");
            System.out.println("Persistencia: H2 en ./data/minikernel");
        } catch (IllegalStateException e) {
            persistence = new MemoryPersistence();
            System.out.println("Persistencia: en memoria (H2 no disponible: " + e.getMessage() + ")");
        }
        Api api = new Api(persistence);
        HttpServer srv = HttpServer.create(new InetSocketAddress(port), 0);
        srv.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/api/")) {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Api.Result r = api.handle(ex.getRequestMethod(), path, body, ex.getRequestHeaders().getFirst("X-Session"));
                send(ex, r.status, "application/json; charset=utf-8", r.json.getBytes(StandardCharsets.UTF_8));
                return;
            }
            Path f = root.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
            if (!f.startsWith(root) || !Files.isRegularFile(f)) { send(ex, 404, "text/plain", "No encontrado".getBytes()); return; }
            String n = f.getFileName().toString();
            String ct = n.endsWith(".html") ? "text/html; charset=utf-8" : n.endsWith(".css") ? "text/css" : n.endsWith(".js") ? "application/javascript" : "application/octet-stream";
            send(ex, 200, ct, Files.readAllBytes(f));
        });
        srv.start();
        System.out.println("Minikernel en http://localhost:" + port);
    }

    private static void send(HttpExchange ex, int code, String ct, byte[] data) throws IOException {
        ex.getResponseHeaders().add("Content-Type", ct);
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(data); }
    }
}
