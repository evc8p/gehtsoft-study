package com.evch.rrm.webserver;

import com.evch.rrm.CustomExecutorService;
import com.evch.rrm.customspring.RouteHandler;
import com.evch.rrm.customspring.annotation.CustomApplication;
import com.evch.rrm.customspring.annotation.CustomAutowired;
import com.evch.rrm.customspring.contract.ServerResponse;
import com.evch.rrm.webserver.util.Repository;
import lombok.Getter;
import lombok.Setter;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.TimeUnit;

@CustomApplication
public class CustomWebServer {
    private final int port;
    private final CustomExecutorService executor;
    private ServerSocket serverSocket;
    private volatile boolean running = false;
    @Getter
    @Setter
    private volatile boolean isKeepAlive = true;
    @CustomAutowired
    private RouteHandler routeHandler;
    private int maxUriLength = 1024;
    private int maxPathLength = 512;
    private int backlog = 50;

    public CustomWebServer(Integer port, Integer threadPoolSize, Boolean useVirtualThreads) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("The port number is less than 0 ot greater than 65535");
        }
        this.port = port;
        this.executor = new CustomExecutorService(threadPoolSize, useVirtualThreads);

        Properties properties = CustomWebServerProperties.get();
        this.maxUriLength = properties.getProperty("max_uri_length") != null ? Integer.parseInt(properties.getProperty("max_uri_length")) : this.maxUriLength;
        this.maxPathLength = properties.getProperty("max_path_length") != null ? Integer.parseInt(properties.getProperty("max_path_length")) : this.maxPathLength;
        this.backlog = properties.getProperty("backlog") != null ? Integer.parseInt(properties.getProperty("backlog")) : this.backlog;
        if (maxUriLength < maxPathLength) {
            throw new IllegalArgumentException(this.getClass().getSimpleName() + ": the URI must be longer than or equal to the path");
        }
    }

    public void start() throws IOException {
        running = true;
        try {
            this.serverSocket = new ServerSocket(port, backlog);
        } catch (IOException e) {
            throw new SocketException("The server socket can not be created. " + e.getStackTrace());
        }
        serverSocket.setSoTimeout(1000);
        executor.setWaitingWorkersTimeoutMs(900_000);
        Thread.ofVirtual().start(() -> {
            while (running) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    executor.execute(() -> {
                        try {
                            boolean isKeepAlive = true;
                            clientSocket.setSoTimeout(2000);
                            while (!clientSocket.isClosed() && running && !Thread.currentThread().isInterrupted() && isKeepAlive) {
                                isKeepAlive = handleClient(clientSocket) && this.isKeepAlive;
                            }
                        } catch (SocketException ignored) {
                        } finally {
                            if (clientSocket != null && !clientSocket.isClosed()) {
                                try {
                                    clientSocket.close();
                                } catch (IOException e) {
                                    e.printStackTrace();
                                }
                            }
                        }
                    });
                } catch (SocketTimeoutException | SocketException ignored) {
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        });
    }

    public void stop() throws InterruptedException {
        executor.shutdown();
        running = false;
        executor.awaitTermination(20, TimeUnit.SECONDS);
        if (Objects.nonNull(serverSocket)) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                throw new InterruptedException("Server socket can not be closed");
            }
        }
        Repository.closeConnection();
    }

    private boolean handleClient(Socket clientSocket) {
        Request request = parseAndExtractRequest(clientSocket);
        if (request == null) return false;
        ServerResponse response;
        if (checkRequest(request) && Objects.nonNull(response = routeHandler.handleRequest(request)) && Objects.nonNull(response.getDataType())) {
            switch (response.getDataType()) {
                case JSON -> sendTextInResponse(ContentTypes.JSON, response.getData(), clientSocket);
                case FILE -> sendFileInResponse(response.getData(), clientSocket);
                case TEXT -> sendTextInResponse(ContentTypes.TEXT, response.getData(), clientSocket);
                case ERROR -> {
                    switch (response.getData()) {
                        case "400":
                            sendError(clientSocket, "400 (Bad Request)");
                            break;
                        case "404":
                            sendError(clientSocket, "404 Not found");
                            break;
                        case "405":
                            sendError(clientSocket, "405 Method Not Allowed");
                            break;
                        case "500":
                            sendError(clientSocket, "500 Internal Server Error");
                    }
                }
            }
        } else {
            sendError(clientSocket, "404 Not found");
        }
        return !(request.getHeaders().containsKey("CONNECTION") && request.getHeaders().get("CONNECTION").contains("CLOSE"));
    }

    // package-private for tests
    boolean checkRequest(Request request) {
        if (!"HTTP/1.1".equals(request.getVersion())) {
            return false;
        }
        return switch (request.getMethod()) {
            case "GET" -> isValidGet(request);
            case "POST" -> isValidPost(request);
            case "PATCH" -> isValidPost(request);
            case "PUT" -> isValidPost(request);
            case "DELETE" -> isValidPost(request);
            default -> false;
        };
    }

    private boolean isValidGet(Request request) {
        return request.getHeaders().keySet().containsAll(List.of("HOST", "USER-AGENT", "ACCEPT"))
                && List.of("TEXT", "IMAGE", "APPLICATION", "*/*").stream().anyMatch(s -> request.getHeaders().get("ACCEPT").contains(s));
    }

    private boolean isValidPost(Request request) {
        return request.getHeaders().containsKey("CONTENT-TYPE") && request.getHeaders().get("CONTENT-TYPE").contains("APPLICATION/JSON")
                && request.getHeaders().containsKey("CONTENT-LENGTH");
    }

    private Request parseAndExtractRequest(final Socket clientSocket) {
        Request request = new Request();
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));

            //get a request 1st line
            String line = in.readLine();
            if (line == null) return null;
            String[] data = line.split(" ", 3);
            request.setMethod(data[0].trim().toUpperCase());
            request.setUri(sanitizeUri(data[1].trim()));
            request.setPath(sanitizePath(request.getPath(), clientSocket));
            request.setVersion(data[2].trim().toUpperCase());
            request.setRawQuery(request.getRawQuery());
            request.setQueryParameters(sanitizeAndParseQuery(request.getRawQuery(), clientSocket));

            //get request headers
            int contentLength = 0;
            Map<String, String> headers = new HashMap<>();
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                data = line.split(":", 2);
                String key = data[0].trim().toUpperCase();
                headers.put(key, data[1].trim().toUpperCase());
                if (key.contains("CONTENT-LENGTH")) {
                    contentLength = Integer.parseInt(data[1].trim());
                }
            }
            request.setHeaders(headers);

            //get a request body
            if (contentLength > 0) {
                StringBuilder sb = new StringBuilder();
                int bytesLeft = contentLength;
                while (bytesLeft > 0) {
                    int ch = in.read();
                    if (ch == -1) {
                        return null;
                    }
                    sb.append((char) ch);
                    bytesLeft -= utf8Length((char) ch);
                }
                request.setBody(sb.toString());
            }
        } catch (SocketException e) {
            if ("Connection reset".equals(e.getMessage())) {
                System.out.println("Client closed connection prematurely");
            } else {
                e.printStackTrace();
            }
            return null;
        } catch (SocketTimeoutException | IllegalArgumentException e) {
            return null;
        } catch (ArrayIndexOutOfBoundsException e) {
            System.out.println("400: malformed request");
            sendError(clientSocket, "400 (Bad Request)");
            return null;
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
        return request;
    }

    private static int utf8Length(char c) {
        if (c < 0x80) return 1;
        if (c < 0x800) return 2;
        if (Character.isSurrogate(c)) return 2; // 4 bytes
        return 3;
    }

    private String sanitizeUri(String uri) {
        return uri.length() > maxUriLength ? uri.substring(0, maxUriLength) : uri;
    }

    private String sanitizePath(String path, Socket clientSocket) {
        path = path.length() > maxPathLength ? path.substring(0, maxPathLength) : path;
        String lower = path.toLowerCase();
        if (!lower.startsWith("/") || lower.contains("%2f") || lower.contains("%5c")) {
            System.out.println("400: encoded / and \\\\");
            sendError(clientSocket, "400 (Bad Request)");
            throw new IllegalArgumentException();
        }
        try {
            path = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            System.out.println("400: %zz or % at the end");
            sendError(clientSocket, "400 (Bad Request)");
            throw new IllegalArgumentException();
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c < 0x20 || c == 0x7F || c == '\\') {
                System.out.println("400: restricted symbols");
                sendError(clientSocket, "400 (Bad Request)");
                throw new IllegalArgumentException();
            }
        }
        Deque<String> stack = new ArrayDeque<>();
        for (String seg : path.split("/")) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) {
                if (stack.isEmpty()) {
                    System.out.println("400: out of root");
                    sendError(clientSocket, "400 (Bad Request)");
                    throw new IllegalArgumentException();
                }
                stack.removeLast();
            } else {
                stack.addLast(seg);
            }
        }
        return "/" + String.join("/", stack);
    }

    private Map<String, List<String>> sanitizeAndParseQuery(String rawQuery, Socket clientSocket) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return result;

        if (rawQuery.length() > 2048) {
            System.out.println("400: Query too long");
            sendError(clientSocket, "400 (Bad Request)");
            throw new IllegalArgumentException();
        }

        String[] pairs = rawQuery.split("&");
        if (pairs.length > 50) {
            System.out.println("400: Too many query parameters");
            sendError(clientSocket, "400 (Bad Request)");
            throw new IllegalArgumentException();
        }

        for (String pair : pairs) {
            if (pair.isEmpty()) continue;
            int equalsIndex = pair.indexOf('=');
            String rawKey = equalsIndex < 0 ? pair : pair.substring(0, equalsIndex);
            String rawValue = equalsIndex < 0 ? "" : pair.substring(equalsIndex + 1);

            String key = decode(rawKey, clientSocket);
            String value = decode(rawValue, clientSocket);
            result.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
        }
        return result;
    }

    private String decode(String s, Socket clientSocket) {
        String d = "";
        try {
            d = URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            System.out.println("400: Bad query encoding");
            sendError(clientSocket, "400 (Bad Request)");
            throw new IllegalArgumentException();
        }
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                System.out.println("400: Bad query character");
                sendError(clientSocket, "400 (Bad Request)");
                throw new IllegalArgumentException();
            }
        }
        return d;
    }

    private void sendFileInResponse(String filePath, Socket socket) {
        try {
            ContentTypes contentType = ContentTypes.getContentType(getSourceExtensionOrSlash(filePath));
            BufferedOutputStream out = new BufferedOutputStream(socket.getOutputStream());
            Path p = Paths.get(filePath);
            InputStream in = null;
            try {
                in = Files.newInputStream(p);
                out.write(makeResponseHeaders("200", "OK", contentType.getContentType(),
                        Files.size(p)).getBytes(StandardCharsets.UTF_8));
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
            } catch (NoSuchElementException | IOException e) {
                sendError(socket, "404 Not found");
            } finally {
                if (in != null) {
                    in.close();
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendTextInResponse(ContentTypes contentType, String text, Socket socket) {
        try {
            byte[] bodyBytes = text.getBytes(StandardCharsets.UTF_8);
            BufferedOutputStream out = new BufferedOutputStream(socket.getOutputStream());
            out.write(makeResponseHeaders("200", "OK", contentType.getContentType(), bodyBytes.length).getBytes(StandardCharsets.UTF_8));
            out.write(bodyBytes);
            out.flush();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private String makeResponseHeaders(String statusCode, String message, String contentType, long sourceLength) {
        final String responseImageHeaders = "HTTP/1.1 %s %s\r\nContent-Type: %s\r\nContent-Length: %d\r\n\r\n";
        return String.format(responseImageHeaders, statusCode, message, contentType, sourceLength);
    }

    private void sendError(Socket socket, String status) {
        try {
            OutputStream out = socket.getOutputStream();   // без try-with-resources
            out.write(("HTTP/1.1 " + status + "\r\nContent-Length: 0\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private String getSourceExtensionOrSlash(String source) {
        if (source.equals("/")) {
            return "/";
        }
        int pointIndex = source.indexOf(".");
        if (pointIndex == -1) {
            return "";
        }
        return source.substring(pointIndex);
    }
}
